#!/usr/bin/env -S uv run python
"""Development helper for Avertly; run from the repository root, see CONTRIBUTING.md.

Settings come from the environment or `dev/.env` (see `dev/.env.example`), which only the commands that use HA or
adb read. Tokens and keys are never printed.
"""

import argparse
import base64
import contextlib
import hashlib
import json
import os
import re
import secrets
import shutil
import subprocess
import sys
import time
import urllib.error
import urllib.parse
import urllib.request
from collections.abc import Callable, Iterator, Sequence
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
ANDROID = ROOT / "android"
APK = ANDROID / "app/build/outputs/apk/debug/app-debug.apk"
RELEASE_APK = ANDROID / "app/build/outputs/apk/release/app-release.apk"
DEVICE_TEST_APK = ANDROID / "app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk"
DEVICE_TEST_TOOLS = ANDROID / "app/build/device-test-tools"
COMPOSE = ["docker", "compose", "-f", str(ROOT / "dev/compose.yaml")]
ENV_FILE = ROOT / "dev/.env"
INTEGRATION = ROOT / "custom_components/avertly"
WATCH_INTERVAL = 1
WATCH_QUIET = 2

# Every helper works on the development build only, which installs next to the app and never touches it
# (docs/technical/development.md#dev-app); class names keep the app's namespace
NAMESPACE = "de.rimuru.avertly"
PACKAGE = f"{NAMESPACE}.dev"
LAUNCH_ACTIVITY = f"{PACKAGE}/{NAMESPACE}.MainActivity"
TEST_RUNNER = f"{PACKAGE}.test/{NAMESPACE}.testing.HiltTestRunner"
ORCHESTRATOR = "androidx.test.orchestrator/androidx.test.orchestrator.AndroidTestOrchestrator"
RECEIVER = f"{PACKAGE}/{NAMESPACE}.push.PushReceiver"
PUSH_ACTION = f"{NAMESPACE}.action.PUSH"
# Every tag the app logs with, plus crashes
APP_LOG_TAGS = [
    "PushReceiver",
    "AlarmService",
    "AlarmWork",
    "AlarmRepository",
    "EncryptedList",
    "PreferencesStore",
    "ApplicationScope",
    "Http",
    "ConnectionTest",
]
LOG_TAGS = [*(f"{tag}:*" for tag in APP_LOG_TAGS), "AndroidRuntime:E", "*:S"]

PUSH_KINDS = {
    "alarm": "emergency alarm, rings",
    "info": "info alarm, normal notification",
    "delayed": "alarm sent 10 minutes ago, rings and shows the delay",
    "old": "alarm sent 2 hours ago, only a notification",
    "ended": "ends the alarm of the last `push alarm`",
    "after-ended": "ended, then the same alarm: stays silent",
    "replay": "the same alarm twice: the second is ignored",
    "future": "timestamp 10 minutes ahead: ignored",
    "tampered": "modified ciphertext: ignored (auth_failed)",
    "wrong-key": "right key ID, wrong key: ignored (auth_failed)",
    "check": "silent test: shows nothing, the app reports its self-test (HA ignores the unknown check ID)",
}
LAST_ALARM_FILE = ROOT / "dev/.last-alarm-id"


class DevError(Exception):
    """A user-facing error without traceback."""


def load_env() -> None:
    """Read `dev/.env` into the environment without overriding variables that are already set."""
    if not ENV_FILE.exists():
        return
    for line in ENV_FILE.read_text(encoding="utf-8").splitlines():
        line = line.strip()
        if line and not line.startswith("#") and "=" in line:
            name, value = line.split("=", 1)
            os.environ.setdefault(name.strip(), value.strip().strip("\"'"))


def setting(name: str, default: str | None = None) -> str:
    value = os.environ.get(name, default)
    if not value:
        raise DevError(f"{name} is not set; add it to dev/.env (see dev/.env.example)")
    return value


def tool_env() -> dict[str, str]:
    """Environment with Java and the Android SDK, also in shells that skip ~/.bashrc."""
    env = dict(os.environ)
    if "JAVA_HOME" not in env and (jdks := sorted(Path.home().glob(".local/jdks/jdk-21*"))):
        env["JAVA_HOME"] = str(jdks[-1])
    if "JAVA_HOME" in env:
        # ktfmt in pre-commit calls `java` from PATH
        env["PATH"] = f"{env['JAVA_HOME']}/bin{os.pathsep}{env.get('PATH', '')}"
    env.setdefault("ANDROID_HOME", str(Path.home() / "Android/Sdk"))
    return env


def adb_path() -> str:
    if configured := os.environ.get("AVERTLY_ADB"):
        return configured
    adb = Path(tool_env()["ANDROID_HOME"]) / "platform-tools/adb"
    if adb.exists():
        return str(adb)
    if found := shutil.which("adb"):
        return found
    raise DevError("adb not found; install platform-tools (see CONTRIBUTING.md)")


def run(command: Sequence[str], *, cwd: Path = ROOT) -> None:
    print("$", " ".join(command), file=sys.stderr)
    if subprocess.run(command, cwd=cwd, env=tool_env(), check=False).returncode:
        raise DevError(f"{command[0]} failed")


def adb_command(*args: str) -> list[str]:
    """adb with the selected device; passed as -s because Windows' adb.exe doesn't see Linux variables."""
    serial = os.environ.get("ANDROID_SERIAL")
    return [adb_path(), *(["-s", serial] if serial else []), *args]


def adb(*args: str) -> None:
    run(adb_command(*args))


def adb_file(path: Path) -> str:
    """Path as the configured adb sees it: Windows' adb.exe needs a Windows path."""
    if adb_path().endswith(".exe"):
        return subprocess.run(["wslpath", "-w", str(path)], capture_output=True, text=True, check=True).stdout.strip()
    return str(path)


def select_device(wanted: str) -> None:
    """Point adb at a device: `phone`, `emulator`, or part of a serial or model from `devices`."""
    listing = subprocess.run(
        [adb_path(), "devices", "-l"], capture_output=True, text=True, env=tool_env(), check=True
    ).stdout
    devices = {}
    for line in listing.splitlines()[1:]:
        if len(fields := line.split()) >= 2 and fields[1] == "device":
            devices[fields[0]] = " ".join(f for f in fields[2:] if not f.startswith("transport_id:"))
    if wanted == "emulator":
        matches = {s: d for s, d in devices.items() if s.startswith("emulator-")}
    elif wanted == "phone":
        matches = {s: d for s, d in devices.items() if not s.startswith("emulator-")}
    else:
        matches = {s: d for s, d in devices.items() if wanted.lower() in f"{s} {d}".lower()}
    if not matches:
        raise DevError(f"no connected device matches {wanted!r}; see `dev/dev.py devices`")
    # A phone on wireless debugging is often listed twice: by IP and by its stable mDNS name
    if len(set(matches.values())) > 1:
        raise DevError(f"{wanted!r} matches several devices: {', '.join(matches)}; be more specific")
    serial = sorted(matches, key=lambda s: "_adb-tls-connect" not in s)[0]
    model = re.search(r"model:(\S+)", matches[serial])
    print(f"Device: {serial}" + (f" ({model[1]})" if model else ""), file=sys.stderr)
    os.environ["ANDROID_SERIAL"] = serial


# App


def cmd_build(args: argparse.Namespace) -> None:
    if args.release:
        # Shrunk with R8 like a real release, but the development build signed with the debug key, so it installs
        # over a debug build and never over the app
        run(["./gradlew", "assembleRelease", "-Pavertly.debugSigned"], cwd=ANDROID)
    else:
        run(["./gradlew", "assembleDebug"], cwd=ANDROID)


def cmd_install(args: argparse.Namespace) -> None:
    if not args.no_build:
        cmd_build(args)
    if args.fresh:
        # Uninstalling also drops special permissions (full screen, battery exemption) that `pm clear` keeps
        print("$ adb uninstall", PACKAGE, file=sys.stderr)
        subprocess.run(adb_command("uninstall", PACKAGE), env=tool_env(), check=False)
    adb("install", "-r", adb_file(RELEASE_APK if args.release else APK))
    adb("shell", "am", "start", "-n", LAUNCH_ACTIVITY)


def stream(command: Sequence[str], *, follow: bool, keep: Callable[[str], bool] = lambda _: True) -> None:
    """Print a command's output line by line; with `follow`, until Ctrl+C.

    The command never gets the terminal: Windows programs like adb.exe would switch it to raw mode through WSL
    interop and swallow Ctrl+C.
    """
    if follow:
        print("Following the log; stop with Ctrl+C (not available in Claude Code's ! prompt).", file=sys.stderr)
    process = subprocess.Popen(
        command,
        cwd=ROOT,
        env=tool_env(),
        stdin=subprocess.DEVNULL,
        stdout=subprocess.PIPE,
        stderr=subprocess.STDOUT,
        text=True,
        errors="replace",
    )
    assert process.stdout
    try:
        for line in process.stdout:
            if keep(line):
                print(line.rstrip("\r\n"), flush=True)
    except KeyboardInterrupt:
        pass
    finally:
        process.terminate()
        try:
            process.wait(timeout=3)
        except subprocess.TimeoutExpired:
            process.kill()


def cmd_logs(args: argparse.Namespace) -> None:
    stream(adb_command("logcat", *([] if args.follow else ["-d"]), *LOG_TAGS), follow=args.follow)


def cmd_pair(args: argparse.Namespace) -> None:
    adb("pair", args.address)


def cmd_connect(args: argparse.Namespace) -> None:
    adb("connect", args.address)


def cmd_devices(_: argparse.Namespace) -> None:
    adb("devices", "-l")


def cmd_doze(args: argparse.Namespace) -> None:
    if args.state == "on":
        # Doze needs the screen off and no charger
        adb("shell", "input", "keyevent", "KEYCODE_SLEEP")
        adb("shell", "dumpsys", "battery", "unplug")
        adb("shell", "dumpsys", "deviceidle", "force-idle")
    elif args.state == "off":
        adb("shell", "dumpsys", "deviceidle", "unforce")
        adb("shell", "dumpsys", "battery", "reset")
        # unforce alone leaves the device idle; toggling deep Doze resets it
        adb("shell", "dumpsys", "deviceidle", "disable", "deep")
        adb("shell", "dumpsys", "deviceidle", "enable", "deep")
        adb("shell", "input", "keyevent", "KEYCODE_WAKEUP")
    else:
        adb("shell", "dumpsys", "deviceidle", "get", "deep")


def cmd_offline(args: argparse.Namespace) -> None:
    if args.state == "on":
        # A debugging firewall chain, off on normal phones; only Avertly loses its network, pushes still arrive
        adb("shell", "cmd", "connectivity", "set-chain3-enabled", "true")
        adb("shell", "cmd", "connectivity", "set-package-networking-enabled", "false", PACKAGE)
    elif args.state == "off":
        adb("shell", "cmd", "connectivity", "set-package-networking-enabled", "true", PACKAGE)
        adb("shell", "cmd", "connectivity", "set-chain3-enabled", "false")
    else:
        adb("shell", "cmd", "connectivity", "get-package-networking-enabled", PACKAGE)


def cmd_unreachable(args: argparse.Namespace) -> None:
    if args.state == "on":
        # Disabled apps get no broadcasts; their data, login and key stay
        adb("shell", "pm", "disable-user", PACKAGE)
    elif args.state == "off":
        adb("shell", "pm", "enable", PACKAGE)
    else:
        adb("shell", "pm", "list", "packages", "-d", PACKAGE)


# Dev stack


HA_CONFIG = ROOT / "dev" / "ha-config"
# Mounted read-only into the dev HA, so HA writes no bytecode into it
DEV_INTEGRATION = ROOT / "dev" / "ha-integration"
UI_FILES = ("automations.yaml", "scripts.yaml", "scenes.yaml")


def prepare_ha_config() -> None:
    """The files configuration.yaml includes, HA fails to start without them; and the integration."""
    for name in UI_FILES:
        if not (path := HA_CONFIG / name).exists():
            path.write_text("[]\n")
    copy_integration()


def dev_version(version: str) -> str:
    """The commit of the working copy, as the app's dev builds name it: 1.1.0+dev.a1b2c3d(.dirty).

    `.dirty` only where the version stays within the protocol's 32 characters.
    """
    commit = subprocess.run(
        ["git", "rev-parse", "--short=7", "HEAD"], cwd=ROOT, capture_output=True, text=True, check=False
    ).stdout.strip()
    dirty = subprocess.run(["git", "status", "--porcelain"], cwd=ROOT, capture_output=True, text=True, check=False)
    name = f"{version}+dev.{commit or 'unknown'}"
    return f"{name}.dirty" if dirty.stdout.strip() and len(name) + 6 <= 32 else name


def copy_integration() -> None:
    """The dev HA runs a copy whose manifest names the commit, so HA and the app show a dev version."""
    shutil.rmtree(DEV_INTEGRATION, ignore_errors=True)
    shutil.copytree(INTEGRATION, DEV_INTEGRATION, ignore=shutil.ignore_patterns("__pycache__"))
    manifest = DEV_INTEGRATION / "manifest.json"
    data = json.loads(manifest.read_text())
    data["version"] = dev_version(data["version"])
    manifest.write_text(json.dumps(data, indent=2) + "\n")


def cmd_up(_: argparse.Namespace) -> None:
    prepare_ha_config()
    run([*COMPOSE, "up", "-d"])


def cmd_down(_: argparse.Namespace) -> None:
    run([*COMPOSE, "down"])


def cmd_restart(_: argparse.Namespace) -> None:
    prepare_ha_config()
    run([*COMPOSE, "restart", "homeassistant"])


def integration_files() -> dict[Path, int]:
    """Modification times of the integration's files; HA's bytecode cache is left out."""
    return {
        path: path.stat().st_mtime_ns
        for path in INTEGRATION.rglob("*")
        if path.is_file() and "__pycache__" not in path.parts
    }


def cmd_watch(_: argparse.Namespace) -> None:
    """HA loads code and translations only at startup, so every change needs a restart."""
    print(f"Watching {INTEGRATION.relative_to(ROOT)}; Ctrl+C to stop")
    known = integration_files()
    changed_at: float | None = None
    try:
        while True:
            time.sleep(WATCH_INTERVAL)
            if (current := integration_files()) != known:
                known, changed_at = current, time.monotonic()
            # Editors and formatters write several files in a row: wait until it is quiet
            if changed_at is not None and time.monotonic() - changed_at >= WATCH_QUIET:
                changed_at = None
                print(time.strftime("%H:%M:%S"), "integration changed, restarting Home Assistant")
                cmd_restart(argparse.Namespace())
    except KeyboardInterrupt:
        pass


def cmd_ha_logs(args: argparse.Namespace) -> None:
    command = [*COMPOSE, "logs", *(["--follow"] if args.follow else []), "--since", "10m", "homeassistant"]
    stream(command, follow=args.follow, keep=lambda line: "avertly" in line.lower())


def ha_url() -> str:
    return setting("AVERTLY_HA_URL", "http://localhost:8123").rstrip("/")


def ha_request(
    method: str,
    path: str,
    data: dict | None = None,
    *,
    token: str | None = None,
    anonymous: bool = False,
    form: dict | None = None,
) -> tuple[int, object]:
    """A request to the dev HA with a token from `app_login`; returns the status and the parsed body.
    HA's login endpoints are called `anonymous`, `form` sends form data.
    """
    url = ha_url()
    if form is not None:
        body, headers = urllib.parse.urlencode(form).encode(), {"Content-Type": "application/x-www-form-urlencoded"}
    else:
        body, headers = None if data is None else json.dumps(data).encode(), {"Content-Type": "application/json"}
    if not anonymous:
        headers["Authorization"] = f"Bearer {token}"
    request = urllib.request.Request(f"{url}{path}", method=method, data=body, headers=headers)
    try:
        with urllib.request.urlopen(request, timeout=30) as reply:
            status, raw = reply.status, reply.read()
    except urllib.error.HTTPError as err:
        status, raw = err.code, err.read()
    except urllib.error.URLError as err:
        raise DevError(f"Home Assistant not reachable at {url}: {err.reason}") from None
    try:
        return status, json.loads(raw) if raw else None
    except ValueError:
        return status, raw.decode(errors="replace")


@contextlib.contextmanager
def app_login() -> Iterator[str]:
    """An access token issued like the app's, since the Avertly API answers only those: HA's login flow
    with the app's client ID and PKCE, user and password from `dev/.env`. Revoked afterwards, so no
    login is left behind in HA.
    """
    client_id, redirect_uri = f"{ha_url()}/api/avertly/client", f"{ha_url()}/api/avertly/auth-callback"
    verifier = secrets.token_urlsafe(32)
    challenge = base64.urlsafe_b64encode(hashlib.sha256(verifier.encode()).digest()).rstrip(b"=").decode()
    status, flow = ha_request(
        "POST",
        "/auth/login_flow",
        {
            "client_id": client_id,
            "handler": ["homeassistant", None],
            "redirect_uri": redirect_uri,
            "code_challenge": challenge,
            "code_challenge_method": "S256",
        },
        anonymous=True,
    )
    if status >= 400 or not isinstance(flow, dict):
        raise DevError(f"Login failed: HTTP {status}")
    status, step = ha_request(
        "POST",
        f"/auth/login_flow/{flow['flow_id']}",
        {
            "client_id": client_id,
            "username": setting("AVERTLY_HA_USER"),
            "password": setting("AVERTLY_HA_PASSWORD"),
        },
        anonymous=True,
    )
    if not isinstance(step, dict) or step.get("type") != "create_entry":
        # No details: the reply may echo the input
        raise DevError("Login failed: wrong user or password, or the user needs a second factor")
    status, tokens = ha_request(
        "POST",
        "/auth/token",
        anonymous=True,
        form={
            "grant_type": "authorization_code",
            "code": step["result"],
            "client_id": client_id,
            "code_verifier": verifier,
        },
    )
    if status >= 400 or not isinstance(tokens, dict):
        raise DevError(f"Login failed: HTTP {status}")
    try:
        yield tokens["access_token"]
    finally:
        ha_request("POST", "/auth/revoke", anonymous=True, form={"token": tokens["refresh_token"]})


def call_action(action: str, data: dict, *, response: bool = False) -> dict | None:
    path = f"/api/services/avertly/{action}{'?return_response' if response else ''}"
    with app_login() as token:
        status, body = ha_request("POST", path, data, token=token)
    if status >= 400:
        raise DevError(f"avertly.{action} failed: HTTP {status} {body}")
    return body.get("service_response") if response and isinstance(body, dict) else None


# Keys and one-time codes never reach the terminal (docs/technical/security.md)
SECRET_FIELDS = {"key", "code"}


def redacted(value: object) -> object:
    if isinstance(value, dict):
        return {k: "<redacted>" if k in SECRET_FIELDS else redacted(v) for k, v in value.items()}
    if isinstance(value, list):
        return [redacted(v) for v in value]
    return value


def cmd_api(args: argparse.Namespace) -> None:
    """Calls the integration API signed in like the app; secrets in the reply are redacted."""
    data = json.loads(args.body) if args.body else None
    with app_login() as token:
        status, body = ha_request(args.method.upper(), f"/api/avertly/{args.path.lstrip('/')}", data, token=token)
    print(f"HTTP {status}")
    if body is not None:
        print(json.dumps(redacted(body), indent=2, ensure_ascii=False))


def look(args: argparse.Namespace) -> dict[str, str]:
    """Icon and color for an alarm, as far as given; the integration and the app check them."""
    return {k: v for k, v in (("icon", args.icon), ("color", args.color)) if v}


def add_look(parser: argparse.ArgumentParser) -> None:
    parser.add_argument("--icon", help="Material Design Icon, e.g. mdi:fire")
    parser.add_argument("--color", help="HA theme color name, e.g. deep-orange or black")


def cmd_trigger(args: argparse.Namespace) -> None:
    data = {"title": args.title, "level": args.level}
    if args.text:
        data["text"] = args.text
    if args.auto_end:
        data["auto_end_after"] = args.auto_end
    data |= look(args)
    response = call_action("trigger", data, response=True) or {}
    print(response.get("alarm_id"))


def cmd_end(args: argparse.Namespace) -> None:
    call_action("end", {"alarm_id": args.alarm_id} if args.alarm_id else {"all_alarms": True})


# Direct pushes, bypassing Home Assistant and the Companion app


def stored_key(installation_id: str) -> tuple[str, str]:
    """Key ID and key of the installation from the dev HA's storage, read inside the container: the file is root's."""
    from custom_components.avertly.const import STORAGE_FOLDER

    reply = subprocess.run(
        [*COMPOSE, "exec", "-T", "homeassistant", "cat", f"/config/.storage/{STORAGE_FOLDER}/installations"],
        capture_output=True,
        text=True,
        check=False,
    )
    if reply.returncode:
        raise DevError("the dev HA's storage is not readable; is the dev stack up (`dev/dev.py up`)?")
    for stored in json.loads(reply.stdout)["data"]["installations"]:
        if stored["installation_id"] == installation_id and stored.get("kid"):
            return stored["kid"], stored["key"]
    raise DevError(f"installation {installation_id} has no key in the dev HA; pair the app first")


def cmd_push(args: argparse.Namespace) -> None:
    sys.path.insert(0, str(ROOT))
    from custom_components.avertly.const import Level
    from custom_components.avertly.crypto import Key, b64decode, encrypt
    from custom_components.avertly.messages import (
        AlarmContent,
        PushMessage,
        alarm_message,
        check_message,
        ended_message,
        new_id,
    )

    # The API hands each key out once, to the app; the dev HA's storage has the one pushes use. Only kept in memory.
    installation = args.installation or setting("AVERTLY_INSTALLATION")
    kid, secret = stored_key(installation)
    key = Key(kid, b64decode(secret))
    now = int(time.time())
    kind = args.kind

    def alarm(level: Level = Level.EMERGENCY, age: int = 0, alarm_id: str | None = None) -> PushMessage:
        ts = now - age
        content = AlarmContent(
            alarm_id=alarm_id or new_id(),
            alarm_type="dev",
            level=level,
            title=args.title or f"Test: {kind}",
            text=PUSH_KINDS[kind],
            started=ts,
            **look(args),
        )
        return alarm_message(content, ts=ts)

    def send(message: PushMessage, *, with_key: Key = key, tamper: bool = False) -> None:
        envelope = encrypt(with_key, message.encode())
        p = envelope.p
        if tamper:
            p = p[:-1] + ("A" if p[-1] != "A" else "B")
        extras = ["--es", "v", envelope.v, "--es", "kid", envelope.kid, "--es", "p", p]
        adb("shell", "am", "broadcast", "-a", PUSH_ACTION, "-n", RECEIVER, *extras)

    match kind:
        case "alarm":
            message = alarm()
            LAST_ALARM_FILE.write_text(message.data["alarm_id"], encoding="utf-8")
            send(message)
        case "info":
            send(alarm(Level.INFO))
        case "delayed":
            send(alarm(age=10 * 60))
        case "old":
            send(alarm(age=2 * 60 * 60))
        case "ended":
            if not LAST_ALARM_FILE.exists():
                raise DevError("no alarm to end; run `dev/dev.py push alarm` first")
            send(ended_message(LAST_ALARM_FILE.read_text(encoding="utf-8")))
        case "after-ended":
            alarm_id = new_id()
            send(ended_message(alarm_id))
            send(alarm(alarm_id=alarm_id))
        case "replay":
            message = alarm()
            send(message)
            send(message)
        case "future":
            send(alarm(age=-10 * 60))
        case "tampered":
            send(alarm(), tamper=True)
        case "wrong-key":
            # Same kid, different secret: the app finds the key but the tag check fails
            send(alarm(), with_key=Key(key.kid, Key.generate().secret))
        case "check":
            send(check_message(new_id()))
    print("Check the result with `dev/dev.py logs`", file=sys.stderr)


# Checks


HASSFEST_IMAGE = "ghcr.io/home-assistant/hassfest"


def cmd_hassfest(_: argparse.Namespace) -> None:
    """HA's own validation of manifest, translations, services and icons.

    Copied into the container instead of mounted: on a CI runner the Docker host does not see the
    job's paths.
    """
    run(["docker", "pull", "--quiet", HASSFEST_IMAGE])
    container = subprocess.run(
        ["docker", "create", HASSFEST_IMAGE], capture_output=True, text=True, check=True
    ).stdout.strip()
    try:
        run(["docker", "cp", str(INTEGRATION.parent), f"{container}:/github/workspace/"])
        run(["docker", "start", "--attach", container])
    finally:
        subprocess.run(["docker", "rm", container], capture_output=True, check=False)


def cmd_check(args: argparse.Namespace) -> None:
    """What CI runs. New files must be known to git for pre-commit to check them."""
    untracked = subprocess.run(
        ["git", "ls-files", "--others", "--exclude-standard"], cwd=ROOT, capture_output=True, text=True, check=True
    ).stdout.split()
    if untracked:
        print(f"Note: {len(untracked)} untracked files are skipped by pre-commit; `git add -N .` includes them")
    run(["pre-commit", "run", "--all-files"])
    run(["uv", "run", "pytest"])
    cmd_hassfest(args)
    # The release build runs R8, which fails on missing keep rules
    run(["./gradlew", "lintDebug", "testDebugUnitTest", "assembleDebug", "assembleRelease"], cwd=ANDROID)
    if args.device:
        device_tests()
    else:
        print("Device tests skipped; `dev/dev.py check --device emulator` runs them")


def device_tests() -> None:
    """The app's device tests with the configured adb, as Gradle's connected tests only see the WSL adb.

    Like those, the orchestrator runs each test in its own process with the app's data cleared.
    """
    run(["./gradlew", "assembleDebug", "assembleDebugAndroidTest", "deviceTestTools"], cwd=ANDROID)
    sdk = int(
        subprocess.run(
            adb_command("shell", "getprop", "ro.build.version.sdk"),
            capture_output=True,
            text=True,
            env=tool_env(),
            check=True,
        ).stdout
    )
    # Android 11+ hides other apps; Gradle installs the orchestrator queryable too
    queryable = ["--force-queryable"] if sdk >= 30 else []
    for tool in sorted(DEVICE_TEST_TOOLS.glob("*.apk")):
        adb("install", "-r", "-t", *queryable, adb_file(tool))
    adb("install", "-r", "-t", adb_file(APK))
    adb("install", "-r", "-t", adb_file(DEVICE_TEST_APK))
    instrument = (
        "CLASSPATH=$(pm path androidx.test.services) app_process / androidx.test.services.shellexecutor.ShellMain"
        f" am instrument -w -e targetInstrumentation {TEST_RUNNER} -e clearPackageData true {ORCHESTRATOR}"
    )
    print("$ adb shell am instrument …", file=sys.stderr)
    result = subprocess.run(
        adb_command("shell", instrument), capture_output=True, text=True, env=tool_env(), check=False
    )
    print(result.stdout.strip())
    # am instrument exits 0 on failures too; an empty run fails as well
    passed = re.search(r"^OK \((\d+) tests?\)", result.stdout, re.MULTILINE)
    if not passed or passed.group(1) == "0":
        raise DevError("device tests failed")


def parser() -> argparse.ArgumentParser:
    root = argparse.ArgumentParser(prog="dev/dev.py", description=__doc__.splitlines()[0])
    commands = root.add_subparsers(dest="command", required=True, metavar="command")

    device = argparse.ArgumentParser(add_help=False)
    device.add_argument(
        "-d", "--device", help="phone, emulator, or part of a serial or model (default: AVERTLY_DEVICE)"
    )
    follow = argparse.ArgumentParser(add_help=False)
    follow.add_argument("--follow", action="store_true", help="keep following the log until Ctrl+C")

    def add(
        name: str,
        handler,
        help_: str,
        *,
        uses_device: bool = False,
        uses_env: bool = False,
        parents: Sequence[argparse.ArgumentParser] = (),
    ) -> argparse.ArgumentParser:
        """A command; `uses_env` for those that need `dev/.env`, which every adb command does for AVERTLY_ADB."""
        sub = commands.add_parser(
            name, help=help_, description=help_, parents=[*([device] if uses_device else []), *parents]
        )
        sub.set_defaults(handler=handler, uses_env=uses_env or uses_device, uses_device=uses_device)
        return sub

    release = argparse.ArgumentParser(add_help=False)
    release.add_argument(
        "--release", action="store_true", help="release build shrunk with R8, signed with the debug key for testing"
    )
    add("build", cmd_build, "build the debug APK", parents=[release])
    install = add("install", cmd_install, "build, install and start the app", uses_device=True, parents=[release])
    install.add_argument("--no-build", action="store_true", help="install the last build")
    install.add_argument(
        "--fresh",
        action="store_true",
        help="uninstall first: removes the key, data and all permissions, like a first install",
    )
    api = add("api", cmd_api, "call the integration API like the app, e.g. `api get installations/<id>`", uses_env=True)
    api.add_argument("method", choices=["get", "post", "delete"])
    api.add_argument("path", help="below /api/avertly/, e.g. installations or installations/<id>/pairing")
    api.add_argument("body", nargs="?", help="JSON request body")
    add("logs", cmd_logs, "app logs: pushes, failures and crashes", uses_device=True, parents=[follow])
    add("pair", cmd_pair, "pair with a phone for wireless debugging", uses_env=True).add_argument(
        "address", help="ip:pairing-port"
    )
    add("connect", cmd_connect, "connect to a paired phone", uses_env=True).add_argument("address", help="ip:port")
    add("devices", cmd_devices, "list connected devices", uses_env=True)
    add(
        "doze", cmd_doze, "force Doze like after a long idle time, e.g. to test push priority", uses_device=True
    ).add_argument("state", choices=["on", "off", "status"])
    add(
        "offline",
        cmd_offline,
        "cut Avertly alone off the network: pushes arrive, reports to HA do not, e.g. to test the fallback",
        uses_device=True,
    ).add_argument("state", choices=["on", "off", "status"])
    add(
        "unreachable",
        cmd_unreachable,
        "disable Avertly, so pushes do not reach it at all, e.g. to test the fallback; data and login stay",
        uses_device=True,
    ).add_argument("state", choices=["on", "off", "status"])

    add("hassfest", cmd_hassfest, "validate the integration with Home Assistant's hassfest (needs Docker)")
    add("up", cmd_up, "start the dev stack")
    add("down", cmd_down, "stop the dev stack")
    add("restart", cmd_restart, "restart Home Assistant, e.g. after integration changes")
    add("watch", cmd_watch, "restart Home Assistant whenever the integration changes, until Ctrl+C")
    add("ha-logs", cmd_ha_logs, "Home Assistant log lines about Avertly from the last 10 minutes", parents=[follow])

    trigger = add("trigger", cmd_trigger, "trigger an alarm through Home Assistant; prints the alarm ID", uses_env=True)
    trigger.add_argument("title", nargs="?", default="Test alarm")
    trigger.add_argument("--text")
    # HA's action schema checks it, so the levels live in one place
    trigger.add_argument("--level", default="emergency", help="alarm level (default: emergency)")
    trigger.add_argument("--auto-end", type=int, metavar="SECONDS")
    add_look(trigger)
    add("end", cmd_end, "end an alarm, or all active alarms", uses_env=True).add_argument("alarm_id", nargs="?")

    push = add("push", cmd_push, "send a push straight to the app over adb, without Home Assistant", uses_device=True)
    push.formatter_class = argparse.RawDescriptionHelpFormatter
    push.epilog = "kinds:\n" + "\n".join(f"  {k:<12} {v}" for k, v in PUSH_KINDS.items())
    push.add_argument("kind", choices=PUSH_KINDS, metavar="kind", help="what to send, see below")
    push.add_argument("--title")
    add_look(push)
    push.add_argument(
        "--installation", help="installation ID from the app's debug screen (default: AVERTLY_INSTALLATION)"
    )

    check = add("check", cmd_check, "run everything CI runs; with --device also the device tests")
    # Not the shared option: no default device, as the tests clear the app's data there
    check.add_argument(
        "-d", "--device", help="also run the device tests there (emulator, phone, …); clears the app's data"
    )
    return root


def main() -> int:
    args = parser().parse_args()
    device_tests_on = args.device if args.handler is cmd_check else None
    if args.uses_env or device_tests_on:
        load_env()
    try:
        if device_tests_on:
            select_device(device_tests_on)
        elif args.uses_device and (wanted := args.device or os.environ.get("AVERTLY_DEVICE")):
            select_device(wanted)
        args.handler(args)
    except DevError as err:
        print(f"error: {err}", file=sys.stderr)
        return 1
    except KeyboardInterrupt:
        return 130
    return 0


if __name__ == "__main__":
    sys.exit(main())
