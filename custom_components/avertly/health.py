"""Repair issues per device: failed self-test checks, no report for long, or unusually many new keys."""

import time
from typing import TYPE_CHECKING

from homeassistant.core import HomeAssistant, callback
from homeassistant.helpers import issue_registry as ir

from .const import CHECK_SLOW_AFTER, DOMAIN, KEY_HANDOUTS_HINT, NOT_REPORTING_AFTER, SELF_TEST_CHECKS

if TYPE_CHECKING:
    from .installations import Installation

# The problem of a device that stopped talking to HA, next to the failed self-test checks
NOT_REPORTING = "not_reporting"
# The weekly silent test did not reach the app, or the app did not answer it
CHECK_FAILED = "check_failed"
# Silent tests reached the app late several times in a row
CHECK_SLOW = "check_slow"
# More new keys within a day than a reinstall or a lost answer explains: someone else may use the login
KEY_RENEWALS = "key_renewals"
# The app crashed; not a state like the others, so it stays until HA restarts or the admin ignores it
APP_CRASHED = "app_crashed"


def issue_id(installation_id: str, problem: str) -> str:
    return f"{installation_id}_{problem}"


def not_reporting(last_seen: int | None) -> bool:
    return last_seen is not None and time.time() - last_seen > NOT_REPORTING_AFTER


def problems(installation: Installation, key_handouts: int = 0) -> list[str]:
    """Failed checks, `not_reporting` when the device dropped out, `check_failed` after a failed silent test,
    `check_slow` after slow ones, `key_renewals` after unusually many new keys a day."""
    return [
        *(installation.failed_checks or []),
        *([NOT_REPORTING] if not_reporting(installation.last_seen) else []),
        *([CHECK_FAILED] if installation.check_failed else []),
        *([CHECK_SLOW] if installation.check_slow else []),
        *([KEY_RENEWALS] if key_handouts > KEY_HANDOUTS_HINT else []),
    ]


def issued_problems(hass: HomeAssistant, installation_id: str) -> set[str]:
    prefix = issue_id(installation_id, "")
    return {
        existing.removeprefix(prefix)
        for domain, existing in ir.async_get(hass).issues
        if domain == DOMAIN and existing.startswith(prefix) and existing != issue_id(installation_id, APP_CRASHED)
    }


@callback
def async_sync_issues(hass: HomeAssistant, installation_id: str, device: str, current: list[str]) -> None:
    """One issue per problem, so each explains its own fix on the device; solved ones go away."""
    for solved in issued_problems(hass, installation_id) - set(current):
        ir.async_delete_issue(hass, DOMAIN, issue_id(installation_id, solved))
    for problem in current:
        known = problem in SELF_TEST_CHECKS or problem in (NOT_REPORTING, CHECK_FAILED, CHECK_SLOW, KEY_RENEWALS)
        ir.async_create_issue(
            hass,
            DOMAIN,
            issue_id(installation_id, problem),
            is_fixable=False,
            # Alarms still ring with many new keys or late; the others can keep a device from ringing
            severity=ir.IssueSeverity.WARNING if problem in (KEY_RENEWALS, CHECK_SLOW) else ir.IssueSeverity.ERROR,
            translation_key=problem if known else "unknown_check",
            translation_placeholders={
                "device": device,
                "check": problem,
                "hours": str(NOT_REPORTING_AFTER // 3600),
                "count": str(KEY_HANDOUTS_HINT),
                "seconds": str(CHECK_SLOW_AFTER),
            },
        )


@callback
def async_crash_issue(hass: HomeAssistant, installation_id: str, device: str) -> None:
    """Not stored, so a restart removes it; a crash that is fixed by an update needs no lasting issue."""
    ir.async_create_issue(
        hass,
        DOMAIN,
        issue_id(installation_id, APP_CRASHED),
        is_fixable=False,
        is_persistent=False,
        severity=ir.IssueSeverity.WARNING,
        translation_key=APP_CRASHED,
        translation_placeholders={"device": device},
    )


@callback
def async_delete_issues(hass: HomeAssistant, installation_id: str) -> None:
    async_sync_issues(hass, installation_id, "", [])
    ir.async_delete_issue(hass, DOMAIN, issue_id(installation_id, APP_CRASHED))
