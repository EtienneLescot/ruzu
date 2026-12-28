import crypto from "node:crypto";
import {
  checkPostLoginStateViaCdp,
  clearDomainSessionViaCdp,
  createAccountViaCdp,
  findActiveBrowserTab,
  findMatchingBrowserTab,
  injectCredentialsAtomicViaCdp,
  injectCredentialsViaCdp,
  injectOtpAtomicViaCdp,
  injectOtpViaCdp,
  injectPasswordOnlyViaCdp,
  injectSessionViaCdp,
  lookupGpmDomainMetadata,
  openUrlInBrowser,
  triggerGpmAutofillViaCdp,
  type BlindInjectionResult,
  type CdpAtomicCredentialsFn,
  type CdpCheckPostLoginFn,
  type CdpGpmAutofillFn,
  type CdpInjectorFn,
  type CdpOtpInjectorFn,
  type CdpPasswordOnlyFn,
  type CdpSessionInjectorFn,
  type CdpSignupFn,
  type FindTabFn,
  type GpmDomainLookupResult,
  type GpmLookupFn,
  type OpenUrlFn,
  type PostLoginStep,
} from "./cdp-injector.js";
import type { HubDatabase } from "./db.js";
import { sendPushNotification } from "./push.js";
import {
  createEphemeralKeyPair,
  generateStrongPassword,
  isSameSiteDomain,
  normalizeDomain,
  toRegistrableDomain,
  unsealVaultPayload,
  type SealedVaultEnvelope,
} from "./vault-crypto.js";

export type ApprovalKind =
  | "login"
  | "credentials"
  | "otp"
  | "push"
  | "choice"
  | "signup"
  | "google_setup"
  | "punctual";

export interface ChoiceOption {
  id: string;
  label: string;
  description?: string;
  secondary?: boolean;
}

export interface PreviewField {
  label: string;
  value: string;
}

export interface PublicVaultApproval {
  id: string;
  kind: ApprovalKind;
  domain: string;
  tabUrl: string;
  title?: string | null;
  reason: string;
  promptHint?: string | null;
  matchCode?: string | null;
  digits?: number | null;
  choices?: ChoiceOption[] | null;
  previewFields?: PreviewField[] | null;
  secondaryLabel?: string | null;
  allowCancel?: boolean;
  suggestedEmail: string | null;
  gpmEnabled: boolean;
  hubPublicKeySpkiB64: string;
  hubPublicKeyRawB64: string;
  createdAt: number;
  expiresAt: number;
}

export interface BlindVaultToolResponse {
  ok: boolean;
  status:
    | "injected_and_submitted"
    | "username_injected_password_pending"
    | "password_injected"
    | "otp_injected"
    | "push_confirmed"
    | "choice_selected"
    | "connected"
    | "account_created_and_submitted"
    | "gpm_not_found"
    | "rejected"
    | "expired"
    | "no_matching_tab"
    | "disabled"
    | "injection_failed";
  domain: string;
  fieldsFilled?: string[];
  submitted?: boolean;
  passwordPending?: boolean;
  credentialToken?: string;
  selectedId?: string;
  selectedLabel?: string;
  gpmHasEntry?: boolean;
  savedUsernames?: string[];
  step1Submitted?: boolean;
  tabUrl?: string;
  note: string;
}

interface PendingApprovalRecord {
  publicView: PublicVaultApproval;
  privateKeyPem: string;
  timer: NodeJS.Timeout;
  submit?: boolean;
  resolve?: (res: BlindVaultToolResponse) => void;
}

interface PendingPasswordToken {
  domain: string;
  password: string;
  timer: NodeJS.Timeout;
}

const KNOWN_LOGIN_URLS: Record<string, string> = {
  "github.com": "https://github.com/login",
  "amazon.fr": "https://www.amazon.fr/ap/signin",
  "amazon.com": "https://www.amazon.com/ap/signin",
  "linkedin.com": "https://www.linkedin.com/login",
  "notion.so": "https://www.notion.so/login",
  "x.com": "https://x.com/i/flow/login",
  "twitter.com": "https://x.com/i/flow/login",
  "fnac.com": "https://secure.fnac.com/account",
  "leboncoin.fr": "https://auth.leboncoin.fr/login",
  "reddit.com": "https://www.reddit.com/login/",
  "airbnb.fr": "https://www.airbnb.fr/login",
  "booking.com": "https://account.booking.com/sign-in",
  "doctolib.fr": "https://www.doctolib.fr/sessions/new",
};

export function resolveDefaultLoginUrl(domain: string, explicitUrl?: string): string {
  const cleanUrl = (explicitUrl || "").trim();
  if (cleanUrl.startsWith("https://") || cleanUrl.startsWith("http://localhost") || cleanUrl.startsWith("http://127.0.0.1")) {
    return cleanUrl;
  }
  const root = toRegistrableDomain(domain);
  return KNOWN_LOGIN_URLS[domain] || KNOWN_LOGIN_URLS[root] || `https://${domain}/`;
}

const GOOGLE_SYNC_SIGNIN_URL =
  "https://accounts.google.com/signin/chrome/sync?ssp=1&hl=fr&continue=https%3A%2F%2Fwww.google.com";

export type ChromeModeFn = (
  cdpTarget: string,
  mode: "clean-signin" | "agent",
  url?: string
) => Promise<boolean>;

export type CleanGoogleTypeFn = (
  cdpTarget: string,
  input: { username: string; password: string }
) => Promise<BlindInjectionResult>;

async function defaultSwitchChromeMode(
  cdpTarget: string,
  mode: "clean-signin" | "agent",
  url?: string
): Promise<boolean> {
  try {
    const controller = new AbortController();
    const t = setTimeout(() => controller.abort(), 20_000);
    const res = await fetch(`${cdpTarget}/dot-chrome-mode`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify(url ? { mode, url } : { mode }),
      signal: controller.signal,
    });
    clearTimeout(t);
    return res.ok;
  } catch {
    return false;
  }
}

async function defaultTypeCleanGoogleLogin(
  cdpTarget: string,
  input: { username: string; password: string }
): Promise<BlindInjectionResult> {
  const controller = new AbortController();
  const t = setTimeout(() => controller.abort(), 25_000);
  try {
    const res = await fetch(`${cdpTarget}/dot-chrome-type-login`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify(input),
      signal: controller.signal,
    });
    const data = (await res.json().catch(() => ({}))) as {
      ok?: boolean;
      fieldsFilled?: string[];
      error?: string;
    };
    return {
      ok: Boolean(res.ok && data.ok),
      tabUrl: GOOGLE_SYNC_SIGNIN_URL,
      fieldsFilled: Array.isArray(data.fieldsFilled) ? data.fieldsFilled : [],
      submitted: Boolean(res.ok && data.ok),
      note: data.ok
        ? "Identifiants saisis dans Chrome en mode connexion propre. Valide la double authentification puis active la synchronisation."
        : data.error || "Impossible de saisir les identifiants dans Chrome.",
    };
  } finally {
    clearTimeout(t);
  }
}

export class VaultManager {
  private pending = new Map<string, PendingApprovalRecord>();
  private pendingPasswords = new Map<string, PendingPasswordToken>();
  private findTab: FindTabFn;
  private injectCdp: CdpInjectorFn;
  private injectAtomicCredentialsCdp: CdpAtomicCredentialsFn;
  private injectPasswordOnlyCdp: CdpPasswordOnlyFn;
  private injectOtpCdp: CdpOtpInjectorFn;
  private injectOtpAtomicCdp: CdpOtpInjectorFn;
  private checkPostLoginCdp: CdpCheckPostLoginFn;
  private injectSessionCdp: CdpSessionInjectorFn;
  private gpmAutofillCdp: CdpGpmAutofillFn;
  private gpmLookup: GpmLookupFn;
  private signupCdp: CdpSignupFn;
  private openUrl: OpenUrlFn;
  private switchChromeMode: ChromeModeFn;
  private typeCleanGoogleLogin: CleanGoogleTypeFn;
  private cleanSigninActive = false;
  private approvalTtlMs: number;
  private passwordTokenTtlMs: number;
  private onApprovalRequested?: (approval: PublicVaultApproval) => void;

  constructor(
    private db: HubDatabase,
    private cdpTarget: string,
    private broadcast: (event: Record<string, unknown>) => void,
    opts: {
      findTab?: FindTabFn;
      injectCdp?: CdpInjectorFn;
      injectAtomicCredentialsCdp?: CdpAtomicCredentialsFn;
      injectPasswordOnlyCdp?: CdpPasswordOnlyFn;
      injectOtpCdp?: CdpOtpInjectorFn;
      injectOtpAtomicCdp?: CdpOtpInjectorFn;
      checkPostLoginCdp?: CdpCheckPostLoginFn;
      injectSessionCdp?: CdpSessionInjectorFn;
      gpmAutofillCdp?: CdpGpmAutofillFn;
      gpmLookup?: GpmLookupFn;
      signupCdp?: CdpSignupFn;
      openUrl?: OpenUrlFn;
      switchChromeMode?: ChromeModeFn;
      typeCleanGoogleLogin?: CleanGoogleTypeFn;
      approvalTtlMs?: number;
      passwordTokenTtlMs?: number;
      onApprovalRequested?: (approval: PublicVaultApproval) => void;
    } = {}
  ) {
    this.findTab = opts.findTab ?? findMatchingBrowserTab;
    this.injectCdp = opts.injectCdp ?? injectCredentialsViaCdp;
    this.injectAtomicCredentialsCdp = opts.injectAtomicCredentialsCdp ?? injectCredentialsAtomicViaCdp;
    this.injectPasswordOnlyCdp = opts.injectPasswordOnlyCdp ?? injectPasswordOnlyViaCdp;
    this.injectOtpCdp = opts.injectOtpCdp ?? injectOtpViaCdp;
    this.injectOtpAtomicCdp = opts.injectOtpAtomicCdp ?? injectOtpAtomicViaCdp;
    this.checkPostLoginCdp = opts.checkPostLoginCdp ?? checkPostLoginStateViaCdp;
    this.injectSessionCdp = opts.injectSessionCdp ?? injectSessionViaCdp;
    this.gpmAutofillCdp = opts.gpmAutofillCdp ?? triggerGpmAutofillViaCdp;
    this.gpmLookup = opts.gpmLookup ?? lookupGpmDomainMetadata;
    this.signupCdp = opts.signupCdp ?? createAccountViaCdp;
    this.openUrl = opts.openUrl ?? openUrlInBrowser;
    this.switchChromeMode = opts.switchChromeMode ?? defaultSwitchChromeMode;
    this.typeCleanGoogleLogin = opts.typeCleanGoogleLogin ?? defaultTypeCleanGoogleLogin;
    this.approvalTtlMs = opts.approvalTtlMs ?? 300_000;
    this.passwordTokenTtlMs = opts.passwordTokenTtlMs ?? 90_000;
    this.onApprovalRequested = opts.onApprovalRequested;
  }

  listPendingApprovals(): PublicVaultApproval[] {
    const now = Date.now();
    const active: PublicVaultApproval[] = [];
    for (const [id, rec] of this.pending.entries()) {
      if (rec.publicView.expiresAt <= now) {
        clearTimeout(rec.timer);
        this.pending.delete(id);
      } else {
        active.push(rec.publicView);
      }
    }
    return active;
  }

  async startGoogleAuthSession(): Promise<{ approval: PublicVaultApproval; tabUrl: string }> {
    // Switch Chrome to clean un-instrumented mode (no --remote-debugging-port, no --test-type)
    // so Google Sign-In & 2FA do not reject the browser as automated.
    const switched = await this.switchChromeMode(this.cdpTarget, "clean-signin", GOOGLE_SYNC_SIGNIN_URL);
    this.cleanSigninActive = switched;
    let tabUrl = GOOGLE_SYNC_SIGNIN_URL;
    if (!switched) {
      let tab = await this.findTab(this.cdpTarget, "accounts.google.com");
      if (!tab) {
        tab = await this.openUrl(this.cdpTarget, GOOGLE_SYNC_SIGNIN_URL);
      }
      tabUrl = tab?.url || GOOGLE_SYNC_SIGNIN_URL;
    }
    const approval = this.createStandaloneApproval({
      kind: "google_setup",
      domain: "accounts.google.com",
      tabUrl,
      reason: "Première connexion Google pour activer Google Password Manager en direct.",
      suggestedEmail: null,
    });
    return { approval, tabUrl };
  }

  async finishGoogleAuthSession(): Promise<boolean> {
    this.cleanSigninActive = false;
    return this.switchChromeMode(this.cdpTarget, "agent");
  }

  async startPunctualAuthSession(requestedDomain?: string, explicitUrl?: string): Promise<PublicVaultApproval | null> {
    const cleanRequested = requestedDomain ? normalizeDomain(requestedDomain) : "";
    const cleanExplicitUrl = explicitUrl?.trim() || "";
    const targetDomain = cleanRequested || (cleanExplicitUrl ? normalizeDomain(cleanExplicitUrl) : "");

    if (targetDomain) {
      // Never block on whether a Chrome VM tab is already open: user logs in on their phone first,
      // then the encrypted session is injected directly into Chrome VM's persistent cookie store.
      const existingTab = await this.findTab(this.cdpTarget, targetDomain).catch(() => null);
      const tabUrl = existingTab?.url || resolveDefaultLoginUrl(targetDomain, cleanExplicitUrl);
      return this.createStandaloneApproval({
        kind: "punctual",
        domain: targetDomain,
        tabUrl,
        reason: `Connexion à ${targetDomain}`,
        suggestedEmail: null,
      });
    }

    const tab = await findActiveBrowserTab(this.cdpTarget);
    if (!tab) return null;
    const domain = normalizeDomain(tab.url);
    if (!domain) return null;
    return this.createStandaloneApproval({
      kind: "punctual",
      domain,
      tabUrl: tab.url,
      reason: `Connexion à ${domain}`,
      suggestedEmail: null,
    });
  }

  async getActiveWebTabInfo(): Promise<{ domain: string; url: string } | null> {
    const tab = await findActiveBrowserTab(this.cdpTarget).catch(() => null);
    if (!tab?.url) return null;
    const domain = normalizeDomain(tab.url);
    if (!domain || domain === "accounts.google.com" || tab.url.includes("signin/chrome/sync")) {
      return null;
    }
    return { domain, url: tab.url };
  }

  async disconnectSite(domain: string): Promise<{ removedCookies: number }> {
    const root = toRegistrableDomain(domain) || normalizeDomain(domain);
    this.db.deleteConnectedSite(root);
    const removedCookies = await clearDomainSessionViaCdp(this.cdpTarget, root).catch(() => 0);
    this.broadcast({
      type: "connections:updated",
      sites: this.db.listConnectedSites(),
    });
    return { removedCookies };
  }

  private createStandaloneApproval(input: {
    kind: ApprovalKind;
    domain: string;
    tabUrl: string;
    reason: string;
    suggestedEmail: string | null;
  }): PublicVaultApproval {
    const id = crypto.randomUUID();
    const keyPair = createEphemeralKeyPair();
    const now = Date.now();
    const gpm = this.db.getGpmConfig();
    const publicView: PublicVaultApproval = {
      id,
      kind: input.kind,
      domain: input.domain,
      tabUrl: input.tabUrl,
      reason: input.reason,
      suggestedEmail: input.suggestedEmail,
      gpmEnabled: gpm.enabled && gpm.googleConnected,
      hubPublicKeySpkiB64: keyPair.publicKeySpkiB64,
      hubPublicKeyRawB64: keyPair.publicKeyRawB64,
      createdAt: now,
      expiresAt: now + this.approvalTtlMs,
    };
    const timer = setTimeout(() => {
      this.pending.delete(id);
    }, this.approvalTtlMs);
    this.pending.set(id, {
      publicView,
      privateKeyPem: keyPair.privateKeyPem,
      timer,
    });
    return publicView;
  }

  private async findTabOrRoot(domain: string) {
    let tab = await this.findTab(this.cdpTarget, domain);
    if (!tab) {
      const root = toRegistrableDomain(domain);
      if (root && root !== domain) {
        tab = await this.findTab(this.cdpTarget, root);
      }
    }
    return tab;
  }

  async lookupGpmDomain(rawDomain: string): Promise<GpmDomainLookupResult> {
    const domain = normalizeDomain(rawDomain);
    if (!domain) {
      return { domain: "", hasEntry: false, count: 0, usernames: [], maskedUsernames: [] };
    }
    return this.gpmLookup(this.cdpTarget, domain);
  }

  /**
   * Agent-driven Step 1: request encrypted credentials from Chrome's Google Password Manager
   * (including 2-step email -> password flows) or from the native mobile modal.
   * When `gpmOnly: true`, returns a fast non-blocking `gpm_not_found` result with non-secret
   * metadata (`gpmHasEntry`, `savedUsernames`, `step1Submitted`) instead of opening a blocking
   * mobile approval modal.
   */
  async requestCredentials(input: {
    domain: string;
    reason?: string;
    submit?: boolean;
    tryGpmFirst?: boolean;
    gpmOnly?: boolean;
    preferredUsername?: string;
  }): Promise<BlindVaultToolResponse> {
    const domain = normalizeDomain(input.domain);
    if (!domain) {
      return { ok: false, status: "no_matching_tab", domain: "", note: "Domaine invalide." };
    }
    const tab = await this.findTabOrRoot(domain);
    if (!tab) {
      return {
        ok: false,
        status: "no_matching_tab",
        domain,
        note: `Aucun onglet Chrome ouvert sur ${domain}. Ouvre d'abord la page de connexion avec browser_navigate.`,
      };
    }

    // Tier 1 (zero-friction): when Google Password Manager is enabled & connected in Chrome,
    // automatically try Chrome's native GPM autofill first (zero secret ever exposed to the LLM,
    // including 2-step logins where Step 1 only has an email/username input).
    const gpm = this.db.getGpmConfig();
    const gpmAllowed = gpm.enabled && gpm.googleConnected && domain !== "accounts.google.com";
    let suggestedEmailFromGpm: string | null = null;

    if (input.gpmOnly === true && !gpmAllowed) {
      return {
        ok: false,
        status: "gpm_not_found",
        domain,
        gpmHasEntry: false,
        savedUsernames: [],
        tabUrl: tab.url,
        note: "Google Password Manager n'est pas actif ou connecté dans Chrome. Utilise la modale mobile (tryGpmFirst: false) si nécessaire.",
      };
    }

    if ((input.tryGpmFirst !== false || input.gpmOnly === true) && gpmAllowed) {
      try {
        const gpmRes = await this.gpmAutofillCdp(this.cdpTarget, domain, {
          preferredUsername: input.preferredUsername,
          lookupMetadata: this.gpmLookup,
        });
        if (gpmRes.savedUsernames && gpmRes.savedUsernames.length > 0) {
          suggestedEmailFromGpm = gpmRes.savedUsernames[0] || null;
        }
        if (gpmRes.ok) {
          return {
            ok: true,
            status: "injected_and_submitted",
            domain,
            fieldsFilled: gpmRes.fieldsFilled,
            submitted: gpmRes.submitted,
            passwordPending: false,
            gpmHasEntry: gpmRes.gpmHasEntry ?? true,
            savedUsernames: gpmRes.savedUsernames,
            step1Submitted: gpmRes.step1Submitted,
            tabUrl: gpmRes.tabUrl,
            note:
              gpmRes.note ||
              "Identifiants remplis automatiquement via ton Google Password Manager dans Chrome. Observe maintenant la page avec browser_snapshot pour vérifier si une 2FA ou la session connectée apparaît.",
          };
        }
        if (input.gpmOnly === true) {
          return {
            ok: false,
            status: "gpm_not_found",
            domain,
            fieldsFilled: gpmRes.fieldsFilled,
            submitted: gpmRes.submitted,
            gpmHasEntry: gpmRes.gpmHasEntry,
            savedUsernames: gpmRes.savedUsernames,
            step1Submitted: gpmRes.step1Submitted,
            tabUrl: gpmRes.tabUrl || tab.url,
            note:
              gpmRes.note ||
              "Google Password Manager n'a pas pu remplir automatiquement cette page. Observe la page avec browser_snapshot avant d'ouvrir la modale mobile si nécessaire.",
          };
        }
      } catch (err) {
        if (input.gpmOnly === true) {
          return {
            ok: false,
            status: "gpm_not_found",
            domain,
            tabUrl: tab.url,
            note: `Échec de l'autofill Google Password Manager (${err instanceof Error ? err.message : String(err)}).`,
          };
        }
        // Transparently fall through to the native mobile credential modal
      }
    }

    return await this.enqueueInteractiveApproval({
      kind: "credentials",
      domain,
      tabUrl: tab.url,
      reason: input.reason?.trim() || `Connexion à ${domain}`,
      suggestedEmail: suggestedEmailFromGpm,
      gpmEnabled: false,
      pushTitle: `Dot · Connexion à ${domain}`,
      submit: input.submit !== false,
    });
  }

  /**
   * Agent-driven Step 2: consumes a single-use RAM credentialToken to blindly inject
   * the user's password after the AI agent navigated to the password screen.
   */
  async injectPendingPassword(input: {
    domain: string;
    credentialToken: string;
    submit?: boolean;
  }): Promise<BlindVaultToolResponse> {
    const domain = normalizeDomain(input.domain);
    const token = (input.credentialToken || "").trim();
    if (!domain || !token) {
      return {
        ok: false,
        status: "injection_failed",
        domain,
        note: "domain et credentialToken requis.",
      };
    }

    const entry = this.pendingPasswords.get(token);
    if (!entry) {
      return {
        ok: false,
        status: "expired",
        domain,
        note: "Le jeton mot de passe a expiré ou a déjà été consommé. Appelle vault_request_credentials si nécessaire.",
      };
    }

    if (!isSameSiteDomain(domain, entry.domain)) {
      return {
        ok: false,
        status: "injection_failed",
        domain,
        note: `Domaine non autorisé pour ce jeton (${domain} vs ${entry.domain}).`,
      };
    }

    clearTimeout(entry.timer);
    this.pendingPasswords.delete(token);
    let pwd = entry.password;
    entry.password = "";

    try {
      const result = await this.injectPasswordOnlyCdp(this.cdpTarget, domain, pwd, {
        submit: input.submit !== false,
      });
      pwd = "";
      return {
        ok: result.ok,
        status: result.ok ? "password_injected" : "injection_failed",
        domain,
        fieldsFilled: result.fieldsFilled,
        submitted: result.submitted,
        tabUrl: result.tabUrl,
        note: result.ok
          ? "Mot de passe injecté à l'aveugle et effacé de la RAM. Observe la page avec browser_snapshot pour vérifier si une 2FA ou la session connectée apparaît."
          : result.note || "Aucun champ mot de passe visible sur la page.",
      };
    } catch (err) {
      pwd = "";
      return {
        ok: false,
        status: "injection_failed",
        domain,
        note: `Erreur injection mot de passe : ${err instanceof Error ? err.message : String(err)}`,
      };
    }
  }

  /**
   * Agent-driven 2FA OTP step: pops up the native OTP modal on mobile with the exact
   * prompt read by the AI agent on screen, then injects the code blindly into Chrome.
   */
  async requestOtp(input: {
    domain: string;
    prompt?: string;
    digits?: number;
    submit?: boolean;
  }): Promise<BlindVaultToolResponse> {
    const domain = normalizeDomain(input.domain);
    if (!domain) {
      return { ok: false, status: "no_matching_tab", domain: "", note: "Domaine invalide." };
    }
    const tab = await this.findTabOrRoot(domain);
    if (!tab) {
      return {
        ok: false,
        status: "no_matching_tab",
        domain,
        note: `Aucun onglet Chrome ouvert sur ${domain}.`,
      };
    }

    const promptText = input.prompt?.trim() || `Saisis le code de vérification pour ${domain}.`;
    return await this.enqueueInteractiveApproval({
      kind: "otp",
      domain,
      tabUrl: tab.url,
      reason: promptText,
      promptHint: promptText,
      digits: typeof input.digits === "number" && input.digits >= 4 && input.digits <= 12 ? input.digits : 6,
      suggestedEmail: null,
      gpmEnabled: false,
      pushTitle: `Dot · Code 2FA (${domain})`,
      submit: input.submit !== false,
    });
  }

  /**
   * Agent-driven 2FA Push / App approval step: displays the agent's exact prompt and
   * optional match code (e.g. "42") natively on mobile until the user confirms or the
   * browser advances past the challenge.
   */
  async requestPushApproval(input: {
    domain: string;
    prompt?: string;
    matchCode?: string;
  }): Promise<BlindVaultToolResponse> {
    const domain = normalizeDomain(input.domain);
    if (!domain) {
      return { ok: false, status: "no_matching_tab", domain: "", note: "Domaine invalide." };
    }
    const tab = await this.findTabOrRoot(domain);
    if (!tab) {
      return {
        ok: false,
        status: "no_matching_tab",
        domain,
        note: `Aucun onglet Chrome ouvert sur ${domain}.`,
      };
    }

    const matchCode = input.matchCode?.trim() || null;
    const promptText =
      input.prompt?.trim() ||
      (matchCode
        ? `Valide la notification sur ton téléphone (nombre : ${matchCode}).`
        : `Approuve la demande de connexion pour ${domain} sur ton téléphone.`);

    return await this.enqueueInteractiveApproval({
      kind: "push",
      domain,
      tabUrl: tab.url,
      reason: promptText,
      promptHint: promptText,
      matchCode,
      suggestedEmail: null,
      gpmEnabled: false,
      pushTitle: `Dot · Validation (${domain})`,
    });
  }

  /**
   * Agnostic user-decision modal: presents 2-6 clear, consumer-friendly options on the
   * user's phone (e.g. "Continuer avec Google" vs "Email et mot de passe", 2FA channel,
   * appointment slot, etc.) and returns the selected option directly to the AI agent.
   */
  async requestChoice(input: {
    title: string;
    message?: string;
    options: ChoiceOption[];
    secondaryLabel?: string;
    allowCancel?: boolean;
  }): Promise<BlindVaultToolResponse> {
    const title = (input.title || "").trim();
    const cleanedOptions: ChoiceOption[] = Array.isArray(input.options)
      ? input.options
          .filter((o): o is ChoiceOption => Boolean(o && typeof o.id === "string" && o.id.trim() && typeof o.label === "string" && o.label.trim()))
          .slice(0, 8)
          .map((o) => ({
            id: o.id.trim(),
            label: o.label.trim(),
            ...(typeof o.description === "string" && o.description.trim()
              ? { description: o.description.trim() }
              : {}),
            ...(o.secondary === true ? { secondary: true } : {}),
          }))
      : [];

    if (!title || cleanedOptions.length < 2) {
      return {
        ok: false,
        status: "injection_failed",
        domain: "choice",
        note: "title et au moins 2 options valides sont requis.",
      };
    }

    const message = (input.message || "").trim() || "Choisis une option :";
    const secondaryLabel = (input.secondaryLabel || "").trim() || "Autres options";
    return await this.enqueueInteractiveApproval({
      kind: "choice",
      domain: "choice",
      tabUrl: "",
      title,
      reason: message,
      promptHint: message,
      choices: cleanedOptions,
      secondaryLabel,
      allowCancel: input.allowCancel !== false,
      suggestedEmail: null,
      gpmEnabled: false,
      pushTitle: `Ruzu · ${title}`,
    });
  }

  /**
   * Sentinel action gate: presents a 1-tap mobile confirmation card with structured
   * preview fields (e.g., email To/Subject/Body, calendar invite, file creation)
   * before executing a mutating or external connector action.
   */
  async requestActionApproval(input: {
    title: string;
    message: string;
    previewFields: PreviewField[];
    options: ChoiceOption[];
    allowCancel?: boolean;
  }): Promise<BlindVaultToolResponse> {
    const title = (input.title || "").trim() || "Confirmation requise";
    const cleanedOptions = (input.options || []).filter((o) => o && o.id?.trim() && o.label?.trim());
    if (cleanedOptions.length < 1) {
      return { ok: false, status: "injection_failed", domain: "sentinel", note: "Au moins une option requise." };
    }
    const cleanPreview = (input.previewFields || [])
      .filter((f) => f && f.label?.trim() && f.value?.trim())
      .slice(0, 6)
      .map((f) => ({ label: f.label.trim().slice(0, 40), value: f.value.trim().slice(0, 360) }));

    return await this.enqueueInteractiveApproval({
      kind: "choice",
      domain: "sentinel",
      tabUrl: "",
      title,
      reason: input.message.trim() || "Confirme cette action :",
      promptHint: input.message.trim() || "Confirme cette action :",
      choices: cleanedOptions,
      previewFields: cleanPreview,
      secondaryLabel: "Autres options",
      allowCancel: input.allowCancel !== false,
      suggestedEmail: null,
      gpmEnabled: false,
      pushTitle: `Ruzu · ${title}`,
    });
  }

  submitChoice(approvalId: string, choiceId: string): { ok: boolean; selectedLabel?: string } {
    const entry = this.pending.get(approvalId);
    if (!entry || entry.publicView.kind !== "choice") return { ok: false };
    const cleanId = (choiceId || "").trim();
    const match = entry.publicView.choices?.find((c) => c.id === cleanId);
    if (!match) return { ok: false };

    clearTimeout(entry.timer);
    this.pending.delete(approvalId);
    this.broadcast({
      type: "vault:approval_resolved",
      approvalId,
      status: "approved",
      domain: "choice",
    });
    entry.resolve?.({
      ok: true,
      status: "choice_selected",
      domain: "choice",
      selectedId: match.id,
      selectedLabel: match.label,
      note: `L'utilisateur a choisi : ${match.label}.`,
    });
    return { ok: true, selectedLabel: match.label };
  }

  confirmPushApproval(approvalId: string): boolean {
    const entry = this.pending.get(approvalId);
    if (!entry) return false;
    clearTimeout(entry.timer);
    this.pending.delete(approvalId);
    const { domain } = entry.publicView;

    this.broadcast({
      type: "vault:approval_resolved",
      approvalId,
      status: "approved",
      domain,
    });
    entry.resolve?.({
      ok: true,
      status: "push_confirmed",
      domain,
      fieldsFilled: ["2fa_push"],
      submitted: true,
      note: "L'utilisateur a confirmé la validation push. Vérifie maintenant la page avec browser_snapshot.",
    });
    return true;
  }

  async markConnected(domainInput: string, urlInput?: string): Promise<BlindVaultToolResponse> {
    const clean = normalizeDomain(domainInput);
    const root = toRegistrableDomain(clean) || clean;
    if (!root) {
      return { ok: false, status: "injection_failed", domain: "", note: "Domaine invalide." };
    }
    let finalUrl = (urlInput || "").trim();
    if (!finalUrl) {
      const tab = await this.findTabOrRoot(clean).catch(() => null);
      finalUrl = tab?.url || `https://${root}/`;
    }
    this.db.upsertConnectedSite(root, finalUrl);
    this.broadcast({
      type: "connections:updated",
      sites: this.db.listConnectedSites(),
    });
    return {
      ok: true,
      status: "connected",
      domain: root,
      tabUrl: finalUrl,
      note: `${root} est maintenant enregistré comme connecté.`,
    };
  }

  async requestLogin(input: { domain: string; reason?: string }): Promise<BlindVaultToolResponse> {
    const domain = normalizeDomain(input.domain);
    if (!domain) {
      return { ok: false, status: "no_matching_tab", domain: "", note: "Domaine invalide." };
    }

    const tab = await this.findTab(this.cdpTarget, domain);
    if (!tab) {
      return {
        ok: false,
        status: "no_matching_tab",
        domain,
        note: `Aucun onglet Chrome ouvert sur ${domain}. Ouvre d'abord la page de connexion de ${domain} avec browser_navigate.`,
      };
    }

    const gpm = this.db.getGpmConfig();
    const gpmReady = gpm.enabled && gpm.googleConnected;

    // Zero-friction autonomous GPM mode when explicitly authorized by user
    if (gpmReady && gpm.autoApproveLogins) {
      try {
        const res = await this.gpmAutofillCdp(this.cdpTarget, domain);
        if (res.ok) {
          return {
            ok: true,
            status: "injected_and_submitted",
            domain,
            fieldsFilled: res.fieldsFilled,
            submitted: res.submitted,
            note: res.note || "Connexion remplie en direct via Google Password Manager.",
          };
        }
      } catch {
        // Fall through to mobile approval modal
      }
    }

    return await this.enqueueInteractiveApproval({
      kind: "login",
      domain,
      tabUrl: tab.url,
      reason: input.reason?.trim() || `Connexion demandée sur ${domain}`,
      suggestedEmail: null,
      gpmEnabled: gpmReady,
      pushTitle: `Dot · Connexion à ${domain}`,
    });
  }

  async requestSignup(input: {
    domain: string;
    email?: string;
    reason?: string;
  }): Promise<BlindVaultToolResponse> {
    const domain = normalizeDomain(input.domain);
    if (!domain) {
      return { ok: false, status: "no_matching_tab", domain: "", note: "Domaine invalide." };
    }

    const gpm = this.db.getGpmConfig();
    if (!gpm.allowAccountCreation) {
      return {
        ok: false,
        status: "disabled",
        domain,
        note: "La création de comptes via Google Password Manager est désactivée dans les réglages de l'extension.",
      };
    }

    const tab = await this.findTab(this.cdpTarget, domain);
    if (!tab) {
      return {
        ok: false,
        status: "no_matching_tab",
        domain,
        note: `Aucun onglet Chrome ouvert sur ${domain}. Ouvre d'abord la page d'inscription de ${domain}.`,
      };
    }

    return await this.enqueueInteractiveApproval({
      kind: "signup",
      domain,
      tabUrl: tab.url,
      reason:
        input.reason?.trim() ||
        `Création d'un compte sur ${domain} (mot de passe fort enregistré directement dans Google Password Manager)`,
      suggestedEmail: input.email?.trim() || null,
      gpmEnabled: gpm.enabled && gpm.googleConnected,
      pushTitle: `Dot · Créer un compte sur ${domain}`,
    });
  }

  private enqueueInteractiveApproval(input: {
    kind: ApprovalKind;
    domain: string;
    tabUrl: string;
    title?: string | null;
    reason: string;
    promptHint?: string | null;
    matchCode?: string | null;
    digits?: number | null;
    choices?: ChoiceOption[] | null;
    previewFields?: PreviewField[] | null;
    secondaryLabel?: string | null;
    allowCancel?: boolean;
    suggestedEmail: string | null;
    gpmEnabled: boolean;
    pushTitle: string;
    submit?: boolean;
  }): Promise<BlindVaultToolResponse> {
    const id = crypto.randomUUID();
    const keyPair = createEphemeralKeyPair();
    const now = Date.now();
    const publicView: PublicVaultApproval = {
      id,
      kind: input.kind,
      domain: input.domain,
      tabUrl: input.tabUrl,
      title: input.title ?? null,
      reason: input.reason,
      promptHint: input.promptHint ?? null,
      matchCode: input.matchCode ?? null,
      digits: input.digits ?? null,
      choices: input.choices ?? null,
      previewFields: input.previewFields ?? null,
      secondaryLabel: input.secondaryLabel ?? null,
      allowCancel: input.allowCancel ?? true,
      suggestedEmail: input.suggestedEmail,
      gpmEnabled: input.gpmEnabled,
      hubPublicKeySpkiB64: keyPair.publicKeySpkiB64,
      hubPublicKeyRawB64: keyPair.publicKeyRawB64,
      createdAt: now,
      expiresAt: now + this.approvalTtlMs,
    };

    return new Promise<BlindVaultToolResponse>((resolve) => {
      const timer = setTimeout(() => {
        const entry = this.pending.get(id);
        if (!entry) return;
        this.pending.delete(id);
        this.broadcast({
          type: "vault:approval_resolved",
          approvalId: id,
          status: "expired",
          domain: input.domain,
        });
        resolve({
          ok: false,
          status: "expired",
          domain: input.domain,
          note: "La demande d'approbation biométrique a expiré sur le téléphone.",
        });
      }, this.approvalTtlMs);

      this.pending.set(id, {
        publicView,
        privateKeyPem: keyPair.privateKeyPem,
        timer,
        submit: input.submit,
        resolve,
      });

      this.broadcast({
        type: "vault:approval_request",
        approval: publicView,
      });

      const deepLink = `ruzu://approval/${id}`;
      void sendPushNotification(this.db, {
        title: input.pushTitle,
        body: publicView.reason,
        type: "vault_approval",
        channel: "sentinel",
        deepLink,
        approvalId: id,
        data: {
          type: "vault_approval",
          channel: "sentinel",
          deepLink,
          approvalId: id,
          domain: input.domain,
          kind: input.kind,
        },
      });

      this.onApprovalRequested?.(publicView);
    });
  }

  /**
   * 1-tap biometric approval using live Google Password Manager inside VM Chrome:
   * - For `login`: triggers Chrome's native synced GPM autofill (zero duplicates).
   *   If Chrome has no saved credential for that site yet, keeps the approval alive so the
   *   mobile user can seamlessly fill via the native mobile auth form!
   * - For `signup`: generates a 24-char cryptographically random password strictly in RAM,
   *   injects email + generated password via CDP, submits so Chrome saves directly to GPM,
   *   zeroes RAM, and returns a blind response to the LLM.
   */
  async approveWithGpm(
    approvalId: string,
    opts: { email?: string } = {}
  ): Promise<{ ok: boolean; needsMobileAuth?: boolean; result?: BlindInjectionResult; error?: string }> {
    const entry = this.pending.get(approvalId);
    if (!entry) {
      return { ok: false, error: "Demande expirée ou déjà consommée" };
    }
    const { domain, kind } = entry.publicView;

    if (kind === "signup") {
      clearTimeout(entry.timer);
      this.pending.delete(approvalId);
      const email = (opts.email || entry.publicView.suggestedEmail || "").trim();
      if (!email) {
        entry.resolve?.({
          ok: false,
          status: "injection_failed",
          domain,
          note: "Adresse email requise pour créer le compte.",
        });
        return { ok: false, error: "Adresse email requise" };
      }

      let generatedPassword = generateStrongPassword(24);
      try {
        const result = await this.signupCdp(this.cdpTarget, domain, {
          email,
          password: generatedPassword,
        });
        generatedPassword = "";
        this.broadcast({
          type: "vault:approval_resolved",
          approvalId,
          status: result.ok ? "approved" : "failed",
          domain,
        });
        entry.resolve?.({
          ok: result.ok,
          status: result.ok ? "account_created_and_submitted" : "injection_failed",
          domain,
          fieldsFilled: result.fieldsFilled,
          submitted: result.submitted,
          note:
            result.note ||
            "Compte créé avec un mot de passe fort généré hors-LLM et enregistré dans Google Password Manager.",
        });
        return { ok: result.ok, result };
      } catch (err) {
        generatedPassword = "";
        const message = err instanceof Error ? err.message : "Erreur CDP";
        this.broadcast({ type: "vault:approval_resolved", approvalId, status: "failed", domain });
        entry.resolve?.({
          ok: false,
          status: "injection_failed",
          domain,
          note: `Erreur création de compte : ${message}`,
        });
        return { ok: false, error: message };
      }
    }

    // Login via live Chrome Google Password Manager autofill
    try {
      const result = await this.gpmAutofillCdp(this.cdpTarget, domain);
      if (result.needsMobileAuth && !result.ok) {
        // Keep approval alive so user can immediately submit the native mobile auth form!
        return {
          ok: false,
          needsMobileAuth: true,
          result,
          error: result.note || "Aucun mot de passe trouvé dans Google Password Manager pour ce site.",
        };
      }
      clearTimeout(entry.timer);
      this.pending.delete(approvalId);
      this.broadcast({
        type: "vault:approval_resolved",
        approvalId,
        status: result.ok ? "approved" : "failed",
        domain,
      });
      entry.resolve?.({
        ok: result.ok,
        status: result.ok ? "injected_and_submitted" : "injection_failed",
        domain,
        fieldsFilled: result.fieldsFilled,
        submitted: result.submitted,
        note: result.note || "Connexion remplie en direct via Google Password Manager.",
      });
      return { ok: result.ok, result };
    } catch (err) {
      const message = err instanceof Error ? err.message : "Erreur GPM CDP";
      return { ok: false, needsMobileAuth: true, error: message };
    }
  }

  private reissueContinuationApproval(
    prev: PendingApprovalRecord,
    tabUrl: string
  ): PublicVaultApproval {
    const nextId = crypto.randomUUID();
    const keyPair = createEphemeralKeyPair();
    const now = Date.now();
    const publicView: PublicVaultApproval = {
      ...prev.publicView,
      id: nextId,
      tabUrl: tabUrl || prev.publicView.tabUrl,
      hubPublicKeySpkiB64: keyPair.publicKeySpkiB64,
      hubPublicKeyRawB64: keyPair.publicKeyRawB64,
      createdAt: now,
      expiresAt: now + this.approvalTtlMs,
    };
    const timer = setTimeout(() => {
      this.pending.delete(nextId);
      this.broadcast({
        type: "vault:approval_resolved",
        approvalId: nextId,
        status: "expired",
        domain: publicView.domain,
      });
      prev.resolve?.({
        ok: false,
        status: "expired",
        domain: publicView.domain,
        note: "La vérification 2FA a expiré sur le téléphone.",
      });
    }, this.approvalTtlMs);

    this.pending.set(nextId, {
      publicView,
      privateKeyPem: keyPair.privateKeyPem,
      timer,
      resolve: prev.resolve,
    });
    return publicView;
  }

  async checkPushApproval(approvalId: string): Promise<{
    ok: boolean;
    nextStep: PostLoginStep;
    promptHint?: string;
    error?: string;
  }> {
    const entry = this.pending.get(approvalId);
    if (!entry) {
      return { ok: false, nextStep: "error", error: "Demande expirée" };
    }
    const { domain } = entry.publicView;
    const state = await this.checkPostLoginCdp(this.cdpTarget, domain);
    if (state.nextStep === "done") {
      clearTimeout(entry.timer);
      this.pending.delete(approvalId);
      if (entry.publicView.kind !== "push") {
        const root = toRegistrableDomain(domain) || normalizeDomain(domain);
        if (root) {
          this.db.upsertConnectedSite(root, state.tabUrl || entry.publicView.tabUrl);
          this.broadcast({ type: "connections:updated", sites: this.db.listConnectedSites() });
        }
      }
      this.broadcast({
        type: "vault:approval_resolved",
        approvalId,
        status: "approved",
        domain,
      });
      entry.resolve?.({
        ok: true,
        status: entry.publicView.kind === "push" ? "push_confirmed" : "injected_and_submitted",
        domain,
        fieldsFilled: ["2fa_push"],
        submitted: true,
        tabUrl: state.tabUrl || entry.publicView.tabUrl,
        note: "Double authentification approuvée. Vérifie la page avec browser_snapshot.",
      });
      return { ok: true, nextStep: "done" };
    }
    return {
      ok: true,
      nextStep: state.nextStep,
      promptHint: state.promptHint,
    };
  }

  /**
   * Native mobile auth form submission (accesses ALL password managers on the phone via native Autofill)
   * sealed with one-shot ECDH-P256 + HKDF-SHA256 + AES-256-GCM.
   * Supports credentials, 2FA OTP codes (`mode: "otp"`), and encrypted session transfer (`mode: "session"`).
   */
  async fulfillApproval(
    approvalId: string,
    envelope: SealedVaultEnvelope
  ): Promise<{
    ok: boolean;
    nextStep?: PostLoginStep;
    promptHint?: string;
    nextApproval?: PublicVaultApproval;
    result?: BlindInjectionResult;
    error?: string;
  }> {
    const entry = this.pending.get(approvalId);
    if (!entry) {
      return { ok: false, error: "Demande expirée ou déjà consommée" };
    }
    clearTimeout(entry.timer);
    this.pending.delete(approvalId);

    const { domain, kind } = entry.publicView;
    let secret;
    try {
      secret = unsealVaultPayload({
        privateKeyPem: entry.privateKeyPem,
        approvalId,
        expectedDomain: domain,
        envelope,
      });
    } catch (err) {
      const message = err instanceof Error ? err.message : "Échec de déchiffrement E2E";
      this.broadcast({ type: "vault:approval_resolved", approvalId, status: "failed", domain });
      entry.resolve?.({
        ok: false,
        status: "injection_failed",
        domain,
        note: `Échec du tunnel sécurisé : ${message}`,
      });
      return { ok: false, error: message };
    }

    const wipeSecret = () => {
      secret.username = "";
      secret.password = "";
      secret.totpSecret = undefined;
      secret.otpCode = undefined;
      if (secret.cookies) {
        for (const c of secret.cookies) {
          c.value = "";
        }
        secret.cookies = [];
      }
      if (secret.localStorage) {
        for (const k of Object.keys(secret.localStorage)) {
          secret.localStorage[k] = "";
        }
        secret.localStorage = undefined;
      }
      if (secret.sessionStorage) {
        for (const k of Object.keys(secret.sessionStorage)) {
          secret.sessionStorage[k] = "";
        }
        secret.sessionStorage = undefined;
      }
    };

    try {
      // Agent-driven atomic credentials step (returns control immediately to the AI agent;
      // keeps password in volatile 90s RAM behind an opaque token if only username was visible)
      if (kind === "credentials") {
        const result = await this.injectAtomicCredentialsCdp(this.cdpTarget, domain, secret, {
          submit: entry.submit !== false,
        });
        const usernameOnlyWithPendingPwd =
          result.ok &&
          result.fieldsFilled.includes("username") &&
          !result.fieldsFilled.includes("password") &&
          Boolean(secret.password);

        let credentialToken: string | undefined;
        if (usernameOnlyWithPendingPwd) {
          credentialToken = crypto.randomUUID();
          const rootScope = toRegistrableDomain(domain) || domain;
          const pendingPwd = secret.password;
          const pwdTimer = setTimeout(() => {
            const rec = this.pendingPasswords.get(credentialToken!);
            if (rec) {
              rec.password = "";
              this.pendingPasswords.delete(credentialToken!);
            }
          }, this.passwordTokenTtlMs);
          this.pendingPasswords.set(credentialToken, {
            domain: rootScope,
            password: pendingPwd,
            timer: pwdTimer,
          });
        }
        wipeSecret();

        this.broadcast({
          type: "vault:approval_resolved",
          approvalId,
          status: result.ok ? "approved" : "failed",
          domain,
        });

        entry.resolve?.({
          ok: result.ok,
          status: usernameOnlyWithPendingPwd
            ? "username_injected_password_pending"
            : result.ok
              ? "injected_and_submitted"
              : "injection_failed",
          domain,
          fieldsFilled: result.fieldsFilled,
          submitted: result.submitted,
          passwordPending: usernameOnlyWithPendingPwd,
          credentialToken,
          tabUrl: result.tabUrl,
          note: usernameOnlyWithPendingPwd
            ? "Seul l'identifiant était visible sur cet écran et a été injecté. Observe la page (browser_snapshot), clique sur Suivant / ferme les bannières / choisis 'Try another way -> Enter your password' si besoin, puis appelle vault_inject_password avec ce credentialToken dès que le champ mot de passe est visible."
            : result.ok
              ? "Identifiants injectés à l'aveugle. Observe maintenant la page avec browser_snapshot pour vérifier si une 2FA, une étape supplémentaire ou la session connectée apparaît."
              : result.note || "Aucun champ de connexion visible sur la page active.",
        });

        return { ok: result.ok, nextStep: "done", result };
      }

      // Agent-driven atomic OTP step
      if (kind === "otp") {
        const otpVal = (secret.otpCode || "").trim();
        const result = await this.injectOtpAtomicCdp(this.cdpTarget, domain, otpVal, {
          submit: entry.submit !== false,
        });
        wipeSecret();

        this.broadcast({
          type: "vault:approval_resolved",
          approvalId,
          status: result.ok ? "approved" : "failed",
          domain,
        });

        entry.resolve?.({
          ok: result.ok,
          status: result.ok ? "otp_injected" : "injection_failed",
          domain,
          fieldsFilled: result.fieldsFilled,
          submitted: result.submitted,
          tabUrl: result.tabUrl,
          note: result.ok
            ? "Code 2FA injecté à l'aveugle. Observe la page avec browser_snapshot pour vérifier si la connexion a réussi."
            : result.note || "Champ de code 2FA introuvable.",
        });

        return { ok: result.ok, nextStep: "done", result };
      }

      const result =
        secret.mode === "otp" && secret.otpCode
          ? await this.injectOtpCdp(this.cdpTarget, domain, secret.otpCode)
          : secret.mode === "session"
            ? await this.injectSessionCdp(this.cdpTarget, domain, {
                sessionUrl: secret.sessionUrl,
                cookies: secret.cookies,
                localStorage: secret.localStorage,
                sessionStorage: secret.sessionStorage,
              })
            : kind === "signup"
              ? await this.signupCdp(this.cdpTarget, domain, {
                  email: secret.username,
                  password: secret.password,
                })
              : kind === "google_setup" && this.cleanSigninActive
                ? await this.typeCleanGoogleLogin(this.cdpTarget, {
                    username: secret.username,
                    password: secret.password,
                  })
                : await this.injectCdp(this.cdpTarget, domain, secret, entry.publicView.tabUrl);

      wipeSecret();

      const step: PostLoginStep = result.nextStep ?? (result.ok ? "done" : "error");
      if (step === "2fa_code" || step === "2fa_push" || step === "captcha" || (!result.ok && step === "error")) {
        // Keep the approval seamlessly alive in-place (fresh ephemeral keypair) so the native
        // mobile modal advances to 2FA or lets the user retry without ever dumping them to a browser!
        const nextApproval = this.reissueContinuationApproval(entry, result.tabUrl || entry.publicView.tabUrl);
        return {
          ok: step === "2fa_code" || step === "2fa_push",
          nextStep: step,
          promptHint: result.promptHint || result.note,
          nextApproval,
          result,
          error: step === "error" || step === "captcha" ? (result.promptHint || result.note) : undefined,
        };
      }

      if (result.ok && kind !== "google_setup") {
        const root = toRegistrableDomain(domain) || normalizeDomain(domain);
        if (root) {
          this.db.upsertConnectedSite(root, result.tabUrl || entry.publicView.tabUrl);
          this.broadcast({
            type: "connections:updated",
            sites: this.db.listConnectedSites(),
          });
        }
      }

      this.broadcast({
        type: "vault:approval_resolved",
        approvalId,
        status: result.ok ? "approved" : "failed",
        domain,
      });

      entry.resolve?.({
        ok: result.ok,
        status:
          result.ok
            ? kind === "signup"
              ? "account_created_and_submitted"
              : "injected_and_submitted"
            : "injection_failed",
        domain,
        fieldsFilled: result.fieldsFilled,
        submitted: result.submitted,
        note:
          result.note ||
          (result.ok
            ? "Session ou identifiants injectés de manière aveugle par le tunnel sécurisé."
            : "Impossible de détecter le formulaire sur la page active."),
      });

      return { ok: result.ok, nextStep: "done", result };
    } catch (err) {
      wipeSecret();
      const message = err instanceof Error ? err.message : "Erreur CDP";
      this.broadcast({ type: "vault:approval_resolved", approvalId, status: "failed", domain });
      entry.resolve?.({
        ok: false,
        status: "injection_failed",
        domain,
        note: `Erreur lors de l'injection aveugle : ${message}`,
      });
      return { ok: false, error: message };
    }
  }

  rejectApproval(approvalId: string, reason?: string): boolean {
    const entry = this.pending.get(approvalId);
    if (!entry) return false;
    clearTimeout(entry.timer);
    this.pending.delete(approvalId);
    const domain = entry.publicView.domain;

    this.broadcast({
      type: "vault:approval_resolved",
      approvalId,
      status: "rejected",
      domain,
    });
    entry.resolve?.({
      ok: false,
      status: "rejected",
      domain,
      note: reason?.trim() || "L'utilisateur a refusé l'opération depuis son téléphone.",
    });
    return true;
  }

  close(): void {
    for (const [id, entry] of this.pending.entries()) {
      clearTimeout(entry.timer);
      entry.resolve?.({
        ok: false,
        status: "expired",
        domain: entry.publicView.domain,
        note: "Serveur arrêté.",
      });
      this.pending.delete(id);
    }
    for (const [token, rec] of this.pendingPasswords.entries()) {
      clearTimeout(rec.timer);
      rec.password = "";
      this.pendingPasswords.delete(token);
    }
  }
}
