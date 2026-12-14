"""Repair issues per phone: failed self-test checks, no report for long, or unusually many new keys."""

import time

from homeassistant.core import HomeAssistant, callback
from homeassistant.helpers import issue_registry as ir

from .const import DOMAIN, KEY_HANDOUTS_HINT, NOT_REPORTING_AFTER, SELF_TEST_CHECKS

# The problem of a phone that stopped talking to HA, next to the failed self-test checks
NOT_REPORTING = "not_reporting"
# The weekly silent test did not reach the app, or the app did not answer it
CHECK_FAILED = "check_failed"
# More new keys within a day than a reinstall or a lost answer explains: someone else may use the login
KEY_RENEWALS = "key_renewals"


def issue_id(installation_id: str, problem: str) -> str:
    return f"{installation_id}_{problem}"


def not_reporting(last_seen: int | None) -> bool:
    return last_seen is not None and time.time() - last_seen > NOT_REPORTING_AFTER


def problems(
    failed_checks: list[str] | None, last_seen: int | None, check_failed: bool, key_handouts: int = 0
) -> list[str]:
    """Failed checks, `not_reporting` when the phone dropped out, `check_failed` after a failed silent test,
    `key_renewals` after unusually many new keys a day."""
    return [
        *(failed_checks or []),
        *([NOT_REPORTING] if not_reporting(last_seen) else []),
        *([CHECK_FAILED] if check_failed else []),
        *([KEY_RENEWALS] if key_handouts > KEY_HANDOUTS_HINT else []),
    ]


def issued_problems(hass: HomeAssistant, installation_id: str) -> set[str]:
    prefix = issue_id(installation_id, "")
    return {
        existing.removeprefix(prefix)
        for domain, existing in ir.async_get(hass).issues
        if domain == DOMAIN and existing.startswith(prefix)
    }


@callback
def async_sync_issues(hass: HomeAssistant, installation_id: str, phone: str, current: list[str]) -> None:
    """One issue per problem, so each explains its own fix on the phone; solved ones go away."""
    for solved in issued_problems(hass, installation_id) - set(current):
        ir.async_delete_issue(hass, DOMAIN, issue_id(installation_id, solved))
    for problem in current:
        known = problem in SELF_TEST_CHECKS or problem in (NOT_REPORTING, CHECK_FAILED, KEY_RENEWALS)
        ir.async_create_issue(
            hass,
            DOMAIN,
            issue_id(installation_id, problem),
            is_fixable=False,
            # Alarms still work with many new keys; the others can keep a phone from ringing
            severity=ir.IssueSeverity.WARNING if problem == KEY_RENEWALS else ir.IssueSeverity.ERROR,
            translation_key=problem if known else "unknown_check",
            translation_placeholders={
                "phone": phone,
                "check": problem,
                "hours": str(NOT_REPORTING_AFTER // 3600),
                "count": str(KEY_HANDOUTS_HINT),
            },
        )


@callback
def async_delete_issues(hass: HomeAssistant, installation_id: str) -> None:
    async_sync_issues(hass, installation_id, "", [])
