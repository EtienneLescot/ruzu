import crypto from "node:crypto";
import { assertSafePublicUrl, type RemoteMcpClientOptions } from "./remote-mcp.js";

export interface McpOAuthMetadata {
  resourceUrl: string;
  authorizationServer: string;
  authorizationEndpoint: string;
  tokenEndpoint: string;
  registrationEndpoint?: string;
  scopesSupported: string[];
}

export interface McpOAuthTokens {
  accessToken: string;
  refreshToken?: string;
  expiresAt?: number;
  scope?: string;
  tokenType?: string;
}

const DEFAULT_TIMEOUT_MS = 12_000;

function toBase64Url(buf: Buffer): string {
  return buf.toString("base64").replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/g, "");
}

export function generateMcpPkcePair(): { codeVerifier: string; codeChallenge: string } {
  const codeVerifier = toBase64Url(crypto.randomBytes(32));
  const codeChallenge = toBase64Url(crypto.createHash("sha256").update(codeVerifier).digest());
  return { codeVerifier, codeChallenge };
}

function parseResourceMetadataHeader(headerVal: string | null): string | null {
  if (!headerVal) return null;
  const match = headerVal.match(/resource_metadata\s*=\s*"([^"]+)"/i) ||
    headerVal.match(/resource_metadata\s*=\s*([^\s,]+)/i);
  return match?.[1]?.trim() || null;
}

async function fetchJsonSafe(
  rawUrl: string,
  opts?: RemoteMcpClientOptions,
  init?: RequestInit
): Promise<{ status: number; json: Record<string, unknown> | null; headers: Headers }> {
  const assertUrl = opts?.assertUrl ?? assertSafePublicUrl;
  const fetchImpl = opts?.fetchImpl ?? fetch;
  const timeoutMs = opts?.timeoutMs ?? DEFAULT_TIMEOUT_MS;
  const safe = await assertUrl(rawUrl);

  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), timeoutMs);
  try {
    const res = await fetchImpl(safe.toString(), {
      ...init,
      redirect: "error",
      signal: controller.signal,
    });
    const text = (await res.text()).slice(0, 262_144);
    let parsed: Record<string, unknown> | null = null;
    try {
      const obj = JSON.parse(text);
      if (obj && typeof obj === "object" && !Array.isArray(obj)) {
        parsed = obj as Record<string, unknown>;
      }
    } catch {
      parsed = null;
    }
    return { status: res.status, json: parsed, headers: res.headers };
  } finally {
    clearTimeout(timer);
  }
}

/**
 * Discovers OAuth 2.1 endpoints for any public Streamable HTTP MCP server using
 * RFC 9728 (OAuth Protected Resource Metadata) + RFC 8414 (Authorization Server Metadata)
 * with strict anti-SSRF validation on every discovered URL.
 */
export async function discoverMcpOAuthMetadata(
  rawMcpUrl: string,
  opts?: RemoteMcpClientOptions
): Promise<McpOAuthMetadata> {
  const assertUrl = opts?.assertUrl ?? assertSafePublicUrl;
  const safeMcp = await assertUrl(rawMcpUrl);
  const mcpUrl = safeMcp.toString();
  const origin = safeMcp.origin;
  const cleanPath = safeMcp.pathname.replace(/\/+$/, "");

  const prmCandidates: string[] = [];

  // 1. Probe MCP endpoint to capture WWW-Authenticate resource_metadata hint if returned (401/403)
  try {
    const probe = await fetchJsonSafe(mcpUrl, opts, {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        Accept: "application/json, text/event-stream",
      },
      body: JSON.stringify({
        jsonrpc: "2.0",
        id: 1,
        method: "initialize",
        params: {
          protocolVersion: "2024-11-05",
          capabilities: {},
          clientInfo: { name: "ruzu-hub", version: "1.7.0" },
        },
      }),
    });
    const hinted = parseResourceMetadataHeader(probe.headers.get("www-authenticate"));
    if (hinted) {
      prmCandidates.push(hinted);
    }
  } catch {
    // Non-fatal: continue with well-known RFC 9728 locations
  }

  if (cleanPath && cleanPath !== "/") {
    prmCandidates.push(`${origin}/.well-known/oauth-protected-resource${cleanPath}`);
  }
  prmCandidates.push(`${origin}/.well-known/oauth-protected-resource`);

  let authServerUrl = origin;
  let resourceScopes: string[] = [];

  for (const candidate of prmCandidates) {
    try {
      const res = await fetchJsonSafe(candidate, opts, {
        method: "GET",
        headers: { Accept: "application/json" },
      });
      if (res.status >= 200 && res.status < 300 && res.json) {
        const servers = Array.isArray(res.json.authorization_servers)
          ? res.json.authorization_servers.filter((s): s is string => typeof s === "string" && s.trim().length > 0)
          : [];
        if (servers.length > 0) {
          authServerUrl = servers[0].trim();
        }
        if (Array.isArray(res.json.scopes_supported)) {
          resourceScopes = res.json.scopes_supported.filter((s): s is string => typeof s === "string");
        }
        break;
      }
    } catch {
      // Try next well-known location
    }
  }

  const safeAuthServer = await assertUrl(authServerUrl);
  const asOrigin = safeAuthServer.origin;
  const asPath = safeAuthServer.pathname.replace(/\/+$/, "");

  const asCandidates: string[] = [];
  if (asPath && asPath !== "/") {
    asCandidates.push(`${asOrigin}/.well-known/oauth-authorization-server${asPath}`);
    asCandidates.push(`${asOrigin}/.well-known/openid-configuration${asPath}`);
    asCandidates.push(`${asOrigin}${asPath}/.well-known/openid-configuration`);
  }
  asCandidates.push(`${asOrigin}/.well-known/oauth-authorization-server`);
  asCandidates.push(`${asOrigin}/.well-known/openid-configuration`);

  let asMeta: Record<string, unknown> | null = null;
  for (const candidate of asCandidates) {
    try {
      const res = await fetchJsonSafe(candidate, opts, {
        method: "GET",
        headers: { Accept: "application/json" },
      });
      if (res.status >= 200 && res.status < 300 && res.json) {
        if (typeof res.json.authorization_endpoint === "string" && typeof res.json.token_endpoint === "string") {
          asMeta = res.json;
          break;
        }
      }
    } catch {
      // Try next metadata candidate
    }
  }

  if (!asMeta) {
    throw new Error(
      "Ce serveur MCP ne publie pas encore de métadonnées OAuth 2.1 (RFC 9728/8414). Utilise le mode Clé API / Bearer."
    );
  }

  const authorizationEndpoint = (await assertUrl(String(asMeta.authorization_endpoint))).toString();
  const tokenEndpoint = (await assertUrl(String(asMeta.token_endpoint))).toString();
  let registrationEndpoint: string | undefined;
  if (typeof asMeta.registration_endpoint === "string" && asMeta.registration_endpoint.trim()) {
    registrationEndpoint = (await assertUrl(asMeta.registration_endpoint.trim())).toString();
  }
  const asScopes = Array.isArray(asMeta.scopes_supported)
    ? asMeta.scopes_supported.filter((s): s is string => typeof s === "string")
    : [];

  return {
    resourceUrl: mcpUrl,
    authorizationServer: safeAuthServer.toString(),
    authorizationEndpoint,
    tokenEndpoint,
    registrationEndpoint,
    scopesSupported: resourceScopes.length > 0 ? resourceScopes : asScopes,
  };
}

/**
 * Dynamic Client Registration (RFC 7591) for public PKCE MCP clients.
 */
export async function registerMcpOAuthClient(
  registrationEndpoint: string,
  redirectUri: string,
  opts?: RemoteMcpClientOptions
): Promise<{ clientId: string; clientSecret?: string }> {
  const res = await fetchJsonSafe(registrationEndpoint, opts, {
    method: "POST",
    headers: {
      "Content-Type": "application/json",
      Accept: "application/json",
    },
    body: JSON.stringify({
      client_name: "Ruzu Sovereign Assistant",
      client_uri: "https://ruzu.me",
      redirect_uris: [redirectUri],
      grant_types: ["authorization_code", "refresh_token"],
      response_types: ["code"],
      token_endpoint_auth_method: "none",
    }),
  });
  if (res.status < 200 || res.status >= 300 || !res.json || typeof res.json.client_id !== "string") {
    const errDetail =
      (res.json && (res.json.error_description || res.json.error)) || `HTTP ${res.status}`;
    throw new Error(`Enregistrement OAuth dynamique (DCR) refusé : ${String(errDetail)}`);
  }
  return {
    clientId: res.json.client_id.trim(),
    clientSecret: typeof res.json.client_secret === "string" && res.json.client_secret.trim()
      ? res.json.client_secret.trim()
      : undefined,
  };
}

export function buildMcpAuthorizeUrl(input: {
  authorizationEndpoint: string;
  clientId: string;
  redirectUri: string;
  state: string;
  codeChallenge: string;
  resourceUrl: string;
  scope?: string;
}): string {
  const u = new URL(input.authorizationEndpoint);
  u.searchParams.set("response_type", "code");
  u.searchParams.set("client_id", input.clientId);
  u.searchParams.set("redirect_uri", input.redirectUri);
  u.searchParams.set("state", input.state);
  u.searchParams.set("code_challenge", input.codeChallenge);
  u.searchParams.set("code_challenge_method", "S256");
  u.searchParams.set("resource", input.resourceUrl);
  if (input.scope?.trim()) {
    u.searchParams.set("scope", input.scope.trim());
  }
  return u.toString();
}

export async function exchangeMcpOAuthCode(
  input: {
    tokenEndpoint: string;
    code: string;
    codeVerifier: string;
    redirectUri: string;
    clientId: string;
    clientSecret?: string;
    resourceUrl?: string;
  },
  opts?: RemoteMcpClientOptions
): Promise<McpOAuthTokens> {
  const form = new URLSearchParams({
    grant_type: "authorization_code",
    code: input.code,
    code_verifier: input.codeVerifier,
    redirect_uri: input.redirectUri,
    client_id: input.clientId,
  });
  if (input.clientSecret) {
    form.set("client_secret", input.clientSecret);
  }
  if (input.resourceUrl) {
    form.set("resource", input.resourceUrl);
  }

  const res = await fetchJsonSafe(input.tokenEndpoint, opts, {
    method: "POST",
    headers: {
      "Content-Type": "application/x-www-form-urlencoded",
      Accept: "application/json",
    },
    body: form.toString(),
  });
  if (res.status < 200 || res.status >= 300 || !res.json || typeof res.json.access_token !== "string") {
    const errDetail =
      (res.json && (res.json.error_description || res.json.error)) || `HTTP ${res.status}`;
    throw new Error(`Échange OAuth MCP échoué : ${String(errDetail)}`);
  }
  const expiresIn = typeof res.json.expires_in === "number" ? res.json.expires_in : Number(res.json.expires_in);
  return {
    accessToken: res.json.access_token,
    refreshToken: typeof res.json.refresh_token === "string" ? res.json.refresh_token : undefined,
    expiresAt: Number.isFinite(expiresIn) && expiresIn > 0 ? Date.now() + expiresIn * 1000 : undefined,
    scope: typeof res.json.scope === "string" ? res.json.scope : undefined,
    tokenType: typeof res.json.token_type === "string" ? res.json.token_type : "Bearer",
  };
}

export async function refreshMcpOAuthToken(
  input: {
    tokenEndpoint: string;
    refreshToken: string;
    clientId: string;
    clientSecret?: string;
    resourceUrl?: string;
  },
  opts?: RemoteMcpClientOptions
): Promise<McpOAuthTokens> {
  const form = new URLSearchParams({
    grant_type: "refresh_token",
    refresh_token: input.refreshToken,
    client_id: input.clientId,
  });
  if (input.clientSecret) {
    form.set("client_secret", input.clientSecret);
  }
  if (input.resourceUrl) {
    form.set("resource", input.resourceUrl);
  }

  const res = await fetchJsonSafe(input.tokenEndpoint, opts, {
    method: "POST",
    headers: {
      "Content-Type": "application/x-www-form-urlencoded",
      Accept: "application/json",
    },
    body: form.toString(),
  });
  if (res.status < 200 || res.status >= 300 || !res.json || typeof res.json.access_token !== "string") {
    const errDetail =
      (res.json && (res.json.error_description || res.json.error)) || `HTTP ${res.status}`;
    throw new Error(`Rafraîchissement OAuth MCP échoué : ${String(errDetail)}`);
  }
  const expiresIn = typeof res.json.expires_in === "number" ? res.json.expires_in : Number(res.json.expires_in);
  return {
    accessToken: res.json.access_token,
    refreshToken:
      typeof res.json.refresh_token === "string" && res.json.refresh_token.trim()
        ? res.json.refresh_token.trim()
        : input.refreshToken,
    expiresAt: Number.isFinite(expiresIn) && expiresIn > 0 ? Date.now() + expiresIn * 1000 : undefined,
    scope: typeof res.json.scope === "string" ? res.json.scope : undefined,
    tokenType: typeof res.json.token_type === "string" ? res.json.token_type : "Bearer",
  };
}
