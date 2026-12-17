import crypto from "node:crypto";
import fs from "node:fs";
import path from "node:path";

/**
 * Per-VM AES-256-GCM secret encryption for connector tokens/credentials.
 * Key lives strictly on the user's VM at `${dataDir}/.connector.key` (chmod 0600)
 * and is never exposed to the ACP agent or public APIs.
 */
export class ConnectorSecretCipher {
  private readonly key: Buffer;

  constructor(dataDir: string) {
    fs.mkdirSync(dataDir, { recursive: true });
    const keyPath = path.join(dataDir, ".connector.key");
    if (fs.existsSync(keyPath)) {
      const raw = fs.readFileSync(keyPath, "utf8").trim();
      const buf = Buffer.from(raw, "base64");
      if (buf.length === 32) {
        this.key = buf;
        return;
      }
    }
    this.key = crypto.randomBytes(32);
    fs.writeFileSync(keyPath, this.key.toString("base64"), { mode: 0o600 });
    try {
      fs.chmodSync(keyPath, 0o600);
    } catch {
      // Best-effort on Windows
    }
  }

  encryptJson(payload: Record<string, unknown>): string {
    const iv = crypto.randomBytes(12);
    const cipher = crypto.createCipheriv("aes-256-gcm", this.key, iv);
    const pt = Buffer.from(JSON.stringify(payload), "utf8");
    const ct = Buffer.concat([cipher.update(pt), cipher.final()]);
    const tag = cipher.getAuthTag();
    return `v1.${iv.toString("base64")}.${tag.toString("base64")}.${ct.toString("base64")}`;
  }

  decryptJson<T = Record<string, unknown>>(encoded: string | null | undefined): T | null {
    if (!encoded) return null;
    const parts = encoded.split(".");
    if (parts.length !== 4 || parts[0] !== "v1") return null;
    try {
      const iv = Buffer.from(parts[1], "base64");
      const tag = Buffer.from(parts[2], "base64");
      const ct = Buffer.from(parts[3], "base64");
      const decipher = crypto.createDecipheriv("aes-256-gcm", this.key, iv);
      decipher.setAuthTag(tag);
      const pt = Buffer.concat([decipher.update(ct), decipher.final()]).toString("utf8");
      return JSON.parse(pt) as T;
    } catch {
      return null;
    }
  }
}
