import crypto from "node:crypto";

export interface GoogleWorkspaceSecrets {
  clientId?: string;
  clientSecret?: string;
  accessToken?: string;
  refreshToken?: string;
  expiresAt?: number;
  scopes?: string[];
  email?: string;
  mode?: "byo" | "relay";
}

export interface PendingGoogleOAuth {
  state: string;
  codeVerifier: string;
  redirectUri: string;
  mode: "byo" | "relay";
  clientId?: string;
  clientSecret?: string;
  createdAt: number;
}

export const GOOGLE_DEFAULT_SCOPES = [
  "openid",
  "email",
  "https://www.googleapis.com/auth/gmail.modify",
  "https://www.googleapis.com/auth/gmail.send",
  "https://www.googleapis.com/auth/calendar.events",
  "https://www.googleapis.com/auth/drive",
  "https://www.googleapis.com/auth/documents",
  "https://www.googleapis.com/auth/spreadsheets",
];

function base64Url(buf: Buffer | string): string {
  const b = typeof buf === "string" ? Buffer.from(buf, "utf8") : buf;
  return b.toString("base64").replace(/=/g, "").replace(/\+/g, "-").replace(/\//g, "_");
}

export function getAuthRelayUrl(): string {
  return (process.env.RUZU_AUTH_RELAY_URL || "https://auth.ruzu.me").trim().replace(/\/+$/, "");
}

export function createGoogleOAuthStart(input: {
  publicVmUrl?: string;
  byoClientId?: string;
  byoClientSecret?: string;
  scopes?: string[];
}): { authUrl: string; pending: PendingGoogleOAuth } {
  const state = base64Url(crypto.randomBytes(24));
  const codeVerifier = base64Url(crypto.randomBytes(32));
  const codeChallenge = base64Url(crypto.createHash("sha256").update(codeVerifier).digest());
  const scopes = input.scopes?.length ? input.scopes : GOOGLE_DEFAULT_SCOPES;

  const envClientId = process.env.GOOGLE_OAUTH_CLIENT_ID?.trim();
  const envClientSecret = process.env.GOOGLE_OAUTH_CLIENT_SECRET?.trim();
  const clientId = input.byoClientId?.trim() || envClientId || "";
  const clientSecret = input.byoClientSecret?.trim() || envClientSecret || "";

  if (clientId) {
    // Sovereign per-user BYO Client ID: redirects directly to the user's own VM!
    const vmBase = (input.publicVmUrl || "").trim().replace(/\/+$/, "");
    const redirectUri = vmBase
      ? `${vmBase}/api/connectors/google/callback`
      : "urn:ietf:wg:oauth:2.0:oob";
    const params = new URLSearchParams({
      client_id: clientId,
      redirect_uri: redirectUri,
      response_type: "code",
      scope: scopes.join(" "),
      access_type: "offline",
      prompt: "consent",
      include_granted_scopes: "true",
      state,
      code_challenge: codeChallenge,
      code_challenge_method: "S256",
    });
    return {
      authUrl: `https://accounts.google.com/o/oauth2/v2/auth?${params.toString()}`,
      pending: {
        state,
        codeVerifier,
        redirectUri,
        mode: "byo",
        clientId,
        clientSecret: clientSecret || undefined,
        createdAt: Date.now(),
      },
    };
  }

  // Zero-friction stateless relay at auth.ruzu.me (stores zero tokens)
  const relayBase = getAuthRelayUrl();
  const params = new URLSearchParams({
    state,
    code_challenge: codeChallenge,
    scopes: scopes.join(" "),
  });
  return {
    authUrl: `${relayBase}/google/start?${params.toString()}`,
    pending: {
      state,
      codeVerifier,
      redirectUri: `${relayBase}/google/callback`,
      mode: "relay",
      createdAt: Date.now(),
    },
  };
}

export async function exchangeGoogleCode(input: {
  code: string;
  pending: PendingGoogleOAuth;
}): Promise<GoogleWorkspaceSecrets> {
  if (input.pending.mode === "relay") {
    const relayBase = getAuthRelayUrl();
    const res = await fetch(`${relayBase}/google/exchange`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({
        code: input.code,
        code_verifier: input.pending.codeVerifier,
      }),
    });
    const data = (await res.json().catch(() => ({}))) as {
      ok?: boolean;
      access_token?: string;
      refresh_token?: string;
      expires_in?: number;
      scope?: string;
      error?: string;
    };
    if (!res.ok || !data.access_token) {
      throw new Error(data.error || `Google OAuth relay exchange failed (${res.status})`);
    }
    const email = await fetchGoogleUserEmail(data.access_token).catch(() => undefined);
    return {
      mode: "relay",
      accessToken: data.access_token,
      refreshToken: data.refresh_token,
      expiresAt: Date.now() + (data.expires_in ?? 3500) * 1000,
      scopes: data.scope ? data.scope.split(" ") : GOOGLE_DEFAULT_SCOPES,
      email,
    };
  }

  // Direct BYO VM <-> Google OAuth token exchange
  const form = new URLSearchParams({
    code: input.code,
    client_id: input.pending.clientId!,
    redirect_uri: input.pending.redirectUri,
    grant_type: "authorization_code",
    code_verifier: input.pending.codeVerifier,
  });
  if (input.pending.clientSecret) {
    form.set("client_secret", input.pending.clientSecret);
  }
  const res = await fetch("https://oauth2.googleapis.com/token", {
    method: "POST",
    headers: { "Content-Type": "application/x-www-form-urlencoded" },
    body: form.toString(),
  });
  const data = (await res.json().catch(() => ({}))) as {
    access_token?: string;
    refresh_token?: string;
    expires_in?: number;
    scope?: string;
    error_description?: string;
    error?: string;
  };
  if (!res.ok || !data.access_token) {
    throw new Error(data.error_description || data.error || `Google token exchange failed (${res.status})`);
  }
  const email = await fetchGoogleUserEmail(data.access_token).catch(() => undefined);
  return {
    mode: "byo",
    clientId: input.pending.clientId,
    clientSecret: input.pending.clientSecret,
    accessToken: data.access_token,
    refreshToken: data.refresh_token,
    expiresAt: Date.now() + (data.expires_in ?? 3500) * 1000,
    scopes: data.scope ? data.scope.split(" ") : GOOGLE_DEFAULT_SCOPES,
    email,
  };
}

export async function ensureFreshGoogleAccessToken(
  secrets: GoogleWorkspaceSecrets,
  onUpdated: (next: GoogleWorkspaceSecrets) => void
): Promise<string> {
  if (secrets.accessToken && secrets.expiresAt && secrets.expiresAt - 60_000 > Date.now()) {
    return secrets.accessToken;
  }
  if (!secrets.refreshToken) {
    throw new Error("Google Workspace refresh token missing. Reconnect Google Workspace in Ruzu.");
  }

  if (secrets.mode === "relay") {
    const relayBase = getAuthRelayUrl();
    const res = await fetch(`${relayBase}/google/refresh`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ refresh_token: secrets.refreshToken }),
    });
    const data = (await res.json().catch(() => ({}))) as {
      access_token?: string;
      expires_in?: number;
      error?: string;
    };
    if (!res.ok || !data.access_token) {
      throw new Error(data.error || `Google token refresh failed (${res.status})`);
    }
    const next: GoogleWorkspaceSecrets = {
      ...secrets,
      accessToken: data.access_token,
      expiresAt: Date.now() + (data.expires_in ?? 3500) * 1000,
    };
    onUpdated(next);
    return next.accessToken!;
  }

  const form = new URLSearchParams({
    refresh_token: secrets.refreshToken,
    client_id: secrets.clientId || process.env.GOOGLE_OAUTH_CLIENT_ID || "",
    grant_type: "refresh_token",
  });
  const cs = secrets.clientSecret || process.env.GOOGLE_OAUTH_CLIENT_SECRET || "";
  if (cs) form.set("client_secret", cs);

  const res = await fetch("https://oauth2.googleapis.com/token", {
    method: "POST",
    headers: { "Content-Type": "application/x-www-form-urlencoded" },
    body: form.toString(),
  });
  const data = (await res.json().catch(() => ({}))) as {
    access_token?: string;
    expires_in?: number;
    error_description?: string;
    error?: string;
  };
  if (!res.ok || !data.access_token) {
    throw new Error(data.error_description || data.error || `Google refresh failed (${res.status})`);
  }
  const next: GoogleWorkspaceSecrets = {
    ...secrets,
    accessToken: data.access_token,
    expiresAt: Date.now() + (data.expires_in ?? 3500) * 1000,
  };
  onUpdated(next);
  return next.accessToken!;
}

async function fetchGoogleUserEmail(accessToken: string): Promise<string | undefined> {
  const res = await fetch("https://www.googleapis.com/oauth2/v2/userinfo", {
    headers: { Authorization: `Bearer ${accessToken}` },
  });
  if (!res.ok) return undefined;
  const json = (await res.json()) as { email?: string };
  return json.email;
}

async function googleFetchJson<T = unknown>(
  accessToken: string,
  url: string,
  init: RequestInit = {}
): Promise<T> {
  const res = await fetch(url, {
    ...init,
    headers: {
      Authorization: `Bearer ${accessToken}`,
      "Content-Type": "application/json",
      ...(init.headers || {}),
    },
  });
  const text = await res.text();
  if (!res.ok) {
    throw new Error(`Google API error (${res.status}): ${text.slice(0, 300)}`);
  }
  return text ? (JSON.parse(text) as T) : ({} as T);
}

function buildMimeMessage(input: { to: string; subject: string; body: string; cc?: string }): string {
  const encodeHeader = (val: string) =>
    /^[\x20-\x7e]*$/.test(val) ? val : `=?UTF-8?B?${Buffer.from(val, "utf8").toString("base64")}?=`;
  const lines = [
    `To: ${input.to.replace(/[\r\n]/g, "")}`,
    ...(input.cc ? [`Cc: ${input.cc.replace(/[\r\n]/g, "")}`] : []),
    `Subject: ${encodeHeader(input.subject.replace(/[\r\n]/g, " "))}`,
    "MIME-Version: 1.0",
    'Content-Type: text/plain; charset="UTF-8"',
    "Content-Transfer-Encoding: base64",
    "",
    Buffer.from(input.body, "utf8").toString("base64"),
  ];
  return base64Url(lines.join("\r\n"));
}

function decodeGmailBody(payload: Record<string, unknown> | undefined): string {
  if (!payload) return "";
  const body = payload.body as { data?: string } | undefined;
  const mimeType = String(payload.mimeType || "");
  if (body?.data && (mimeType === "text/plain" || !payload.parts)) {
    return Buffer.from(body.data.replace(/-/g, "+").replace(/_/g, "/"), "base64").toString("utf8");
  }
  const parts = Array.isArray(payload.parts) ? (payload.parts as Array<Record<string, unknown>>) : [];
  for (const preferred of ["text/plain", "text/html"]) {
    for (const part of parts) {
      if (String(part.mimeType || "") === preferred) {
        const text = decodeGmailBody(part);
        if (text) {
          return preferred === "text/html"
            ? text.replace(/<[^>]+>/g, " ").replace(/\s+/g, " ").trim()
            : text;
        }
      }
    }
  }
  for (const part of parts) {
    const nested = decodeGmailBody(part);
    if (nested) return nested;
  }
  return "";
}

export async function gmailSearch(accessToken: string, query: string, maxResults = 10) {
  const limit = Math.min(Math.max(maxResults, 1), 25);
  const list = await googleFetchJson<{ messages?: Array<{ id: string; threadId: string }> }>(
    accessToken,
    `https://gmail.googleapis.com/gmail/v1/users/me/messages?maxResults=${limit}&q=${encodeURIComponent(query || "")}`
  );
  const ids = (list.messages || []).slice(0, limit);
  const items = await Promise.all(
    ids.map(async (m) => {
      const msg = await googleFetchJson<{
        id: string;
        threadId: string;
        snippet?: string;
        payload?: { headers?: Array<{ name: string; value: string }> };
      }>(
        accessToken,
        `https://gmail.googleapis.com/gmail/v1/users/me/messages/${encodeURIComponent(m.id)}?format=metadata&metadataHeaders=From&metadataHeaders=Subject&metadataHeaders=Date`
      );
      const header = (name: string) =>
        msg.payload?.headers?.find((h) => h.name.toLowerCase() === name.toLowerCase())?.value || "";
      return {
        id: msg.id,
        threadId: msg.threadId,
        from: header("From"),
        subject: header("Subject"),
        date: header("Date"),
        snippet: msg.snippet || "",
      };
    })
  );
  return { count: items.length, messages: items };
}

export async function gmailRead(accessToken: string, messageId: string) {
  const msg = await googleFetchJson<{
    id: string;
    threadId: string;
    snippet?: string;
    payload?: { headers?: Array<{ name: string; value: string }>; [k: string]: unknown };
  }>(
    accessToken,
    `https://gmail.googleapis.com/gmail/v1/users/me/messages/${encodeURIComponent(messageId)}?format=full`
  );
  const header = (name: string) =>
    msg.payload?.headers?.find((h) => h.name.toLowerCase() === name.toLowerCase())?.value || "";
  return {
    id: msg.id,
    threadId: msg.threadId,
    from: header("From"),
    to: header("To"),
    subject: header("Subject"),
    date: header("Date"),
    body: decodeGmailBody(msg.payload).slice(0, 12_000),
  };
}

export async function gmailCreateDraft(
  accessToken: string,
  input: { to: string; subject: string; body: string; cc?: string }
) {
  const raw = buildMimeMessage(input);
  const res = await googleFetchJson<{ id: string }>(
    accessToken,
    "https://gmail.googleapis.com/gmail/v1/users/me/drafts",
    { method: "POST", body: JSON.stringify({ message: { raw } }) }
  );
  return { ok: true, draftId: res.id, to: input.to, subject: input.subject };
}

export async function gmailSend(
  accessToken: string,
  input: { to: string; subject: string; body: string; cc?: string }
) {
  const raw = buildMimeMessage(input);
  const res = await googleFetchJson<{ id: string; threadId?: string }>(
    accessToken,
    "https://gmail.googleapis.com/gmail/v1/users/me/messages/send",
    { method: "POST", body: JSON.stringify({ raw }) }
  );
  return { ok: true, messageId: res.id, threadId: res.threadId, to: input.to, subject: input.subject };
}

export async function gcalListEvents(
  accessToken: string,
  input: { timeMin?: string; timeMax?: string; maxResults?: number; query?: string }
) {
  const params = new URLSearchParams({
    singleEvents: "true",
    orderBy: "startTime",
    timeMin: input.timeMin || new Date().toISOString(),
    maxResults: String(Math.min(Math.max(input.maxResults || 15, 1), 50)),
  });
  if (input.timeMax) params.set("timeMax", input.timeMax);
  if (input.query) params.set("q", input.query);
  const data = await googleFetchJson<{
    items?: Array<{
      id: string;
      summary?: string;
      start?: { dateTime?: string; date?: string };
      end?: { dateTime?: string; date?: string };
      location?: string;
      attendees?: Array<{ email: string }>;
    }>;
  }>(accessToken, `https://www.googleapis.com/calendar/v3/calendars/primary/events?${params.toString()}`);

  return {
    events: (data.items || []).map((ev) => ({
      id: ev.id,
      summary: ev.summary || "(Sans titre)",
      start: ev.start?.dateTime || ev.start?.date || "",
      end: ev.end?.dateTime || ev.end?.date || "",
      location: ev.location || "",
      attendees: (ev.attendees || []).map((a) => a.email),
    })),
  };
}

export async function gcalCreateEvent(
  accessToken: string,
  input: {
    summary: string;
    startIso: string;
    endIso: string;
    description?: string;
    location?: string;
    attendees?: string[];
  }
) {
  const body = {
    summary: input.summary,
    description: input.description || undefined,
    location: input.location || undefined,
    start: { dateTime: input.startIso },
    end: { dateTime: input.endIso },
    attendees: input.attendees?.length ? input.attendees.map((email) => ({ email })) : undefined,
  };
  const created = await googleFetchJson<{ id: string; htmlLink?: string }>(
    accessToken,
    "https://www.googleapis.com/calendar/v3/calendars/primary/events",
    { method: "POST", body: JSON.stringify(body) }
  );
  return { ok: true, id: created.id, htmlLink: created.htmlLink || "" };
}

export async function gdriveSearch(accessToken: string, query: string, maxResults = 15) {
  const safeQ = query ? `name contains '${query.replace(/'/g, "\\'")}' and trashed = false` : "trashed = false";
  const params = new URLSearchParams({
    q: safeQ,
    pageSize: String(Math.min(Math.max(maxResults, 1), 30)),
    orderBy: "modifiedTime desc",
    fields: "files(id,name,mimeType,modifiedTime,webViewLink)",
  });
  const data = await googleFetchJson<{ files?: Array<Record<string, unknown>> }>(
    accessToken,
    `https://www.googleapis.com/drive/v3/files?${params.toString()}`
  );
  return { files: data.files || [] };
}

export async function gdocsRead(accessToken: string, documentId: string) {
  const doc = await googleFetchJson<{
    title?: string;
    body?: { content?: Array<{ paragraph?: { elements?: Array<{ textRun?: { content?: string } }> } }> };
  }>(accessToken, `https://docs.googleapis.com/v1/documents/${encodeURIComponent(documentId)}`);

  const lines: string[] = [];
  for (const item of doc.body?.content || []) {
    const parts = (item.paragraph?.elements || []).map((e) => e.textRun?.content || "").join("");
    if (parts) lines.push(parts);
  }
  return {
    documentId,
    title: doc.title || "",
    text: lines.join("").slice(0, 20_000),
  };
}

export async function gdocsCreate(accessToken: string, title: string, content?: string) {
  const created = await googleFetchJson<{ documentId: string; title: string }>(
    accessToken,
    "https://docs.googleapis.com/v1/documents",
    { method: "POST", body: JSON.stringify({ title }) }
  );
  if (content) {
    await googleFetchJson(
      accessToken,
      `https://docs.googleapis.com/v1/documents/${encodeURIComponent(created.documentId)}:batchUpdate`,
      {
        method: "POST",
        body: JSON.stringify({
          requests: [{ insertText: { location: { index: 1 }, text: content } }],
        }),
      }
    );
  }
  return {
    ok: true,
    documentId: created.documentId,
    title: created.title,
    url: `https://docs.google.com/document/d/${created.documentId}/edit`,
  };
}

export async function gsheetsRead(accessToken: string, spreadsheetId: string, range: string) {
  const data = await googleFetchJson<{ range?: string; values?: string[][] }>(
    accessToken,
    `https://sheets.googleapis.com/v4/spreadsheets/${encodeURIComponent(spreadsheetId)}/values/${encodeURIComponent(range)}`
  );
  return { spreadsheetId, range: data.range || range, values: data.values || [] };
}

export async function gsheetsAppendRows(
  accessToken: string,
  spreadsheetId: string,
  range: string,
  rows: string[][]
) {
  const data = await googleFetchJson<{ updates?: { updatedRange?: string; updatedRows?: number } }>(
    accessToken,
    `https://sheets.googleapis.com/v4/spreadsheets/${encodeURIComponent(spreadsheetId)}/values/${encodeURIComponent(range)}:append?valueInputOption=USER_ENTERED`,
    { method: "POST", body: JSON.stringify({ values: rows }) }
  );
  return {
    ok: true,
    spreadsheetId,
    updatedRange: data.updates?.updatedRange || range,
    updatedRows: data.updates?.updatedRows ?? rows.length,
  };
}
