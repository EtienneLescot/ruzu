import dns from "node:dns/promises";
import net from "node:net";

const MAX_BYTES = 1024 * 1024; // 1 MiB
const TIMEOUT_MS = 12_000;

function isPrivateIpv4(ip: string): boolean {
  const parts = ip.split(".").map((n) => Number.parseInt(n, 10));
  if (parts.length !== 4 || parts.some((n) => !Number.isFinite(n))) return true;
  const [a, b] = parts;
  if (a === 10 || a === 127 || a === 0) return true;
  if (a === 169 && b === 254) return true; // link-local / cloud metadata 169.254.169.254
  if (a === 172 && b >= 16 && b <= 31) return true; // RFC1918 + Docker bridge
  if (a === 192 && b === 168) return true;
  if (a === 100 && b >= 64 && b <= 127) return true; // CGNAT / Tailscale
  if (a >= 224) return true; // multicast / reserved
  return false;
}

function isPrivateIp(ip: string): boolean {
  const clean = ip.toLowerCase().trim();
  if (net.isIPv4(clean)) return isPrivateIpv4(clean);
  if (net.isIPv6(clean)) {
    if (clean === "::1" || clean === "::") return true;
    if (clean.startsWith("fc") || clean.startsWith("fd") || clean.startsWith("fe80")) return true;
    const mapped = clean.match(/^::ffff:(\d+\.\d+\.\d+\.\d+)$/);
    if (mapped) return isPrivateIpv4(mapped[1]);
    return false;
  }
  return true;
}

export async function assertPublicHttpUrl(rawUrl: string): Promise<URL> {
  let parsed: URL;
  try {
    parsed = new URL(rawUrl);
  } catch {
    throw new Error("Invalid URL.");
  }
  if (parsed.protocol !== "https:" && parsed.protocol !== "http:") {
    throw new Error("Only http:// and https:// URLs are allowed.");
  }
  const host = parsed.hostname.toLowerCase();
  if (
    host === "localhost" ||
    host.endsWith(".localhost") ||
    host.endsWith(".local") ||
    host.endsWith(".internal") ||
    host === "browser" ||
    host === "agy-hub" ||
    host === "cdp-proxy"
  ) {
    throw new Error("Access to local or internal hosts is blocked.");
  }
  if (net.isIP(host)) {
    if (isPrivateIp(host)) throw new Error("Access to private or loopback IP addresses is blocked.");
    return parsed;
  }
  const resolved = await dns.lookup(host, { all: true });
  if (resolved.length === 0) throw new Error("Host could not be resolved.");
  for (const entry of resolved) {
    if (isPrivateIp(entry.address)) {
      throw new Error("Resolved address points to a private/internal network (blocked).");
    }
  }
  return parsed;
}

function htmlToReadableText(html: string): { title: string; text: string } {
  const titleMatch = html.match(/<title[^>]*>([\s\S]*?)<\/title>/i);
  const title = (titleMatch?.[1] || "")
    .replace(/&amp;/g, "&")
    .replace(/&lt;/g, "<")
    .replace(/&gt;/g, ">")
    .replace(/&#39;/g, "'")
    .replace(/&quot;/g, '"')
    .replace(/\s+/g, " ")
    .trim();

  const stripped = html
    .replace(/<script[\s\S]*?<\/script>/gi, " ")
    .replace(/<style[\s\S]*?<\/style>/gi, " ")
    .replace(/<noscript[\s\S]*?<\/noscript>/gi, " ")
    .replace(/<svg[\s\S]*?<\/svg>/gi, " ")
    .replace(/<(h[1-6]|p|div|li|tr|br|section|article)[^>]*>/gi, "\n")
    .replace(/<[^>]+>/g, " ")
    .replace(/&nbsp;/g, " ")
    .replace(/&amp;/g, "&")
    .replace(/&lt;/g, "<")
    .replace(/&gt;/g, ">")
    .replace(/&quot;/g, '"')
    .replace(/&#39;/g, "'")
    .replace(/[ \t]+/g, " ")
    .replace(/\n[ \t]+/g, "\n")
    .replace(/\n{3,}/g, "\n\n")
    .trim();

  return { title, text: stripped };
}

export async function runWebFetch(input: {
  url: string;
  maxChars?: number;
}): Promise<{ ok: boolean; url: string; status: number; contentType: string; title: string; content: string }> {
  const parsed = await assertPublicHttpUrl(input.url);
  const maxChars = Math.min(Math.max(Number(input.maxChars) || 12_000, 500), 40_000);

  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), TIMEOUT_MS);
  try {
    let currentUrl = parsed;
    let res: Response | null = null;
    for (let redirects = 0; redirects < 4; redirects++) {
      res = await fetch(currentUrl.toString(), {
        method: "GET",
        redirect: "manual",
        headers: {
          "User-Agent": "RuzuAssistant/1.1 (+https://ruzu.me)",
          Accept: "text/html,application/json,text/plain;q=0.9,*/*;q=0.5",
        },
        signal: controller.signal,
      });
      if (res.status >= 300 && res.status < 400) {
        const loc = res.headers.get("location");
        if (!loc) break;
        const nextUrl = new URL(loc, currentUrl);
        currentUrl = await assertPublicHttpUrl(nextUrl.toString());
        continue;
      }
      break;
    }
    if (!res) throw new Error("No HTTP response");

    const contentType = (res.headers.get("content-type") || "text/plain").split(";")[0].trim();
    const reader = res.body?.getReader();
    const chunks: Uint8Array[] = [];
    let total = 0;
    if (reader) {
      while (total < MAX_BYTES) {
        const { done, value } = await reader.read();
        if (done) break;
        if (value) {
          const slice = total + value.length > MAX_BYTES ? value.subarray(0, MAX_BYTES - total) : value;
          chunks.push(slice);
          total += slice.length;
        }
      }
      await reader.cancel().catch(() => {});
    }
    const raw = Buffer.concat(chunks).toString("utf8");
    if (contentType.includes("html")) {
      const parsedHtml = htmlToReadableText(raw);
      return {
        ok: res.ok,
        url: currentUrl.toString(),
        status: res.status,
        contentType,
        title: parsedHtml.title,
        content: parsedHtml.text.slice(0, maxChars),
      };
    }
    return {
      ok: res.ok,
      url: currentUrl.toString(),
      status: res.status,
      contentType,
      title: "",
      content: raw.slice(0, maxChars),
    };
  } finally {
    clearTimeout(timer);
  }
}
