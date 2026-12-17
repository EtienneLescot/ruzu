import crypto from "node:crypto";

export interface SessionCookieEntry {
  name: string;
  value: string;
  domain?: string;
  path?: string;
  secure?: boolean;
  httpOnly?: boolean;
  sameSite?: "Strict" | "Lax" | "None";
  url?: string;
}

export interface VaultSecretPayload {
  mode?: "credentials" | "session" | "otp";
  username: string;
  password: string;
  totpSecret?: string;
  otpCode?: string;
  sessionUrl?: string;
  cookies?: SessionCookieEntry[];
  localStorage?: Record<string, string>;
  sessionStorage?: Record<string, string>;
}

export interface EphemeralKeyPair {
  privateKeyPem: string;
  publicKeySpkiB64: string;
  publicKeyRawB64: string;
}

export interface SealedVaultEnvelope {
  clientPublicKeySpkiB64?: string;
  clientPublicKeyRawB64?: string;
  ivB64: string;
  ciphertextB64: string;
  approvedDomain: string;
}

export function normalizeDomain(input: string): string {
  const trimmed = input.trim().toLowerCase();
  if (!trimmed) return "";
  try {
    const withScheme = /^[a-z][a-z0-9+.-]*:\/\//i.test(trimmed) ? trimmed : `https://${trimmed}`;
    const u = new URL(withScheme);
    return u.hostname.toLowerCase().replace(/^www\./, "");
  } catch {
    return trimmed
      .replace(/^https?:\/\//i, "")
      .split(/[/?#:]/)[0]
      .replace(/^www\./, "");
  }
}

const MULTI_PART_SUFFIXES = new Set([
  "co.uk", "org.uk", "ac.uk", "gov.uk", "me.uk",
  "co.jp", "ne.jp", "or.jp", "ac.jp", "go.jp",
  "com.au", "net.au", "org.au", "edu.au", "gov.au",
  "com.br", "net.br", "org.br", "gov.br",
  "com.mx", "org.mx", "gob.mx",
  "com.cn", "net.cn", "org.cn", "com.hk", "com.tw", "com.sg",
  "co.in", "net.in", "org.in", "co.nz", "co.za", "co.kr", "co.il",
  "com.tr", "com.ar", "com.pl", "com.ua", "com.es", "com.pt", "com.it",
  "gouv.fr", "asso.fr", "nom.fr",
  "github.io", "gitlab.io", "vercel.app", "netlify.app",
  "pages.dev", "workers.dev", "herokuapp.com", "appspot.com",
  "web.app", "firebaseapp.com", "azurewebsites.net",
  "cloudfront.net", "amazonaws.com", "onrender.com",
  "fly.dev", "railway.app", "ts.net", "ngrok.io", "ngrok-free.app",
]);

export function toRegistrableDomain(input: string): string {
  const host = normalizeDomain(input).replace(/^\.+/, "");
  if (!host || host === "localhost" || /^\d{1,3}(?:\.\d{1,3}){3}$/.test(host)) {
    return host;
  }
  const parts = host.split(".");
  if (parts.length <= 2) return host;
  const lastTwo = `${parts[parts.length - 2]}.${parts[parts.length - 1]}`;
  if (MULTI_PART_SUFFIXES.has(lastTwo)) {
    return parts.length >= 3 ? `${parts[parts.length - 3]}.${lastTwo}` : host;
  }
  return lastTwo;
}

export function isSameSiteDomain(candidateUrlOrHost: string, approvedDomain: string): boolean {
  const expectedRoot = toRegistrableDomain(approvedDomain);
  if (!expectedRoot) return false;
  const cleanedCandidate = candidateUrlOrHost.trim().replace(/^\.+/, "");
  if (!cleanedCandidate) return false;
  const candidateHost = normalizeDomain(cleanedCandidate);
  if (!candidateHost) return false;
  return toRegistrableDomain(candidateHost) === expectedRoot;
}

export function isDomainAllowed(tabUrl: string, approvedDomain: string): boolean {
  const expected = normalizeDomain(approvedDomain);
  if (!expected) return false;
  let parsed: URL;
  try {
    parsed = new URL(tabUrl);
  } catch {
    return false;
  }

  const host = parsed.hostname.toLowerCase().replace(/^www\./, "");
  const isLoopback = host === "localhost" || host === "127.0.0.1";
  if (parsed.protocol !== "https:" && !(parsed.protocol === "http:" && isLoopback)) {
    return false;
  }

  return host === expected || host.endsWith(`.${expected}`);
}

export function createEphemeralKeyPair(): EphemeralKeyPair {
  const { publicKey, privateKey } = crypto.generateKeyPairSync("ec", {
    namedCurve: "prime256v1",
  });
  const spkiDer = publicKey.export({ type: "spki", format: "der" }) as Buffer;
  const jwk = publicKey.export({ format: "jwk" }) as { x?: string; y?: string };
  if (!jwk.x || !jwk.y) {
    throw new Error("Failed to export P-256 JWK coordinates");
  }
  const xBuf = Buffer.from(jwk.x, "base64url");
  const yBuf = Buffer.from(jwk.y, "base64url");
  const rawPoint = Buffer.concat([Buffer.from([0x04]), xBuf, yBuf]);
  const privateKeyPem = privateKey.export({ type: "pkcs8", format: "pem" }).toString();

  return {
    privateKeyPem,
    publicKeySpkiB64: spkiDer.toString("base64"),
    publicKeyRawB64: rawPoint.toString("base64"),
  };
}

function importClientPublicKey(envelope: SealedVaultEnvelope): crypto.KeyObject {
  if (envelope.clientPublicKeySpkiB64) {
    return crypto.createPublicKey({
      key: Buffer.from(envelope.clientPublicKeySpkiB64, "base64"),
      format: "der",
      type: "spki",
    });
  }
  if (envelope.clientPublicKeyRawB64) {
    const raw = Buffer.from(envelope.clientPublicKeyRawB64, "base64");
    if (raw.length !== 65 || raw[0] !== 0x04) {
      throw new Error("Invalid uncompressed P-256 public key");
    }
    return crypto.createPublicKey({
      key: {
        kty: "EC",
        crv: "P-256",
        x: raw.subarray(1, 33).toString("base64url"),
        y: raw.subarray(33, 65).toString("base64url"),
      },
      format: "jwk",
    });
  }
  throw new Error("Missing client ephemeral public key");
}

function deriveAesKey(sharedSecret: Buffer, approvalId: string, approvedDomain: string): Buffer {
  const salt = Buffer.from(approvalId, "utf8");
  const info = Buffer.from(`dot-vault-v1|${approvedDomain}`, "utf8");
  const derived = crypto.hkdfSync("sha256", sharedSecret, salt, info, 32);
  return Buffer.from(derived);
}

export function unsealVaultPayload(input: {
  privateKeyPem: string;
  approvalId: string;
  expectedDomain: string;
  envelope: SealedVaultEnvelope;
}): VaultSecretPayload {
  const expectedDomain = normalizeDomain(input.expectedDomain);
  const envelopeDomain = normalizeDomain(input.envelope.approvedDomain);
  if (!expectedDomain || expectedDomain !== envelopeDomain) {
    throw new Error("Approved domain mismatch");
  }

  const hubPrivateKey = crypto.createPrivateKey(input.privateKeyPem);
  const clientPublicKey = importClientPublicKey(input.envelope);
  const sharedSecret = crypto.diffieHellman({
    privateKey: hubPrivateKey,
    publicKey: clientPublicKey,
  });

  const aesKey = deriveAesKey(sharedSecret, input.approvalId, expectedDomain);
  const iv = Buffer.from(input.envelope.ivB64, "base64");
  const fullCipher = Buffer.from(input.envelope.ciphertextB64, "base64");
  if (iv.length !== 12 || fullCipher.length <= 16) {
    sharedSecret.fill(0);
    aesKey.fill(0);
    throw new Error("Invalid AES-GCM envelope");
  }

  const ciphertext = fullCipher.subarray(0, fullCipher.length - 16);
  const authTag = fullCipher.subarray(fullCipher.length - 16);
  const aad = Buffer.from(`${input.approvalId}|${expectedDomain}`, "utf8");

  try {
    const decipher = crypto.createDecipheriv("aes-256-gcm", aesKey, iv);
    decipher.setAAD(aad);
    decipher.setAuthTag(authTag);
    const plainBuf = Buffer.concat([decipher.update(ciphertext), decipher.final()]);
    const parsed = JSON.parse(plainBuf.toString("utf8")) as Partial<VaultSecretPayload>;
    plainBuf.fill(0);
    if (parsed.mode === "otp") {
      const code = typeof parsed.otpCode === "string" ? parsed.otpCode.trim() : "";
      if (!code || code.length > 32) {
        throw new Error("Code 2FA invalide");
      }
      return {
        mode: "otp",
        username: "",
        password: "",
        otpCode: code,
      };
    }
    if (parsed.mode === "session") {
      const cookies: SessionCookieEntry[] = Array.isArray(parsed.cookies)
        ? parsed.cookies
            .filter(
              (c): c is SessionCookieEntry =>
                Boolean(c && typeof c.name === "string" && c.name.trim() && typeof c.value === "string")
            )
            .slice(0, 250)
            .map((c) => ({
              name: c.name.trim(),
              value: c.value,
              domain: typeof c.domain === "string" && c.domain.trim() ? c.domain.trim() : undefined,
              path: typeof c.path === "string" && c.path.trim() ? c.path.trim() : undefined,
              secure: typeof c.secure === "boolean" ? c.secure : undefined,
              httpOnly: typeof c.httpOnly === "boolean" ? c.httpOnly : undefined,
              sameSite:
                c.sameSite === "Strict" || c.sameSite === "Lax" || c.sameSite === "None"
                  ? c.sameSite
                  : undefined,
              url: typeof c.url === "string" && c.url.trim() ? c.url.trim() : undefined,
            }))
        : [];
      const sanitizeStorage = (obj: unknown): Record<string, string> | undefined => {
        if (!obj || typeof obj !== "object" || Array.isArray(obj)) return undefined;
        const out: Record<string, string> = {};
        let count = 0;
        for (const [k, v] of Object.entries(obj as Record<string, unknown>)) {
          if (count >= 120) break;
          if (typeof k === "string" && typeof v === "string" && k.length <= 256 && v.length <= 32768) {
            out[k] = v;
            count++;
          }
        }
        return count > 0 ? out : undefined;
      };
      const localStorage = sanitizeStorage(parsed.localStorage);
      const sessionStorage = sanitizeStorage(parsed.sessionStorage);
      if (cookies.length === 0 && !localStorage && !sessionStorage) {
        throw new Error("Aucun cookie ou jeton de session détecté");
      }
      return {
        mode: "session",
        username: "",
        password: "",
        sessionUrl: typeof parsed.sessionUrl === "string" && parsed.sessionUrl.trim()
          ? parsed.sessionUrl.trim()
          : undefined,
        cookies,
        localStorage,
        sessionStorage,
      };
    }

    if (typeof parsed.username !== "string" || typeof parsed.password !== "string") {
      throw new Error("Invalid credential payload");
    }
    return {
      username: parsed.username,
      password: parsed.password,
      totpSecret: typeof parsed.totpSecret === "string" && parsed.totpSecret.trim()
        ? parsed.totpSecret.trim()
        : undefined,
    };
  } finally {
    sharedSecret.fill(0);
    aesKey.fill(0);
  }
}

export function sealVaultPayload(input: {
  hubPublicKeySpkiB64?: string;
  hubPublicKeyRawB64?: string;
  approvalId: string;
  approvedDomain: string;
  secret: VaultSecretPayload;
  keyFormat?: "spki" | "raw";
}): SealedVaultEnvelope {
  const domain = normalizeDomain(input.approvedDomain);
  const clientPair = createEphemeralKeyPair();
  const clientPrivateKey = crypto.createPrivateKey(clientPair.privateKeyPem);
  const hubPublicKey = importClientPublicKey({
    clientPublicKeySpkiB64: input.hubPublicKeySpkiB64,
    clientPublicKeyRawB64: input.hubPublicKeyRawB64,
    ivB64: "",
    ciphertextB64: "",
    approvedDomain: domain,
  });

  const sharedSecret = crypto.diffieHellman({
    privateKey: clientPrivateKey,
    publicKey: hubPublicKey,
  });
  const aesKey = deriveAesKey(sharedSecret, input.approvalId, domain);
  const iv = crypto.randomBytes(12);
  const aad = Buffer.from(`${input.approvalId}|${domain}`, "utf8");

  try {
    const cipher = crypto.createCipheriv("aes-256-gcm", aesKey, iv);
    cipher.setAAD(aad);
    const encrypted = Buffer.concat([
      cipher.update(Buffer.from(JSON.stringify(input.secret), "utf8")),
      cipher.final(),
    ]);
    const tag = cipher.getAuthTag();
    const combined = Buffer.concat([encrypted, tag]);

    return {
      ...(input.keyFormat === "raw"
        ? { clientPublicKeyRawB64: clientPair.publicKeyRawB64 }
        : { clientPublicKeySpkiB64: clientPair.publicKeySpkiB64 }),
      ivB64: iv.toString("base64"),
      ciphertextB64: combined.toString("base64"),
      approvedDomain: domain,
    };
  } finally {
    sharedSecret.fill(0);
    aesKey.fill(0);
  }
}

const BASE32_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";

function decodeBase32(input: string): Buffer {
  const clean = input.toUpperCase().replace(/[^A-Z2-7]/g, "");
  let bits = 0;
  let value = 0;
  const out: number[] = [];
  for (const ch of clean) {
    const idx = BASE32_ALPHABET.indexOf(ch);
    if (idx < 0) continue;
    value = (value << 5) | idx;
    bits += 5;
    if (bits >= 8) {
      out.push((value >>> (bits - 8)) & 0xff);
      bits -= 8;
    }
  }
  return Buffer.from(out);
}

export function generateTotp(base32Secret: string, timestampMs = Date.now(), periodSec = 30): string {
  const key = decodeBase32(base32Secret);
  if (key.length === 0) throw new Error("Invalid TOTP secret");
  const counter = Math.floor(timestampMs / 1000 / periodSec);
  const counterBuf = Buffer.alloc(8);
  counterBuf.writeUInt32BE(Math.floor(counter / 0x100000000), 0);
  counterBuf.writeUInt32BE(counter >>> 0, 4);

  const hmac = crypto.createHmac("sha1", key).update(counterBuf).digest();
  const offset = hmac[hmac.length - 1] & 0x0f;
  const code =
    (((hmac[offset] & 0x7f) << 24) |
      ((hmac[offset + 1] & 0xff) << 16) |
      ((hmac[offset + 2] & 0xff) << 8) |
      (hmac[offset + 3] & 0xff)) %
    1_000_000;
  return String(code).padStart(6, "0");
}

export function generateStrongPassword(length = 24): string {
  const upper = "ABCDEFGHJKLMNPQRSTUVWXYZ";
  const lower = "abcdefghijkmnopqrstuvwxyz";
  const digits = "23456789";
  const symbols = "!@#$%^&*-_=+";
  const all = upper + lower + digits + symbols;
  const targetLen = Math.max(16, Math.min(length, 64));

  const chars: string[] = [
    upper[crypto.randomInt(upper.length)],
    lower[crypto.randomInt(lower.length)],
    digits[crypto.randomInt(digits.length)],
    symbols[crypto.randomInt(symbols.length)],
  ];
  while (chars.length < targetLen) {
    chars.push(all[crypto.randomInt(all.length)]);
  }
  for (let i = chars.length - 1; i > 0; i--) {
    const j = crypto.randomInt(i + 1);
    const tmp = chars[i];
    chars[i] = chars[j];
    chars[j] = tmp;
  }
  return chars.join("");
}
