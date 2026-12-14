"""The logbook names what caused a change and shows every alarm."""

import pytest
from homeassistant.auth.models import User
from homeassistant.const import EVENT_LOGBOOK_ENTRY
from homeassistant.core import Context, HomeAssistant
from pytest_homeassistant_custom_component.common import MockConfigEntry, async_capture_events

from custom_components.avertly.const import DOMAIN, Status
from custom_components.avertly.installations import Installation

from .conftest import add_alarm_type
from .test_alarms import pair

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
        DOMAIN, "trigger", {"alarm_type": fire}, blocking=True, return_response=True, context=started
    )
    assert hass.states.get(fire).context.id == started.id

    ended = Context()
    await hass.services.async_call(DOMAIN, "end", {"alarm_types": [fire]}, blocking=True, context=ended)
    assert hass.states.get(fire).context.id == ended.id

    await hass.services.async_call(DOMAIN, "trigger", {"alarm_type": fire}, blocking=True, return_response=True)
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
    """Every alarm starts and ends in the logbook, acknowledged once per person; no delivery noise."""
    hass.config.components.add("logbook")
    hass.states.async_set("person.julian", "home", {"user_id": hass_admin_user.id, "friendly_name": "Julian"})
    # Adding the alarm type reloaded the entry: pair with the current installations
    tablet = await pair(hass, avertly_entry.runtime_data.installations, hass_admin_user, "Tablet")
    entries = async_capture_events(hass, EVENT_LOGBOOK_ENTRY)
    alarms = avertly_entry.runtime_data.alarms
    await hass.services.async_call(
        DOMAIN, "trigger", {"alarm_type": fire, "title": "Smoke"}, blocking=True, return_response=True
    )
    alarm_id = alarms.active[0].alarm_id
    for phone in (installation, tablet):
        alarms.async_report(hass_admin_user.id, phone.installation_id, alarm_id, Status.ACKNOWLEDGED, 0)
    await alarms.async_end_from_app(hass_admin_user.id, installation.installation_id, alarm_id)
    await hass.async_block_till_done()

    assert [(e.data["name"], e.data["message"], e.data["entity_id"]) for e in entries] == [
        ("Smoke", "triggered", fire),
        ("Smoke", "acknowledged by Julian", fire),
        ("Smoke", "ended by Julian in the app", fire),
    ]
    assert entries[2].context.user_id == hass_admin_user.id
