// ============================================================================
// Ruzu Sovereign Web Push Service Worker (/app/sw.js)
// Handles VAPID Push events & notificationclick deep-link routing into /app/
// ============================================================================

"use strict";

self.addEventListener("install", () => {
  self.skipWaiting();
});

self.addEventListener("activate", (event) => {
  event.waitUntil(self.clients.claim());
});

/**
 * Maps a deep link (ruzu://..., https://ruzu.me/open/..., #route) or
 * notification metadata into a canonical /app/#<route> hash.
 */
function resolveNotificationHash(payload) {
  const data = payload && typeof payload === "object" ? payload : {};
  const nested = data.data && typeof data.data === "object" ? data.data : {};
  const rawDeepLink = String(data.deepLink || nested.deepLink || "").trim();
  const approvalId = String(data.approvalId || nested.approvalId || "").trim();
  const threadId = String(data.threadId || nested.threadId || "").trim();
  const routineId = String(data.routineId || nested.routineId || "").trim();
  const channel = String(data.channel || nested.channel || "").trim().toLowerCase();
  const type = String(data.type || nested.type || "").trim().toLowerCase();

  if (rawDeepLink) {
    let cleaned = rawDeepLink;
    if (/^ruzu:\/\//i.test(cleaned)) {
      cleaned = cleaned.replace(/^ruzu:\/\//i, "").replace(/^open\//i, "");
    } else if (/^https?:\/\/[^/]+\/open\//i.test(cleaned)) {
      cleaned = cleaned.replace(/^https?:\/\/[^/]+\/open\//i, "");
    } else if (/^https?:\/\/[^/]+\/app\/#/i.test(cleaned)) {
      cleaned = cleaned.replace(/^https?:\/\/[^/]+\/app\/#/i, "");
    } else if (cleaned.startsWith("/app/#")) {
      cleaned = cleaned.slice("/app/#".length);
    } else if (cleaned.startsWith("#")) {
      cleaned = cleaned.slice(1);
    }
    cleaned = cleaned.replace(/^\/+/, "");
    if (cleaned) {
      return `#${cleaned}`;
    }
  }

  if (approvalId) return `#approval/${encodeURIComponent(approvalId)}`;
  if (threadId) return `#thread/${encodeURIComponent(threadId)}`;
  if (routineId) return "#routines";
  if (type === "takeover") return "#browser";
  if (channel === "watchers" || channel === "routines") return "#routines";
  if (channel === "sentinel") return "#chat";
  return "#chat";
}

function parsePushPayload(event) {
  if (!event.data) {
    return { title: "Ruzu", body: "Nouvelle notification de ta VM souveraine." };
  }
  try {
    const json = event.data.json();
    if (json && typeof json === "object") return json;
  } catch {
    // Fallback to plain text payload
  }
  try {
    const text = event.data.text();
    if (text) {
      try {
        const parsed = JSON.parse(text);
        if (parsed && typeof parsed === "object") return parsed;
      } catch {
        return { title: "Ruzu", body: text };
      }
    }
  } catch {
    // Ignore read error
  }
  return { title: "Ruzu", body: "Nouvelle notification de ta VM souveraine." };
}

self.addEventListener("push", (event) => {
  const payload = parsePushPayload(event);
  const nested = payload.data && typeof payload.data === "object" ? payload.data : {};

  const title = String(payload.title || nested.title || "Ruzu").slice(0, 120);
  const body = String(payload.body || nested.body || "Nouvelle alerte sur ta VM Ruzu.").slice(0, 320);
  const channel = String(payload.channel || nested.channel || "routines");
  const type = String(payload.type || nested.type || "");
  const deepLink = String(payload.deepLink || nested.deepLink || "");
  const threadId = String(payload.threadId || nested.threadId || "");
  const approvalId = String(payload.approvalId || nested.approvalId || "");
  const routineId = String(payload.routineId || nested.routineId || "");
  const hash = resolveNotificationHash({ deepLink, channel, type, threadId, approvalId, routineId });

  const tag = approvalId
    ? `ruzu-approval-${approvalId}`
    : threadId
    ? `ruzu-thread-${threadId}`
    : routineId
    ? `ruzu-routine-${routineId}`
    : `ruzu-${channel || "alert"}`;

  const options = {
    body,
    icon: "/app/icon.svg",
    badge: "/app/icon.svg",
    tag,
    renotify: true,
    requireInteraction: channel === "sentinel" || Boolean(approvalId),
    data: {
      deepLink,
      channel,
      type,
      threadId,
      approvalId,
      routineId,
      hash,
    },
  };

  event.waitUntil(self.registration.showNotification(title, options));
});

self.addEventListener("notificationclick", (event) => {
  event.notification.close();
  const data = (event.notification && event.notification.data) || {};
  const hash = data.hash || resolveNotificationHash(data);
  const targetUrl = new URL(`/app/${hash}`, self.location.origin).href;

  event.waitUntil(
    (async () => {
      const clients = await self.clients.matchAll({
        type: "window",
        includeUncontrolled: true,
      });

      const appClients = clients.filter((client) => {
        try {
          const u = new URL(client.url);
          return u.origin === self.location.origin && (u.pathname === "/app" || u.pathname.startsWith("/app/"));
        } catch {
          return false;
        }
      });

      const targetClient = appClients.find((c) => c.focused) || appClients[0] || null;
      if (targetClient) {
        try {
          await targetClient.focus();
        } catch {
          // Focus may be rejected by browser heuristics
        }
        targetClient.postMessage({
          type: "ruzu:deeplink",
          deepLink: data.deepLink || "",
          hash,
          channel: data.channel || "",
          threadId: data.threadId || "",
          approvalId: data.approvalId || "",
          routineId: data.routineId || "",
        });
        return;
      }

      if (self.clients.openWindow) {
        await self.clients.openWindow(targetUrl);
      }
    })()
  );
});
