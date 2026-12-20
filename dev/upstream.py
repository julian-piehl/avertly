#!/usr/bin/env python3
"""Check what may change upstream without a change in this repository.

Run `uv run dev/upstream.py`; CI runs it weekly (`upstream.yaml`). Each check is a function in CHECKS that returns
None when all is well, or what needs doing. Exits with 1 when any check needs something.
"""

import json
import re
import sys
import urllib.request
from collections.abc import Callable
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
RELAY = "https://raw.githubusercontent.com/home-assistant/mobile-apps-fcm-push/master/functions/android.js"
TEST_PACKAGE = "pytest-homeassistant-custom-component"


def fetch(url: str) -> str:
    with urllib.request.urlopen(url, timeout=30) as response:
        return response.read().decode()


def ha_version(version: str) -> tuple[int, ...]:
    return tuple(int(part) for part in re.findall(r"\d+", version)[:3])


def relay_quota() -> str | None:
    """Alarms travel as `command_broadcast_intent`, which the Companion push relay keeps out of its daily quota."""
    exempt = re.search(r"androidMessagesToIgnore = \[(.*?)\]", fetch(RELAY), re.DOTALL)
    if not exempt:
        return f"The relay's list of messages exempt from the quota is gone from {RELAY}; check how it counts now."
    if "'command_broadcast_intent'" not in exempt.group(1):
        return (
            "`command_broadcast_intent` is no longer exempt from the relay's daily quota of 500 per device: "
            "alarms now compete with all other notifications (docs/technical/planning/README.md, open checks)."
        )
    return None


def test_package() -> str | None:
    """The tests run on the HA minimum once the test package supports it (docs/technical/planning/README.md)."""
    minimum = ha_version(json.loads((ROOT / "hacs.json").read_text())["homeassistant"])
    pinned = re.search(rf'"{TEST_PACKAGE}==([\d.]+)"', (ROOT / "pyproject.toml").read_text()).group(1)
    info = json.loads(fetch(f"https://pypi.org/pypi/{TEST_PACKAGE}/json"))

    def tested(release: dict) -> tuple[int, ...]:
        pin = next(r for r in release["requires_dist"] if r.startswith("homeassistant=="))
        return ha_version(pin)

    pinned_info = json.loads(fetch(f"https://pypi.org/pypi/{TEST_PACKAGE}/{pinned}/json"))["info"]
    if tested(pinned_info) >= minimum:
        return None
    if tested(info["info"]) >= minimum:
        return (
            f"{TEST_PACKAGE} {info['info']['version']} supports the HA minimum; update it from {pinned} so the "
            "tests run on the minimum."
        )
    return None


CHECKS: list[Callable[[], str | None]] = [relay_quota, test_package]


def main() -> int:
    failed = False
    for check in CHECKS:
        try:
            result = check()
        except Exception as error:
            result = f"The check failed to run: {error!r}"
        print(f"{'FAIL' if result else 'ok  '} {check.__name__}{': ' + result if result else ''}")
        failed |= bool(result)
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main())
