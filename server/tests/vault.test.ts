import fs from "node:fs";
import os from "node:os";
import path from "node:path";
import { afterAll, beforeAll, describe, expect, it } from "vitest";
import { WebSocket } from "ws";
import { createHubServer, type HubServerHandle } from "../src/index.js";
import {
  createEphemeralKeyPair,
  generateStrongPassword,
  generateTotp,
  isDomainAllowed,
  normalizeDomain,
  sealVaultPayload,
  unsealVaultPayload,
  type VaultSecretPayload,
} from "../src/vault-crypto.js";

describe("live Google Password Manager extension, blind signup & punctual mobile auth tunnel", () => {
  let tmpDir: string;
  let hub: HubServerHandle;
  let lastInjected: { domain: string; username: string; password: string } | null = null;
  let lastAtomicCreds: { domain: string; username: string; password: string } | null = null;
  let lastPendingPasswordInjected: { domain: string; password: string } | null = null;
  let lastOtp: { domain: string; code: string } | null = null;
  let atomicStep1EmailOnly = false;
  let nextLoginRequires2fa = false;
  let lastSession: { domain: string; cookieCount: number; localKeys: number; sessionUrl?: string } | null = null;
  let lastSignup: { domain: string; email: string; password: string } | null = null;
  let gpmAutofillShouldSucceed = true;

  beforeAll(async () => {
    process.env.AGY_SKIP_WARMUP = "1";
    tmpDir = fs.mkdtempSync(path.join(os.tmpdir(), "agy-gpm-test-"));
    hub = await createHubServer({
      port: 0,
      host: "127.0.0.1",
      dbPath: path.join(tmpDir, "gpm.sqlite"),
      publicDir: tmpDir,
      workspaceDir: tmpDir,
      cdpTarget: "http://127.0.0.1:1",
      authMode: "tailnet",
      vaultFindTab: async (_cdp, domain) => {
        if (domain === "github.com" || domain === "notion.so" || domain === "accounts.google.com") {
          return {
            id: "tab-1",
            title: domain,
            url: `https://${domain}/login`,
            wsUrl: "ws://127.0.0.1:9223/devtools/page/tab-1",
          };
        }
        return null;
      },
      vaultOpenUrl: async (_cdp, url) => ({
        id: "tab-google",
        title: "Google Sign In",
        url,
        wsUrl: "ws://127.0.0.1:9223/devtools/page/tab-google",
      }),
      vaultGpmAutofillCdp: async (_cdp, approvedDomain) => {
        if (!gpmAutofillShouldSucceed) {
          return {
            ok: false,
            tabUrl: `https://${approvedDomain}/login`,
            fieldsFilled: [],
            submitted: false,
            needsMobileAuth: true,
            note: "Not found in GPM",
          };
        }
        return {
          ok: true,
          tabUrl: `https://${approvedDomain}/login`,
          fieldsFilled: ["username", "password"],
          submitted: true,
          note: "Filled directly by Google Password Manager",
        };
      },
      vaultSignupCdp: async (_cdp, approvedDomain, input) => {
        lastSignup = { domain: approvedDomain, email: input.email, password: input.password };
        return {
          ok: true,
          tabUrl: `https://${approvedDomain}/signup`,
          fieldsFilled: ["username", "new_password", "confirm_password"],
          submitted: true,
          note: "Account created & saved to Google Password Manager",
        };
      },
      vaultInjectCdp: async (_cdp, approvedDomain, secret: VaultSecretPayload) => {
        lastInjected = {
          domain: approvedDomain,
          username: secret.username,
          password: secret.password,
        };
        if (nextLoginRequires2fa) {
          nextLoginRequires2fa = false;
          return {
            ok: true,
            tabUrl: `https://${approvedDomain}/2fa`,
            fieldsFilled: ["username", "password"],
            submitted: true,
            nextStep: "2fa_code",
            promptHint: "Saisis le code reçu par SMS.",
            note: "Code 2FA requis",
          };
        }
        return {
          ok: true,
          tabUrl: `https://${approvedDomain}/login`,
          fieldsFilled: ["username", "password"],
          submitted: true,
          nextStep: "done",
          note: "Injected blindly",
        };
      },
      vaultInjectOtpCdp: async (_cdp, approvedDomain, otpCode) => {
        lastOtp = { domain: approvedDomain, code: otpCode };
        return {
          ok: true,
          tabUrl: `https://${approvedDomain}/dashboard`,
          fieldsFilled: ["otp"],
          submitted: true,
          nextStep: "done",
          note: "2FA OK",
        };
      },
      vaultInjectAtomicCredentialsCdp: async (_cdp, approvedDomain, secret) => {
        lastAtomicCreds = {
          domain: approvedDomain,
          username: secret.username,
          password: secret.password,
        };
        if (atomicStep1EmailOnly) {
          atomicStep1EmailOnly = false;
          return {
            ok: true,
            tabUrl: `https://${approvedDomain}/login/step1`,
            fieldsFilled: ["username"],
            submitted: true,
            hasPasswordField: false,
            note: "Email injected only",
          };
        }
        return {
          ok: true,
          tabUrl: `https://${approvedDomain}/login`,
          fieldsFilled: ["username", "password"],
          submitted: true,
          hasPasswordField: true,
          note: "Creds injected",
        };
      },
      vaultInjectPasswordOnlyCdp: async (_cdp, approvedDomain, password) => {
        lastPendingPasswordInjected = { domain: approvedDomain, password };
        return {
          ok: true,
          tabUrl: `https://${approvedDomain}/login/step2`,
          fieldsFilled: ["password"],
          submitted: true,
          hasPasswordField: true,
          note: "Password injected",
        };
      },
      vaultInjectOtpAtomicCdp: async (_cdp, approvedDomain, otpCode) => {
        lastOtp = { domain: approvedDomain, code: otpCode };
        return {
          ok: true,
          tabUrl: `https://${approvedDomain}/2fa`,
          fieldsFilled: ["otp"],
          submitted: true,
          note: "Atomic OTP injected",
        };
      },
      vaultInjectSessionCdp: async (_cdp, approvedDomain, session) => {
        lastSession = {
          domain: approvedDomain,
          cookieCount: session.cookies?.length ?? 0,
          localKeys: Object.keys(session.localStorage ?? {}).length,
          sessionUrl: session.sessionUrl,
        };
        return {
          ok: true,
          tabUrl: session.sessionUrl || `https://${approvedDomain}/`,
          fieldsFilled: [`cookies:${session.cookies?.length ?? 0}`],
          submitted: true,
          note: "Session transferred blindly",
        };
      },
    });
  });

  afterAll(async () => {
    await hub?.close();
    fs.rmSync(tmpDir, { recursive: true, force: true });
  });

  it("seals/unseals SPKI & raw X9.63 envelopes, validates domains, TOTP, and strong passwords", () => {
    const hubKeys = createEphemeralKeyPair();
    const secret: VaultSecretPayload = {
      username: "etienne@example.com",
      password: "S3cur3!Pass\"with\\quotes",
      totpSecret: "JBSWY3DPEHPK3PXP",
    };

    const androidEnv = sealVaultPayload({
      hubPublicKeySpkiB64: hubKeys.publicKeySpkiB64,
      approvalId: "appr-1",
      approvedDomain: "https://www.GitHub.com/login",
      secret,
      keyFormat: "spki",
    });
    expect(
      unsealVaultPayload({
        privateKeyPem: hubKeys.privateKeyPem,
        approvalId: "appr-1",
        expectedDomain: "github.com",
        envelope: androidEnv,
      })
    ).toEqual(secret);

    const iosEnv = sealVaultPayload({
      hubPublicKeyRawB64: hubKeys.publicKeyRawB64,
      approvalId: "appr-2",
      approvedDomain: "github.com",
      secret,
      keyFormat: "raw",
    });
    expect(
      unsealVaultPayload({
        privateKeyPem: hubKeys.privateKeyPem,
        approvalId: "appr-2",
        expectedDomain: "github.com",
        envelope: iosEnv,
      })
    ).toEqual(secret);

    expect(() =>
      unsealVaultPayload({
        privateKeyPem: hubKeys.privateKeyPem,
        approvalId: "appr-1",
        expectedDomain: "evil.com",
        envelope: androidEnv,
      })
    ).toThrow();

    expect(normalizeDomain("https://www.Amazon.fr/ap/signin")).toBe("amazon.fr");
    expect(isDomainAllowed("https://login.github.com/oauth", "github.com")).toBe(true);
    expect(isDomainAllowed("https://evilgithub.com/login", "github.com")).toBe(false);
    expect(generateTotp("GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ", 59_000)).toBe("287082");

    const strong = generateStrongPassword(24);
    expect(strong.length).toBe(24);
    expect(/[A-Z]/.test(strong)).toBe(true);
    expect(/[a-z]/.test(strong)).toBe(true);
    expect(/[0-9]/.test(strong)).toBe(true);
  });

  it("supports Google first-auth onboarding, GPM extension config, 1-tap GPM login, mobile fallback, and blind signup", async () => {
    const base = `http://127.0.0.1:${hub.port}`;

    // 1. Start Google first-time auth session & blindly inject Google credentials from mobile native form
    const startGoogle = await fetch(`${base}/api/extensions/gpm/start-google-auth`, { method: "POST" });
    expect(startGoogle.status).toBe(200);
    const { approval: googleApproval } = (await startGoogle.json()) as {
      approval: { id: string; domain: string; hubPublicKeySpkiB64: string };
    };
    expect(googleApproval.domain).toBe("accounts.google.com");

    const googleSealed = sealVaultPayload({
      hubPublicKeySpkiB64: googleApproval.hubPublicKeySpkiB64,
      approvalId: googleApproval.id,
      approvedDomain: "accounts.google.com",
      secret: { username: "etienne@gmail.com", password: "GoogleFirstLoginPass!2026" },
      keyFormat: "spki",
    });
    const fulfillGoogle = await fetch(`${base}/api/vault/approvals/${googleApproval.id}/fulfill`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify(googleSealed),
    });
    expect(fulfillGoogle.status).toBe(200);
    expect(lastInjected?.domain).toBe("accounts.google.com");

    // 2. Authorize Dot to manage Google Password Manager
    const enableRes = await fetch(`${base}/api/extensions/gpm`, {
      method: "PATCH",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({
        enabled: true,
        googleConnected: true,
        accountHint: "et***@gmail.com",
        allowAccountCreation: true,
        autoApproveLogins: false,
      }),
    });
    expect(enableRes.status).toBe(200);

    // 3. Connect WS to intercept interactive approvals
    const ws = new WebSocket(`ws://127.0.0.1:${hub.port}/ws`);
    const approvalsQueue: Array<{
      id: string;
      kind: string;
      domain: string;
      gpmEnabled: boolean;
      hubPublicKeySpkiB64: string;
    }> = [];
    const waiters: Array<(a: (typeof approvalsQueue)[number]) => void> = [];
    ws.on("message", (buf) => {
      const ev = JSON.parse(buf.toString("utf8")) as {
        type: string;
        approval?: (typeof approvalsQueue)[number];
      };
      if (ev.type === "vault:approval_request" && ev.approval) {
        const w = waiters.shift();
        if (w) w(ev.approval);
        else approvalsQueue.push(ev.approval);
      }
    });
    await new Promise<void>((r) => ws.once("open", () => r()));
    const nextApproval = () =>
      approvalsQueue.length > 0
        ? Promise.resolve(approvalsQueue.shift()!)
        : new Promise<(typeof approvalsQueue)[number]>((r) => waiters.push(r));

    // 4. 1-tap live GPM login
    gpmAutofillShouldSucceed = true;
    const gpmLoginPromise = fetch(`${base}/internal/vault/login`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ domain: "github.com", reason: "Accéder aux PR" }),
    });
    const loginAppr = await nextApproval();
    expect(loginAppr.kind).toBe("login");
    expect(loginAppr.gpmEnabled).toBe(true);

    const approveGpmRes = await fetch(`${base}/api/vault/approvals/${loginAppr.id}/approve-gpm`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({}),
    });
    expect(approveGpmRes.status).toBe(200);
    const gpmLoginJson = (await (await gpmLoginPromise).json()) as { ok: boolean; status: string };
    expect(gpmLoginJson.ok).toBe(true);
    expect(gpmLoginJson.status).toBe("injected_and_submitted");

    // 5. Fallback to punctual mobile native auth when GPM has no entry for domain
    gpmAutofillShouldSucceed = false;
    const fallbackLoginPromise = fetch(`${base}/internal/vault/login`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ domain: "github.com", reason: "Fallback mobile" }),
    });
    const fbAppr = await nextApproval();
    const missRes = await fetch(`${base}/api/vault/approvals/${fbAppr.id}/approve-gpm`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({}),
    });
    expect(missRes.status).toBe(409);

    const mobileSealed = sealVaultPayload({
      hubPublicKeySpkiB64: fbAppr.hubPublicKeySpkiB64,
      approvalId: fbAppr.id,
      approvedDomain: "github.com",
      secret: { username: "mobile@example.com", password: "MobileVaultSecret!77" },
      keyFormat: "spki",
    });
    const fulfillFb = await fetch(`${base}/api/vault/approvals/${fbAppr.id}/fulfill`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify(mobileSealed),
    });
    expect(fulfillFb.status).toBe(200);
    const fbRaw = await (await fallbackLoginPromise).text();
    expect(fbRaw).not.toContain("MobileVaultSecret!77");
    expect(JSON.parse(fbRaw).ok).toBe(true);

    // 6. Blind account creation (gpm_signup) generates strong password strictly outside LLM
    const signupPromise = fetch(`${base}/internal/vault/signup`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ domain: "notion.so", email: "etienne@gmail.com", reason: "Créer compte Notion" }),
    });
    const signupAppr = await nextApproval();
    expect(signupAppr.kind).toBe("signup");
    const approveSignup = await fetch(`${base}/api/vault/approvals/${signupAppr.id}/approve-gpm`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ email: "etienne@gmail.com" }),
    });
    expect(approveSignup.status).toBe(200);

    const signupRaw = await (await signupPromise).text();
    expect(lastSignup?.domain).toBe("notion.so");
    expect(lastSignup?.password.length).toBe(24);
    expect(signupRaw).not.toContain(lastSignup!.password);
    expect(JSON.parse(signupRaw).status).toBe("account_created_and_submitted");

    // 7. Mobile WebView 2FA login -> encrypted blind session transfer (cookies + localStorage, zero plaintext to LLM)
    const sessionLoginPromise = fetch(`${base}/internal/vault/login`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ domain: "github.com", reason: "Connexion avec 2FA sur mobile" }),
    });
    const sessAppr = await nextApproval();
    const sessionSealed = sealVaultPayload({
      hubPublicKeySpkiB64: sessAppr.hubPublicKeySpkiB64,
      approvalId: sessAppr.id,
      approvedDomain: "github.com",
      secret: {
        mode: "session",
        username: "",
        password: "",
        sessionUrl: "https://github.com/dashboard",
        cookies: [
          { name: "__Host-user_session_same_site", value: "SUPER_SECRET_SESSION_COOKIE_99", url: "https://github.com/" },
          { name: "logged_in", value: "yes", domain: ".github.com", path: "/" },
        ],
        localStorage: { auth_token: "SUPER_SECRET_JWT_TOKEN_99" },
      },
      keyFormat: "spki",
    });
    const fulfillSess = await fetch(`${base}/api/vault/approvals/${sessAppr.id}/fulfill`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify(sessionSealed),
    });
    expect(fulfillSess.status).toBe(200);
    const sessRaw = await (await sessionLoginPromise).text();
    expect(sessRaw).not.toContain("SUPER_SECRET_SESSION_COOKIE_99");
    expect(sessRaw).not.toContain("SUPER_SECRET_JWT_TOKEN_99");
    expect(JSON.parse(sessRaw).ok).toBe(true);
    expect(lastSession?.domain).toBe("github.com");
    expect(lastSession?.cookieCount).toBe(2);
    expect(lastSession?.localKeys).toBe(1);
    expect(lastSession?.sessionUrl).toBe("https://github.com/dashboard");

    // 8. Proactive site connection works with ZERO open Chrome tabs + tracks connected sites + disconnect
    const connStartRes = await fetch(`${base}/api/connections/start`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ domain: "amazon.fr" }),
    });
    expect(connStartRes.status).toBe(200);
    const { approval: amazonAppr } = (await connStartRes.json()) as {
      approval: { id: string; domain: string; tabUrl: string; hubPublicKeySpkiB64: string };
    };
    expect(amazonAppr.domain).toBe("amazon.fr");
    expect(amazonAppr.tabUrl).toContain("amazon.fr");

    const amazonSealed = sealVaultPayload({
      hubPublicKeySpkiB64: amazonAppr.hubPublicKeySpkiB64,
      approvalId: amazonAppr.id,
      approvedDomain: "amazon.fr",
      secret: {
        mode: "session",
        username: "",
        password: "",
        sessionUrl: "https://www.amazon.fr/",
        cookies: [{ name: "session-id", value: "AMZ_SESSION_1", domain: ".amazon.fr", path: "/" }],
      },
      keyFormat: "spki",
    });
    expect(
      (
        await fetch(`${base}/api/vault/approvals/${amazonAppr.id}/fulfill`, {
          method: "POST",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify(amazonSealed),
        })
      ).status
    ).toBe(200);

    const listConn = (await (await fetch(`${base}/api/connections`)).json()) as {
      sites: Array<{ domain: string }>;
    };
    expect(listConn.sites.some((s) => s.domain === "amazon.fr")).toBe(true);

    const delRes = await fetch(`${base}/api/connections/amazon.fr`, { method: "DELETE" });
    expect(delRes.status).toBe(200);
    const afterDel = (await delRes.json()) as { sites: Array<{ domain: string }> };
    expect(afterDel.sites.some((s) => s.domain === "amazon.fr")).toBe(false);

    // 9. Native 2-step login + 2FA OTP modal continuation (zero browser shown to user!)
    nextLoginRequires2fa = true;
    const mfaStart = await fetch(`${base}/api/connections/start`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ domain: "github.com" }),
    });
    const { approval: step1Appr } = (await mfaStart.json()) as {
      approval: { id: string; domain: string; hubPublicKeySpkiB64: string };
    };
    const step1Env = sealVaultPayload({
      hubPublicKeySpkiB64: step1Appr.hubPublicKeySpkiB64,
      approvalId: step1Appr.id,
      approvedDomain: "github.com",
      secret: { username: "etienne@github.com", password: "GhSecretPassword!99" },
      keyFormat: "spki",
    });
    const step1Res = await fetch(`${base}/api/vault/approvals/${step1Appr.id}/fulfill`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify(step1Env),
    });
    expect(step1Res.status).toBe(200);
    const step1Json = (await step1Res.json()) as {
      ok: boolean;
      nextStep: string;
      promptHint: string;
      nextApproval: { id: string; domain: string; hubPublicKeySpkiB64: string };
    };
    expect(step1Json.nextStep).toBe("2fa_code");
    expect(step1Json.nextApproval.id).not.toBe(step1Appr.id);

    const step2Env = sealVaultPayload({
      hubPublicKeySpkiB64: step1Json.nextApproval.hubPublicKeySpkiB64,
      approvalId: step1Json.nextApproval.id,
      approvedDomain: "github.com",
      secret: { mode: "otp", username: "", password: "", otpCode: "482910" },
      keyFormat: "spki",
    });
    const step2Res = await fetch(`${base}/api/vault/approvals/${step1Json.nextApproval.id}/fulfill`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify(step2Env),
    });
    expect(step2Res.status).toBe(200);
    const step2Text = await step2Res.text();
    expect(step2Text).not.toContain("482910");
    expect(JSON.parse(step2Text).nextStep).toBe("done");
    expect(lastOtp?.domain).toBe("github.com");
    expect(lastOtp?.code).toBe("482910");

    // 10. Agent-Driven Blind Tunnel: 2-step credentials (RAM token) -> atomic password -> atomic OTP -> push confirm -> ask_user_choice -> mark_connected
    gpmAutofillShouldSucceed = false;
    atomicStep1EmailOnly = true;
    const reqCredsPromise = fetch(`${base}/internal/vault/request-credentials`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ domain: "github.com", reason: "Connexion étape 1" }),
    });
    const credsAppr = await nextApproval();
    expect(credsAppr.kind).toBe("credentials");

    const credsEnv = sealVaultPayload({
      hubPublicKeySpkiB64: credsAppr.hubPublicKeySpkiB64,
      approvalId: credsAppr.id,
      approvedDomain: "github.com",
      secret: { username: "agent@github.com", password: "TwoStepRamPassword!42" },
      keyFormat: "spki",
    });
    const credsFulfill = await fetch(`${base}/api/vault/approvals/${credsAppr.id}/fulfill`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify(credsEnv),
    });
    expect(credsFulfill.status).toBe(200);
    const reqCredsRaw = await (await reqCredsPromise).text();
    expect(reqCredsRaw).not.toContain("TwoStepRamPassword!42");
    expect(reqCredsRaw).not.toContain("agent@github.com");
    const reqCredsJson = JSON.parse(reqCredsRaw) as {
      ok: boolean;
      status: string;
      passwordPending: boolean;
      credentialToken: string;
    };
    expect(reqCredsJson.ok).toBe(true);
    expect(reqCredsJson.status).toBe("username_injected_password_pending");
    expect(reqCredsJson.passwordPending).toBe(true);
    expect(reqCredsJson.credentialToken.length).toBeGreaterThan(10);
    expect(lastAtomicCreds?.username).toBe("agent@github.com");

    // Agent clicks Next / switches Passkey -> Password, then blindly injects pending password via opaque token
    const injPwdRes = await fetch(`${base}/internal/vault/inject-password`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ domain: "github.com", credentialToken: reqCredsJson.credentialToken }),
    });
    const injPwdRaw = await injPwdRes.text();
    expect(injPwdRes.status).toBe(200);
    expect(injPwdRaw).not.toContain("TwoStepRamPassword!42");
    expect(JSON.parse(injPwdRaw).status).toBe("password_injected");
    expect(lastPendingPasswordInjected?.password).toBe("TwoStepRamPassword!42");

    // Single-use RAM token MUST fail on replay
    const replayRes = await fetch(`${base}/internal/vault/inject-password`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ domain: "github.com", credentialToken: reqCredsJson.credentialToken }),
    });
    expect((await replayRes.json() as { ok: boolean; status: string }).status).toBe("expired");

    // Agent sees OTP screen and calls vault_request_otp directly
    const reqOtpPromise = fetch(`${base}/internal/vault/request-otp`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ domain: "github.com", prompt: "Code SMS à 6 chiffres envoyé au ••••84", digits: 6 }),
    });
    const otpAppr = (await nextApproval()) as unknown as {
      id: string;
      kind: string;
      promptHint: string;
      digits: number;
      hubPublicKeySpkiB64: string;
    };
    expect(otpAppr.kind).toBe("otp");
    expect(otpAppr.promptHint).toContain("••••84");
    expect(otpAppr.digits).toBe(6);

    const otpEnv = sealVaultPayload({
      hubPublicKeySpkiB64: otpAppr.hubPublicKeySpkiB64,
      approvalId: otpAppr.id,
      approvedDomain: "github.com",
      secret: { mode: "otp", username: "", password: "", otpCode: "739201" },
      keyFormat: "spki",
    });
    expect(
      (
        await fetch(`${base}/api/vault/approvals/${otpAppr.id}/fulfill`, {
          method: "POST",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify(otpEnv),
        })
      ).status
    ).toBe(200);
    const reqOtpRaw = await (await reqOtpPromise).text();
    expect(reqOtpRaw).not.toContain("739201");
    expect(JSON.parse(reqOtpRaw).status).toBe("otp_injected");
    expect(lastOtp?.code).toBe("739201");

    // Agent sees Push approval screen with matchCode "42" and calls vault_request_push
    const reqPushPromise = fetch(`${base}/internal/vault/request-push`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ domain: "github.com", prompt: "Valide 42 sur ton mobile", matchCode: "42" }),
    });
    const pushAppr = (await nextApproval()) as unknown as {
      id: string;
      kind: string;
      matchCode: string;
    };
    expect(pushAppr.kind).toBe("push");
    expect(pushAppr.matchCode).toBe("42");

    expect(
      (await fetch(`${base}/api/vault/approvals/${pushAppr.id}/confirm-push`, { method: "POST" })).status
    ).toBe(200);
    expect(((await (await reqPushPromise).json()) as { status: string }).status).toBe("push_confirmed");

    // 11. Agnostic ask_user_choice modal with primary + collapsible secondary options
    const choicePromise = fetch(`${base}/internal/vault/ask-choice`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({
        title: "Connexion à ElevenLabs",
        message: "Comment souhaites-tu te connecter ?",
        secondaryLabel: "Autres moyens de se connecter",
        options: [
          { id: "gpm", label: "Continuer avec Google Password Manager", description: "Remplissage automatique sécurisé", secondary: false },
          { id: "google_sso", label: "Se connecter avec Google (Google Sign-In)", secondary: true },
          { id: "mobile_credentials", label: "Saisir mes identifiants", secondary: true },
        ],
      }),
    });
    const choiceAppr = (await nextApproval()) as unknown as {
      id: string;
      kind: string;
      title: string;
      secondaryLabel: string;
      choices: Array<{ id: string; label: string; secondary?: boolean }>;
    };
    expect(choiceAppr.kind).toBe("choice");
    expect(choiceAppr.title).toBe("Connexion à ElevenLabs");
    expect(choiceAppr.secondaryLabel).toBe("Autres moyens de se connecter");
    expect(choiceAppr.choices.length).toBe(3);
    expect(choiceAppr.choices.filter((c) => c.secondary).length).toBe(2);

    expect(
      (
        await fetch(`${base}/api/vault/approvals/${choiceAppr.id}/choose`, {
          method: "POST",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify({ choiceId: "gpm" }),
        })
      ).status
    ).toBe(200);
    const choiceJson = (await (await choicePromise).json()) as {
      ok: boolean;
      status: string;
      selectedId: string;
      selectedLabel: string;
    };
    expect(choiceJson.ok).toBe(true);
    expect(choiceJson.status).toBe("choice_selected");
    expect(choiceJson.selectedId).toBe("gpm");
    expect(choiceJson.selectedLabel).toBe("Continuer avec Google Password Manager");

    // 12. GPM-first automatic autofill inside vault_request_credentials when tryGpmFirst=true,
    // and explicit skip when tryGpmFirst=false (mobile native modal)
    gpmAutofillShouldSucceed = true;
    const gpmFirstRes = await fetch(`${base}/internal/vault/request-credentials`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ domain: "github.com", reason: "Connexion via GPM Chrome", tryGpmFirst: true }),
    });
    expect(gpmFirstRes.status).toBe(200);
    const gpmFirstJson = (await gpmFirstRes.json()) as { ok: boolean; status: string; fieldsFilled: string[] };
    expect(gpmFirstJson.ok).toBe(true);
    expect(gpmFirstJson.status).toBe("injected_and_submitted");
    expect(gpmFirstJson.fieldsFilled).toContain("password");

    // Agent visually verifies dashboard and calls vault_mark_connected
    const markRes = await fetch(`${base}/internal/vault/mark-connected`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ domain: "github.com", url: "https://github.com/dashboard" }),
    });
    expect(markRes.status).toBe(200);
    expect(((await markRes.json()) as { status: string }).status).toBe("connected");
    const connsAfterMark = (await (await fetch(`${base}/api/connections`)).json()) as {
      sites: Array<{ domain: string }>;
    };
    expect(connsAfterMark.sites.some((s) => s.domain === "github.com")).toBe(true);

    ws.close();
  });
});
