"""Bug reports: a device's history for its app, crashes, and the integration's errors (history.py)."""

import logging
from contextlib import suppress
from http import HTTPStatus

import pytest
from freezegun.api import FrozenDateTimeFactory
from homeassistant.auth.models import User
from homeassistant.core import HomeAssistant
from homeassistant.exceptions import HomeAssistantError
from homeassistant.helpers import issue_registry as ir
from pytest_homeassistant_custom_component.typing import ClientSessionGenerator

from custom_components.avertly.const import CRASH_REPEAT, DOMAIN
from custom_components.avertly.diagnostics import async_get_config_entry_diagnostics
from custom_components.avertly.history import INSTALLATION, PER_DEVICE, History
from custom_components.avertly.installations import ApiError, Installation, InstallationManager

from .conftest import BASE, DEVICE_NAME, Api, app_client, pair
from .test_api import error

CRASH = {"ts": 0, "error": "java.lang.IllegalStateException", "trace": "a.B.c(B.kt:1)"}


async def report(api: Api, installation_id: str) -> list[dict]:
    response = await api("get", f"/installations/{installation_id}/report")
    assert response.status == HTTPStatus.OK
    return (await response.json())["entries"]


def texts(entries: list[dict]) -> list[str]:
    return [f"{e['kind']}: {e['detail']}" for e in entries]


async def test_report_tells_what_happened_with_the_device(api: Api, installation: Installation, alarm_id: str) -> None:
    status = {"installation_id": installation.installation_id, "status": "delivered", "ts": 0}
    await api("post", f"/alarms/{alarm_id}/status", status)
    lines = texts(await report(api, installation.installation_id))
    assert "push: pairing sent" in lines
    assert f"push: alarm {alarm_id} sent" in lines
    assert any(line.startswith(f"status: {alarm_id} delivered at +") for line in lines)
    # Neither the alarm's title nor the device's name
    assert not any("Fire" in line or DEVICE_NAME in line for line in lines)


async def test_report_only_of_the_own_device(
    hass: HomeAssistant,
    hass_client: ClientSessionGenerator,
    hass_read_only_user: User,
    hass_admin_user: User,
    manager: InstallationManager,
    api: Api,
    installation: Installation,
    alarm_id: str,
) -> None:
    """Another user's app gets nothing; the user's second device only its own entries, not those of an alarm
    both devices got."""
    other = await app_client(hass, hass_client, hass_read_only_user)
    response = await other.get(f"{BASE}/installations/{installation.installation_id}/report")
    assert (response.status, await error(response)) == (HTTPStatus.NOT_FOUND, "not_found")

    second = await pair(hass, manager, hass_admin_user, "tablet")
    status = {"installation_id": installation.installation_id, "status": "acknowledged", "ts": 0}
    await api("post", f"/alarms/{alarm_id}/status", status)
    lines = texts(await report(api, second.installation_id))
    assert "push: pairing sent" in lines
    assert not any(alarm_id in line or installation.installation_id in line for line in lines)


def test_history_keeps_the_last_entries() -> None:
    history = History()
    for i in range(PER_DEVICE + 5):
        history.add("device", "push", str(i))
    entries = history.of("device")
    assert (len(entries), entries[0].detail) == (PER_DEVICE, "5")


async def test_errors_without_names(
    hass: HomeAssistant, api: Api, installation: Installation, avertly_entry, caplog: pytest.LogCaptureFixture
) -> None:
    """A warning about a device goes into its report as its template; the names in it stay out."""
    hass.services.async_remove("notify", "mobile_app_pixel_9")
    with suppress(HomeAssistantError):
        await hass.services.async_call(DOMAIN, "trigger", {"title": "Fire"}, blocking=True, return_response=True)
    await hass.async_block_till_done()
    assert DEVICE_NAME in caplog.text

    lines = texts(await report(api, installation.installation_id))
    # Values are left out even when they are ours, like "Alarm" here
    assert "warning: … not sent to …: HomeAssistantError(target_unavailable)" in lines
    assert any(line.endswith("not sent: HomeAssistantError(target_unavailable)") for line in lines)
    assert not any(DEVICE_NAME in line for line in lines)


async def test_errors_of_the_integration_only(
    hass: HomeAssistant, api: Api, manager: InstallationManager, installation: Installation, avertly_entry
) -> None:
    """Untagged errors go into the diagnostics but no device's report; other integrations' are left out, an
    error HA logs from our code is in."""
    logging.getLogger("custom_components.avertly.alarms").error("Broken for %s", "Julian")
    logging.getLogger("homeassistant.components.other").error("Not ours")
    try:
        manager.get_for_user("Julian", "unknown")
    except ApiError:
        logging.getLogger("homeassistant.core").exception("Error doing job")
    diagnostics = await async_get_config_entry_diagnostics(hass, avertly_entry)
    errors = [e["detail"] for e in diagnostics["errors"]]
    assert errors[0] == "Broken for …"
    assert errors[1].startswith("Error doing job | ApiError at installations.py:")
    assert len(errors) == 2
    assert not any("Julian" in e for e in errors)
    assert not any(e["kind"] == "error" for e in await report(api, installation.installation_id))


async def test_tagged_error_in_its_devices_report(api: Api, installation: Installation, avertly_entry) -> None:
    logging.getLogger("custom_components.avertly").warning(
        "Trouble", extra={INSTALLATION: installation.installation_id}
    )
    assert "warning: Trouble" in texts(await report(api, installation.installation_id))


async def test_crash_tells_the_admin(
    hass: HomeAssistant,
    api: Api,
    manager: InstallationManager,
    installation: Installation,
    freezer: FrozenDateTimeFactory,
) -> None:
    path = f"/installations/{installation.installation_id}/crash"
    assert (await api("post", path, CRASH)).status == HTTPStatus.NO_CONTENT
    issue_id = f"{installation.installation_id}_app_crashed"
    issue = ir.async_get(hass).async_get_issue(DOMAIN, issue_id)
    assert (issue.translation_key, issue.is_persistent) == ("app_crashed", False)

    # A crash loop counts once a minute
    await api("post", path, CRASH)
    freezer.tick(CRASH_REPEAT + 1)
    await api("post", path, CRASH | {"error": "java.lang.NullPointerException"})
    crashes = [e for e in texts(await report(api, installation.installation_id)) if e.startswith("crash:")]
    assert crashes == [
        "crash: java.lang.IllegalStateException at a.B.c(B.kt:1)",
        "crash: java.lang.NullPointerException at a.B.c(B.kt:1)",
    ]

    # The health check leaves it, removing the device takes it along
    manager.async_hourly()
    assert ir.async_get(hass).async_get_issue(DOMAIN, issue_id) is not None
    manager.async_remove(installation.installation_id)
    assert ir.async_get(hass).async_get_issue(DOMAIN, issue_id) is None
    assert manager.history.of(installation.installation_id) == []


@pytest.mark.parametrize(
    "body", [{}, {"ts": 0}, CRASH | {"error": ""}, CRASH | {"error": "x" * 201}, CRASH | {"trace": "x" * 4001}]
)
async def test_invalid_crash(api: Api, installation: Installation, body: dict) -> None:
    response = await api("post", f"/installations/{installation.installation_id}/crash", body)
    assert response.status == HTTPStatus.BAD_REQUEST


async def test_crash_of_another_users_device(
    hass: HomeAssistant, hass_client: ClientSessionGenerator, hass_read_only_user: User, installation: Installation
) -> None:
    other = await app_client(hass, hass_client, hass_read_only_user)
    response = await other.post(f"{BASE}/installations/{installation.installation_id}/crash", json=CRASH)
    assert response.status == HTTPStatus.NOT_FOUND
    assert not ir.async_get(hass).issues
