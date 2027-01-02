import fs from "node:fs";
import os from "node:os";
import path from "node:path";
import { afterAll, beforeAll, describe, expect, it } from "vitest";
import { WebSocket } from "ws";
import { createHubServer, type HubServerHandle } from "./index.js";
import {
  AuthFailureLimiter,
  extractClientIp,
  IpRateLimiter,
  isTrustedProxyAddress,
  normalizeIp,
} from "./rate-limit.js";

describe("extractClientIp & proxy spoofing protection", () => {
  it("recognizes trusted loopback and RFC 1918 Docker proxy peers strictly", () => {
    // Trusted loopback & private Docker/LAN ranges
    expect(isTrustedProxyAddress("127.0.0.1")).toBe(true);
    expect(isTrustedProxyAddress("::1")).toBe(true);
    expect(isTrustedProxyAddress("::ffff:127.0.0.1")).toBe(true);
    expect(isTrustedProxyAddress("10.0.0.1")).toBe(true);
    expect(isTrustedProxyAddress("::ffff:10.244.0.5")).toBe(true);
    expect(isTrustedProxyAddress("172.16.0.1")).toBe(true);
    expect(isTrustedProxyAddress("172.18.0.3")).toBe(true);
    expect(isTrustedProxyAddress("172.31.255.254")).toBe(true);
    expect(isTrustedProxyAddress("::ffff:172.20.0.2")).toBe(true);
    expect(isTrustedProxyAddress("192.168.0.1")).toBe(true);
    expect(isTrustedProxyAddress("::ffff:192.168.65.2")).toBe(true);

    // Public / non-RFC1918 addresses must NOT be trusted
    expect(isTrustedProxyAddress("203.0.113.5")).toBe(false);
    expect(isTrustedProxyAddress("::ffff:203.0.113.5")).toBe(false);
    expect(isTrustedProxyAddress("172.15.255.255")).toBe(false);
    expect(isTrustedProxyAddress("172.32.0.1")).toBe(false);
    expect(isTrustedProxyAddress("172.0.0.1")).toBe(false);
    expect(isTrustedProxyAddress("192.167.1.1")).toBe(false);
    expect(isTrustedProxyAddress("192.169.1.1")).toBe(false);
    expect(isTrustedProxyAddress("2001:db8::1")).toBe(false);
    expect(isTrustedProxyAddress(undefined)).toBe(false);
    expect(isTrustedProxyAddress("")).toBe(false);
    expect(isTrustedProxyAddress("999.999.999.999")).toBe(false);
  });

  it("ignores spoofed X-Forwarded-For and X-Real-IP from untrusted public sockets", () => {
    expect(
      extractClientIp({
        socket: { remoteAddress: "203.0.113.50" },
        headers: {
          "x-forwarded-for": "1.1.1.1, 8.8.8.8",
          "x-real-ip": "9.9.9.9",
        },
      })
    ).toBe("203.0.113.50");

    expect(
      extractClientIp({
        socket: { remoteAddress: "::ffff:198.51.100.77" },
        headers: {
          "x-forwarded-for": "10.0.0.5",
          "x-real-ip": "127.0.0.1",
        },
      })
    ).toBe("198.51.100.77");

    // 172.32.0.1 is public (outside 172.16.0.0/12)
    expect(
      extractClientIp({
        socket: { remoteAddress: "172.32.0.1" },
        headers: { "x-forwarded-for": "1.2.3.4" },
      })
    ).toBe("172.32.0.1");
  });

  it("uses rightmost proxy-appended X-Forwarded-For from trusted loopback and Docker sockets", () => {
    // Caddy appends the observed client IP on the right; attacker-prepended left IPs are ignored
    expect(
      extractClientIp({
        socket: { remoteAddress: "::ffff:172.18.0.2" },
        headers: { "x-forwarded-for": "1.1.1.1, 2.2.2.2, 198.51.100.42" },
      })
    ).toBe("198.51.100.42");

    expect(
      extractClientIp({
        socket: { remoteAddress: "127.0.0.1" },
        headers: { "x-forwarded-for": ["6.6.6.6", "203.0.113.19"] },
      })
    ).toBe("203.0.113.19");

    expect(
      extractClientIp({
        socket: { remoteAddress: "::1" },
        headers: { "x-forwarded-for": " ::ffff:198.51.100.8 " },
      })
    ).toBe("198.51.100.8");

    // Falls back to X-Real-IP when X-Forwarded-For is absent or empty on a trusted proxy
    expect(
      extractClientIp({
        socket: { remoteAddress: "10.0.0.4" },
        headers: { "x-real-ip": "203.0.113.99" },
      })
    ).toBe("203.0.113.99");

    expect(
      extractClientIp({
        socket: { remoteAddress: "192.168.1.2" },
        headers: { "x-forwarded-for": " , ", "x-real-ip": "198.51.100.12" },
      })
    ).toBe("198.51.100.12");

    // Falls back to remoteAddress when no forwarding header exists
    expect(
      extractClientIp({
        socket: { remoteAddress: "::ffff:127.0.0.1" },
        headers: {},
      })
    ).toBe("127.0.0.1");

    expect(extractClientIp({ headers: {} })).toBe("unknown");
    expect(normalizeIp(" ::FFFF:198.51.100.5 ")).toBe("198.51.100.5");
  });
});

describe("IpRateLimiter (sliding window + bounded memory)", () => {
  it("enforces burst limit, computes Retry-After, and resets after window expiry", () => {
    let now = 1_000_000;
    const windowMs = 15 * 60_000;
    const limiter = new IpRateLimiter({
      maxRequests: 10,
      windowMs,
      maxEntries: 10_000,
      now: () => now,
    });

    for (let i = 1; i <= 10; i++) {
      const res = limiter.consume("203.0.113.1");
      expect(res.allowed).toBe(true);
      expect(res.remaining).toBe(10 - i);
      expect(res.retryAfterSeconds).toBe(0);
    }

    // 11th request within the 15-minute window is rejected
    now += 30_000; // 30s elapsed -> 870s remaining
    const blocked = limiter.consume("203.0.113.1");
    expect(blocked.allowed).toBe(false);
    expect(blocked.remaining).toBe(0);
    expect(blocked.retryAfterSeconds).toBe(870);

    // Other IPs are unaffected
    expect(limiter.consume("203.0.113.2").allowed).toBe(true);

    // Advance past the 15-minute window -> quota fully restored
    now = 1_000_000 + windowMs;
    const reset = limiter.consume("203.0.113.1");
    expect(reset.allowed).toBe(true);
    expect(reset.remaining).toBe(9);
  });

  it("caps memory strictly under IP flood and evicts expired entries before live ones", () => {
    let now = 10_000;
    const limiter = new IpRateLimiter({
      maxRequests: 5,
      windowMs: 60_000,
      maxEntries: 50,
      now: () => now,
    });

    // Populate 30 entries at t = 10_000
    for (let i = 0; i < 30; i++) {
      limiter.consume(`198.51.100.${i}`);
    }
    expect(limiter.size).toBe(30);

    // Advance 40s and add 20 live entries (total 50 == cap)
    now += 40_000;
    for (let i = 0; i < 20; i++) {
      limiter.consume(`203.0.113.${i}`);
    }
    expect(limiter.size).toBe(50);

    // Advance 25s -> the first 30 entries are now expired (age 65s > 60s), the 20 are live (age 25s)
    now += 25_000;
    for (let i = 20; i < 40; i++) {
      limiter.consume(`203.0.113.${i}`);
    }
    expect(limiter.size).toBeLessThanOrEqual(50);
    // Live entries from 203.0.113.0..19 must still have their recorded hit (remaining == 4)
    expect(limiter.check("203.0.113.0").remaining).toBe(4);

    // Hard flood of 12_000 unique IPs on default 10_000 cap must NEVER exceed maxEntries
    const floodLimiter = new IpRateLimiter({
      maxRequests: 10,
      windowMs: 15 * 60_000,
      maxEntries: 10_000,
      now: () => now,
    });
    for (let i = 0; i < 12_500; i++) {
      floodLimiter.consume(`10.${Math.floor(i / 65536)}.${Math.floor((i % 65536) / 256)}.${i % 256}`);
    }
    expect(floodLimiter.size).toBe(10_000);
  });
});

describe("AuthFailureLimiter (zero-friction lockout + bounded memory)", () => {
  it("keeps check() read-only, locks out for 10 min after 30 failures, and resets cleanly on expiry", () => {
    let now = 5_000_000;
    const tenMin = 10 * 60_000;
    const limiter = new AuthFailureLimiter({
      maxFailures: 30,
      windowMs: tenMin,
      lockoutMs: tenMin,
      maxEntries: 10_000,
      now: () => now,
    });

    // Legitimate traffic only calls check() and never allocates state
    for (let i = 0; i < 100; i++) {
      const status = limiter.check("198.51.100.1");
      expect(status.allowed).toBe(true);
      expect(status.remaining).toBe(30);
    }
    expect(limiter.size).toBe(0);

    // 29 failed attempts stay unlocked
    for (let i = 1; i <= 29; i++) {
      const res = limiter.recordFailure("198.51.100.9");
      expect(res.allowed).toBe(true);
      expect(res.remaining).toBe(30 - i);
      expect(limiter.check("198.51.100.9").allowed).toBe(true);
    }

    // 30th failure triggers 10-minute lockout
    const tripped = limiter.recordFailure("198.51.100.9");
    expect(tripped.allowed).toBe(false);
    expect(tripped.retryAfterSeconds).toBe(600);

    // Mid-lockout check returns remaining Retry-After seconds
    now += 120_000;
    const midLock = limiter.check("198.51.100.9");
    expect(midLock.allowed).toBe(false);
    expect(midLock.retryAfterSeconds).toBe(480);

    // After full 10-minute lockout elapses, IP is cleanly unlocked and evicted
    now += 480_000;
    const unlocked = limiter.check("198.51.100.9");
    expect(unlocked.allowed).toBe(true);
    expect(unlocked.remaining).toBe(30);
    expect(limiter.size).toBe(0);
  });

  it("slides failure window cleanly and strictly bounds memory under IP flood", () => {
    let now = 100_000;
    const tenMin = 10 * 60_000;
    const limiter = new AuthFailureLimiter({
      maxFailures: 30,
      windowMs: tenMin,
      lockoutMs: tenMin,
      maxEntries: 64,
      now: () => now,
    });

    // 20 failures at t = 100_000
    for (let i = 0; i < 20; i++) {
      limiter.recordFailure("203.0.113.5");
    }
    // Advance past 10 minutes -> previous 20 failures expire
    now += tenMin + 1;
    for (let i = 0; i < 20; i++) {
      expect(limiter.recordFailure("203.0.113.5").allowed).toBe(true);
    }
    expect(limiter.check("203.0.113.5").allowed).toBe(true);
    expect(limiter.check("203.0.113.5").remaining).toBe(10);

    // Flood 500 distinct failing IPs -> size stays strictly capped at 64
    for (let i = 0; i < 500; i++) {
      limiter.recordFailure(`198.51.${Math.floor(i / 256)}.${i % 256}`);
    }
    expect(limiter.size).toBe(64);
  });
});

describe("Hub server end-to-end zero-friction auth & pairing rate limits", () => {
  let tmpDir: string;
  let hub: HubServerHandle;
  let baseUrl: string;
  let currentTime = 1_750_000_000_000;
  const ADMIN_TOKEN = "super-secret-admin-token";

  beforeAll(async () => {
    process.env.AGY_SKIP_WARMUP = "1";
    tmpDir = fs.mkdtempSync(path.join(os.tmpdir(), "ruzu-ratelimit-test-"));
    hub = await createHubServer({
      port: 0,
      host: "127.0.0.1",
      dbPath: path.join(tmpDir, "hub.sqlite"),
      publicDir: tmpDir,
      workspaceDir: tmpDir,
      cdpTarget: "http://127.0.0.1:1",
      authMode: "token",
      token: ADMIN_TOKEN,
      publicUrl: "https://203-0-113-42.sslip.io",
      rateLimitNow: () => currentTime,
    });
    baseUrl = `http://127.0.0.1:${hub.port}`;
  });

  afterAll(async () => {
    await hub?.close();
    fs.rmSync(tmpDir, { recursive: true, force: true, maxRetries: 5, retryDelay: 50 });
  });

  it("limits POST /api/pair/exchange to 10 requests / 15 min per IP with Retry-After and resets after 15 min", async () => {
    const attackerIp = "198.51.100.10";

    // First 10 requests hit normal bootstrap validation (401 for bad code, not 429)
    for (let i = 0; i < 10; i++) {
      const res = await fetch(`${baseUrl}/api/pair/exchange`, {
        method: "POST",
        headers: {
          "Content-Type": "application/json",
          "X-Forwarded-For": attackerIp,
        },
        body: JSON.stringify({ bootstrapToken: `wrong-${i}` }),
      });
      expect(res.status).toBe(401);
    }

    // 11th request returns HTTP 429 with exact JSON error and Retry-After header
    const blockedRes = await fetch(`${baseUrl}/api/pair/exchange`, {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        "X-Forwarded-For": attackerIp,
      },
      body: JSON.stringify({ bootstrapToken: "wrong-11" }),
    });
    expect(blockedRes.status).toBe(429);
    const retryAfter = Number(blockedRes.headers.get("retry-after"));
    expect(retryAfter).toBeGreaterThan(0);
    expect(retryAfter).toBeLessThanOrEqual(900);
    const blockedBody = (await blockedRes.json()) as { error: string };
    expect(blockedBody).toEqual({ error: "Too many pairing attempts. Try again later." });

    // Prepending a spoofed leftmost IP in X-Forwarded-For cannot bypass the limit
    const spoofedRes = await fetch(`${baseUrl}/api/pair/exchange`, {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        "X-Forwarded-For": `1.2.3.4, ${attackerIp}`,
      },
      body: JSON.stringify({ bootstrapToken: "wrong-spoof" }),
    });
    expect(spoofedRes.status).toBe(429);

    // Another distinct client IP is completely unaffected and can pair cleanly
    const bootRes = await fetch(`${baseUrl}/internal/pair/bootstrap`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({}),
    });
    const boot = (await bootRes.json()) as { token: string };
    const cleanPairRes = await fetch(`${baseUrl}/api/pair/exchange`, {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        "X-Forwarded-For": "198.51.100.11",
      },
      body: JSON.stringify({
        bootstrapToken: boot.token,
        deviceName: "Legit Phone",
        platform: "ios",
      }),
    });
    expect(cleanPairRes.status).toBe(201);

    // Advance virtual clock by 15 minutes -> attackerIp bucket resets cleanly
    currentTime += 15 * 60_000 + 1;
    const afterExpiryRes = await fetch(`${baseUrl}/api/pair/exchange`, {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        "X-Forwarded-For": attackerIp,
      },
      body: JSON.stringify({ bootstrapToken: "still-invalid" }),
    });
    expect(afterExpiryRes.status).toBe(401);
  });

  it("never throttles legitimate authenticated traffic, locks out after 30 failed auths across /api/*, /live-browser & /ws, and recovers after 10 min", async () => {
    const legitIp = "203.0.113.20";
    const bruteIp = "203.0.113.99";

    // 1. 45 legitimate authenticated requests never trigger or increment the failure counter
    for (let i = 0; i < 45; i++) {
      const okRes = await fetch(`${baseUrl}/api/messages`, {
        headers: {
          Authorization: `Bearer ${ADMIN_TOKEN}`,
          "X-Forwarded-For": legitIp,
        },
      });
      expect(okRes.status).toBe(200);
    }

    // 2. 29 failed auth attempts on bruteIp -> still allowed to authenticate with a valid token
    for (let i = 0; i < 29; i++) {
      const failRes = await fetch(`${baseUrl}/api/messages`, {
        headers: {
          Authorization: "Bearer invalid-guess",
          "X-Forwarded-For": bruteIp,
        },
      });
      expect(failRes.status).toBe(401);
    }

    // Valid requests on bruteIp while at 29 failures succeed and do NOT push it to 30
    for (let i = 0; i < 5; i++) {
      const stillOk = await fetch(`${baseUrl}/api/messages`, {
        headers: {
          Authorization: `Bearer ${ADMIN_TOKEN}`,
          "X-Forwarded-For": bruteIp,
        },
      });
      expect(stillOk.status).toBe(200);
    }

    // 3. 30th failure (triggered via /live-browser/) returns 401 and engages 10-min lockout
    const thirtiethFail = await fetch(`${baseUrl}/live-browser/`, {
      headers: { "X-Forwarded-For": bruteIp },
    });
    expect(thirtiethFail.status).toBe(401);

    // 4. Subsequent /api/*, /live-browser/ HTTP, /ws WS, and /live-browser/ WS all return 429 + Retry-After
    const apiLocked = await fetch(`${baseUrl}/api/messages`, {
      headers: {
        Authorization: `Bearer ${ADMIN_TOKEN}`,
        "X-Forwarded-For": bruteIp,
      },
    });
    expect(apiLocked.status).toBe(429);
    const apiRetryAfter = Number(apiLocked.headers.get("retry-after"));
    expect(apiRetryAfter).toBeGreaterThan(0);
    expect(apiRetryAfter).toBeLessThanOrEqual(600);

    const lbHttpLocked = await fetch(`${baseUrl}/live-browser/`, {
      headers: { "X-Forwarded-For": bruteIp },
    });
    expect(lbHttpLocked.status).toBe(429);
    expect(Number(lbHttpLocked.headers.get("retry-after"))).toBeGreaterThan(0);

    const lbWsLocked = await new Promise<{ status: number; retryAfter: string | undefined }>((resolve) => {
      const ws = new WebSocket(`ws://127.0.0.1:${hub.port}/live-browser/websockify`, {
        headers: { "X-Forwarded-For": bruteIp },
      });
      ws.on("unexpected-response", (_req, res) => {
        resolve({
          status: res.statusCode ?? 0,
          retryAfter: typeof res.headers["retry-after"] === "string" ? res.headers["retry-after"] : undefined,
        });
      });
      ws.on("open", () => {
        ws.close();
        resolve({ status: 200, retryAfter: undefined });
      });
      ws.on("error", () => {
        // unexpected-response fires before error
      });
    });
    expect(lbWsLocked.status).toBe(429);
    expect(Number(lbWsLocked.retryAfter)).toBeGreaterThan(0);

    const wsLocked = await new Promise<{ status: number; retryAfter: string | undefined }>((resolve) => {
      const ws = new WebSocket(`ws://127.0.0.1:${hub.port}/ws?token=${encodeURIComponent(ADMIN_TOKEN)}`, {
        headers: { "X-Forwarded-For": bruteIp },
      });
      ws.on("unexpected-response", (_req, res) => {
        resolve({
          status: res.statusCode ?? 0,
          retryAfter: typeof res.headers["retry-after"] === "string" ? res.headers["retry-after"] : undefined,
        });
      });
      ws.on("open", () => {
        ws.close();
        resolve({ status: 200, retryAfter: undefined });
      });
      ws.on("error", () => {
        // unexpected-response fires before error
      });
    });
    expect(wsLocked.status).toBe(429);
    expect(Number(wsLocked.retryAfter)).toBeGreaterThan(0);

    // 5. Legitimate IP remains completely unaffected during bruteIp's lockout
    const legitStillOk = await fetch(`${baseUrl}/api/messages`, {
      headers: {
        Authorization: `Bearer ${ADMIN_TOKEN}`,
        "X-Forwarded-For": legitIp,
      },
    });
    expect(legitStillOk.status).toBe(200);

    // 6. Advance virtual clock by 10 minutes -> lockout expires and bruteIp recovers
    currentTime += 10 * 60_000 + 1;
    const recovered = await fetch(`${baseUrl}/api/messages`, {
      headers: {
        Authorization: `Bearer ${ADMIN_TOKEN}`,
        "X-Forwarded-For": bruteIp,
      },
    });
    expect(recovered.status).toBe(200);
  });
});
