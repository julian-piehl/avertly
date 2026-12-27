"""Escalation: devices that did not report delivered within a minute.

See docs/technical/system/reliability.md#fallback-notification.
"""

from datetime import timedelta

import pytest
from freezegun.api import FrozenDateTimeFactory
from homeassistant.auth.models import User
from homeassistant.components import automation
from homeassistant.const import EVENT_LOGBOOK_ENTRY
from homeassistant.core import HomeAssistant, ServiceCall
from homeassistant.setup import async_setup_component
from pytest_homeassistant_custom_component.common import (
    MockConfigEntry,
    async_capture_events,
    async_fire_time_changed,
    async_mock_service,
)

from custom_components.avertly.const import (
    DOMAIN,
    EVENT_NOT_DELIVERED,
    FALLBACK_AFTER,
    FALLBACK_TTL,
    EndReason,
    Status,
)
from custom_components.avertly.installations import Installation, InstallationManager

from .conftest import pair


async def trigger(hass: HomeAssistant, **data) -> str:
    response = await hass.services.async_call(
        DOMAIN, "trigger", {"title": "Fire", **data}, blocking=True, return_response=True
    )
    return response["alarm_id"]


async def wait(hass: HomeAssistant, freezer: FrozenDateTimeFactory, seconds: float) -> None:
    freezer.tick(timedelta(seconds=seconds))
    async_fire_time_changed(hass)
    await hass.async_block_till_done()


def notifications(calls: list[ServiceCall]) -> list[dict]:
    """What the Companion app shows or clears itself, without Avertly's broadcasts."""
    return [dict(c.data) for c in calls if c.data["message"] != "command_broadcast_intent"]


@pytest.fixture
async def tablet(hass: HomeAssistant, manager: InstallationManager, hass_admin_user: User) -> Installation:
    return await pair(hass, manager, hass_admin_user, "Tablet")


async def test_not_delivered_within_a_minute(
    hass: HomeAssistant,
    avertly_entry: MockConfigEntry,
    installation: Installation,
    tablet: Installation,
    notify_calls: list[ServiceCall],
    freezer: FrozenDateTimeFactory,
) -> None:
    """Only the device that did not report delivered gets the fallback, once, without alarm content."""
    hass.states.async_set("person.julian", "home", {"user_id": installation.user_id})
    tablet_calls = async_mock_service(hass, "notify", "mobile_app_tablet")
    events = async_capture_events(hass, EVENT_NOT_DELIVERED)
    alarm_id = await trigger(hass, text="Kitchen")
    alarms = avertly_entry.runtime_data.alarms
    alarms.async_report(tablet.user_id, tablet.installation_id, alarm_id, Status.DELIVERED, 0)
    # The start is stored in whole seconds
    await wait(hass, freezer, FALLBACK_AFTER - 2)
    assert events == []

    await wait(hass, freezer, 2)
    device_id = avertly_entry.runtime_data.installations.device_id(installation)
    assert [(e.data["device_id"], e.data["person"]) for e in events] == [(device_id, "person.julian")]
    assert "installation_id" not in events[0].data
    (fallback,) = notifications(notify_calls)
    assert "Fire" not in str(fallback) and "Kitchen" not in str(fallback)
    assert fallback["data"] == {
        "tag": f"avertly_{alarm_id}",
        "channel": "alarm_stream",
        "priority": "high",
        "ttl": FALLBACK_TTL * 1000,
        "clickAction": "app://de.rimuru.avertly",
    }
    assert notifications(tablet_calls) == []

    await wait(hass, freezer, 3600)
    assert len(events) == 1
    assert len(notifications(notify_calls)) == 1


async def test_fallback_opens_dev_app(
    hass: HomeAssistant,
    avertly_entry: MockConfigEntry,
    installation: Installation,
    notify_calls: list[ServiceCall],
    freezer: FrozenDateTimeFactory,
) -> None:
    """The fallback of a device with the development build opens that build, not the app."""
    installation.app_package = "de.rimuru.avertly.dev"
    await trigger(hass)
    await wait(hass, freezer, FALLBACK_AFTER)

    (fallback,) = notifications(notify_calls)
    assert fallback["data"]["clickAction"] == "app://de.rimuru.avertly.dev"


async def test_fallback_cleared_once_delivered(
    hass: HomeAssistant,
    avertly_entry: MockConfigEntry,
    installation: Installation,
    notify_calls: list[ServiceCall],
    freezer: FrozenDateTimeFactory,
) -> None:
    alarm_id = await trigger(hass)
    await wait(hass, freezer, FALLBACK_AFTER)
    alarms = avertly_entry.runtime_data.alarms
    alarms.async_report(installation.user_id, installation.installation_id, alarm_id, Status.ACKNOWLEDGED, 0)
    await hass.async_block_till_done()
    assert notifications(notify_calls)[-1] == {"message": "clear_notification", "data": {"tag": f"avertly_{alarm_id}"}}

    # Already cleared: ending does not clear it again
    await alarms.async_end(alarms.get(alarm_id), EndReason.ACTION)
    assert len(notifications(notify_calls)) == 2


async def test_fallback_cleared_when_the_alarm_ends(
    hass: HomeAssistant,
    avertly_entry: MockConfigEntry,
    installation: Installation,
    notify_calls: list[ServiceCall],
    freezer: FrozenDateTimeFactory,
) -> None:
    alarm_id = await trigger(hass)
    await wait(hass, freezer, FALLBACK_AFTER)
    alarms = avertly_entry.runtime_data.alarms
    await alarms.async_end(alarms.get(alarm_id), EndReason.ACTION)
    assert notifications(notify_calls)[-1]["message"] == "clear_notification"


@pytest.mark.usefixtures("installation")
async def test_ended_before_the_check(
    hass: HomeAssistant,
    avertly_entry: MockConfigEntry,
    notify_calls: list[ServiceCall],
    freezer: FrozenDateTimeFactory,
) -> None:
    events = async_capture_events(hass, EVENT_NOT_DELIVERED)
    alarm_id = await trigger(hass)
    alarms = avertly_entry.runtime_data.alarms
    await alarms.async_end(alarms.get(alarm_id), EndReason.ACTION)
    await wait(hass, freezer, FALLBACK_AFTER)
    assert (events, notifications(notify_calls)) == ([], [])


@pytest.mark.usefixtures("installation")
async def test_info_alarms_and_test_alarms_get_no_fallback(
    hass: HomeAssistant,
    avertly_entry: MockConfigEntry,
    installation: Installation,
    notify_calls: list[ServiceCall],
    freezer: FrozenDateTimeFactory,
) -> None:
    """Info alarms do not ring; a test alarm must show a broken path instead of covering it."""
    events = async_capture_events(hass, EVENT_NOT_DELIVERED)
    await trigger(hass, level="info")
    await avertly_entry.runtime_data.alarms.async_send_test(installation, "Test", None)
    await wait(hass, freezer, FALLBACK_AFTER)
    assert (events, notifications(notify_calls)) == ([], [])


async def test_check_survives_a_restart(
    hass: HomeAssistant,
    avertly_entry: MockConfigEntry,
    installation: Installation,
    notify_calls: list[ServiceCall],
    freezer: FrozenDateTimeFactory,
) -> None:
    """Due during the restart: done right after it; done before it: not again."""
    events = async_capture_events(hass, EVENT_NOT_DELIVERED)
    await trigger(hass)
    assert await hass.config_entries.async_unload(avertly_entry.entry_id)
    await wait(hass, freezer, FALLBACK_AFTER + 10)
    assert events == []
    assert await hass.config_entries.async_setup(avertly_entry.entry_id)
    await wait(hass, freezer, 0)
    assert len(events) == 1

    assert await hass.config_entries.async_reload(avertly_entry.entry_id)
    await wait(hass, freezer, 10)
    assert len(events) == 1
    assert len(notifications(notify_calls)) == 1


async def test_logbook_and_trigger(
    hass: HomeAssistant,
    avertly_entry: MockConfigEntry,
    installation: Installation,
    notify_calls: list[ServiceCall],
    freezer: FrozenDateTimeFactory,
) -> None:
    """The logbook names the device; the trigger filters by person like the other person triggers."""
    hass.config.components.add("logbook")
    hass.states.async_set("person.julian", "home", {"user_id": installation.user_id})
    entries = async_capture_events(hass, EVENT_LOGBOOK_ENTRY)
    calls = async_mock_service(hass, "test", "automation")
    assert await async_setup_component(
        hass,
        automation.DOMAIN,
        {
            automation.DOMAIN: {
                "triggers": [
                    {"trigger": "avertly.alarm_not_delivered", "options": {"people": ["person.julian"]}, "id": "0"},
                    {"trigger": "avertly.alarm_not_delivered", "options": {"people": ["person.anna"]}, "id": "1"},
                ],
                "actions": {
                    "action": "test.automation",
                    "data": {"id": "{{ trigger.id }}", "device_id": "{{ trigger.device_id }}"},
                },
            }
        },
    )
    await trigger(hass)
    await wait(hass, freezer, FALLBACK_AFTER)
    assert [(c.data["id"], c.data["device_id"]) for c in calls] == [
        (0, avertly_entry.runtime_data.installations.device_id(installation))
    ]
    assert entries[-1].data["message"] == "not delivered to Pixel 9 within a minute"


async def not_acknowledged_automation(hass: HomeAssistant, *options: dict) -> list[ServiceCall]:
    calls = async_mock_service(hass, "test", "automation")
    assert await async_setup_component(
        hass,
        automation.DOMAIN,
        {
            automation.DOMAIN: {
                "triggers": [
                    {"trigger": "avertly.alarm_not_acknowledged", "options": o, "id": str(i)}
                    for i, o in enumerate(options)
                ],
                "actions": {
                    "action": "test.automation",
                    "data": {
                        "id": "{{ trigger.id }}",
                        "acknowledged_people": "{{ trigger.acknowledged_people }}",
                        "devices_not_delivered": "{{ trigger.devices_not_delivered }}",
                    },
                },
            }
        },
    )
    return calls


async def test_not_acknowledged(
    hass: HomeAssistant,
    avertly_entry: MockConfigEntry,
    manager: InstallationManager,
    installation: Installation,
    hass_read_only_user: User,
    freezer: FrozenDateTimeFactory,
) -> None:
    """After two minutes by default: fires for people who did not acknowledge, and names who did and the devices
    the alarm did not reach."""
    hass.states.async_set("person.julian", "home", {"user_id": installation.user_id})
    guest = await pair(hass, manager, hass_read_only_user, "Guest")
    hass.states.async_set("person.anna", "home", {"user_id": guest.user_id})
    calls = await not_acknowledged_automation(hass, {}, {"people": ["person.anna"]}, {"people": ["person.julian"]})
    alarm_id = await trigger(hass)
    alarms = avertly_entry.runtime_data.alarms
    alarms.async_report(installation.user_id, installation.installation_id, alarm_id, Status.ACKNOWLEDGED, 0)
    await wait(hass, freezer, 119)
    assert calls == []

    await wait(hass, freezer, 1)
    assert [dict(c.data) for c in calls] == [
        {
            "id": 1,
            "acknowledged_people": ["person.julian"],
            "devices_not_delivered": [manager.device_id(guest)],
        }
    ]


@pytest.mark.usefixtures("installation", "notify_calls")
async def test_not_acknowledged_by_nobody(
    hass: HomeAssistant, avertly_entry: MockConfigEntry, freezer: FrozenDateTimeFactory
) -> None:
    """Without people: by nobody; an alarm ended before does not count."""
    calls = await not_acknowledged_automation(hass, {"for": {"seconds": 30}})
    await trigger(hass)
    ended = await trigger(hass)
    alarms = avertly_entry.runtime_data.alarms
    await alarms.async_end(alarms.get(ended), EndReason.ACTION)
    await wait(hass, freezer, 30)
    assert len(calls) == 1
