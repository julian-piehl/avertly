#!/usr/bin/env -S uv run python
"""Development helper for Avertly; run from the repository root, see CONTRIBUTING.md.

Settings come from the environment or `dev/.env` (see `dev/.env.example`), which only the commands that use HA or
adb read. Tokens and keys are never printed.
"""

import argparse
import os
import sys

from devtools import android, checks, docs, ha, ha_states, push, screenshots, stack
from devtools.android import select_device
from devtools.common import DevError, load_env

AREAS = (android, stack, ha_states, ha, push, docs, screenshots, checks)


def parser() -> argparse.ArgumentParser:
    root = argparse.ArgumentParser(prog="dev/dev.py", description=__doc__.splitlines()[0])
    commands = root.add_subparsers(dest="command", required=True, metavar="command")
    for area in AREAS:
        area.register(commands)
    return root


def main() -> int:
    args = parser().parse_args()
    device_tests_on = args.device if args.device_tests else None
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
