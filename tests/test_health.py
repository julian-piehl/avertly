"""Whether a phone can ring: repair issues and the readiness sensor from self-tests and last contact."""

from datetime import timedelta

import pytest
from freezegun.api import FrozenDateTimeFactory
from homeassistant.auth.models import User
from homeassistant.const import STATE_OFF, STATE_ON, STATE_UNKNOWN
from homeassistant.core import HomeAssistant, ServiceCall
from homeassistant.exceptions import HomeAssistantError
from homeassistant.helpers import issue_registry as ir
from homeassistant.util import dt as dt_util
from pytest_homeassistant_custom_component.common import async_fire_time_changed, async_mock_service

from custom_components.avertly.const import CHECK_EVERY_DAYS, CHECK_HOURS, DOMAIN, NOT_REPORTING_AFTER
from custom_components.avertly.installations import Installation, InstallationManager

from .conftest import NOTIFY_ACTION, received

READINESS = "binary_sensor.pixel_9_alarm_readiness"
LAST_CHECK = "sensor.pixel_9_last_silent_test"
SILENT_TEST = "button.pixel_9_send_silent_test"
DAY = 24 * 60 * 60
# Random IDs are 16 bytes as base64url without padding
INSTALLATION_ID_LENGTH = 22


def report(
    manager: InstallationManager, user: User, installation: Installation, check_id: str | None = None, **checks: bool
) -> None:
    manager.async_report_self_test(
        user.id,
        installation.installation_id,
        "1.0.0",
        "16",
        36,
        [{"name": name, "ok": ok} for name, ok in checks.items()],
        check_id,
    )


def issues(hass: HomeAssistant) -> dict[str, str]:
    """Issue ID without the installation prefix: translation key."""
    return {
        issue_id[INSTALLATION_ID_LENGTH + 1 :]: issue.translation_key
        for (domain, issue_id), issue in ir.async_get(hass).issues.items()
        if domain == DOMAIN
    }


async def test_failed_checks(
    hass: HomeAssistant, manager: InstallationManager, installation: Installation, hass_admin_user: User
) -> None:
    """One issue per failed check, gone once it passes; unknown checks get a generic text."""
    assert hass.states.get(READINESS).state == STATE_UNKNOWN
    report(manager, hass_admin_user, installation, notifications=True, full_screen_intent=False, new_check=False)
    await hass.async_block_till_done()
    assert issues(hass) == {"full_screen_intent": "full_screen_intent", "new_check": "unknown_check"}
    state = hass.states.get(READINESS)
    assert (state.state, state.attributes["problems"]) == (STATE_ON, ["full_screen_intent", "new_check"])

    report(manager, hass_admin_user, installation, notifications=True, full_screen_intent=True)
    await hass.async_block_till_done()
    assert issues(hass) == {}
    assert hass.states.get(READINESS).state == STATE_OFF


async def test_not_reporting(
    hass: HomeAssistant,
    manager: InstallationManager,
    installation: Installation,
    hass_admin_user: User,
    freezer: FrozenDateTimeFactory,
) -> None:
    """Silent for too long is a problem, found by the hourly check; the next contact solves it."""
    report(manager, hass_admin_user, installation, notifications=True)
    freezer.tick(timedelta(seconds=NOT_REPORTING_AFTER + 3600))
    async_fire_time_changed(hass)
    await hass.async_block_till_done()
    assert issues(hass) == {"not_reporting": "not_reporting"}
    assert hass.states.get(READINESS).attributes["problems"] == ["not_reporting"]

    manager.get_for_user(hass_admin_user.id, installation.installation_id)
    await hass.async_block_till_done()
    assert issues(hass) == {}
    assert hass.states.get(READINESS).state == STATE_OFF


async def test_deleting_the_phone_removes_its_issues(
    hass: HomeAssistant, manager: InstallationManager, installation: Installation, hass_admin_user: User
) -> None:
    report(manager, hass_admin_user, installation, battery_optimization=False)
    manager.async_remove(installation.installation_id)
    assert issues(hass) == {}


async def next_hour(hass: HomeAssistant, freezer: FrozenDateTimeFactory, after: float | None = None) -> None:
    """Lets the hourly upkeep run, at [after] (Unix seconds) at the earliest."""
    freezer.move_to(dt_util.utc_from_timestamp(max(after or 0, dt_util.utcnow().timestamp()) + 3600))
    async_fire_time_changed(hass)
    await hass.async_block_till_done()


def sent_checks(calls: list[ServiceCall], installation: Installation) -> list[str]:
    return [m["data"]["check_id"] for c in calls if (m := received(c, installation.key))["type"] == "check"]


async def test_silent_test_once_a_week(
    hass: HomeAssistant,
    manager: InstallationManager,
    installation: Installation,
    hass_admin_user: User,
    notify_calls: list[ServiceCall],
    freezer: FrozenDateTimeFactory,
) -> None:
    """Due on a random day of the first week, during the day; answered, it is recorded and next week's is set."""
    first = installation.next_check
    assert 0 < first - dt_util.utcnow().timestamp() <= (CHECK_EVERY_DAYS + 1) * DAY
    assert CHECK_HOURS[0] <= dt_util.as_local(dt_util.utc_from_timestamp(first)).hour < CHECK_HOURS[1]
    await next_hour(hass, freezer)
    assert sent_checks(notify_calls, installation) == []

    await next_hour(hass, freezer, after=first)
    (check_id,) = sent_checks(notify_calls, installation)
    report(manager, hass_admin_user, installation, check_id=check_id, notifications=True)
    await hass.async_block_till_done()
    assert hass.states.get(LAST_CHECK).state == dt_util.utcnow().isoformat(timespec="seconds")
    assert hass.states.get(READINESS).state == STATE_OFF
    days = (installation.next_check - first) / DAY
    assert CHECK_EVERY_DAYS - 1 < days < CHECK_EVERY_DAYS + 1


async def test_silent_test_unanswered(
    hass: HomeAssistant,
    manager: InstallationManager,
    installation: Installation,
    hass_admin_user: User,
    notify_calls: list[ServiceCall],
    freezer: FrozenDateTimeFactory,
) -> None:
    """Failed only once the app contacts HA well after it without answering; a late answer clears it."""
    await next_hour(hass, freezer, after=installation.next_check)
    (check_id,) = sent_checks(notify_calls, installation)
    # Offline: no contact, no failure; dropping out is the 48-hour rule's
    await next_hour(hass, freezer)
    assert "check_failed" not in issues(hass)

    freezer.tick(timedelta(minutes=1))
    report(manager, hass_admin_user, installation, notifications=True)
    await next_hour(hass, freezer)
    assert issues(hass) == {"check_failed": "check_failed"}
    assert hass.states.get(READINESS).attributes["problems"] == ["check_failed"]

    report(manager, hass_admin_user, installation, check_id="other", notifications=True)
    await hass.async_block_till_done()
    assert issues(hass) == {"check_failed": "check_failed"}
    report(manager, hass_admin_user, installation, check_id=check_id, notifications=True)
    await hass.async_block_till_done()
    assert issues(hass) == {}


async def test_silent_test_not_sent(
    hass: HomeAssistant,
    manager: InstallationManager,
    installation: Installation,
    hass_admin_user: User,
    freezer: FrozenDateTimeFactory,
) -> None:
    """A test that cannot be sent fails at once and is tried again an hour later."""
    hass.services.async_remove("notify", NOTIFY_ACTION)
    await next_hour(hass, freezer, after=installation.next_check)
    assert "check_failed" in issues(hass)

    calls = async_mock_service(hass, "notify", NOTIFY_ACTION)
    await next_hour(hass, freezer)
    (check_id,) = sent_checks(calls, installation)
    report(manager, hass_admin_user, installation, check_id=check_id, notifications=True)
    await hass.async_block_till_done()
    assert issues(hass) == {}


async def test_silent_test_on_demand(
    hass: HomeAssistant,
    manager: InstallationManager,
    installation: Installation,
    hass_admin_user: User,
    notify_calls: list[ServiceCall],
) -> None:
    """The button sends one right away, e.g. to check a fix; the weekly one moves a week ahead."""
    await hass.services.async_call("button", "press", {"entity_id": SILENT_TEST}, blocking=True)
    (check_id,) = sent_checks(notify_calls, installation)
    days = (installation.next_check - dt_util.utcnow().timestamp()) / DAY
    assert CHECK_EVERY_DAYS - 1 < days < CHECK_EVERY_DAYS + 1
    report(manager, hass_admin_user, installation, check_id=check_id, notifications=True)
    await hass.async_block_till_done()
    assert hass.states.get(LAST_CHECK).state == dt_util.utcnow().isoformat(timespec="seconds")

    hass.services.async_remove("notify", NOTIFY_ACTION)
    with pytest.raises(HomeAssistantError):
        await hass.services.async_call("button", "press", {"entity_id": SILENT_TEST}, blocking=True)
    assert issues(hass) == {"check_failed": "check_failed"}
