import { assertPublicHttpUrl } from "./web-fetch.js";

export { assertPublicHttpUrl, assertPublicHttpUrl as assertSafePublicUrl };

export interface RemoteMcpPreset {
  id: string;
  name: string;
  description: string;
  defaultUrl: string;
  authHint: string;
  docsUrl: string;
  supportsOAuth?: boolean;
}

export const REMOTE_MCP_PRESETS: RemoteMcpPreset[] = [
  {
    id: "notion",
    name: "Notion",
    description: "Pages, bases de données et notes Notion",
    defaultUrl: "https://mcp.notion.com/mcp",
    authHint: "Connexion OAuth 1-clic ou Token Notion",
    docsUrl: "https://developers.notion.com/docs/mcp",
    supportsOAuth: true,
  },
  {
    id: "linear",
    name: "Linear",
    description: "Tickets, cycles et projets Linear",
    defaultUrl: "https://mcp.linear.app/mcp",
    authHint: "Connexion OAuth 1-clic ou clé API Linear",
    docsUrl: "https://linear.app/docs/mcp",
    supportsOAuth: true,
  },
  {
    id: "figma",
    name: "Figma",
    description: "Maquettes, composants et design systems Figma",
    defaultUrl: "https://mcp.figma.com/mcp",
    authHint: "Connexion OAuth 1-clic Figma",
    docsUrl: "https://developers.figma.com/docs/figma-mcp-server/",
    supportsOAuth: true,
  },
  {
    id: "github",
    name: "GitHub",
    description: "Dépôts, issues, pull requests et code GitHub",
    defaultUrl: "https://api.githubcopilot.com/mcp/",
    authHint: "OAuth GitHub ou Personal Access Token (ghp_...)",
    docsUrl: "https://github.com/github/github-mcp-server",
    supportsOAuth: true,
  },
  {
    id: "slack",
    name: "Slack",
    description: "Messages, canaux et recherche Slack",
    defaultUrl: "https://mcp.slack.com/mcp",
    authHint: "Connexion OAuth 1-clic ou Token Slack",
    docsUrl: "https://api.slack.com/",
    supportsOAuth: true,
  },
  {
    id: "canva",
    name: "Canva",
    description: "Designs, présentations et exports Canva",
    defaultUrl: "https://mcp.canva.com/mcp",
    authHint: "Connexion OAuth 1-clic Canva",
    docsUrl: "https://www.canva.dev/",
    supportsOAuth: true,
  },
  {
    id: "stripe",
    name: "Stripe",
    description: "Clients, factures, abonnements et paiements Stripe",
    defaultUrl: "https://mcp.stripe.com/",
    authHint: "Connexion OAuth 1-clic ou clé restreinte Stripe",
    docsUrl: "https://docs.stripe.com/mcp",
    supportsOAuth: true,
  },
  {
    id: "vercel",
    name: "Vercel",
    description: "Déploiements, projets et logs Vercel",
    defaultUrl: "https://mcp.vercel.com/",
    authHint: "Connexion OAuth 1-clic Vercel",
    docsUrl: "https://vercel.com/docs/mcp",
    supportsOAuth: true,
  },
  {
    id: "supabase",
    name: "Supabase",
    description: "Bases Postgres, tables et projets Supabase",
    defaultUrl: "https://mcp.supabase.com/mcp",
    authHint: "Connexion OAuth 1-clic Supabase",
    docsUrl: "https://supabase.com/docs/guides/getting-started/mcp",
    supportsOAuth: true,
  },
  {
    id: "cloudflare",
    name: "Cloudflare",
    description: "Workers, DNS, D1, R2 et observabilité Cloudflare",
    defaultUrl: "https://bindings.mcp.cloudflare.com/mcp",
    authHint: "Connexion OAuth 1-clic Cloudflare",
    docsUrl: "https://developers.cloudflare.com/agents/model-context-protocol/",
    supportsOAuth: true,
  },
  {
    id: "zapier",
    name: "Zapier",
    description: "Connecte plus de 7 000 applications via Zapier MCP",
    defaultUrl: "https://mcp.zapier.com/api/mcp/mcp",
    authHint: "Clé ou URL secrète Zapier MCP",
    docsUrl: "https://zapier.com/mcp",
    supportsOAuth: false,
  },
  {
    id: "custom",
    name: "Serveur MCP personnalisé",
    description: "Tout serveur MCP distant compatible Streamable HTTP (OAuth 2.1 ou Bearer)",
    defaultUrl: "",
    authHint: "OAuth 2.1 auto-découvert ou Token Bearer",
    docsUrl: "https://modelcontextprotocol.io/",
    supportsOAuth: true,
  },
];

export const MUTATING_TOOL_RE =
  /(create|send|post|update|delete|remove|write|edit|merge|comment|publish|pay|charge|transfer|archive|close)/i;

export function isMutatingRemoteTool(toolName: string): boolean {
  return MUTATING_TOOL_RE.test(toolName);
}

export interface RemoteMcpToolDefinition {
  name: string;
  description: string;
  inputSchema: Record<string, unknown>;
}

export interface RemoteMcpConfig {
  url: string;
  headerName?: string;
  authType?: "none" | "bearer" | "oauth";
  tools: RemoteMcpToolDefinition[];
}

export interface RemoteMcpSecrets {
  authToken?: string;
  headerName?: string;
  authType?: "bearer" | "oauth";
  accessToken?: string;
  refreshToken?: string;
  expiresAt?: number;
  tokenEndpoint?: string;
  clientId?: string;
  clientSecret?: string;
  scope?: string;
  resourceUrl?: string;
}

export interface RemoteMcpClientOptions {
  fetchImpl?: typeof fetch;
  assertUrl?: (rawUrl: string) => Promise<URL>;
  timeoutMs?: number;
}

const DEFAULT_TIMEOUT_MS = 15_000;
const MAX_RESPONSE_BYTES = 2 * 1024 * 1024; // 2 MiB
const MAX_DISCOVERED_TOOLS = 100;
const HEADER_NAME_RE = /^[A-Za-z0-9-]+$/;

export function sanitizeHeaderName(raw?: string): string {
  const clean = (raw || "").trim();
  if (!clean) return "Authorization";
  if (!HEADER_NAME_RE.test(clean) || clean.length > 64) {
    throw new Error("Nom d'en-tête HTTP invalide.");
  }
  return clean;
}

export function slugifyRemoteMcpName(name: string): string {
  const ascii = name
    .normalize("NFD")
    .replace(/[\u0300-\u036f]/g, "")
    .toLowerCase()
    .replace(/[^a-z0-9]+/g, "-")
    .replace(/^-+|-+$/g, "")
    .slice(0, 28);
  return ascii || "server";
}

function buildAuthHeaders(authToken?: string, headerName?: string): Record<string, string> {
  const token = (authToken || "").trim();
  if (!token) return {};
  if (/[\r\n]/.test(token)) {
    throw new Error("Le jeton d'authentification contient des caractères interdits.");
  }
  const hdr = sanitizeHeaderName(headerName);
  if (hdr.toLowerCase() === "authorization") {
    const hasScheme = /^(Bearer|Basic|Token|ApiKey)\s+/i.test(token);
    return { [hdr]: hasScheme ? token : `Bearer ${token}` };
  }
  return { [hdr]: token };
}

async function readBoundedText(res: Response, maxBytes = MAX_RESPONSE_BYTES): Promise<string> {
  const reader = res.body?.getReader();
  if (!reader) {
    return (await res.text()).slice(0, maxBytes);
  }
  const chunks: Uint8Array[] = [];
  let total = 0;
  while (total < maxBytes) {
    const { done, value } = await reader.read();
    if (done) break;
    if (value) {
      const slice = total + value.length > maxBytes ? value.subarray(0, maxBytes - total) : value;
      chunks.push(slice);
      total += slice.length;
    }
  }
  await reader.cancel().catch(() => {});
  return Buffer.concat(chunks).toString("utf8");
}

function parseRpcPayload(contentType: string, rawText: string, expectedId: number): Record<string, unknown> {
  const ct = contentType.toLowerCase();
  if (ct.includes("text/event-stream")) {
    // Parse SSE frames (`data: {...}`) and return the JSON-RPC message matching expectedId (or last JSON-RPC message)
    let lastJson: Record<string, unknown> | null = null;
    const blocks = rawText.split(/\r?\n\r?\n/);
    for (const block of blocks) {
      const dataLines = block
        .split(/\r?\n/)
        .filter((l) => l.startsWith("data:"))
        .map((l) => l.slice(5).trim());
      if (dataLines.length === 0) continue;
      const joined = dataLines.join("\n").trim();
      if (!joined || joined === "[DONE]") continue;
      try {
        const parsed = JSON.parse(joined) as Record<string, unknown>;
        if (parsed && typeof parsed === "object") {
          lastJson = parsed;
          if (parsed.id === expectedId) {
            return parsed;
          }
        }
      } catch {
        // Skip non-JSON SSE event
      }
    }
    if (lastJson) return lastJson;
    throw new Error("Réponse SSE MCP vide ou illisible.");
  }

  const trimmed = rawText.trim();
  if (!trimmed) {
    return {};
  }
  let parsed: unknown;
  try {
    parsed = JSON.parse(trimmed);
  } catch {
    throw new Error("Réponse JSON-RPC MCP invalide.");
  }
  if (Array.isArray(parsed)) {
    const found = parsed.find(
      (item): item is Record<string, unknown> =>
        Boolean(item && typeof item === "object" && (item as Record<string, unknown>).id === expectedId)
    );
    if (found) return found;
    return (parsed[0] as Record<string, unknown>) || {};
  }
  if (parsed && typeof parsed === "object") {
    return parsed as Record<string, unknown>;
  }
  throw new Error("Format de réponse MCP inattendu.");
}

export class RemoteMcpClient {
  private readonly fetchFn: typeof fetch;
  private readonly assertUrl: (rawUrl: string) => Promise<URL>;
  private readonly timeoutMs: number;
  private rpcId = 1;
  private sessionId: string | null = null;

  constructor(
    private readonly url: string,
    private readonly authToken?: string,
    private readonly headerName?: string,
    opts: RemoteMcpClientOptions = {}
  ) {
    this.fetchFn = opts.fetchImpl ?? globalThis.fetch;
    this.assertUrl = opts.assertUrl ?? assertPublicHttpUrl;
    this.timeoutMs = opts.timeoutMs ?? DEFAULT_TIMEOUT_MS;
  }

  private async postJsonRpc(
    method: string,
    params: Record<string, unknown>,
    isNotification = false
  ): Promise<unknown> {
    let currentUrl = await this.assertUrl(this.url);
    const id = isNotification ? undefined : this.rpcId++;
    const body = JSON.stringify(
      isNotification
        ? { jsonrpc: "2.0", method, params }
        : { jsonrpc: "2.0", id, method, params }
    );

    const headers: Record<string, string> = {
      "Content-Type": "application/json",
      Accept: "application/json, text/event-stream",
      "User-Agent": "RuzuAssistant/1.3 (+https://ruzu.me)",
      ...buildAuthHeaders(this.authToken, this.headerName),
    };
    if (this.sessionId) {
      headers["Mcp-Session-Id"] = this.sessionId;
    }

    const controller = new AbortController();
    const timer = setTimeout(() => controller.abort(), this.timeoutMs);
    try {
      let res: Response | null = null;
      for (let redirects = 0; redirects < 4; redirects++) {
        res = await this.fetchFn(currentUrl.toString(), {
          method: "POST",
          redirect: "manual",
          headers,
          body,
          signal: controller.signal,
        });
        if (res.status >= 300 && res.status < 400) {
          const loc = res.headers.get("location");
          if (!loc) break;
          const next = new URL(loc, currentUrl);
          currentUrl = await this.assertUrl(next.toString());
          continue;
        }
        break;
      }

      if (!res) {
        throw new Error("Aucune réponse du serveur MCP distant.");
      }

      const returnedSession = res.headers.get("mcp-session-id");
      if (returnedSession) {
        this.sessionId = returnedSession;
      }

      if (isNotification) {
        return {};
      }

      const rawText = await readBoundedText(res);
      if (!res.ok) {
        throw new Error(`Le serveur MCP distant a renvoyé HTTP ${res.status}.`);
      }

      const ct = res.headers.get("content-type") || "application/json";
      const rpc = parseRpcPayload(ct, rawText, id!);
      if (rpc.error) {
        const errObj = rpc.error as { message?: string; code?: number };
        throw new Error(errObj.message || `Erreur MCP JSON-RPC (${errObj.code ?? "unknown"})`);
      }
      return rpc.result;
    } finally {
      clearTimeout(timer);
    }
  }

  async initialize(): Promise<void> {
    await this.postJsonRpc("initialize", {
      protocolVersion: "2025-03-26",
      capabilities: {},
      clientInfo: { name: "ruzu-hub", version: "1.3.0" },
    });
    // Best-effort initialized notification per MCP Streamable HTTP spec
    await this.postJsonRpc("notifications/initialized", {}, true).catch(() => {});
  }

  async listTools(): Promise<RemoteMcpToolDefinition[]> {
    const result = (await this.postJsonRpc("tools/list", {})) as {
      tools?: Array<{
        name?: unknown;
        description?: unknown;
        inputSchema?: unknown;
      }>;
    };
    const rawTools = Array.isArray(result?.tools) ? result.tools : [];
    const normalized: RemoteMcpToolDefinition[] = [];
    for (const t of rawTools.slice(0, MAX_DISCOVERED_TOOLS)) {
      const name = typeof t?.name === "string" ? t.name.trim() : "";
      if (!name) continue;
      const description = typeof t.description === "string" ? t.description.trim().slice(0, 600) : name;
      const inputSchema =
        t.inputSchema && typeof t.inputSchema === "object" && !Array.isArray(t.inputSchema)
          ? (t.inputSchema as Record<string, unknown>)
          : { type: "object", properties: {} };
      normalized.push({ name, description, inputSchema });
    }
    return normalized;
  }

  async callTool(toolName: string, args: Record<string, unknown>): Promise<unknown> {
    return await this.postJsonRpc("tools/call", {
      name: toolName,
      arguments: args,
    });
  }
}

export async function discoverRemoteMcpTools(
  input: { url: string; authToken?: string; headerName?: string },
  opts?: RemoteMcpClientOptions
): Promise<RemoteMcpToolDefinition[]> {
  const client = new RemoteMcpClient(input.url, input.authToken, input.headerName, opts);
  await client.initialize();
  return await client.listTools();
}

export async function callRemoteMcpTool(
  input: {
    url: string;
    authToken?: string;
    headerName?: string;
    toolName: string;
    args: Record<string, unknown>;
  },
  opts?: RemoteMcpClientOptions
): Promise<unknown> {
  const client = new RemoteMcpClient(input.url, input.authToken, input.headerName, opts);
  await client.initialize();
  return await client.callTool(input.toolName, input.args);
}
