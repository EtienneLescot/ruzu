import type http from "node:http";

export interface RateLimitResult {
  allowed: boolean;
  remaining: number;
  retryAfterMs: number;
  retryAfterSeconds: number;
}

export interface IpRateLimiterOptions {
  /** Maximum allowed requests per key within `windowMs`. */
  maxRequests: number;
  /** Sliding window duration in milliseconds. */
  windowMs: number;
  /** Hard upper bound on tracked keys in memory (default: 10_000). */
  maxEntries?: number;
  /** Optional clock source (defaults to `Date.now`). */
  now?: () => number;
}

export interface AuthFailureLimiterOptions {
  /** Number of failed attempts within `windowMs` before triggering lockout. */
  maxFailures: number;
  /** Sliding failure-counting window in milliseconds. */
  windowMs: number;
  /** Lockout duration in milliseconds once `maxFailures` is reached (defaults to `windowMs`). */
  lockoutMs?: number;
  /** Hard upper bound on tracked keys in memory (default: 10_000). */
  maxEntries?: number;
  /** Optional clock source (defaults to `Date.now`). */
  now?: () => number;
}

export interface ClientIpRequestLike {
  headers?: http.IncomingHttpHeaders;
  socket?: { remoteAddress?: string | undefined } | null;
}

export const DEFAULT_MAX_RATE_LIMIT_ENTRIES = 10_000;
const MAX_IP_LENGTH = 128;

/**
 * Normalizes an IP address string (trims whitespace, strips IPv4-mapped IPv6
 * `::ffff:` prefix, and bounds length to prevent pathological header bloat).
 */
export function normalizeIp(raw: string): string {
  const trimmed = raw.trim().slice(0, MAX_IP_LENGTH);
  if (!trimmed) return "";
  const v4Mapped = /^::ffff:(\d{1,3}\.\d{1,3}\.\d{1,3}\.\d{1,3})$/i.exec(trimmed);
  if (v4Mapped) {
    return v4Mapped[1];
  }
  return trimmed;
}

function parseIpv4Octets(ip: string): [number, number, number, number] | null {
  const match = /^(\d{1,3})\.(\d{1,3})\.(\d{1,3})\.(\d{1,3})$/.exec(ip);
  if (!match) return null;
  const a = Number(match[1]);
  const b = Number(match[2]);
  const c = Number(match[3]);
  const d = Number(match[4]);
  if (a > 255 || b > 255 || c > 255 || d > 255) return null;
  return [a, b, c, d];
}

/**
 * Returns true ONLY for loopback (`127.0.0.0/8`, `::1`, `::ffff:127.0.0.1`)
 * and RFC 1918 private Docker/LAN proxy ranges (`10.0.0.0/8`, `172.16.0.0/12`,
 * `192.168.0.0/16`, including IPv4-mapped IPv6 forms).
 */
export function isTrustedProxyAddress(remoteAddress: string | undefined): boolean {
  if (!remoteAddress) return false;
  const ip = normalizeIp(remoteAddress);
  if (!ip) return false;
  if (ip === "::1") return true;

  const octets = parseIpv4Octets(ip);
  if (!octets) return false;
  const [a, b] = octets;

  if (a === 127) return true;
  if (a === 10) return true;
  if (a === 172 && b >= 16 && b <= 31) return true;
  if (a === 192 && b === 168) return true;
  return false;
}

function extractRightmostHeaderIp(headerValue: string | string[] | undefined): string {
  if (headerValue === undefined) return "";
  const combined = Array.isArray(headerValue) ? headerValue.join(",") : headerValue;
  const parts = combined
    .split(",")
    .map((segment) => normalizeIp(segment))
    .filter(Boolean);
  return parts.length > 0 ? parts[parts.length - 1] : "";
}

/**
 * Extracts the client IP safely without allowing header spoofing:
 * - Only trusts `X-Forwarded-For` / `X-Real-IP` when `req.socket.remoteAddress`
 *   belongs to a trusted loopback or RFC 1918 Docker/reverse-proxy network.
 * - Takes the rightmost entry of `X-Forwarded-For` because Caddy appends the
 *   real observed remote IP on the right (so client-prepended spoofed IPs on
 *   the left are ignored).
 * - Falls back to `X-Real-IP` for single-hop proxies that omit `X-Forwarded-For`.
 * - Ignores forwarding headers completely when the socket peer is public/untrusted.
 */
export function extractClientIp(req: ClientIpRequestLike): string {
  const rawRemote = req.socket?.remoteAddress;
  const normalizedRemote = rawRemote ? normalizeIp(rawRemote) : "";

  if (isTrustedProxyAddress(rawRemote)) {
    const xffIp = extractRightmostHeaderIp(req.headers?.["x-forwarded-for"]);
    if (xffIp) return xffIp;

    const realIp = extractRightmostHeaderIp(req.headers?.["x-real-ip"]);
    if (realIp) return realIp;
  }

  return normalizedRemote || "unknown";
}

function assertPositiveInt(name: string, value: number): number {
  if (!Number.isFinite(value) || value < 1) {
    throw new RangeError(`${name} must be a finite number >= 1`);
  }
  return Math.floor(value);
}

interface SlidingWindowEntry {
  timestamps: number[];
  expiresAt: number;
}

/**
 * Zero-dependency, bounded-memory sliding-window IP rate limiter with TTL and
 * oldest-entry eviction so memory remains strictly capped under IP floods.
 */
export class IpRateLimiter {
  private readonly maxReqs: number;
  private readonly windowMs: number;
  private readonly maxEntriesCap: number;
  private readonly nowFn: () => number;
  private readonly sweepCooldownMs: number;
  private readonly entries = new Map<string, SlidingWindowEntry>();
  private lastFullSweepAt = -Infinity;

  constructor(opts: IpRateLimiterOptions) {
    this.maxReqs = assertPositiveInt("maxRequests", opts.maxRequests);
    this.windowMs = assertPositiveInt("windowMs", opts.windowMs);
    this.maxEntriesCap = assertPositiveInt(
      "maxEntries",
      opts.maxEntries ?? DEFAULT_MAX_RATE_LIMIT_ENTRIES
    );
    this.nowFn = opts.now ?? Date.now;
    this.sweepCooldownMs = Math.min(Math.floor(this.windowMs / 4), 10_000);
  }

  get size(): number {
    return this.entries.size;
  }

  get maxEntries(): number {
    return this.maxEntriesCap;
  }

  clear(): void {
    this.entries.clear();
    this.lastFullSweepAt = -Infinity;
  }

  pruneExpired(now = this.nowFn()): number {
    let removed = 0;
    for (const [key, entry] of this.entries) {
      if (entry.expiresAt <= now) {
        this.entries.delete(key);
        removed += 1;
      }
    }
    return removed;
  }

  check(key: string): RateLimitResult {
    const now = this.nowFn();
    const existing = this.entries.get(key);
    if (!existing) {
      return { allowed: true, remaining: this.maxReqs, retryAfterMs: 0, retryAfterSeconds: 0 };
    }

    const active = existing.timestamps.filter((ts) => now - ts < this.windowMs);
    if (active.length === 0) {
      this.entries.delete(key);
      return { allowed: true, remaining: this.maxReqs, retryAfterMs: 0, retryAfterSeconds: 0 };
    }

    existing.timestamps = active;
    existing.expiresAt = active[active.length - 1] + this.windowMs;

    if (active.length >= this.maxReqs) {
      const retryAfterMs = Math.max(1, active[0] + this.windowMs - now);
      return {
        allowed: false,
        remaining: 0,
        retryAfterMs,
        retryAfterSeconds: Math.max(1, Math.ceil(retryAfterMs / 1000)),
      };
    }

    return {
      allowed: true,
      remaining: this.maxReqs - active.length,
      retryAfterMs: 0,
      retryAfterSeconds: 0,
    };
  }

  consume(key: string): RateLimitResult {
    const now = this.nowFn();
    const existing = this.entries.get(key);
    const active = existing ? existing.timestamps.filter((ts) => now - ts < this.windowMs) : [];

    if (active.length >= this.maxReqs) {
      const retryAfterMs = Math.max(1, active[0] + this.windowMs - now);
      const entry: SlidingWindowEntry = {
        timestamps: active,
        expiresAt: active[active.length - 1] + this.windowMs,
      };
      this.entries.delete(key);
      this.entries.set(key, entry);
      return {
        allowed: false,
        remaining: 0,
        retryAfterMs,
        retryAfterSeconds: Math.max(1, Math.ceil(retryAfterMs / 1000)),
      };
    }

    active.push(now);
    const entry: SlidingWindowEntry = {
      timestamps: active,
      expiresAt: now + this.windowMs,
    };

    if (this.entries.has(key)) {
      this.entries.delete(key);
    } else {
      this.ensureCapacity(now);
    }
    this.entries.set(key, entry);

    return {
      allowed: true,
      remaining: Math.max(0, this.maxReqs - active.length),
      retryAfterMs: 0,
      retryAfterSeconds: 0,
    };
  }

  private ensureCapacity(now: number): void {
    // Opportunistically reclaim expired entries sitting at the LRU head first.
    while (this.entries.size >= this.maxEntriesCap) {
      const first = this.entries.entries().next();
      if (first.done) break;
      if (first.value[1].expiresAt <= now) {
        this.entries.delete(first.value[0]);
      } else {
        break;
      }
    }

    if (
      this.entries.size >= this.maxEntriesCap &&
      now - this.lastFullSweepAt >= this.sweepCooldownMs
    ) {
      this.pruneExpired(now);
      this.lastFullSweepAt = now;
    }

    while (this.entries.size >= this.maxEntriesCap) {
      const oldestKey = this.entries.keys().next().value;
      if (oldestKey === undefined) break;
      this.entries.delete(oldestKey);
    }
  }
}

interface AuthFailureEntry {
  failures: number[];
  lockedUntil: number;
  expiresAt: number;
}

/**
 * Zero-friction failed-authentication lockout limiter:
 * - `check(ip)` is read-only and never allocates or increments counters for
 *   legitimate authenticated requests.
 * - `recordFailure(ip)` is invoked ONLY when an authentication check fails (401).
 * - Once `maxFailures` occur within `windowMs`, the IP is locked out for
 *   `lockoutMs` and receives `Retry-After` guidance until expiry.
 * - Strictly bounded to `maxEntries` with TTL + oldest-entry eviction.
 */
export class AuthFailureLimiter {
  private readonly maxFail: number;
  private readonly windowMs: number;
  private readonly lockoutMs: number;
  private readonly maxEntriesCap: number;
  private readonly nowFn: () => number;
  private readonly sweepCooldownMs: number;
  private readonly entries = new Map<string, AuthFailureEntry>();
  private lastFullSweepAt = -Infinity;

  constructor(opts: AuthFailureLimiterOptions) {
    this.maxFail = assertPositiveInt("maxFailures", opts.maxFailures);
    this.windowMs = assertPositiveInt("windowMs", opts.windowMs);
    this.lockoutMs = assertPositiveInt("lockoutMs", opts.lockoutMs ?? opts.windowMs);
    this.maxEntriesCap = assertPositiveInt(
      "maxEntries",
      opts.maxEntries ?? DEFAULT_MAX_RATE_LIMIT_ENTRIES
    );
    this.nowFn = opts.now ?? Date.now;
    this.sweepCooldownMs = Math.min(Math.floor(this.windowMs / 4), 10_000);
  }

  get size(): number {
    return this.entries.size;
  }

  get maxEntries(): number {
    return this.maxEntriesCap;
  }

  clear(): void {
    this.entries.clear();
    this.lastFullSweepAt = -Infinity;
  }

  pruneExpired(now = this.nowFn()): number {
    let removed = 0;
    for (const [key, entry] of this.entries) {
      if (entry.expiresAt <= now) {
        this.entries.delete(key);
        removed += 1;
      }
    }
    return removed;
  }

  check(key: string): RateLimitResult {
    const now = this.nowFn();
    const existing = this.entries.get(key);
    if (!existing) {
      return { allowed: true, remaining: this.maxFail, retryAfterMs: 0, retryAfterSeconds: 0 };
    }

    if (existing.lockedUntil > now) {
      const retryAfterMs = existing.lockedUntil - now;
      return {
        allowed: false,
        remaining: 0,
        retryAfterMs,
        retryAfterSeconds: Math.max(1, Math.ceil(retryAfterMs / 1000)),
      };
    }

    if (existing.lockedUntil > 0) {
      // Lockout has expired — clean reset
      this.entries.delete(key);
      return { allowed: true, remaining: this.maxFail, retryAfterMs: 0, retryAfterSeconds: 0 };
    }

    const active = existing.failures.filter((ts) => now - ts < this.windowMs);
    if (active.length === 0) {
      this.entries.delete(key);
      return { allowed: true, remaining: this.maxFail, retryAfterMs: 0, retryAfterSeconds: 0 };
    }

    existing.failures = active;
    existing.expiresAt = active[active.length - 1] + this.windowMs;
    return {
      allowed: true,
      remaining: Math.max(0, this.maxFail - active.length),
      retryAfterMs: 0,
      retryAfterSeconds: 0,
    };
  }

  recordFailure(key: string): RateLimitResult {
    const now = this.nowFn();
    let existing = this.entries.get(key);

    if (existing && existing.lockedUntil > now) {
      const retryAfterMs = existing.lockedUntil - now;
      return {
        allowed: false,
        remaining: 0,
        retryAfterMs,
        retryAfterSeconds: Math.max(1, Math.ceil(retryAfterMs / 1000)),
      };
    }

    if (existing && existing.lockedUntil > 0) {
      this.entries.delete(key);
      existing = undefined;
    }

    const active = existing ? existing.failures.filter((ts) => now - ts < this.windowMs) : [];
    active.push(now);

    if (active.length >= this.maxFail) {
      const lockedUntil = now + this.lockoutMs;
      const lockedEntry: AuthFailureEntry = {
        failures: [],
        lockedUntil,
        expiresAt: lockedUntil,
      };
      if (this.entries.has(key)) {
        this.entries.delete(key);
      } else {
        this.ensureCapacity(now);
      }
      this.entries.set(key, lockedEntry);
      return {
        allowed: false,
        remaining: 0,
        retryAfterMs: this.lockoutMs,
        retryAfterSeconds: Math.max(1, Math.ceil(this.lockoutMs / 1000)),
      };
    }

    const entry: AuthFailureEntry = {
      failures: active,
      lockedUntil: 0,
      expiresAt: now + this.windowMs,
    };
    if (this.entries.has(key)) {
      this.entries.delete(key);
    } else {
      this.ensureCapacity(now);
    }
    this.entries.set(key, entry);

    return {
      allowed: true,
      remaining: Math.max(0, this.maxFail - active.length),
      retryAfterMs: 0,
      retryAfterSeconds: 0,
    };
  }

  private ensureCapacity(now: number): void {
    while (this.entries.size >= this.maxEntriesCap) {
      const first = this.entries.entries().next();
      if (first.done) break;
      if (first.value[1].expiresAt <= now) {
        this.entries.delete(first.value[0]);
      } else {
        break;
      }
    }

    if (
      this.entries.size >= this.maxEntriesCap &&
      now - this.lastFullSweepAt >= this.sweepCooldownMs
    ) {
      this.pruneExpired(now);
      this.lastFullSweepAt = now;
    }

    while (this.entries.size >= this.maxEntriesCap) {
      const oldestKey = this.entries.keys().next().value;
      if (oldestKey === undefined) break;
      this.entries.delete(oldestKey);
    }
  }
}
