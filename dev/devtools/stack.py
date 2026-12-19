"""The dev stack in Docker: Home Assistant with the working copy of the integration, Scalar and Prism."""

import argparse
import json
import shutil
import subprocess
import time
from pathlib import Path

from .common import COMPOSE, FOLLOW, INTEGRATION, ROOT, add, run, stream

WATCH_INTERVAL = 1
WATCH_QUIET = 2
HA_CONFIG = ROOT / "dev" / "ha-config"
# Mounted read-only into the dev HA, so HA writes no bytecode into it
DEV_INTEGRATION = ROOT / "dev" / "ha-integration"
UI_FILES = ("automations.yaml", "scripts.yaml", "scenes.yaml")


def prepare_ha_config() -> None:
    """The files and folder configuration.yaml includes, HA fails to start without them; and the integration."""
    for name in UI_FILES:
        if not (path := HA_CONFIG / name).exists():
            path.write_text("[]\n")
    # configuration.yaml includes it; dev/dev.py ha-reset --demo puts its package there
    (HA_CONFIG / "packages").mkdir(exist_ok=True)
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
    """The dev HA runs a copy whose manifest names the commit, so HA and the app show a dev version.

    The folder itself is kept and only emptied: Docker Desktop's bind mount points to the folder it saw,
    and a container whose folder was replaced fails to restart.
    """
    DEV_INTEGRATION.mkdir(exist_ok=True)
    for path in DEV_INTEGRATION.iterdir():
        if path.is_dir():
            shutil.rmtree(path)
        else:
            path.unlink()
    shutil.copytree(INTEGRATION, DEV_INTEGRATION, ignore=shutil.ignore_patterns("__pycache__"), dirs_exist_ok=True)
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


def register(commands: argparse._SubParsersAction) -> None:
    add(commands, "up", cmd_up, "start the dev stack")
    add(commands, "down", cmd_down, "stop the dev stack")
    add(commands, "restart", cmd_restart, "restart Home Assistant, e.g. after integration changes")
    add(commands, "watch", cmd_watch, "restart Home Assistant whenever the integration changes, until Ctrl+C")
    add(
        commands,
        "ha-logs",
        cmd_ha_logs,
        "Home Assistant log lines about Avertly from the last 10 minutes",
        parents=[FOLLOW],
    )
