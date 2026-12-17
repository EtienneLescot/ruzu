#!/usr/bin/env python3
"""Local Chrome status probe & clean sign-in controller for Dot (loopback-only on 127.0.0.1:9224).

- GET  /dot-chrome-status      -> read-only non-secret sign-in/sync metadata from Chrome Preferences
- POST /dot-chrome-mode        -> switches Chrome between:
    * "clean-signin": official Google Chrome WITHOUT --remote-debugging-port and WITHOUT --test-type
                      so interactive Google Sign-In + 2FA + Chrome Sync succeeds cleanly.
    * "agent":        official Google Chrome WITH --remote-debugging-port=9222 on the SAME signed-in profile.
- POST /dot-chrome-type-login  -> blind X11 keystroke typing via xdotool stdin pipe (only in clean-signin mode;
                                  secrets are NEVER logged and NEVER placed in process argv).

Never reads Chrome Login Data or any stored password secret.
"""

from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
import glob
import json
import os
import signal
import subprocess
import threading
import time
import urllib.request

PROFILE_DIR = "/config/chrome-profile"
PREFS_PATH = os.path.join(PROFILE_DIR, "Default", "Preferences")
CHROME_BIN = "/opt/google/chrome/chrome"
DEFAULT_GOOGLE_SYNC_URL = (
    "https://accounts.google.com/signin/chrome/sync?ssp=1&hl=fr&continue=https%3A%2F%2Fwww.google.com"
)
CLEAN_SIGNIN_TIMEOUT_S = 600

state_lock = threading.Lock()
current_mode = "agent"
clean_signin_started_at = 0.0


def mask_email(email: str) -> str:
    clean = (email or "").strip()
    if not clean:
        return ""
    if "@" in clean:
        local, domain = clean.split("@", 1)
        prefix = local[:1] if len(local) <= 2 else local[:2]
        return f"{prefix}***@{domain}"
    return f"{clean[:2]}***"


def is_cdp_ready() -> bool:
    try:
        with urllib.request.urlopen("http://127.0.0.1:9222/json/version", timeout=0.8) as resp:
            return resp.status == 200
    except Exception:
        return False


def read_chrome_status() -> dict:
    cdp_ready = is_cdp_ready()
    base = {
        "signedIn": False,
        "syncEnabled": False,
        "passwordsSyncEnabled": False,
        "accountHint": None,
        "mode": current_mode,
        "cdpReady": cdp_ready,
    }
    if not os.path.exists(PREFS_PATH):
        return base
    try:
        with open(PREFS_PATH, "r", encoding="utf-8") as f:
            prefs = json.load(f)
    except Exception:
        return base

    accounts = prefs.get("account_info") or []
    services = (prefs.get("google") or {}).get("services") or {}
    signin_obj = prefs.get("signin") or {}
    sync_obj = prefs.get("sync") or {}

    sync_email = services.get("username") or services.get("last_signed_in_username") or ""
    primary_email = sync_email
    if not primary_email and isinstance(accounts, list) and len(accounts) > 0:
        first = accounts[0]
        if isinstance(first, dict):
            primary_email = first.get("email") or ""

    signed_in = bool(primary_email) or (isinstance(accounts, list) and len(accounts) > 0)

    # Legacy Chrome Sync detection
    legacy_sync = bool(services.get("username")) or bool(sync_obj.get("has_setup_completed"))

    # Modern Chrome (Uno / Explicit Browser Sign-in) detection:
    # Chrome signs the profile in and syncs via transport_data_per_account; passwords are ON
    # by default unless explicitly set to False in selected_types_per_account.
    transport_per_acct = sync_obj.get("transport_data_per_account") or {}
    selected_per_acct = sync_obj.get("selected_types_per_account") or {}
    has_active_transport = isinstance(transport_per_acct, dict) and any(
        isinstance(v, dict) and bool(v.get("sync.last_synced_time") or v.get("sync.birthday"))
        for v in transport_per_acct.values()
    )
    explicit_browser_signin = bool(
        signin_obj.get("signin_with_explicit_browser_signin_on")
        or signin_obj.get("primary_account_set_after_signin_migration")
    )
    auth_error = bool(sync_obj.get("cached_persistent_auth_error"))
    uno_sync = bool(signed_in and explicit_browser_signin and has_active_transport and not auth_error)

    sync_enabled = bool(legacy_sync or uno_sync)
    uno_passwords_disabled = isinstance(selected_per_acct, dict) and any(
        isinstance(v, dict) and v.get("sync.passwords") is False
        for v in selected_per_acct.values()
    )
    if uno_sync:
        passwords_sync = not uno_passwords_disabled
    else:
        passwords_sync = bool(legacy_sync and sync_obj.get("passwords", True))

    return {
        "signedIn": signed_in,
        "syncEnabled": sync_enabled,
        "passwordsSyncEnabled": passwords_sync,
        "accountHint": mask_email(primary_email) if primary_email else None,
        "mode": current_mode,
        "cdpReady": cdp_ready,
    }


def _find_chrome_pids() -> list[int]:
    try:
        out = subprocess.check_output(["pgrep", "-f", CHROME_BIN], text=True, stderr=subprocess.DEVNULL)
        return [int(line.strip()) for line in out.splitlines() if line.strip().isdigit()]
    except Exception:
        return []


def _stop_chrome_gracefully() -> None:
    pids = _find_chrome_pids()
    for pid in pids:
        try:
            os.kill(pid, signal.SIGTERM)
        except OSError:
            pass

    deadline = time.time() + 6.0
    while time.time() < deadline:
        if not _find_chrome_pids():
            break
        time.sleep(0.25)

    for pid in _find_chrome_pids():
        try:
            os.kill(pid, signal.SIGKILL)
        except OSError:
            pass

    time.sleep(0.3)
    for pattern in (
        os.path.join(PROFILE_DIR, "Singleton*"),
        "/config/.config/google-chrome/Singleton*",
    ):
        for p in glob.glob(pattern):
            try:
                os.remove(p)
            except OSError:
                pass


def _launch_chrome(mode: str, url: str | None = None) -> None:
    env = os.environ.copy()
    env.setdefault("DISPLAY", ":1")
    env.setdefault("XAUTHORITY", "/config/.XDG/Xauthority")
    env.setdefault("HOME", "/config")
    env.setdefault("XDG_RUNTIME_DIR", "/config/.XDG")
    env.setdefault("DBUS_SESSION_BUS_ADDRESS", "unix:path=/config/.XDG/bus")
    env.setdefault("LANG", "fr_FR.UTF-8")
    env.setdefault("LANGUAGE", "fr_FR:fr")

    args = [
        CHROME_BIN,
        "--no-first-run",
        "--no-sandbox",
        "--password-store=basic",
        "--simulate-outdated-no-au=Tue, 31 Dec 2099 23:59:59 GMT",
        "--start-maximized",
        "--force-device-scale-factor=1.25",
        "--lang=fr-FR",
        f"--user-data-dir={PROFILE_DIR}",
    ]
    if mode == "agent":
        args.extend([
            "--remote-debugging-port=9222",
            "--remote-allow-origins=*",
        ])
    elif url:
        args.append(url)

    subprocess.Popen(
        args,
        env=env,
        stdout=subprocess.DEVNULL,
        stderr=subprocess.DEVNULL,
        start_new_session=True,
    )


def switch_chrome_mode(target_mode: str, url: str | None = None) -> dict:
    global current_mode, clean_signin_started_at
    if target_mode not in ("agent", "clean-signin"):
        raise ValueError("Invalid mode")

    with state_lock:
        _stop_chrome_gracefully()
        launch_url = url if (target_mode == "clean-signin" and url) else (
            DEFAULT_GOOGLE_SYNC_URL if target_mode == "clean-signin" else None
        )
        _launch_chrome(target_mode, launch_url)
        current_mode = target_mode
        clean_signin_started_at = time.time() if target_mode == "clean-signin" else 0.0

    # Wait briefly for Chrome window / CDP readiness
    if target_mode == "agent":
        deadline = time.time() + 12.0
        while time.time() < deadline:
            if is_cdp_ready():
                break
            time.sleep(0.3)
    else:
        deadline = time.time() + 10.0
        while time.time() < deadline:
            if _find_chrome_window():
                break
            time.sleep(0.3)

    return read_chrome_status()


def _x11_env() -> dict:
    env = os.environ.copy()
    env.setdefault("DISPLAY", ":1")
    env.setdefault("XAUTHORITY", "/config/.XDG/Xauthority")
    env.setdefault("HOME", "/config")
    return env


def _find_chrome_window() -> str | None:
    try:
        out = subprocess.check_output(
            ["xdotool", "search", "--onlyvisible", "--class", "chrome"],
            env=_x11_env(),
            text=True,
            stderr=subprocess.DEVNULL,
        )
        lines = [l.strip() for l in out.splitlines() if l.strip()]
        return lines[-1] if lines else None
    except Exception:
        return None


def _xdotool_type_stdin(text: str) -> None:
    if not text:
        return
    proc = subprocess.Popen(
        ["xdotool", "type", "--clearmodifiers", "--delay", "28", "--file", "-"],
        stdin=subprocess.PIPE,
        stdout=subprocess.DEVNULL,
        stderr=subprocess.DEVNULL,
        env=_x11_env(),
    )
    proc.communicate(input=text.encode("utf-8"), timeout=15)


def _xdotool_key(key_name: str) -> None:
    subprocess.run(
        ["xdotool", "key", "--clearmodifiers", key_name],
        stdout=subprocess.DEVNULL,
        stderr=subprocess.DEVNULL,
        env=_x11_env(),
        timeout=5,
        check=False,
    )


def _x11_paste_and_wipe(text: str) -> None:
    """Pastes UTF-8 text cleanly via X11 clipboard (immune to keymap/special-char issues)
    and wipes the clipboard immediately after."""
    if not text:
        return
    env = _x11_env()
    try:
        subprocess.run(
            ["xsel", "-b", "-i"],
            input=text.encode("utf-8"),
            stdout=subprocess.DEVNULL,
            stderr=subprocess.DEVNULL,
            env=env,
            timeout=5,
            check=True,
        )
        time.sleep(0.08)
        subprocess.run(
            ["xdotool", "key", "--clearmodifiers", "ctrl+v"],
            stdout=subprocess.DEVNULL,
            stderr=subprocess.DEVNULL,
            env=env,
            timeout=5,
            check=False,
        )
        time.sleep(0.18)
    except Exception:
        _xdotool_type_stdin(text)
    finally:
        try:
            subprocess.run(
                ["xsel", "-b", "-c"],
                stdout=subprocess.DEVNULL,
                stderr=subprocess.DEVNULL,
                env=env,
                timeout=3,
                check=False,
            )
        except Exception:
            pass


def type_clean_google_login(username: str, password: str) -> dict:
    if current_mode != "clean-signin":
        return {"ok": False, "error": "Chrome is not in clean-signin mode"}

    wid = None
    deadline = time.time() + 10.0
    while time.time() < deadline:
        wid = _find_chrome_window()
        if wid:
            break
        time.sleep(0.25)

    if not wid:
        return {"ok": False, "error": "Chrome window not visible"}

    subprocess.run(
        ["xdotool", "windowactivate", "--sync", wid],
        stdout=subprocess.DEVNULL,
        stderr=subprocess.DEVNULL,
        env=_x11_env(),
        timeout=5,
        check=False,
    )
    # Give Google's sign-in page time to render and auto-focus the email field
    time.sleep(3.2)

    fields_filled = []
    if username:
        _x11_paste_and_wipe(username)
        time.sleep(0.2)
        _xdotool_key("Return")
        fields_filled.append("username")

    if password:
        # Wait for Google's password step to appear and auto-focus
        time.sleep(3.2)
        _x11_paste_and_wipe(password)
        time.sleep(0.2)
        _xdotool_key("Return")
        fields_filled.append("password")

    return {"ok": len(fields_filled) > 0, "fieldsFilled": fields_filled}


def _clean_signin_watchdog() -> None:
    """Auto-returns Chrome to agent mode once Google Sync completes or after timeout,
    and auto-heals Chrome in agent mode if all tabs were closed."""
    sync_confirmed_since = 0.0
    agent_down_ticks = 0
    while True:
        time.sleep(2.0)
        if current_mode != "clean-signin":
            sync_confirmed_since = 0.0
            if not _find_chrome_pids():
                agent_down_ticks += 1
                if agent_down_ticks >= 2:
                    agent_down_ticks = 0
                    try:
                        switch_chrome_mode("agent")
                    except Exception:
                        pass
            else:
                agent_down_ticks = 0
            continue

        agent_down_ticks = 0

        status = read_chrome_status()
        now = time.time()
        if status.get("signedIn") and status.get("syncEnabled"):
            if sync_confirmed_since == 0.0:
                sync_confirmed_since = now
            elif now - sync_confirmed_since >= 5.0:
                try:
                    switch_chrome_mode("agent")
                except Exception:
                    pass
                sync_confirmed_since = 0.0
                continue
        else:
            sync_confirmed_since = 0.0

        if clean_signin_started_at > 0 and (now - clean_signin_started_at) >= CLEAN_SIGNIN_TIMEOUT_S:
            try:
                switch_chrome_mode("agent")
            except Exception:
                pass
            sync_confirmed_since = 0.0


class Handler(BaseHTTPRequestHandler):
    def _send_json(self, code: int, obj: dict) -> None:
        payload = json.dumps(obj).encode("utf-8")
        self.send_response(code)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(payload)))
        self.end_headers()
        self.wfile.write(payload)

    def _read_json(self) -> dict:
        length = int(self.headers.get("Content-Length") or 0)
        if length <= 0 or length > 65536:
            return {}
        raw = self.rfile.read(length)
        try:
            return json.loads(raw.decode("utf-8"))
        except Exception:
            return {}

    def do_GET(self):
        if self.path == "/dot-chrome-status":
            self._send_json(200, read_chrome_status())
            return
        self._send_json(404, {"error": "Not found"})

    def do_POST(self):
        if self.path == "/dot-chrome-mode":
            body = self._read_json()
            target = str(body.get("mode") or "")
            url = body.get("url")
            if url is not None and not (
                isinstance(url, str) and url.startswith("https://accounts.google.com/")
            ):
                self._send_json(400, {"ok": False, "error": "Disallowed URL"})
                return
            try:
                status = switch_chrome_mode(target, url)
                self._send_json(200, {"ok": True, **status})
            except Exception as exc:
                self._send_json(400, {"ok": False, "error": str(exc)})
            return

        if self.path == "/dot-chrome-type-login":
            body = self._read_json()
            username = str(body.get("username") or "").strip()
            password = str(body.get("password") or "")
            try:
                res = type_clean_google_login(username, password)
                self._send_json(200 if res.get("ok") else 409, res)
            except Exception as exc:
                self._send_json(500, {"ok": False, "error": str(exc)})
            return

        self._send_json(404, {"error": "Not found"})

    def log_message(self, format, *args):
        return


if __name__ == "__main__":
    watcher = threading.Thread(target=_clean_signin_watchdog, daemon=True)
    watcher.start()
    ThreadingHTTPServer(("127.0.0.1", 9224), Handler).serve_forever()
