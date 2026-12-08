"""Whether a phone can ring: repair issues and the readiness sensor from self-tests and last contact."""

from datetime import timedelta

from freezegun.api import FrozenDateTimeFactory
from homeassistant.auth.models import User
from homeassistant.const import STATE_OFF, STATE_ON, STATE_UNKNOWN
from homeassistant.core import HomeAssistant
from homeassistant.helpers import issue_registry as ir
from pytest_homeassistant_custom_component.common import async_fire_time_changed

from custom_components.avertly.const import DOMAIN, NOT_REPORTING_AFTER
from custom_components.avertly.installations import Installation, InstallationManager

READINESS = "binary_sensor.pixel_9_alarm_readiness"
# Random IDs are 16 bytes as base64url without padding
INSTALLATION_ID_LENGTH = 22


def report(manager: InstallationManager, user: User, installation: Installation, **checks: bool) -> None:
    manager.async_report_self_test(
        user.id,
        installation.installation_id,
        "1.0.0",
        "16",
        36,
        [{"name": name, "ok": ok} for name, ok in checks.items()],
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
