"""The development build on a phone or emulator over adb."""

import argparse
import os
import re
import shutil
import subprocess
import sys
from pathlib import Path

from .common import ANDROID, FOLLOW, DevError, add, run, stream, tool_env

APK = ANDROID / "app/build/outputs/apk/debug/app-debug.apk"
RELEASE_APK = ANDROID / "app/build/outputs/apk/release/app-release.apk"

# Every helper works on the development build only, which installs next to the app and never touches it
# (docs/technical/development/dev-app.md); class names keep the app's namespace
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


def adb_path() -> str:
    if configured := os.environ.get("AVERTLY_ADB"):
        return configured
    adb = Path(tool_env()["ANDROID_HOME"]) / "platform-tools/adb"
    if adb.exists():
        return str(adb)
    if found := shutil.which("adb"):
        return found
    raise DevError("adb not found; install platform-tools (see CONTRIBUTING.md)")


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
        # A debugging firewall chain, off on normal devices; only Avertly loses its network, pushes still arrive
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


def register(commands: argparse._SubParsersAction) -> None:
    release = argparse.ArgumentParser(add_help=False)
    release.add_argument(
        "--release", action="store_true", help="release build shrunk with R8, signed with the debug key for testing"
    )
    add(commands, "build", cmd_build, "build the debug APK", parents=[release])
    install = add(
        commands, "install", cmd_install, "build, install and start the app", uses_device=True, parents=[release]
    )
    install.add_argument("--no-build", action="store_true", help="install the last build")
    install.add_argument(
        "--fresh",
        action="store_true",
        help="uninstall first: removes the key, data and all permissions, like a first install",
    )
    add(commands, "logs", cmd_logs, "app logs: pushes, failures and crashes", uses_device=True, parents=[FOLLOW])
    add(commands, "pair", cmd_pair, "pair with a device for wireless debugging", uses_env=True).add_argument(
        "address", help="ip:pairing-port"
    )
    add(commands, "connect", cmd_connect, "connect to a paired device", uses_env=True).add_argument(
        "address", help="ip:port"
    )
    add(commands, "devices", cmd_devices, "list connected devices", uses_env=True)
    add(
        commands,
        "doze",
        cmd_doze,
        "force Doze like after a long idle time, e.g. to test push priority",
        uses_device=True,
    ).add_argument("state", choices=["on", "off", "status"])
    add(
        commands,
        "offline",
        cmd_offline,
        "cut Avertly alone off the network: pushes arrive, reports to HA do not, e.g. to test the fallback",
        uses_device=True,
    ).add_argument("state", choices=["on", "off", "status"])
    add(
        commands,
        "unreachable",
        cmd_unreachable,
        "disable Avertly, so pushes do not reach it at all, e.g. to test the fallback; data and login stay",
        uses_device=True,
    ).add_argument("state", choices=["on", "off", "status"])
