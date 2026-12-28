import { WebSocket } from "ws";
import {
  generateTotp,
  isDomainAllowed,
  isSameSiteDomain,
  normalizeDomain,
  toRegistrableDomain,
  type SessionCookieEntry,
  type VaultSecretPayload,
} from "./vault-crypto.js";

export interface MatchedBrowserTab {
  id: string;
  title: string;
  url: string;
  wsUrl: string;
}

export type PostLoginStep = "done" | "2fa_code" | "2fa_push" | "captcha" | "error";

export interface GpmDomainLookupResult {
  domain: string;
  hasEntry: boolean;
  count: number;
  usernames: string[];
  maskedUsernames: string[];
}

export interface BlindInjectionResult {
  ok: boolean;
  tabUrl: string;
  fieldsFilled: string[];
  submitted: boolean;
  hasPasswordField?: boolean;
  needsMobileAuth?: boolean;
  twoStep?: boolean;
  step1Submitted?: boolean;
  gpmHasEntry?: boolean;
  savedUsernames?: string[];
  nextStep?: PostLoginStep;
  promptHint?: string;
  note?: string;
}

export type CdpInjectorFn = (
  cdpTarget: string,
  approvedDomain: string,
  secret: VaultSecretPayload,
  fallbackUrl?: string
) => Promise<BlindInjectionResult>;

export type CdpAtomicCredentialsFn = (
  cdpTarget: string,
  approvedDomain: string,
  secret: VaultSecretPayload,
  opts?: { submit?: boolean }
) => Promise<BlindInjectionResult>;

export type CdpPasswordOnlyFn = (
  cdpTarget: string,
  approvedDomain: string,
  password: string,
  opts?: { submit?: boolean }
) => Promise<BlindInjectionResult>;

export type CdpOtpInjectorFn = (
  cdpTarget: string,
  approvedDomain: string,
  otpCode: string,
  opts?: { submit?: boolean }
) => Promise<BlindInjectionResult>;

export type CdpCheckPostLoginFn = (
  cdpTarget: string,
  approvedDomain: string
) => Promise<{ nextStep: PostLoginStep; tabUrl: string; promptHint?: string }>;

export type CdpGpmAutofillFn = (
  cdpTarget: string,
  approvedDomain: string,
  opts?: {
    preferredUsername?: string;
    lookupMetadata?: (cdpTarget: string, domain: string) => Promise<GpmDomainLookupResult>;
  }
) => Promise<BlindInjectionResult>;

export type GpmLookupFn = (
  cdpTarget: string,
  domain: string
) => Promise<GpmDomainLookupResult>;

export type CdpSignupFn = (
  cdpTarget: string,
  approvedDomain: string,
  input: { email: string; password: string }
) => Promise<BlindInjectionResult>;

export type CdpSessionInjectorFn = (
  cdpTarget: string,
  approvedDomain: string,
  session: {
    sessionUrl?: string;
    cookies?: SessionCookieEntry[];
    localStorage?: Record<string, string>;
    sessionStorage?: Record<string, string>;
  }
) => Promise<BlindInjectionResult>;

export type FindTabFn = (
  cdpTarget: string,
  approvedDomain: string
) => Promise<MatchedBrowserTab | null>;

export type OpenUrlFn = (
  cdpTarget: string,
  url: string
) => Promise<MatchedBrowserTab | null>;

function rewriteWsUrl(rawWsUrl: string, cdpTarget: string): string {
  const target = new URL(cdpTarget);
  const wsProto = target.protocol === "https:" ? "wss:" : "ws:";
  const parsed = new URL(rawWsUrl);
  return `${wsProto}//${target.host}${parsed.pathname}${parsed.search}`;
}

export async function findActiveBrowserTab(cdpTarget: string): Promise<MatchedBrowserTab | null> {
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), 3000);
  try {
    const res = await fetch(`${cdpTarget}/json/list`, { signal: controller.signal });
    if (!res.ok) return null;
    const list = (await res.json()) as Array<{
      id?: string;
      type?: string;
      title?: string;
      url?: string;
      webSocketDebuggerUrl?: string;
    }>;
    const page = list.find(
      (item) =>
        item.type === "page" &&
        typeof item.url === "string" &&
        /^https?:\/\//i.test(item.url) &&
        typeof item.webSocketDebuggerUrl === "string"
    );
    if (!page || !page.id || !page.url || !page.webSocketDebuggerUrl) return null;
    return {
      id: page.id,
      title: page.title || "",
      url: page.url,
      wsUrl: rewriteWsUrl(page.webSocketDebuggerUrl, cdpTarget),
    };
  } catch {
    return null;
  } finally {
    clearTimeout(timer);
  }
}

export async function findMatchingBrowserTab(
  cdpTarget: string,
  approvedDomain: string
): Promise<MatchedBrowserTab | null> {
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), 3000);
  try {
    const res = await fetch(`${cdpTarget}/json/list`, { signal: controller.signal });
    if (!res.ok) return null;
    const list = (await res.json()) as Array<{
      id?: string;
      type?: string;
      title?: string;
      url?: string;
      webSocketDebuggerUrl?: string;
    }>;
    const match = list.find(
      (item) =>
        item.type === "page" &&
        typeof item.url === "string" &&
        typeof item.webSocketDebuggerUrl === "string" &&
        isDomainAllowed(item.url, approvedDomain)
    );
    if (!match || !match.id || !match.url || !match.webSocketDebuggerUrl) {
      return null;
    }
    return {
      id: match.id,
      title: match.title || "",
      url: match.url,
      wsUrl: rewriteWsUrl(match.webSocketDebuggerUrl, cdpTarget),
    };
  } catch {
    return null;
  } finally {
    clearTimeout(timer);
  }
}

export async function openUrlInBrowser(
  cdpTarget: string,
  url: string
): Promise<MatchedBrowserTab | null> {
  try {
    const res = await fetch(`${cdpTarget}/json/new?${encodeURIComponent(url)}`, { method: "PUT" });
    if (!res.ok) return null;
    const created = (await res.json()) as {
      id?: string;
      title?: string;
      url?: string;
      webSocketDebuggerUrl?: string;
    };
    if (!created.id || !created.webSocketDebuggerUrl) return null;
    const targetHost = new URL(url).hostname.toLowerCase().replace(/^www\./, "");

    // Wait until Chrome finishes leaving about:blank and reaches the target domain
    let finalTab: MatchedBrowserTab = {
      id: created.id,
      title: created.title || "",
      url: created.url || url,
      wsUrl: rewriteWsUrl(created.webSocketDebuggerUrl, cdpTarget),
    };
    for (let attempt = 0; attempt < 30; attempt++) {
      const listRes = await fetch(`${cdpTarget}/json/list`).catch(() => null);
      if (listRes?.ok) {
        const list = (await listRes.json()) as Array<{
          id?: string;
          title?: string;
          url?: string;
          webSocketDebuggerUrl?: string;
        }>;
        const found = list.find((t) => t.id === created.id);
        if (found?.url && isDomainAllowed(found.url, targetHost)) {
          finalTab = {
            id: created.id,
            title: found.title || "",
            url: found.url,
            wsUrl: rewriteWsUrl(found.webSocketDebuggerUrl || created.webSocketDebuggerUrl, cdpTarget),
          };
          break;
        }
      }
      await sleep(300);
    }

    // Bring tab to foreground & wait briefly for interactive DOM inputs
    try {
      const cdp = await SimpleCdpSession.connect(finalTab.wsUrl, 4000);
      try {
        await cdp.send("Page.bringToFront");
        for (let i = 0; i < 15; i++) {
          const ready = await cdp.send("Runtime.evaluate", {
            expression:
              "window.location.href !== 'about:blank' && document.readyState !== 'loading' && document.querySelectorAll('input').length > 0",
            returnByValue: true,
          });
          if ((ready.result as { value?: unknown } | undefined)?.value === true) break;
          await sleep(250);
        }
      } finally {
        cdp.close();
      }
    } catch {
      // Non-fatal; injection step also polls for readiness
    }

    return finalTab;
  } catch {
    return null;
  }
}

class SimpleCdpSession {
  private nextId = 1;
  private pending = new Map<
    number,
    { resolve: (v: Record<string, unknown>) => void; reject: (e: Error) => void; timer: NodeJS.Timeout }
  >();

  private constructor(private ws: WebSocket) {
    ws.on("message", (buf) => {
      try {
        const msg = JSON.parse(buf.toString("utf8")) as {
          id?: number;
          result?: Record<string, unknown>;
          error?: { message?: string };
        };
        if (typeof msg.id !== "number") return;
        const entry = this.pending.get(msg.id);
        if (!entry) return;
        clearTimeout(entry.timer);
        this.pending.delete(msg.id);
        if (msg.error) {
          entry.reject(new Error(msg.error.message || "CDP error"));
        } else {
          entry.resolve(msg.result || {});
        }
      } catch {
        // Ignore non-JSON frames
      }
    });
  }

  static connect(wsUrl: string, timeoutMs = 6000): Promise<SimpleCdpSession> {
    return new Promise((resolve, reject) => {
      const ws = new WebSocket(wsUrl);
      const timer = setTimeout(() => {
        ws.terminate();
        reject(new Error("CDP WebSocket connect timeout"));
      }, timeoutMs);
      ws.once("open", () => {
        clearTimeout(timer);
        resolve(new SimpleCdpSession(ws));
      });
      ws.once("error", (err) => {
        clearTimeout(timer);
        reject(err);
      });
    });
  }

  send(method: string, params: Record<string, unknown> = {}, timeoutMs = 8000): Promise<Record<string, unknown>> {
    const id = this.nextId++;
    return new Promise((resolve, reject) => {
      const timer = setTimeout(() => {
        this.pending.delete(id);
        reject(new Error(`CDP timeout on ${method}`));
      }, timeoutMs);
      this.pending.set(id, { resolve, reject, timer });
      this.ws.send(JSON.stringify({ id, method, params }));
    });
  }

  close(): void {
    for (const [id, entry] of this.pending.entries()) {
      clearTimeout(entry.timer);
      entry.reject(new Error("CDP session closed"));
      this.pending.delete(id);
    }
    this.ws.close();
  }
}

const INJECT_FORM_FN = `function(usernameVal, passwordVal, otpVal, shouldSubmit) {
  function isVisible(el) {
    if (!el || el.disabled || el.readOnly) return false;
    const style = window.getComputedStyle(el);
    if (style.display === 'none' || style.visibility === 'hidden' || Number(style.opacity) === 0) return false;
    const r = el.getBoundingClientRect();
    return r.width > 0 && r.height > 0;
  }
  function collectInputs(root, out) {
    const nodes = root.querySelectorAll ? root.querySelectorAll('*') : [];
    for (const el of nodes) {
      if (el.tagName === 'INPUT' && isVisible(el)) out.push(el);
      if (el.shadowRoot) collectInputs(el.shadowRoot, out);
    }
    return out;
  }
  function setNativeValue(el, val) {
    el.focus();
    const proto = Object.getPrototypeOf(el);
    const desc = Object.getOwnPropertyDescriptor(proto, 'value')
      || Object.getOwnPropertyDescriptor(window.HTMLInputElement.prototype, 'value');
    if (desc && desc.set) {
      desc.set.call(el, val);
    } else {
      el.value = val;
    }
    el.dispatchEvent(new Event('input', { bubbles: true, cancelable: true }));
    el.dispatchEvent(new Event('change', { bubbles: true, cancelable: true }));
  }

  const allInputs = collectInputs(document, []);
  const activeEl = document.activeElement && document.activeElement.tagName === 'INPUT' && isVisible(document.activeElement)
    ? document.activeElement
    : null;
  let passwordInput = allInputs.find(el => (el.type || '').toLowerCase() === 'password');
  if (!passwordInput && passwordVal && !usernameVal && activeEl && ['password', 'text'].includes((activeEl.type || 'text').toLowerCase())) {
    passwordInput = activeEl;
  }
  const otpInput = allInputs.find(el => {
    const ac = (el.autocomplete || '').toLowerCase();
    const nm = ((el.name || '') + ' ' + (el.id || '') + ' ' + (el.placeholder || '')).toLowerCase();
    return ac === 'one-time-code' || /otp|totp|2fa|verification.?code|code.?auth/.test(nm);
  });
  const usernameInput = allInputs.find(el => {
    if (el === passwordInput || el === otpInput) return false;
    const t = (el.type || 'text').toLowerCase();
    if (!['text', 'email', 'tel'].includes(t)) return false;
    const ac = (el.autocomplete || '').toLowerCase();
    const meta = ((el.name || '') + ' ' + (el.id || '') + ' ' + (el.placeholder || '') + ' ' + (el.getAttribute('aria-label') || '')).toLowerCase();
    if (ac.includes('username') || ac.includes('email') || t === 'email') return true;
    return /user|login|email|mail|identifiant|account|phone|identifier/.test(meta);
  }) || (passwordInput ? allInputs.find(el => {
    const t = (el.type || 'text').toLowerCase();
    return el !== passwordInput && el !== otpInput && (t === 'text' || t === 'email');
  }) : (activeEl && activeEl !== passwordInput && activeEl !== otpInput && ['text', 'email', 'tel'].includes((activeEl.type || 'text').toLowerCase()) ? activeEl : null));

  const filled = [];
  if (usernameVal && usernameInput) {
    setNativeValue(usernameInput, usernameVal);
    filled.push('username');
  }
  if (passwordVal && passwordInput) {
    setNativeValue(passwordInput, passwordVal);
    filled.push('password');
  }
  if (otpVal && otpInput) {
    setNativeValue(otpInput, otpVal);
    filled.push('totp');
  }

  let submitted = false;
  if (shouldSubmit && filled.length > 0) {
    const anchor = passwordInput || otpInput || usernameInput;
    const form = anchor && anchor.form;
    const scope = form || document;
    const googleNextBtn = document.querySelector('#passwordNext button, #identifierNext button');
    const isExcludedBtn = (btn) => {
      const meta = (
        (btn.innerText || '') + ' ' +
        (btn.value || '') + ' ' +
        (btn.getAttribute('aria-label') || '') + ' ' +
        (btn.getAttribute('title') || '') + ' ' +
        (btn.className || '')
      ).toLowerCase();
      return /show|hide|afficher|masquer|toggle|visibility|reveal|eye|forgot|oubli|reset|clear|effacer|google|apple|github|microsoft|sso|cancel|annuler|back|retour/.test(meta);
    };
    const candidates = Array.from(scope.querySelectorAll('button, input[type="submit"], [role="button"]'))
      .filter(btn => isVisible(btn) && !isExcludedBtn(btn));
    // Prefer explicit labeled submit buttons FIRST (never click unlabeled icon-only buttons like password eye toggles!)
    const submitBtn = (googleNextBtn && isVisible(googleNextBtn))
      ? googleNextBtn
      : candidates.find(btn => {
          const txt = ((btn.innerText || btn.value || btn.getAttribute('aria-label') || '')).trim().toLowerCase();
          return txt.length > 0 && txt.length < 48 &&
            /sign in|log in|login|connex|se connecter|continuer|continue|suivant|next|submit|valider|confirm/.test(txt);
        }) || candidates.find(btn => {
          const t = (btn.type || '').toLowerCase();
          const txt = ((btn.innerText || btn.value || btn.getAttribute('aria-label') || '')).trim();
          return t === 'submit' && txt.length > 0;
        });
    if (submitBtn) {
      submitBtn.click();
      submitted = true;
    } else if (form) {
      if (typeof form.requestSubmit === 'function') {
        form.requestSubmit();
      } else {
        form.submit();
      }
      submitted = true;
    }
  }

  return {
    href: window.location.href,
    filled,
    submitted,
    hasPasswordField: Boolean(passwordInput),
    hasOtpField: Boolean(otpInput)
  };
}`;

const SIGNUP_FORM_FN = `function(emailVal, passwordVal) {
  function isVisible(el) {
    if (!el || el.disabled || el.readOnly) return false;
    const style = window.getComputedStyle(el);
    if (style.display === 'none' || style.visibility === 'hidden' || Number(style.opacity) === 0) return false;
    const r = el.getBoundingClientRect();
    return r.width > 0 && r.height > 0;
  }
  function setNativeValue(el, val) {
    el.focus();
    const proto = Object.getPrototypeOf(el);
    const desc = Object.getOwnPropertyDescriptor(proto, 'value')
      || Object.getOwnPropertyDescriptor(window.HTMLInputElement.prototype, 'value');
    if (desc && desc.set) {
      desc.set.call(el, val);
    } else {
      el.value = val;
    }
    el.dispatchEvent(new Event('input', { bubbles: true, cancelable: true }));
    el.dispatchEvent(new Event('change', { bubbles: true, cancelable: true }));
  }

  const allInputs = Array.from(document.querySelectorAll('input')).filter(isVisible);
  const passwordInputs = allInputs.filter(el => (el.type || '').toLowerCase() === 'password');
  const emailInput = allInputs.find(el => {
    const t = (el.type || 'text').toLowerCase();
    if (!['text', 'email', 'tel'].includes(t)) return false;
    const ac = (el.autocomplete || '').toLowerCase();
    const meta = ((el.name || '') + ' ' + (el.id || '') + ' ' + (el.placeholder || '') + ' ' + (el.getAttribute('aria-label') || '')).toLowerCase();
    return t === 'email' || ac.includes('email') || ac.includes('username') || /email|mail|user|login|identifiant/.test(meta);
  });

  const filled = [];
  if (emailVal && emailInput) {
    setNativeValue(emailInput, emailVal);
    filled.push('username');
  }
  if (passwordVal && passwordInputs.length > 0) {
    setNativeValue(passwordInputs[0], passwordVal);
    filled.push('new_password');
    if (passwordInputs.length > 1) {
      setNativeValue(passwordInputs[1], passwordVal);
      filled.push('confirm_password');
    }
  }

  let submitted = false;
  if (filled.length > 0) {
    const anchor = passwordInputs[0] || emailInput;
    const form = anchor && anchor.form;
    const scope = form || document;
    const candidates = Array.from(scope.querySelectorAll('button, input[type="submit"], [role="button"]'))
      .filter(btn => {
        if (!isVisible(btn)) return false;
        const meta = ((btn.innerText || '') + ' ' + (btn.getAttribute('aria-label') || '') + ' ' + (btn.getAttribute('title') || '')).toLowerCase();
        return !/show|hide|afficher|masquer|toggle|visibility|reveal|eye|google|apple|github|sso/.test(meta);
      });
    const submitBtn = candidates.find(btn => {
      const txt = ((btn.innerText || btn.value || btn.getAttribute('aria-label') || '')).trim().toLowerCase();
      return txt.length > 0 && txt.length < 48 &&
        /sign up|register|create|inscri|créer|continuer|continue|suivant|next|submit|valider/.test(txt);
    }) || candidates.find(btn => {
      const t = (btn.type || '').toLowerCase();
      const txt = ((btn.innerText || btn.value || btn.getAttribute('aria-label') || '')).trim();
      return t === 'submit' && txt.length > 0;
    });
    if (submitBtn) {
      submitBtn.click();
      submitted = true;
    } else if (form) {
      if (typeof form.requestSubmit === 'function') form.requestSubmit();
      else form.submit();
      submitted = true;
    }
  }

  return {
    href: window.location.href,
    filled,
    submitted
  };
}`;

const PROBE_AUTOFILL_FN = `function() {
  function isVisible(el) {
    if (!el || el.disabled || el.readOnly) return false;
    const style = window.getComputedStyle(el);
    if (style.display === 'none' || style.visibility === 'hidden' || Number(style.opacity) === 0) return false;
    const r = el.getBoundingClientRect();
    return r.width > 0 && r.height > 0;
  }
  const allInputs = Array.from(document.querySelectorAll('input')).filter(isVisible);
  const pwd = allInputs.find(el => (el.type || '').toLowerCase() === 'password');
  const usr = allInputs.find(el => {
    if (el === pwd) return false;
    const t = (el.type || 'text').toLowerCase();
    return t === 'email' || t === 'text' || t === 'tel';
  });
  const target = pwd || usr;
  const rect = target ? target.getBoundingClientRect() : null;
  const usrRect = usr ? usr.getBoundingClientRect() : null;
  const pwdRect = pwd ? pwd.getBoundingClientRect() : null;
  const pwdAutofilled = Boolean(pwd && (pwd.matches(':-webkit-autofill') || (pwd.value && pwd.value.length > 0)));
  const usrAutofilled = Boolean(usr && (usr.matches(':-webkit-autofill') || (usr.value && usr.value.length > 0)));
  return {
    href: window.location.href,
    hasForm: Boolean(target),
    hasUsernameField: Boolean(usr),
    hasPasswordField: Boolean(pwd),
    clickX: rect ? Math.round(rect.left + rect.width / 2) : 0,
    clickY: rect ? Math.round(rect.top + rect.height / 2) : 0,
    usrClickX: usrRect ? Math.round(usrRect.left + usrRect.width / 2) : 0,
    usrClickY: usrRect ? Math.round(usrRect.top + usrRect.height / 2) : 0,
    pwdClickX: pwdRect ? Math.round(pwdRect.left + pwdRect.width / 2) : 0,
    pwdClickY: pwdRect ? Math.round(pwdRect.top + pwdRect.height / 2) : 0,
    usrAutofilled,
    pwdAutofilled
  };
}`;

const FILL_USERNAME_ONLY_AND_SUBMIT_FN = `function(username) {
  function isVisible(el) {
    if (!el || el.disabled || el.readOnly) return false;
    const style = window.getComputedStyle(el);
    if (style.display === 'none' || style.visibility === 'hidden' || Number(style.opacity) === 0) return false;
    const r = el.getBoundingClientRect();
    return r.width > 0 && r.height > 0;
  }
  const allInputs = Array.from(document.querySelectorAll('input')).filter(isVisible);
  const pwd = allInputs.find(el => (el.type || '').toLowerCase() === 'password');
  const usr = allInputs.find(el => el !== pwd && ['email', 'text', 'tel'].includes((el.type || 'text').toLowerCase()));
  if (!usr || !username) {
    return { href: window.location.href, filled: false, submitted: false };
  }
  usr.focus();
  const proto = Object.getPrototypeOf(usr);
  const desc = Object.getOwnPropertyDescriptor(proto, 'value') || Object.getOwnPropertyDescriptor(HTMLInputElement.prototype, 'value');
  if (desc && typeof desc.set === 'function') {
    desc.set.call(usr, username);
  } else {
    usr.value = username;
  }
  usr.dispatchEvent(new Event('input', { bubbles: true }));
  usr.dispatchEvent(new Event('change', { bubbles: true }));

  const form = usr.form;
  const scope = form || document;
  const candidates = Array.from(scope.querySelectorAll('button, input[type="submit"], [role="button"]'))
    .filter(btn => {
      if (!isVisible(btn)) return false;
      const meta = ((btn.innerText || '') + ' ' + (btn.getAttribute('aria-label') || '') + ' ' + (btn.getAttribute('title') || '')).toLowerCase();
      return !/show|hide|afficher|masquer|toggle|visibility|reveal|eye|forgot|oubli|google|apple|github|sso|passkey|cl[eé]/.test(meta);
    });
  const submitBtn = candidates.find(btn => {
    const txt = ((btn.innerText || btn.value || btn.getAttribute('aria-label') || '')).trim().toLowerCase();
    return txt.length > 0 && txt.length < 48 &&
      /continuer|continue|suivant|next|sign in|log in|login|connex|se connecter|submit|valider/.test(txt);
  }) || candidates.find(btn => (btn.type || '').toLowerCase() === 'submit');

  let submitted = false;
  if (submitBtn) {
    submitBtn.click();
    submitted = true;
  } else if (form) {
    if (typeof form.requestSubmit === 'function') form.requestSubmit();
    else form.submit();
    submitted = true;
  }
  return { href: window.location.href, filled: true, submitted };
}`;

const SUBMIT_EXISTING_FORM_FN = `function() {
  function isVisible(el) {
    if (!el || el.disabled || el.readOnly) return false;
    const style = window.getComputedStyle(el);
    if (style.display === 'none' || style.visibility === 'hidden' || Number(style.opacity) === 0) return false;
    const r = el.getBoundingClientRect();
    return r.width > 0 && r.height > 0;
  }
  const allInputs = Array.from(document.querySelectorAll('input')).filter(isVisible);
  const pwd = allInputs.find(el => (el.type || '').toLowerCase() === 'password');
  const usr = allInputs.find(el => el !== pwd && ['email', 'text', 'tel'].includes((el.type || 'text').toLowerCase()));
  const filled = [];
  if (usr && (usr.matches(':-webkit-autofill') || usr.value.length > 0)) filled.push('username');
  if (pwd && (pwd.matches(':-webkit-autofill') || pwd.value.length > 0)) filled.push('password');
  let submitted = false;
  if (filled.includes('password') || (filled.includes('username') && !pwd)) {
    const anchor = pwd || usr;
    const form = anchor && anchor.form;
    const scope = form || document;
    const candidates = Array.from(scope.querySelectorAll('button, input[type="submit"], [role="button"]'))
      .filter(btn => {
        if (!isVisible(btn)) return false;
        const meta = ((btn.innerText || '') + ' ' + (btn.getAttribute('aria-label') || '') + ' ' + (btn.getAttribute('title') || '')).toLowerCase();
        return !/show|hide|afficher|masquer|toggle|visibility|reveal|eye|forgot|oubli|google|apple|github|sso/.test(meta);
      });
    const submitBtn = candidates.find(btn => {
      const txt = ((btn.innerText || btn.value || btn.getAttribute('aria-label') || '')).trim().toLowerCase();
      return txt.length > 0 && txt.length < 48 &&
        /sign in|log in|login|connex|se connecter|continuer|continue|suivant|next|submit|valider/.test(txt);
    }) || candidates.find(btn => (btn.type || '').toLowerCase() === 'submit' && ((btn.innerText || btn.value || '').trim().length > 0));
    if (submitBtn) {
      submitBtn.click();
      submitted = true;
    } else if (form) {
      if (typeof form.requestSubmit === 'function') form.requestSubmit();
      else form.submit();
      submitted = true;
    }
  }
  return { href: window.location.href, filled, submitted };
}`;

async function sleep(ms: number): Promise<void> {
  await new Promise((r) => setTimeout(r, ms));
}

async function verifyTabOrigin(
  cdp: SimpleCdpSession,
  approvedDomain: string,
  waitMs = 8000
): Promise<string> {
  const deadline = Date.now() + waitMs;
  let lastHref = "";
  while (Date.now() <= deadline) {
    const locRes = await cdp.send("Runtime.evaluate", {
      expression: "window.location.href",
      returnByValue: true,
    });
    lastHref = String((locRes.result as { value?: unknown } | undefined)?.value || "");
    if (isDomainAllowed(lastHref, approvedDomain)) {
      return lastHref;
    }
    if (lastHref && lastHref !== "about:blank") {
      break;
    }
    await sleep(250);
  }
  throw new Error(`La page active (${lastHref || "vide"}) ne correspond pas à ${approvedDomain}`);
}

export async function lookupGpmDomainMetadata(
  cdpTarget: string,
  domain: string
): Promise<GpmDomainLookupResult> {
  const cleanDomain = toRegistrableDomain(domain) || normalizeDomain(domain);
  const empty: GpmDomainLookupResult = {
    domain: cleanDomain,
    hasEntry: false,
    count: 0,
    usernames: [],
    maskedUsernames: [],
  };
  if (!cleanDomain) return empty;
  try {
    const base = cdpTarget.replace(/\/+$/, "");
    const res = await fetch(`${base}/dot-chrome-gpm-lookup?domain=${encodeURIComponent(cleanDomain)}`, {
      signal: AbortSignal.timeout(2500),
    });
    if (!res.ok) return empty;
    const data = (await res.json()) as Partial<GpmDomainLookupResult>;
    const usernames = Array.isArray(data.usernames)
      ? data.usernames.filter((u): u is string => typeof u === "string" && u.trim().length > 0)
      : [];
    const maskedUsernames = Array.isArray(data.maskedUsernames)
      ? data.maskedUsernames.filter((u): u is string => typeof u === "string" && u.trim().length > 0)
      : [];
    return {
      domain: typeof data.domain === "string" && data.domain ? data.domain : cleanDomain,
      hasEntry: Boolean(data.hasEntry ?? usernames.length > 0),
      count: typeof data.count === "number" ? data.count : usernames.length,
      usernames,
      maskedUsernames,
    };
  } catch {
    return empty;
  }
}

async function dispatchAutofillGesture(cdp: SimpleCdpSession, x: number, y: number): Promise<void> {
  if (!(x > 0 && y > 0)) return;
  await cdp.send("Input.dispatchMouseEvent", { type: "mousePressed", x, y, button: "left", clickCount: 1 });
  await cdp.send("Input.dispatchMouseEvent", { type: "mouseReleased", x, y, button: "left", clickCount: 1 });
  await sleep(350);
  await cdp.send("Input.dispatchKeyEvent", { type: "keyDown", key: "ArrowDown", code: "ArrowDown", windowsVirtualKeyCode: 40 });
  await cdp.send("Input.dispatchKeyEvent", { type: "keyUp", key: "ArrowDown", code: "ArrowDown", windowsVirtualKeyCode: 40 });
  await sleep(200);
  await cdp.send("Input.dispatchKeyEvent", { type: "keyDown", key: "Enter", code: "Enter", windowsVirtualKeyCode: 13 });
  await cdp.send("Input.dispatchKeyEvent", { type: "keyUp", key: "Enter", code: "Enter", windowsVirtualKeyCode: 13 });
  await sleep(450);
}

async function getDocumentObjectId(cdp: SimpleCdpSession): Promise<string> {
  const docRes = await cdp.send("Runtime.evaluate", { expression: "document", returnByValue: false });
  const docId = (docRes.result as { objectId?: string } | undefined)?.objectId;
  if (!docId) throw new Error("Document handle unavailable");
  return docId;
}

export async function triggerGpmAutofillViaCdp(
  cdpTarget: string,
  approvedDomain: string,
  opts?: {
    preferredUsername?: string;
    lookupMetadata?: GpmLookupFn;
  }
): Promise<BlindInjectionResult> {
  const tab = await findMatchingBrowserTab(cdpTarget, approvedDomain);
  if (!tab) {
    return {
      ok: false,
      tabUrl: "",
      fieldsFilled: [],
      submitted: false,
      note: `Aucun onglet actif correspondant à ${approvedDomain}.`,
    };
  }

  const lookupFn = opts?.lookupMetadata ?? lookupGpmDomainMetadata;
  const gpmMeta = await lookupFn(cdpTarget, approvedDomain).catch(
    (): GpmDomainLookupResult => ({
      domain: toRegistrableDomain(approvedDomain) || normalizeDomain(approvedDomain),
      hasEntry: false,
      count: 0,
      usernames: [],
      maskedUsernames: [],
    })
  );

  const cdp = await SimpleCdpSession.connect(tab.wsUrl);
  try {
    await cdp.send("Runtime.enable");
    const currentHref = await verifyTabOrigin(cdp, approvedDomain);

    let docId = await getDocumentObjectId(cdp);
    const probeOnce = async () => {
      docId = await getDocumentObjectId(cdp);
      const probeRes = await cdp.send("Runtime.callFunctionOn", {
        objectId: docId,
        functionDeclaration: PROBE_AUTOFILL_FN,
        returnByValue: true,
      });
      return (probeRes.result as { value?: Record<string, unknown> } | undefined)?.value || {};
    };

    const probe = await probeOnce();
    if (!probe.hasForm) {
      return {
        ok: false,
        tabUrl: currentHref,
        fieldsFilled: [],
        submitted: false,
        needsMobileAuth: true,
        gpmHasEntry: gpmMeta.hasEntry,
        savedUsernames: gpmMeta.usernames,
        note: "Aucun champ de connexion visible sur la page active.",
      };
    }

    // ---- 2-Step Login Flow (Step 1 has email/username ONLY, no password field yet: Amazon, Google, Microsoft...) ----
    if (probe.hasUsernameField && !probe.hasPasswordField) {
      let step1Submitted = false;

      // 1a. Try native Chrome GPM gesture on the Step-1 username field first
      if (!probe.usrAutofilled) {
        await dispatchAutofillGesture(cdp, Number(probe.usrClickX || probe.clickX), Number(probe.usrClickY || probe.clickY));
      }

      const afterGesture = await probeOnce();
      if (afterGesture.usrAutofilled) {
        await verifyTabOrigin(cdp, approvedDomain);
        const sub1 = await cdp.send("Runtime.callFunctionOn", {
          objectId: docId,
          functionDeclaration: SUBMIT_EXISTING_FORM_FN,
          returnByValue: true,
        });
        const sub1Val = (sub1.result as { value?: Record<string, unknown> } | undefined)?.value || {};
        step1Submitted = Boolean(sub1Val.submitted);
      } else {
        // 1b. Chrome GPM didn't pop on a passwordless Step-1 screen -> use non-secret saved username from Login Data
        const candidateUsername = (opts?.preferredUsername || gpmMeta.usernames[0] || "").trim();
        if (candidateUsername) {
          await verifyTabOrigin(cdp, approvedDomain);
          const fillRes = await cdp.send("Runtime.callFunctionOn", {
            objectId: docId,
            functionDeclaration: FILL_USERNAME_ONLY_AND_SUBMIT_FN,
            arguments: [{ value: candidateUsername }],
            returnByValue: true,
          });
          const fillVal = (fillRes.result as { value?: Record<string, unknown> } | undefined)?.value || {};
          step1Submitted = Boolean(fillVal.filled && fillVal.submitted);
        }
      }

      if (!step1Submitted) {
        return {
          ok: false,
          tabUrl: String(afterGesture.href || currentHref),
          fieldsFilled: [],
          submitted: false,
          hasPasswordField: false,
          needsMobileAuth: true,
          step1Submitted: false,
          gpmHasEntry: gpmMeta.hasEntry,
          savedUsernames: gpmMeta.usernames,
          note: gpmMeta.hasEntry
            ? `Écran étape 1 (identifiant seul) non soumis automatiquement. Identifiant enregistré dans GPM : ${gpmMeta.usernames[0]}.`
            : "Écran étape 1 (identifiant seul) sans fiche Google Password Manager détectée pour ce domaine.",
        };
      }

      // 2. Poll up to 5.5s for Step 2 (password field) to render after Step 1 navigation
      let step2Probe: Record<string, unknown> = {};
      const step2Deadline = Date.now() + 5500;
      await sleep(700);
      while (Date.now() <= step2Deadline) {
        try {
          await verifyTabOrigin(cdp, approvedDomain, 1500);
          step2Probe = await probeOnce();
          if (step2Probe.hasPasswordField) {
            break;
          }
        } catch {
          // Page may still be navigating between Step 1 and Step 2
        }
        await sleep(350);
      }

      if (!step2Probe.hasPasswordField) {
        return {
          ok: false,
          tabUrl: String(step2Probe.href || currentHref),
          fieldsFilled: ["username"],
          submitted: false,
          hasPasswordField: false,
          step1Submitted: true,
          needsMobileAuth: true,
          gpmHasEntry: gpmMeta.hasEntry,
          savedUsernames: gpmMeta.usernames,
          note: "Étape 1 (identifiant) soumise, mais aucun champ mot de passe n'est encore apparu (vérifie la page : Passkey, CAPTCHA ou étape intermédiaire).",
        };
      }

      // 3. Give Chrome GPM a brief moment to auto-populate the Step-2 password field, then trigger gesture if needed
      if (!step2Probe.pwdAutofilled) {
        await sleep(500);
        step2Probe = await probeOnce();
      }
      if (!step2Probe.pwdAutofilled) {
        await dispatchAutofillGesture(
          cdp,
          Number(step2Probe.pwdClickX || step2Probe.clickX),
          Number(step2Probe.pwdClickY || step2Probe.clickY)
        );
      }

      await verifyTabOrigin(cdp, approvedDomain);
      docId = await getDocumentObjectId(cdp);
      const submit2Res = await cdp.send("Runtime.callFunctionOn", {
        objectId: docId,
        functionDeclaration: SUBMIT_EXISTING_FORM_FN,
        returnByValue: true,
      });
      const out2 = (submit2Res.result as { value?: Record<string, unknown> } | undefined)?.value || {};
      const filled2 = Array.isArray(out2.filled) ? (out2.filled as string[]) : [];
      const submitted2 = Boolean(out2.submitted);

      if (!filled2.includes("password")) {
        return {
          ok: false,
          tabUrl: String(out2.href || step2Probe.href || currentHref),
          fieldsFilled: ["username"],
          submitted: false,
          hasPasswordField: true,
          step1Submitted: true,
          needsMobileAuth: true,
          gpmHasEntry: gpmMeta.hasEntry,
          savedUsernames: gpmMeta.usernames,
          note: "Étape 1 soumise mais Chrome Google Password Manager n'a pas pré-rempli le mot de passe sur l'étape 2.",
        };
      }

      return {
        ok: true,
        tabUrl: String(out2.href || step2Probe.href || currentHref),
        fieldsFilled: ["username", "password"],
        submitted: submitted2,
        hasPasswordField: true,
        twoStep: true,
        step1Submitted: true,
        gpmHasEntry: true,
        savedUsernames: gpmMeta.usernames,
        note: "Connexion en 2 étapes complétée automatiquement via Google Password Manager (identifiant étape 1 + mot de passe étape 2 soumis sans exposition au modèle).",
      };
    }

    // ---- 1-Step Login Flow (or already on Step 2 with visible password field) ----
    if (!probe.pwdAutofilled) {
      await dispatchAutofillGesture(
        cdp,
        Number(probe.pwdClickX || probe.clickX),
        Number(probe.pwdClickY || probe.clickY)
      );
    }

    await verifyTabOrigin(cdp, approvedDomain);
    docId = await getDocumentObjectId(cdp);
    const submitRes = await cdp.send("Runtime.callFunctionOn", {
      objectId: docId,
      functionDeclaration: SUBMIT_EXISTING_FORM_FN,
      returnByValue: true,
    });
    const out = (submitRes.result as { value?: Record<string, unknown> } | undefined)?.value || {};
    const filled = Array.isArray(out.filled) ? (out.filled as string[]) : [];
    const submitted = Boolean(out.submitted);

    if (filled.length === 0) {
      return {
        ok: false,
        tabUrl: String(out.href || currentHref),
        fieldsFilled: [],
        submitted: false,
        hasPasswordField: Boolean(probe.hasPasswordField),
        needsMobileAuth: true,
        gpmHasEntry: gpmMeta.hasEntry,
        savedUsernames: gpmMeta.usernames,
        note: "Aucun identifiant Google Password Manager trouvé automatiquement pour ce site. Utilise le formulaire natif du téléphone pour te connecter (Chrome proposera ensuite de l'enregistrer dans Google Password Manager).",
      };
    }

    return {
      ok: true,
      tabUrl: String(out.href || currentHref),
      fieldsFilled: filled,
      submitted,
      hasPasswordField: Boolean(probe.hasPasswordField),
      gpmHasEntry: true,
      savedUsernames: gpmMeta.usernames,
      note: "Identifiants remplis en direct par Google Password Manager dans Chrome sans exposition au modèle.",
    };
  } finally {
    cdp.close();
  }
}

export async function createAccountViaCdp(
  cdpTarget: string,
  approvedDomain: string,
  input: { email: string; password: string }
): Promise<BlindInjectionResult> {
  const tab = await findMatchingBrowserTab(cdpTarget, approvedDomain);
  if (!tab) {
    return {
      ok: false,
      tabUrl: "",
      fieldsFilled: [],
      submitted: false,
      note: `Aucun onglet actif correspondant au domaine approuvé (${approvedDomain}).`,
    };
  }

  const cdp = await SimpleCdpSession.connect(tab.wsUrl);
  try {
    await cdp.send("Runtime.enable");
    const currentHref = await verifyTabOrigin(cdp, approvedDomain);

    const docRes = await cdp.send("Runtime.evaluate", { expression: "document", returnByValue: false });
    const objectId = (docRes.result as { objectId?: string } | undefined)?.objectId;
    if (!objectId) throw new Error("Document handle unavailable");

    const callRes = await cdp.send("Runtime.callFunctionOn", {
      objectId,
      functionDeclaration: SIGNUP_FORM_FN,
      arguments: [{ value: input.email }, { value: input.password }],
      returnByValue: true,
    });
    const val = (callRes.result as { value?: Record<string, unknown> } | undefined)?.value || {};
    const filled = Array.isArray(val.filled) ? (val.filled as string[]) : [];
    let submitted = Boolean(val.submitted);

    if (filled.length > 0 && !submitted) {
      await cdp.send("Input.dispatchKeyEvent", { type: "keyDown", key: "Enter", code: "Enter", windowsVirtualKeyCode: 13 });
      await cdp.send("Input.dispatchKeyEvent", { type: "keyUp", key: "Enter", code: "Enter", windowsVirtualKeyCode: 13 });
      submitted = true;
    }

    return {
      ok: filled.length > 0,
      tabUrl: String(val.href || currentHref),
      fieldsFilled: filled,
      submitted,
      note:
        filled.length > 0
          ? "Compte créé avec un mot de passe fort généré hors-LLM et soumis à Chrome (enregistrement direct dans Google Password Manager)."
          : "Aucun champ d'inscription visible détecté sur la page active.",
    };
  } finally {
    cdp.close();
  }
}

const INSPECT_POST_LOGIN_FN = `function() {
  function isVisible(el) {
    if (!el || el.disabled) return false;
    const style = window.getComputedStyle(el);
    if (style.display === 'none' || style.visibility === 'hidden' || Number(style.opacity) === 0) return false;
    const r = el.getBoundingClientRect();
    return r.width > 0 && r.height > 0;
  }

  const href = window.location.href || '';
  const lowerHref = href.toLowerCase();
  const bodyText = (document.body ? document.body.innerText : '').slice(0, 5000);
  const lowerText = bodyText.toLowerCase();

  // 0. Explicit rejection / security block (never falsely report "done"!)
  if (
    /\/signin\/rejected|\/rejected\b/.test(lowerHref) ||
    /couldn['’]t sign you in|impossible de vous connecter|browser or app may not be secure|navigateur ou cette application n['’]est peut-être pas sécurisé|didn['’]t provide enough info/.test(lowerText)
  ) {
    return {
      nextStep: 'error',
      href,
      promptHint: 'Connexion refusée par la sécurité du site (ex. Google bloque les logins automatisés dans un navigateur distant — utilise OAuth pour Google).',
    };
  }

  // 1. Check for CAPTCHA blockers
  const hasCaptchaFrame = Array.from(document.querySelectorAll('iframe')).some(f => {
    const src = (f.src || '').toLowerCase();
    return isVisible(f) && /recaptcha|hcaptcha|turnstile|arkoselabs|funcaptcha|captcha/.test(src);
  });
  const hasCaptchaText = /captcha|je ne suis pas un robot|i'm not a robot|puzzle|verify you are human/.test(lowerText);
  if (hasCaptchaFrame || hasCaptchaText) {
    return { nextStep: 'captcha', href, promptHint: 'Un CAPTCHA bloque la connexion.' };
  }

  const allInputs = Array.from(document.querySelectorAll('input')).filter(isVisible);
  const passwordInput = allInputs.find(el => (el.type || '').toLowerCase() === 'password');

  // 2. Check for visible OTP / 2FA code inputs (single box OR split 4-8 digit boxes)
  const digitBoxes = allInputs.filter(el => {
    const ml = Number(el.getAttribute('maxlength') || 0);
    const t = (el.type || 'text').toLowerCase();
    const im = (el.getAttribute('inputmode') || '').toLowerCase();
    return ml === 1 && (t === 'text' || t === 'tel' || t === 'number' || im === 'numeric');
  });
  const singleOtpInput = allInputs.find(el => {
    if (el === passwordInput) return false;
    const ac = (el.autocomplete || '').toLowerCase();
    const im = (el.getAttribute('inputmode') || '').toLowerCase();
    const t = (el.type || 'text').toLowerCase();
    const meta = ((el.name || '') + ' ' + (el.id || '') + ' ' + (el.placeholder || '') + ' ' + (el.getAttribute('aria-label') || '')).toLowerCase();
    if (ac === 'one-time-code') return true;
    if (/otp|totp|2fa|mfa|app_otp|verification.?code|security.?code|code.?de.?v|auth.?code|passcode/.test(meta)) return true;
    if ((im === 'numeric' || t === 'tel' || t === 'number') && /two-factor|2fa|vérification|verification|authenticator|sms|code à 6|6-digit|one-time/.test(lowerText)) return true;
    return false;
  });

  if (digitBoxes.length >= 4 || singleOtpInput) {
    const hint = /sms|téléphone|phone/.test(lowerText)
      ? 'Saisis le code reçu par SMS.'
      : /email|e-mail|courriel/.test(lowerText)
        ? 'Saisis le code reçu par email.'
        : 'Saisis le code de vérification (2FA).';
    return { nextStep: '2fa_code', href, promptHint: hint };
  }

  // 3. Check for Passkey / FIDO2 prompt that cannot be fulfilled inside headless Docker
  const looksLikePasskey =
    !passwordInput &&
    (
      /\/challenge\/pk\b|webauthn|passkey/.test(lowerHref) ||
      /use your passkey|utiliser votre clé d['’]accès|utiliser une clé d['’]accès|confirm it['’]s really you|vérifier qu['’]il s['’]agit bien de vous|choose how you want to sign in|choisissez comment vous connecter/.test(lowerText)
    );
  if (looksLikePasskey) {
    return {
      nextStep: 'captcha',
      href,
      promptHint: 'Ce site demande une clé d’accès (Passkey) ou un choix de méthode de vérification.',
    };
  }

  // 4. Check for push / device approval 2FA challenge (no password or OTP field visible)
  const looksLikePush =
    !passwordInput &&
    (
      /two-factor|two_factor|2fa|mfa|challenge|verify|approve|consent/.test(lowerHref) ||
      /approuvez|approve this sign|check your phone|vérifiez votre téléphone|notification|oui, c'est moi|yes, it's me|github mobile|authenticator app|demande de connexion/.test(lowerText)
    );
  if (looksLikePush) {
    const matchDigits = bodyText.match(/\\b(\\d{2})\\b/);
    const hint = matchDigits
      ? 'Valide la notification sur ton téléphone (code : ' + matchDigits[1] + ').'
      : 'Valide la demande de connexion sur ton téléphone.';
    return { nextStep: '2fa_push', href, promptHint: hint };
  }

  // 5. Still on password screen with error banner?
  if (passwordInput) {
    const BENIGN_HEADING_RE = /^(bienvenue|welcome|connexion|sign in|se connecter|vérification|verify|suivant|next|continuer|continue|create account|créer un compte)\b/i;
    const ERROR_SIGNAL_RE = /incorrect|invalide|invalid|wrong|error|erreur|impossible|échec|try again|réessay|couldn['’]t|introuvable|expired|expiré|blocked|bloqué|required|requis|manquant|missing|denied|refus|ne correspond pas|doesn['’]t match|trop de tentatives|too many attempts/i;
    const strictErrEl = Array.from(document.querySelectorAll('[role="alert"], .error, .alert-danger, .flash-error, [aria-invalid="true"]'))
      .filter(isVisible)
      .map(e => (e.innerText || '').trim())
      .find(t => t.length > 0 && t.length < 220 && !BENIGN_HEADING_RE.test(t));
    const liveErrEl = !strictErrEl
      ? Array.from(document.querySelectorAll('[aria-live="assertive"]'))
          .filter(isVisible)
          .map(e => (e.innerText || '').trim())
          .find(t => t.length > 0 && t.length < 220 && !BENIGN_HEADING_RE.test(t) && ERROR_SIGNAL_RE.test(t))
      : null;
    const errEl = strictErrEl || liveErrEl;
    if (errEl || /incorrect|invalid|wrong password|mot de passe incorrect|identifiants invalides|échec/.test(lowerText)) {
      return { nextStep: 'error', href, promptHint: errEl || 'Identifiant ou mot de passe refusé par le site.' };
    }
  }

  return { nextStep: 'done', href, promptHint: '' };
}`;

const INJECT_OTP_FN = `function(otpVal, shouldSubmit) {
  function isInteractable(el, allowZeroOpacity) {
    if (!el || el.disabled || el.readOnly) return false;
    const style = window.getComputedStyle(el);
    if (style.display === 'none' || style.visibility === 'hidden') return false;
    if (!allowZeroOpacity && Number(style.opacity) === 0) return false;
    const r = el.getBoundingClientRect();
    return r.width > 0 && r.height > 0;
  }
  function isOtpLike(el) {
    if (!el || el.tagName !== 'INPUT') return false;
    const t = (el.type || 'text').toLowerCase();
    if (t === 'password' || t === 'hidden' || t === 'checkbox' || t === 'radio') return false;
    const ac = (el.autocomplete || '').toLowerCase();
    const im = (el.getAttribute('inputmode') || '').toLowerCase();
    const ml = Number(el.getAttribute('maxlength') || 0);
    const meta = ((el.name || '') + ' ' + (el.id || '') + ' ' + (el.placeholder || '') + ' ' + (el.getAttribute('aria-label') || '')).toLowerCase();
    return el === document.activeElement ||
      el.hasAttribute('data-input-otp') ||
      ac === 'one-time-code' ||
      /otp|totp|2fa|mfa|code|token|pin|passcode/.test(meta) ||
      (im === 'numeric' && ml >= 4 && ml <= 10);
  }
  function collectInputs(root, out) {
    const nodes = root.querySelectorAll ? root.querySelectorAll('*') : [];
    for (const el of nodes) {
      if (el.tagName === 'INPUT' && isInteractable(el, isOtpLike(el))) out.push(el);
      if (el.shadowRoot) collectInputs(el.shadowRoot, out);
    }
    return out;
  }
  function setNativeValue(el, val) {
    el.focus();
    const proto = Object.getPrototypeOf(el);
    const desc = Object.getOwnPropertyDescriptor(proto, 'value')
      || Object.getOwnPropertyDescriptor(window.HTMLInputElement.prototype, 'value');
    if (desc && desc.set) desc.set.call(el, val);
    else el.value = val;
    el.dispatchEvent(new Event('input', { bubbles: true, cancelable: true }));
    el.dispatchEvent(new Event('change', { bubbles: true, cancelable: true }));
  }

  const allInputs = collectInputs(document, []);
  const activeEl = document.activeElement && document.activeElement.tagName === 'INPUT' && isInteractable(document.activeElement, true)
    ? document.activeElement
    : null;
  const digitBoxes = allInputs.filter(el => {
    const ml = Number(el.getAttribute('maxlength') || 0);
    const t = (el.type || 'text').toLowerCase();
    const im = (el.getAttribute('inputmode') || '').toLowerCase();
    return ml === 1 && (t === 'text' || t === 'tel' || t === 'number' || im === 'numeric');
  });

  let filled = false;
  let needsCdpInsert = false;
  let anchor = null;

  if (digitBoxes.length >= 4) {
    const chars = String(otpVal).replace(/\\s+/g, '').split('');
    for (let i = 0; i < Math.min(digitBoxes.length, chars.length); i++) {
      setNativeValue(digitBoxes[i], chars[i]);
    }
    anchor = digitBoxes[Math.min(digitBoxes.length, chars.length) - 1] || digitBoxes[0];
    filled = chars.length > 0;
  } else {
    const otpInput =
      allInputs.find(el => el.hasAttribute('data-input-otp') || (el.autocomplete || '').toLowerCase() === 'one-time-code') ||
      (activeEl && !['password', 'hidden', 'checkbox', 'radio', 'email'].includes((activeEl.type || 'text').toLowerCase()) ? activeEl : null) ||
      allInputs.find(el => {
        const t = (el.type || 'text').toLowerCase();
        if (t === 'password' || t === 'hidden' || t === 'checkbox' || t === 'radio' || t === 'email') return false;
        const meta = ((el.name || '') + ' ' + (el.id || '') + ' ' + (el.placeholder || '') + ' ' + (el.getAttribute('aria-label') || '')).toLowerCase();
        return /otp|totp|2fa|mfa|code|token|pin|passcode/.test(meta);
      }) ||
      allInputs.find(el => ['text', 'tel', 'number'].includes((el.type || 'text').toLowerCase()));

    if (otpInput) {
      otpInput.focus();
      if (typeof otpInput.select === 'function') {
        try { otpInput.select(); } catch (_) {}
      }
      // Modern React input-otp (shadcn/ElevenLabs/Clerk) listens to native CDP Input.insertText
      if (otpInput.hasAttribute('data-input-otp') || Number(window.getComputedStyle(otpInput).opacity) === 0) {
        needsCdpInsert = true;
      } else {
        setNativeValue(otpInput, String(otpVal).trim());
      }
      anchor = otpInput;
      filled = true;
    }
  }

  let submitted = false;
  if (shouldSubmit && filled && !needsCdpInsert && anchor) {
    const form = anchor.form;
    const scope = form || document;
    const candidates = Array.from(scope.querySelectorAll('button, input[type="submit"], [role="button"]'))
      .filter(btn => isInteractable(btn, false));
    const submitBtn = candidates.find(btn => {
      const txt = ((btn.innerText || btn.value || btn.getAttribute('aria-label') || '')).trim().toLowerCase();
      return txt.length > 0 && txt.length < 48 &&
        /verify|vérif|confirm|valider|continuer|continue|submit|next|suivant|sign in|connex/.test(txt);
    }) || candidates.find(btn => (btn.type || '').toLowerCase() === 'submit' && ((btn.innerText || btn.value || '').trim().length > 0));
    if (submitBtn) {
      submitBtn.click();
      submitted = true;
    } else if (form) {
      if (typeof form.requestSubmit === 'function') form.requestSubmit();
      else form.submit();
      submitted = true;
    }
  }

  return { filled, needsCdpInsert, submitted, href: window.location.href };
}`;

const SUBMIT_OTP_AFTER_INSERT_FN = `function() {
  function isVisible(el) {
    if (!el || el.disabled) return false;
    const style = window.getComputedStyle(el);
    if (style.display === 'none' || style.visibility === 'hidden' || Number(style.opacity) === 0) return false;
    const r = el.getBoundingClientRect();
    return r.width > 0 && r.height > 0;
  }
  const candidates = Array.from(document.querySelectorAll('button, input[type="submit"], [role="button"]')).filter(isVisible);
  const submitBtn = candidates.find(btn => {
    const txt = ((btn.innerText || btn.value || btn.getAttribute('aria-label') || '')).trim().toLowerCase();
    return txt.length > 0 && txt.length < 48 &&
      /verify|vérif|confirm|valider|continuer|continue|submit|next|suivant/.test(txt);
  });
  if (submitBtn) {
    submitBtn.click();
    return { submitted: true, href: window.location.href };
  }
  return { submitted: false, href: window.location.href };
}`;

async function inspectPostLogin(cdp: SimpleCdpSession): Promise<{
  nextStep: PostLoginStep;
  href: string;
  promptHint: string;
}> {
  try {
    const docRes = await cdp.send("Runtime.evaluate", { expression: "document", returnByValue: false });
    const objectId = (docRes.result as { objectId?: string } | undefined)?.objectId;
    if (!objectId) return { nextStep: "done", href: "", promptHint: "" };
    const res = await cdp.send("Runtime.callFunctionOn", {
      objectId,
      functionDeclaration: INSPECT_POST_LOGIN_FN,
      returnByValue: true,
    });
    const val = (res.result as { value?: Record<string, unknown> } | undefined)?.value || {};
    const step = String(val.nextStep || "done") as PostLoginStep;
    return {
      nextStep: ["done", "2fa_code", "2fa_push", "captcha", "error"].includes(step) ? step : "done",
      href: String(val.href || ""),
      promptHint: String(val.promptHint || ""),
    };
  } catch {
    return { nextStep: "done", href: "", promptHint: "" };
  }
}

export async function injectCredentialsViaCdp(
  cdpTarget: string,
  approvedDomain: string,
  secret: VaultSecretPayload,
  fallbackUrl?: string
): Promise<BlindInjectionResult> {
  let tab = await findMatchingBrowserTab(cdpTarget, approvedDomain);
  if (!tab) {
    const rootDomain = toRegistrableDomain(approvedDomain);
    if (rootDomain && rootDomain !== approvedDomain) {
      tab = await findMatchingBrowserTab(cdpTarget, rootDomain);
    }
  }
  if (!tab && fallbackUrl && /^https?:\/\//i.test(fallbackUrl)) {
    tab = await openUrlInBrowser(cdpTarget, fallbackUrl);
  }
  if (!tab) {
    return {
      ok: false,
      tabUrl: "",
      fieldsFilled: [],
      submitted: false,
      nextStep: "error",
      note: `Aucun onglet actif correspondant au domaine approuvé (${approvedDomain}).`,
    };
  }

  const cdp = await SimpleCdpSession.connect(tab.wsUrl);
  try {
    await cdp.send("Runtime.enable");
    await cdp.send("Page.bringToFront").catch(() => undefined);

    const runStep = async (u: string, p: string, otp: string, submit: boolean) => {
      const currentHref = await verifyTabOrigin(cdp, approvedDomain);
      const docRes = await cdp.send("Runtime.evaluate", {
        expression: "document",
        returnByValue: false,
      });
      const objectId = (docRes.result as { objectId?: string } | undefined)?.objectId;
      if (!objectId) throw new Error("Document handle unavailable");

      const callRes = await cdp.send("Runtime.callFunctionOn", {
        objectId,
        functionDeclaration: INJECT_FORM_FN,
        arguments: [{ value: u }, { value: p }, { value: otp }, { value: submit }],
        returnByValue: true,
      });
      const val = (callRes.result as { value?: Record<string, unknown> } | undefined)?.value || {};
      return {
        href: String(val.href || currentHref),
        filled: Array.isArray(val.filled) ? (val.filled as string[]) : [],
        submitted: Boolean(val.submitted),
        hasPasswordField: Boolean(val.hasPasswordField),
        hasOtpField: Boolean(val.hasOtpField),
      };
    };

    const totpCode = secret.totpSecret ? generateTotp(secret.totpSecret) : "";
    const step1 = await runStep(secret.username, secret.password, totpCode, true);
    const allFilled = new Set<string>(step1.filled);
    let submitted = step1.submitted;
    let finalHref = step1.href;

const SWITCH_PASSKEY_TO_PASSWORD_FN = `function() {
  function isVisible(el) {
    if (!el || el.disabled) return false;
    const style = window.getComputedStyle(el);
    if (style.display === 'none' || style.visibility === 'hidden' || Number(style.opacity) === 0) return false;
    const r = el.getBoundingClientRect();
    return r.width > 0 && r.height > 0;
  }
  const hasPwd = Array.from(document.querySelectorAll('input[type="password"]')).some(isVisible);
  if (hasPwd) return { action: 'already_password' };

  const clickables = Array.from(document.querySelectorAll('button, [role="button"], [role="link"], li[data-challengetype], div[data-challengetype], a'))
    .filter(isVisible);

  // 1. Direct "Enter your password" / "Saisissez votre mot de passe" option
  const pwdOption = clickables.find(el => {
    const txt = (el.innerText || el.getAttribute('aria-label') || '').trim().toLowerCase();
    return txt.length > 0 && txt.length < 90 &&
      /enter your password|saisissez votre mot de passe|use your password|sign in with a password|se connecter avec un mot de passe|utiliser votre mot de passe/.test(txt);
  });
  if (pwdOption) {
    pwdOption.click();
    return { action: 'clicked_password_option' };
  }

  // 2. Passkey screen -> click "Try another way" / "Essayer une autre méthode"
  const bodyLower = (document.body ? document.body.innerText : '').toLowerCase();
  if (/passkey|clé d['’]accès|confirm it['’]s really you|vérifier qu['’]il s['’]agit bien de vous/.test(bodyLower)) {
    const tryAnother = clickables.find(el => {
      const txt = (el.innerText || el.getAttribute('aria-label') || '').trim().toLowerCase();
      return txt.length > 0 && txt.length < 60 &&
        /try another way|essayer une autre méthode|other ways to sign in|autres options/.test(txt);
    });
    if (tryAnother) {
      tryAnother.click();
      return { action: 'clicked_try_another_way' };
    }
  }
  return { action: 'none' };
}`;

    // 2-step login flow (e.g. Google / Microsoft / Amazon / Passkey-first sites)
    if (allFilled.has("username") && !allFilled.has("password") && secret.password) {
      let switchedAttempts = 0;
      for (let attempt = 0; attempt < 16; attempt++) {
        await sleep(500);
        const step2 = await runStep("", secret.password, totpCode, true);
        finalHref = step2.href;
        for (const f of step2.filled) allFilled.add(f);
        if (step2.filled.includes("password")) {
          submitted = step2.submitted || submitted;
          break;
        }
        // If site stopped on Passkey prompt instead of password input, click "Try another way" -> "Enter your password"
        if (!step2.hasPasswordField && switchedAttempts < 3 && attempt >= 2) {
          const docRes = await cdp.send("Runtime.evaluate", { expression: "document", returnByValue: false }).catch(() => null);
          const objId = (docRes?.result as { objectId?: string } | undefined)?.objectId;
          if (objId) {
            const sw = await cdp.send("Runtime.callFunctionOn", {
              objectId: objId,
              functionDeclaration: SWITCH_PASSKEY_TO_PASSWORD_FN,
              returnByValue: true,
            }).catch(() => null);
            const act = String(((sw?.result as { value?: { action?: string } } | undefined)?.value?.action) || "none");
            if (act === "clicked_try_another_way" || act === "clicked_password_option") {
              switchedAttempts++;
              await sleep(700);
            }
          }
        }
      }
    }

    if (allFilled.size > 0 && !submitted) {
      await cdp.send("Input.dispatchKeyEvent", {
        type: "keyDown",
        key: "Enter",
        code: "Enter",
        windowsVirtualKeyCode: 13,
      });
      await cdp.send("Input.dispatchKeyEvent", {
        type: "keyUp",
        key: "Enter",
        code: "Enter",
        windowsVirtualKeyCode: 13,
      });
      submitted = true;
    }

    if (allFilled.size === 0) {
      return {
        ok: false,
        tabUrl: finalHref,
        fieldsFilled: [],
        submitted: false,
        nextStep: "error",
        promptHint: "Aucun champ de connexion détecté sur cette page.",
        note: "Aucun champ de connexion visible n'a été détecté sur la page active.",
      };
    }

    // Wait briefly for post-submit redirect / 2FA challenge rendering
    await sleep(2200);
    const post = await inspectPostLogin(cdp);
    finalHref = post.href || finalHref;

    return {
      ok: post.nextStep !== "error" && post.nextStep !== "captcha",
      tabUrl: finalHref,
      fieldsFilled: Array.from(allFilled),
      submitted,
      nextStep: post.nextStep,
      promptHint: post.promptHint || undefined,
      note:
        post.nextStep === "2fa_code"
          ? post.promptHint || "Code de vérification (2FA) demandé par le site."
          : post.nextStep === "2fa_push"
            ? post.promptHint || "Validation 2FA en attente sur ton téléphone."
            : post.nextStep === "captcha"
              ? post.promptHint || "Un CAPTCHA requiert une intervention manuelle."
              : post.nextStep === "error"
                ? post.promptHint || "Identifiants refusés par le site."
                : "Connexion réussie via le tunnel sécurisé.",
    };
  } finally {
    cdp.close();
  }
}

export async function injectOtpViaCdp(
  cdpTarget: string,
  approvedDomain: string,
  otpCode: string
): Promise<BlindInjectionResult> {
  let tab = await findMatchingBrowserTab(cdpTarget, approvedDomain);
  if (!tab) {
    const root = toRegistrableDomain(approvedDomain);
    if (root && root !== approvedDomain) {
      tab = await findMatchingBrowserTab(cdpTarget, root);
    }
  }
  if (!tab) {
    return {
      ok: false,
      tabUrl: "",
      fieldsFilled: [],
      submitted: false,
      nextStep: "error",
      promptHint: `L'onglet ${approvedDomain} n'est plus ouvert.`,
    };
  }

  const cdp = await SimpleCdpSession.connect(tab.wsUrl);
  try {
    await cdp.send("Runtime.enable");
    await cdp.send("Page.bringToFront").catch(() => undefined);
    const currentHref = await verifyTabOrigin(cdp, toRegistrableDomain(approvedDomain) || approvedDomain);
    const docRes = await cdp.send("Runtime.evaluate", { expression: "document", returnByValue: false });
    const objectId = (docRes.result as { objectId?: string } | undefined)?.objectId;
    if (!objectId) throw new Error("Document handle unavailable");

    const callRes = await cdp.send("Runtime.callFunctionOn", {
      objectId,
      functionDeclaration: INJECT_OTP_FN,
      arguments: [{ value: otpCode }, { value: true }],
      returnByValue: true,
    });
    const val = (callRes.result as { value?: Record<string, unknown> } | undefined)?.value || {};
    const filled = Boolean(val.filled);
    let submitted = Boolean(val.submitted);
    if (filled && !submitted) {
      await cdp.send("Input.dispatchKeyEvent", { type: "keyDown", key: "Enter", code: "Enter", windowsVirtualKeyCode: 13 });
      await cdp.send("Input.dispatchKeyEvent", { type: "keyUp", key: "Enter", code: "Enter", windowsVirtualKeyCode: 13 });
      submitted = true;
    }
    if (!filled) {
      return {
        ok: false,
        tabUrl: String(val.href || currentHref),
        fieldsFilled: [],
        submitted: false,
        nextStep: "error",
        promptHint: "Champ de code 2FA introuvable sur la page.",
      };
    }

    await sleep(2200);
    const post = await inspectPostLogin(cdp);
    return {
      ok: post.nextStep === "done" || post.nextStep === "2fa_push",
      tabUrl: post.href || String(val.href || currentHref),
      fieldsFilled: ["otp"],
      submitted,
      nextStep: post.nextStep,
      promptHint: post.promptHint || undefined,
      note:
        post.nextStep === "done"
          ? "Double authentification validée et connexion terminée."
          : post.promptHint || "Code refusé ou étape supplémentaire demandée.",
    };
  } finally {
    cdp.close();
  }
}

export async function checkPostLoginStateViaCdp(
  cdpTarget: string,
  approvedDomain: string
): Promise<{ nextStep: PostLoginStep; tabUrl: string; promptHint?: string }> {
  let tab = await findMatchingBrowserTab(cdpTarget, approvedDomain);
  if (!tab) {
    const root = toRegistrableDomain(approvedDomain);
    if (root && root !== approvedDomain) {
      tab = await findMatchingBrowserTab(cdpTarget, root);
    }
  }
  if (!tab) {
    return { nextStep: "error", tabUrl: "", promptHint: "Onglet fermé." };
  }
  const cdp = await SimpleCdpSession.connect(tab.wsUrl);
  try {
    await cdp.send("Runtime.enable");
    const post = await inspectPostLogin(cdp);
    return {
      nextStep: post.nextStep,
      tabUrl: post.href || tab.url,
      promptHint: post.promptHint || undefined,
    };
  } finally {
    cdp.close();
  }
}

/**
 * Agent-driven atomic credential injection: injects whatever login fields are currently
 * visible on the active tab (email-only on step-1 pages, OR email+password, OR password-only)
 * without running brittle multi-step DOM guesses. The AI agent drives navigation next.
 */
export async function injectCredentialsAtomicViaCdp(
  cdpTarget: string,
  approvedDomain: string,
  secret: VaultSecretPayload,
  opts: { submit?: boolean } = {}
): Promise<BlindInjectionResult> {
  const shouldSubmit = opts.submit !== false;
  let tab = await findMatchingBrowserTab(cdpTarget, approvedDomain);
  if (!tab) {
    const rootDomain = toRegistrableDomain(approvedDomain);
    if (rootDomain && rootDomain !== approvedDomain) {
      tab = await findMatchingBrowserTab(cdpTarget, rootDomain);
    }
  }
  if (!tab) {
    return {
      ok: false,
      tabUrl: "",
      fieldsFilled: [],
      submitted: false,
      hasPasswordField: false,
      note: `Aucun onglet actif correspondant à ${approvedDomain}. Ouvre d'abord la page avec browser_navigate.`,
    };
  }

  const cdp = await SimpleCdpSession.connect(tab.wsUrl);
  try {
    await cdp.send("Runtime.enable");
    await cdp.send("Page.bringToFront").catch(() => undefined);
    const currentHref = await verifyTabOrigin(cdp, toRegistrableDomain(approvedDomain) || approvedDomain);
    const docRes = await cdp.send("Runtime.evaluate", { expression: "document", returnByValue: false });
    const objectId = (docRes.result as { objectId?: string } | undefined)?.objectId;
    if (!objectId) throw new Error("Document handle unavailable");

    const totpCode = secret.totpSecret ? generateTotp(secret.totpSecret) : "";
    const callRes = await cdp.send("Runtime.callFunctionOn", {
      objectId,
      functionDeclaration: INJECT_FORM_FN,
      arguments: [
        { value: secret.username },
        { value: secret.password },
        { value: totpCode },
        { value: shouldSubmit },
      ],
      returnByValue: true,
    });
    const val = (callRes.result as { value?: Record<string, unknown> } | undefined)?.value || {};
    const filled = Array.isArray(val.filled) ? (val.filled as string[]) : [];
    let submitted = Boolean(val.submitted);
    const hasPasswordField = Boolean(val.hasPasswordField);

    if (shouldSubmit && filled.length > 0 && !submitted) {
      await cdp.send("Input.dispatchKeyEvent", {
        type: "keyDown",
        key: "Enter",
        code: "Enter",
        windowsVirtualKeyCode: 13,
      });
      await cdp.send("Input.dispatchKeyEvent", {
        type: "keyUp",
        key: "Enter",
        code: "Enter",
        windowsVirtualKeyCode: 13,
      });
      submitted = true;
    }

    return {
      ok: filled.length > 0,
      tabUrl: String(val.href || currentHref),
      fieldsFilled: filled,
      submitted,
      hasPasswordField,
      note:
        filled.length > 0
          ? `Champs injectés à l'aveugle : ${filled.join(", ")}.`
          : "Aucun champ de connexion visible sur la page active.",
    };
  } finally {
    cdp.close();
  }
}

/**
 * Agent-driven atomic password injection using a single-use RAM credentialToken
 * after the AI agent navigated past email/passkey chooser screens.
 * Polls briefly (up to 2.5s) for SPA password field mount.
 */
export async function injectPasswordOnlyViaCdp(
  cdpTarget: string,
  approvedDomain: string,
  password: string,
  opts: { submit?: boolean } = {}
): Promise<BlindInjectionResult> {
  const shouldSubmit = opts.submit !== false;
  let tab = await findMatchingBrowserTab(cdpTarget, approvedDomain);
  if (!tab) {
    const rootDomain = toRegistrableDomain(approvedDomain);
    if (rootDomain && rootDomain !== approvedDomain) {
      tab = await findMatchingBrowserTab(cdpTarget, rootDomain);
    }
  }
  if (!tab) {
    return {
      ok: false,
      tabUrl: "",
      fieldsFilled: [],
      submitted: false,
      note: `Aucun onglet actif correspondant à ${approvedDomain}.`,
    };
  }

  const cdp = await SimpleCdpSession.connect(tab.wsUrl);
  try {
    await cdp.send("Runtime.enable");
    await cdp.send("Page.bringToFront").catch(() => undefined);
    const scopeDomain = toRegistrableDomain(approvedDomain) || approvedDomain;
    let lastHref = await verifyTabOrigin(cdp, scopeDomain);

    for (let attempt = 0; attempt < 10; attempt++) {
      lastHref = await verifyTabOrigin(cdp, scopeDomain);
      const docRes = await cdp.send("Runtime.evaluate", { expression: "document", returnByValue: false });
      const objectId = (docRes.result as { objectId?: string } | undefined)?.objectId;
      if (!objectId) throw new Error("Document handle unavailable");

      const callRes = await cdp.send("Runtime.callFunctionOn", {
        objectId,
        functionDeclaration: INJECT_FORM_FN,
        arguments: [{ value: "" }, { value: password }, { value: "" }, { value: shouldSubmit }],
        returnByValue: true,
      });
      const val = (callRes.result as { value?: Record<string, unknown> } | undefined)?.value || {};
      const filled = Array.isArray(val.filled) ? (val.filled as string[]) : [];
      let submitted = Boolean(val.submitted);
      lastHref = String(val.href || lastHref);

      if (filled.includes("password")) {
        if (shouldSubmit && !submitted) {
          await cdp.send("Input.dispatchKeyEvent", {
            type: "keyDown",
            key: "Enter",
            code: "Enter",
            windowsVirtualKeyCode: 13,
          });
          await cdp.send("Input.dispatchKeyEvent", {
            type: "keyUp",
            key: "Enter",
            code: "Enter",
            windowsVirtualKeyCode: 13,
          });
          submitted = true;
        }
        return {
          ok: true,
          tabUrl: lastHref,
          fieldsFilled: filled,
          submitted,
          hasPasswordField: true,
          note: "Mot de passe injecté à l'aveugle et soumis.",
        };
      }
      await sleep(250);
    }

    return {
      ok: false,
      tabUrl: lastHref,
      fieldsFilled: [],
      submitted: false,
      hasPasswordField: false,
      note: "Aucun champ mot de passe visible sur la page active.",
    };
  } finally {
    cdp.close();
  }
}

/**
 * Agent-driven atomic OTP injection: injects a user-supplied 2FA code directly into single
 * or split-digit inputs (or the currently focused input) and immediately returns control
 * to the AI agent so the agent can visually verify the next page state.
 */
export async function injectOtpAtomicViaCdp(
  cdpTarget: string,
  approvedDomain: string,
  otpCode: string,
  opts: { submit?: boolean } = {}
): Promise<BlindInjectionResult> {
  const shouldSubmit = opts.submit !== false;
  let tab = await findMatchingBrowserTab(cdpTarget, approvedDomain);
  if (!tab) {
    const root = toRegistrableDomain(approvedDomain);
    if (root && root !== approvedDomain) {
      tab = await findMatchingBrowserTab(cdpTarget, root);
    }
  }
  if (!tab) {
    return {
      ok: false,
      tabUrl: "",
      fieldsFilled: [],
      submitted: false,
      note: `L'onglet ${approvedDomain} n'est plus ouvert.`,
    };
  }

  const cdp = await SimpleCdpSession.connect(tab.wsUrl);
  try {
    await cdp.send("Runtime.enable");
    await cdp.send("Page.bringToFront").catch(() => undefined);
    const currentHref = await verifyTabOrigin(cdp, toRegistrableDomain(approvedDomain) || approvedDomain);
    const docRes = await cdp.send("Runtime.evaluate", { expression: "document", returnByValue: false });
    const objectId = (docRes.result as { objectId?: string } | undefined)?.objectId;
    if (!objectId) throw new Error("Document handle unavailable");

    const callRes = await cdp.send("Runtime.callFunctionOn", {
      objectId,
      functionDeclaration: INJECT_OTP_FN,
      arguments: [{ value: otpCode }, { value: shouldSubmit }],
      returnByValue: true,
    });
    const val = (callRes.result as { value?: Record<string, unknown> } | undefined)?.value || {};
    const filled = Boolean(val.filled);
    const needsCdpInsert = Boolean(val.needsCdpInsert);
    let submitted = Boolean(val.submitted);
    if (filled && needsCdpInsert) {
      await cdp.send("Input.insertText", { text: otpCode.trim() });
      await sleep(300);
      if (shouldSubmit) {
        const subRes = await cdp.send("Runtime.callFunctionOn", {
          objectId,
          functionDeclaration: SUBMIT_OTP_AFTER_INSERT_FN,
          returnByValue: true,
        });
        const subVal = (subRes.result as { value?: Record<string, unknown> } | undefined)?.value || {};
        submitted = Boolean(subVal.submitted);
      }
    }
    if (shouldSubmit && filled && !submitted) {
      await cdp.send("Input.dispatchKeyEvent", {
        type: "keyDown",
        key: "Enter",
        code: "Enter",
        windowsVirtualKeyCode: 13,
      });
      await cdp.send("Input.dispatchKeyEvent", {
        type: "keyUp",
        key: "Enter",
        code: "Enter",
        windowsVirtualKeyCode: 13,
      });
      submitted = true;
    }

    return {
      ok: filled,
      tabUrl: String(val.href || currentHref),
      fieldsFilled: filled ? ["otp"] : [],
      submitted,
      note: filled
        ? "Code 2FA injecté à l'aveugle. Vérifie la page avec browser_snapshot."
        : "Aucun champ de code 2FA détecté — clique d'abord dans le champ de code puis réessaie.",
    };
  } finally {
    cdp.close();
  }
}

const INJECT_STORAGE_FN = `function(localEntries, sessionEntries) {
  let localCount = 0;
  let sessionCount = 0;
  try {
    if (localEntries && typeof localEntries === 'object') {
      for (const [k, v] of Object.entries(localEntries)) {
        window.localStorage.setItem(k, String(v));
        localCount++;
      }
    }
  } catch (_) {}
  try {
    if (sessionEntries && typeof sessionEntries === 'object') {
      for (const [k, v] of Object.entries(sessionEntries)) {
        window.sessionStorage.setItem(k, String(v));
        sessionCount++;
      }
    }
  } catch (_) {}
  return { localCount, sessionCount, href: window.location.href };
}`;

/**
 * Injects an authenticated browser session (cookies + optional web storage) captured from
 * the user's native mobile WebView directly into Chrome VM via CDP `Network.setCookie`,
 * strictly scoped to the approved site's registrable domain.
 */
export async function injectSessionViaCdp(
  cdpTarget: string,
  approvedDomain: string,
  session: {
    sessionUrl?: string;
    cookies?: SessionCookieEntry[];
    localStorage?: Record<string, string>;
    sessionStorage?: Record<string, string>;
  }
): Promise<BlindInjectionResult> {
  const safeTargetUrl =
    session.sessionUrl && isSameSiteDomain(session.sessionUrl, approvedDomain)
      ? session.sessionUrl
      : undefined;

  let tab = await findMatchingBrowserTab(cdpTarget, approvedDomain);
  if (!tab) {
    const rootDomain = toRegistrableDomain(approvedDomain);
    if (rootDomain && rootDomain !== approvedDomain) {
      tab = await findMatchingBrowserTab(cdpTarget, rootDomain);
    }
  }
  const openTarget = safeTargetUrl || `https://${normalizeDomain(approvedDomain)}/`;
  if (!tab && openTarget.startsWith("https://")) {
    tab = await openUrlInBrowser(cdpTarget, openTarget);
  }
  if (!tab) {
    tab = await findActiveBrowserTab(cdpTarget);
  }
  if (!tab) {
    return {
      ok: false,
      tabUrl: "",
      fieldsFilled: [],
      submitted: false,
      note: `Impossible d'ouvrir Chrome pour ${approvedDomain}.`,
    };
  }

  const cdp = await SimpleCdpSession.connect(tab.wsUrl);
  try {
    await cdp.send("Network.enable");
    await cdp.send("Page.enable");
    await cdp.send("Runtime.enable");
    await cdp.send("Page.bringToFront").catch(() => undefined);

    const cookies = session.cookies ?? [];
    let cookiesSet = 0;
    const defaultUrl = safeTargetUrl || (tab.url.startsWith("http") ? tab.url : `https://${approvedDomain}/`);

    for (const c of cookies) {
      const candidateScope = c.url || c.domain || defaultUrl;
      if (!isSameSiteDomain(candidateScope, approvedDomain)) {
        continue;
      }

      const params: Record<string, unknown> = {
        name: c.name,
        value: c.value,
      };

      if (c.name.startsWith("__Host-")) {
        // RFC 6265bis: __Host- cookies must have Secure=true, Path="/", and NO Domain attribute.
        params.url = c.url && c.url.startsWith("https://") ? c.url : `https://${normalizeDomain(approvedDomain)}/`;
        params.path = "/";
        params.secure = true;
      } else if (c.domain) {
        params.domain = c.domain;
        params.path = c.path || "/";
        params.secure = c.name.startsWith("__Secure-") ? true : (c.secure ?? true);
      } else {
        const cookieUrl = c.url && c.url.startsWith("http") ? c.url : defaultUrl;
        params.url = cookieUrl;
        params.path = c.path || "/";
        params.secure = c.name.startsWith("__Secure-") ? true : (c.secure ?? cookieUrl.startsWith("https://"));
      }

      if (typeof c.httpOnly === "boolean") params.httpOnly = c.httpOnly;
      if (c.sameSite) params.sameSite = c.sameSite;

      try {
        const res = await cdp.send("Network.setCookie", params);
        if (res.success !== false) {
          cookiesSet++;
        }
      } catch {
        // Ignore individual malformed cookie and continue transferring the rest
      }
    }

    const navTarget = safeTargetUrl || tab.url;
    if (navTarget && navTarget.startsWith("http") && isSameSiteDomain(navTarget, approvedDomain)) {
      if (navTarget !== tab.url) {
        await cdp.send("Page.navigate", { url: navTarget });
      } else {
        await cdp.send("Page.reload", { ignoreCache: false });
      }
      for (let i = 0; i < 20; i++) {
        await sleep(250);
        const ready = await cdp
          .send("Runtime.evaluate", {
            expression: "document.readyState !== 'loading' && window.location.href !== 'about:blank'",
            returnByValue: true,
          })
          .catch(() => null);
        if ((ready?.result as { value?: unknown } | undefined)?.value === true) break;
      }
    }

    let storageKeys = 0;
    const hasLocal = Boolean(session.localStorage && Object.keys(session.localStorage).length > 0);
    const hasSession = Boolean(session.sessionStorage && Object.keys(session.sessionStorage).length > 0);
    if (hasLocal || hasSession) {
      const locRes = await cdp
        .send("Runtime.evaluate", { expression: "window.location.href", returnByValue: true })
        .catch(() => null);
      const activeHref = String((locRes?.result as { value?: unknown } | undefined)?.value || "");
      if (activeHref && isSameSiteDomain(activeHref, approvedDomain)) {
        const docRes = await cdp.send("Runtime.evaluate", { expression: "document", returnByValue: false });
        const objectId = (docRes.result as { objectId?: string } | undefined)?.objectId;
        if (objectId) {
          const stRes = await cdp.send("Runtime.callFunctionOn", {
            objectId,
            functionDeclaration: INJECT_STORAGE_FN,
            arguments: [{ value: session.localStorage ?? null }, { value: session.sessionStorage ?? null }],
            returnByValue: true,
          });
          const out = (stRes.result as { value?: Record<string, unknown> } | undefined)?.value || {};
          storageKeys = Number(out.localCount || 0) + Number(out.sessionCount || 0);
          if (storageKeys > 0) {
            await cdp.send("Page.reload", { ignoreCache: false }).catch(() => undefined);
          }
        }
      }
    }

    const fieldsFilled: string[] = [];
    if (cookiesSet > 0) fieldsFilled.push(`cookies:${cookiesSet}`);
    if (storageKeys > 0) fieldsFilled.push(`storage:${storageKeys}`);

    return {
      ok: cookiesSet > 0 || storageKeys > 0,
      tabUrl: navTarget || tab.url,
      fieldsFilled,
      submitted: true,
      note:
        cookiesSet > 0 || storageKeys > 0
          ? `Session authentifiée transférée de manière aveugle (${cookiesSet} cookie(s)${storageKeys > 0 ? `, ${storageKeys} clé(s) storage` : ""}) — connexion et 2FA déjà validées sur le téléphone.`
          : "Aucun cookie de session valide pour ce domaine n'a pu être injecté.",
    };
  } finally {
    cdp.close();
  }
}

export async function clearDomainSessionViaCdp(
  cdpTarget: string,
  domain: string
): Promise<number> {
  const root = toRegistrableDomain(domain);
  if (!root) return 0;

  let pages: Array<{ id?: string; type?: string; url?: string; webSocketDebuggerUrl?: string }> = [];
  try {
    const res = await fetch(`${cdpTarget}/json/list`, { signal: AbortSignal.timeout(2000) });
    if (res.ok) {
      const list = (await res.json()) as Array<{
        id?: string;
        type?: string;
        url?: string;
        webSocketDebuggerUrl?: string;
      }>;
      pages = list.filter((t) => t.type === "page" && Boolean(t.webSocketDebuggerUrl));
    }
  } catch {
    return 0;
  }
  const primaryPage = pages[0];
  if (!primaryPage?.webSocketDebuggerUrl) return 0;

  const originsToClear = new Set<string>([
    `https://${root}`,
    `https://www.${root}`,
    `https://app.${root}`,
  ]);

  const matchingTabs = pages.filter((t) => Boolean(t.url && isSameSiteDomain(t.url, root)));
  for (const tab of matchingTabs) {
    try {
      const u = new URL(tab.url!);
      if (u.protocol === "http:" || u.protocol === "https:") {
        originsToClear.add(u.origin);
      }
    } catch {
      // Ignore malformed tab URL
    }
  }

  let removed = 0;
  const cdp = await SimpleCdpSession.connect(rewriteWsUrl(primaryPage.webSocketDebuggerUrl, cdpTarget));
  try {
    await cdp.send("Network.enable");
    const all = await cdp.send("Network.getAllCookies");
    const cookies = Array.isArray(all.cookies)
      ? (all.cookies as Array<{ name?: string; domain?: string; path?: string }>)
      : [];
    for (const c of cookies) {
      if (!c.name || !c.domain) continue;
      if (isSameSiteDomain(c.domain, root)) {
        const cleanHost = c.domain.replace(/^\.+/, "");
        if (cleanHost) originsToClear.add(`https://${cleanHost}`);
        await cdp
          .send("Network.deleteCookies", {
            name: c.name,
            domain: c.domain,
            path: c.path || "/",
          })
          .catch(() => undefined);
        removed++;
      }
    }

    // Wipe IndexedDB (Firebase Auth / ElevenLabs / Supabase / Clerk), localStorage,
    // sessionStorage, CacheStorage, ServiceWorkers, and cookies for every matching origin!
    for (const origin of originsToClear) {
      await cdp
        .send("Storage.clearDataForOrigin", {
          origin,
          storageTypes: "all",
        })
        .catch(() => undefined);
    }
  } catch {
    // Non-fatal; continue clearing any open matching tabs
  } finally {
    cdp.close();
  }

  // Also clear in-tab sessionStorage/localStorage and reload open tabs so SPAs drop in-memory JWTs
  for (const tab of matchingTabs) {
    if (!tab.webSocketDebuggerUrl) continue;
    try {
      const tabCdp = await SimpleCdpSession.connect(rewriteWsUrl(tab.webSocketDebuggerUrl, cdpTarget), 3000);
      try {
        await tabCdp.send("Runtime.evaluate", {
          expression: "try{sessionStorage.clear();localStorage.clear();}catch(e){}",
          returnByValue: true,
        }).catch(() => undefined);
        await tabCdp.send("Page.reload", { ignoreCache: true }).catch(() => undefined);
      } finally {
        tabCdp.close();
      }
    } catch {
      // Ignore tab disconnect race
    }
  }

  return removed;
}

export type CdpScreenshotFn = (cdpTarget: string) => Promise<Buffer | null>;

/**
 * Captures a lightweight JPEG screenshot (quality 55) of the active web page tab via CDP
 * with a strict 4-second total timeout. Returns null when no active web page is open or CDP is unreachable.
 */
export async function captureActivePageScreenshot(
  cdpTarget: string,
  timeoutMs = 4000
): Promise<Buffer | null> {
  const deadline = Date.now() + timeoutMs;
  const tab = await findActiveBrowserTab(cdpTarget);
  if (!tab?.wsUrl) return null;

  const remainingForConnect = Math.max(500, Math.min(2000, deadline - Date.now()));
  let cdp: SimpleCdpSession | null = null;
  try {
    cdp = await SimpleCdpSession.connect(tab.wsUrl, remainingForConnect);
    const remainingForCapture = Math.max(500, deadline - Date.now());
    const result = await cdp.send(
      "Page.captureScreenshot",
      { format: "jpeg", quality: 55 },
      remainingForCapture
    );
    const b64 = typeof result.data === "string" ? result.data : "";
    if (!b64) return null;
    const buf = Buffer.from(b64, "base64");
    return buf.length > 0 ? buf : null;
  } catch {
    return null;
  } finally {
    cdp?.close();
  }
}
