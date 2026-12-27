"""Paths, settings, running commands and registering them; shared by every area."""

import argparse
import os
import shutil
import subprocess
import sys
from collections.abc import Callable, Sequence
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
ANDROID = ROOT / "android"
COMPOSE = ["docker", "compose", "-f", str(ROOT / "dev/compose.yaml")]
ENV_FILE = ROOT / "dev/.env"
INTEGRATION = ROOT / "custom_components/avertly"
SITE = ROOT / "site"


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
    # An empty value, as dev/.env.example leaves them, counts as not set
    value = os.environ.get(name) or default
    if not value:
        raise DevError(f"{name} is not set; add it to dev/.env (see dev/.env.example)")
    return value


def newest_node() -> Path | None:
    """The newest Node from nvm, whose PATH only shells that read ~/.bashrc get."""
    versions = (Path.home() / ".nvm/versions/node").glob("v*/bin")
    return max(versions, key=lambda bin_: tuple(int(n) for n in bin_.parent.name[1:].split(".")), default=None)


def tool_env() -> dict[str, str]:
    """Environment with Java, Node and the Android SDK, also in shells that skip ~/.bashrc."""
    env = dict(os.environ)
    if not shutil.which("node", path=env.get("PATH")) and (node := newest_node()):
        env["PATH"] = f"{node}{os.pathsep}{env.get('PATH', '')}"
    if "JAVA_HOME" not in env and (jdks := sorted(Path.home().glob(".local/jdks/jdk-21*"))):
        env["JAVA_HOME"] = str(jdks[-1])
    if "JAVA_HOME" in env:
        # ktfmt in pre-commit calls `java` from PATH
        env["PATH"] = f"{env['JAVA_HOME']}/bin{os.pathsep}{env.get('PATH', '')}"
    env.setdefault("ANDROID_HOME", str(Path.home() / "Android/Sdk"))
    return env


def run(command: Sequence[str], *, cwd: Path = ROOT) -> None:
    print("$", " ".join(command), file=sys.stderr)
    if subprocess.run(command, cwd=cwd, env=tool_env(), check=False).returncode:
        raise DevError(f"{command[0]} failed")


def stream(command: Sequence[str], *, follow: bool, keep: Callable[[str], bool] = lambda _: True) -> None:
    """Print a command's output line by line; with `follow`, until Ctrl+C.

    The command never gets the terminal: Windows programs like adb.exe would switch it to raw mode through WSL
    interop and swallow Ctrl+C.
    """
    if follow:
        print("Following the log; stop with Ctrl+C (not available in an AI assistant's shell).", file=sys.stderr)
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


# Shared options
DEVICE = argparse.ArgumentParser(add_help=False)
DEVICE.add_argument("-d", "--device", help="phone, emulator, or part of a serial or model (default: AVERTLY_DEVICE)")
FOLLOW = argparse.ArgumentParser(add_help=False)
FOLLOW.add_argument("--follow", action="store_true", help="keep following the log until Ctrl+C")


def add(
    commands: argparse._SubParsersAction,
    name: str,
    handler: Callable[[argparse.Namespace], None],
    help_: str,
    *,
    uses_device: bool = False,
    uses_env: bool = False,
    parents: Sequence[argparse.ArgumentParser] = (),
) -> argparse.ArgumentParser:
    """A command; `uses_env` for those that need `dev/.env`, which every adb command does for AVERTLY_ADB."""
    sub = commands.add_parser(
        name, help=help_, description=help_, parents=[*([DEVICE] if uses_device else []), *parents]
    )
    sub.set_defaults(handler=handler, uses_env=uses_env or uses_device, uses_device=uses_device, device_tests=False)
    return sub
