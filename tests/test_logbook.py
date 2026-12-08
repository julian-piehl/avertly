"""The logbook names what caused a change and describes Avertly's events."""

from types import SimpleNamespace
from typing import Any

import pytest
from homeassistant.auth.models import User
from homeassistant.core import Context, HomeAssistant
from pytest_homeassistant_custom_component.common import MockConfigEntry, async_capture_events

from custom_components.avertly import logbook
from custom_components.avertly.const import DOMAIN, EVENT_ENDED, EVENT_STATUS, EVENT_TRIGGERED, Status
from custom_components.avertly.installations import Installation

from .conftest import add_alarm_type

SIREN = "siren.fire"


@pytest.fixture
async def fire(hass: HomeAssistant, avertly_entry: MockConfigEntry) -> str:
    await add_alarm_type(hass, avertly_entry, name="Fire")
    return SIREN


@pytest.mark.usefixtures("notify_calls")
async def test_the_siren_carries_the_cause(
    hass: HomeAssistant,
    avertly_entry: MockConfigEntry,
    installation: Installation,
    hass_admin_user: User,
    fire: str,
) -> None:
    """An automation or action, or the person in the app, shows as the cause in the logbook."""
    started = Context()
    response = await hass.services.async_call(
        DOMAIN, "trigger", {"entity_id": fire}, blocking=True, return_response=True, context=started
    )
    assert hass.states.get(fire).context.id == started.id

    ended = Context()
    await hass.services.async_call(DOMAIN, "end", {"entity_id": fire}, blocking=True, context=ended)
    assert hass.states.get(fire).context.id == ended.id

    await hass.services.async_call(DOMAIN, "trigger", {"entity_id": fire}, blocking=True, return_response=True)
    alarm_id = avertly_entry.runtime_data.alarms.active[0].alarm_id
    await avertly_entry.runtime_data.alarms.async_end_from_app(
        hass_admin_user.id, installation.installation_id, alarm_id
    )
    assert hass.states.get(fire).context.user_id == hass_admin_user.id
    assert response["alarm_id"] != alarm_id


@pytest.mark.usefixtures("notify_calls")
async def test_logbook_entries(
    hass: HomeAssistant,
    avertly_entry: MockConfigEntry,
    installation: Installation,
    hass_admin_user: User,
    fire: str,
) -> None:
    hass.states.async_set("person.julian", "home", {"user_id": hass_admin_user.id, "friendly_name": "Julian"})
    triggered = async_capture_events(hass, EVENT_TRIGGERED)
    reported = async_capture_events(hass, EVENT_STATUS)
    ended = async_capture_events(hass, EVENT_ENDED)
    alarms = avertly_entry.runtime_data.alarms
    await hass.services.async_call(DOMAIN, "trigger", {"entity_id": fire}, blocking=True, return_response=True)
    alarm_id = alarms.active[0].alarm_id
    alarms.async_report(hass_admin_user.id, installation.installation_id, alarm_id, Status.ACKNOWLEDGED, 0)
    await alarms.async_end_from_app(hass_admin_user.id, installation.installation_id, alarm_id)
    await hass.async_block_till_done()

    describers: dict[str, Any] = {}
    logbook.async_describe_events(hass, lambda _domain, event_type, describe: describers.update({event_type: describe}))

    def describe(event) -> tuple[str, str, str]:
        described = describers[event.event_type](SimpleNamespace(data=event.data, context_id=event.context.id))
        return described["name"], described["message"], described["entity_id"]

    assert describe(triggered[0]) == ("Fire", "triggered", fire)
    assert [describe(e)[1] for e in reported] == [
        "delivered to Pixel 9",
        "shown on Pixel 9",
        "acknowledged by Julian",
    ]
    assert describe(ended[0])[1] == "ended by Julian in the app"
