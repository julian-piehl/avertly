"""Repair issues for phones that cannot ring reliably: failed self-test checks or no report for long."""

import time

from homeassistant.core import HomeAssistant, callback
from homeassistant.helpers import issue_registry as ir

from .const import DOMAIN, NOT_REPORTING_AFTER, SELF_TEST_CHECKS

# The problem of a phone that stopped talking to HA, next to the failed self-test checks
NOT_REPORTING = "not_reporting"


def issue_id(installation_id: str, problem: str) -> str:
    return f"{installation_id}_{problem}"


def not_reporting(last_seen: int | None) -> bool:
    return last_seen is not None and time.time() - last_seen > NOT_REPORTING_AFTER


def problems(failed_checks: list[str] | None, last_seen: int | None) -> list[str]:
    """Failed checks, and `not_reporting` when the phone dropped out."""
    return [*(failed_checks or []), *([NOT_REPORTING] if not_reporting(last_seen) else [])]


@callback
def async_sync_issues(hass: HomeAssistant, installation_id: str, phone: str, current: list[str]) -> None:
    """One issue per problem, so each explains its own fix on the phone; solved ones go away."""
    prefix = issue_id(installation_id, "")
    for domain, existing in list(ir.async_get(hass).issues):
        if domain == DOMAIN and existing.startswith(prefix) and existing.removeprefix(prefix) not in current:
            ir.async_delete_issue(hass, DOMAIN, existing)
    for problem in current:
        known = problem in SELF_TEST_CHECKS or problem == NOT_REPORTING
        ir.async_create_issue(
            hass,
            DOMAIN,
            issue_id(installation_id, problem),
            is_fixable=False,
            severity=ir.IssueSeverity.ERROR,
            translation_key=problem if known else "unknown_check",
            translation_placeholders={"phone": phone, "check": problem, "hours": str(NOT_REPORTING_AFTER // 3600)},
        )


@callback
def async_delete_issues(hass: HomeAssistant, installation_id: str) -> None:
    async_sync_issues(hass, installation_id, "", [])
