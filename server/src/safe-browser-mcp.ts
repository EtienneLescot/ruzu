#!/usr/bin/env node
/**
 * Defense-in-depth stdio MCP proxy wrapping `playwright-mcp`.
 *
 * Guarantees that pre-filled password values (for example from Chrome Google Password Manager
 * on 2-step login pages like Amazon) can NEVER leak in plaintext into ARIA snapshots, YAML trees,
 * or DOM evaluations returned to the LLM.
 */
import { spawn } from "node:child_process";
import readline from "node:readline";
import { pathToFileURL } from "node:url";

const REDACTED = "[REDACTED_PASSWORD]";

const PASSWORD_LABEL_RE =
  /(?:mot\s+de\s+passe|password|passphrase|passcode|code\s+secret|code\s+d['’]acc[èe]s|code\s+pin|pin\s+code|cvv|cvc|code\s+de\s+s[ée]curit[ée]|security\s+code|current[-_\s]?password|new[-_\s]?password|ap_password)/i;

// Matches a Playwright ARIA YAML snapshot node representing a text input field (not a link/button/checkbox)
const ARIA_INPUT_LINE_RE =
  /^(\s*-\s*(?:textbox|input|searchbox|spinbutton)\s+"([^"]+)"(?:\s+\[[^\]]+\])*\s*:)(.*)$/i;

// Matches an HTML <input ...> tag whose type or autocomplete marks it as a password field
const HTML_INPUT_TAG_RE = /<input\b[^>]*>/gi;
const HTML_IS_PASSWORD_ATTR_RE =
  /\b(?:type\s*=\s*["']?password["']?|autocomplete\s*=\s*["']?(?:current-password|new-password)["']?)/i;
const HTML_VALUE_ATTR_RE = /(\bvalue\s*=\s*)(?:"([^"]*)"|'([^']*)')/i;

// Matches JSON fields in browser_evaluate output that directly serialize password values
const JSON_PASSWORD_KV_RE =
  /("(?:password|passwd|passphrase|current_password|new_password|passwordValue|ap_password)"\s*:\s*")([^"\\]*(?:\\.[^"\\]*)*)(")/gi;

export function redactBrowserSnapshotText(text: string): string {
  if (!text || typeof text !== "string") return text;

  const lines = text.split(/\r?\n/);
  const outLines: string[] = [];
  let activePasswordIndent: number | null = null;

  for (const line of lines) {
    const trimmed = line.trim();
    const indent = line.length - line.trimStart().length;

    if (activePasswordIndent !== null) {
      if (trimmed.length === 0) {
        outLines.push(line);
        continue;
      }
      if (indent > activePasswordIndent) {
        // Child node inside a password textbox (e.g. `- text: hunter2` or `/value: ...`)
        const childMatch = /^(\s*(?:-\s*)?(?:text|value|\/value)\s*:)(.*)$/i.exec(line);
        if (childMatch && childMatch[2].trim().length > 0 && childMatch[2].trim() !== REDACTED) {
          outLines.push(`${childMatch[1]} ${REDACTED}`);
          continue;
        }
        outLines.push(line);
        continue;
      }
      activePasswordIndent = null;
    }

    const inputMatch = ARIA_INPUT_LINE_RE.exec(line);
    if (inputMatch) {
      const prefix = inputMatch[1];
      const label = inputMatch[2];
      const valuePart = inputMatch[3];
      if (PASSWORD_LABEL_RE.test(label)) {
        activePasswordIndent = indent;
        const cleanVal = valuePart.trim();
        if (cleanVal.length > 0 && cleanVal !== REDACTED && cleanVal !== '""' && cleanVal !== "''") {
          outLines.push(`${prefix} ${REDACTED}`);
          continue;
        }
      }
    }

    outLines.push(line);
  }

  let result = outLines.join("\n");

  // Redact <input type="password" value="..."> in serialized HTML/DOM outputs
  result = result.replace(HTML_INPUT_TAG_RE, (tag) => {
    if (!HTML_IS_PASSWORD_ATTR_RE.test(tag)) return tag;
    return tag.replace(HTML_VALUE_ATTR_RE, (_m, attrPrefix: string, dq?: string, sq?: string) => {
      const val = dq ?? sq ?? "";
      if (!val || val === REDACTED) return _m;
      return `${attrPrefix}"${REDACTED}"`;
    });
  });

  // Redact JSON-serialized password fields in browser_evaluate output
  result = result.replace(JSON_PASSWORD_KV_RE, (full, prefix: string, val: string, suffix: string) => {
    if (!val || val === REDACTED) return full;
    return `${prefix}${REDACTED}${suffix}`;
  });

  return result;
}

export function redactMcpResponsePayload<T>(payload: T): T {
  if (!payload || typeof payload !== "object") return payload;
  const obj = payload as Record<string, unknown>;
  const result = obj.result as Record<string, unknown> | undefined;
  if (!result || typeof result !== "object") return payload;

  const content = result.content;
  if (!Array.isArray(content)) return payload;

  let changed = false;
  const nextContent = content.map((item) => {
    if (!item || typeof item !== "object") return item;
    const rec = item as Record<string, unknown>;
    if (rec.type === "text" && typeof rec.text === "string") {
      const redacted = redactBrowserSnapshotText(rec.text);
      if (redacted !== rec.text) {
        changed = true;
        return { ...rec, text: redacted };
      }
    }
    return item;
  });

  if (!changed) return payload;
  return {
    ...obj,
    result: {
      ...result,
      content: nextContent,
    },
  } as T;
}

function runProxy(): void {
  const bin = process.env.RUZU_PLAYWRIGHT_MCP_BIN || "playwright-mcp";
  const args = process.argv.slice(2);
  const child = spawn(bin, args, {
    stdio: ["pipe", "pipe", "inherit"],
    env: process.env,
  });

  process.stdin.pipe(child.stdin);

  const rl = readline.createInterface({ input: child.stdout });
  rl.on("line", (line) => {
    const trimmed = line.trim();
    if (!trimmed) {
      process.stdout.write("\n");
      return;
    }
    try {
      const parsed = JSON.parse(trimmed) as Record<string, unknown>;
      const safe = redactMcpResponsePayload(parsed);
      process.stdout.write(JSON.stringify(safe) + "\n");
    } catch {
      process.stdout.write(redactBrowserSnapshotText(line) + "\n");
    }
  });

  child.on("error", (err) => {
    process.stderr.write(`[safe-browser-mcp] spawn failed: ${err.message}\n`);
    process.exit(1);
  });

  child.on("exit", (code, signal) => {
    if (signal) {
      process.kill(process.pid, signal);
    } else {
      process.exit(code ?? 0);
    }
  });

  const forwardSignal = (sig: NodeJS.Signals) => {
    if (!child.killed) {
      child.kill(sig);
    }
  };
  process.on("SIGTERM", () => forwardSignal("SIGTERM"));
  process.on("SIGINT", () => forwardSignal("SIGINT"));
}

if (process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href) {
  runProxy();
}
