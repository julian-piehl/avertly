"""Alarm types: subentry flow, their device and siren."""

import pytest
from homeassistant.config_entries import SOURCE_RECONFIGURE, SOURCE_USER
from homeassistant.const import STATE_OFF, STATE_ON
from homeassistant.core import HomeAssistant, ServiceCall
from homeassistant.data_entry_flow import FlowResultType
from homeassistant.helpers import device_registry as dr
from pytest_homeassistant_custom_component.common import MockConfigEntry, async_capture_events

from custom_components.avertly.const import (
    DOMAIN,
    EVENT_ENDED,
    MAX_TEXT_LENGTH,
    MAX_TITLE_LENGTH,
    SUBENTRY_ALARM_TYPE,
)
from custom_components.avertly.crypto import Key

from .conftest import INTEGRATION_VERSION, add_alarm_type, alarm_type_form, received

SIREN = "siren.fire"


async def test_no_recipients(hass: HomeAssistant, avertly_entry: MockConfigEntry) -> None:
    result = await hass.config_entries.subentries.async_init(
        (avertly_entry.entry_id, SUBENTRY_ALARM_TYPE), context={"source": SOURCE_USER}
    )
    result = await hass.config_entries.subentries.async_configure(
        result["flow_id"],
        alarm_type_form({"name": "Fire", "level": "emergency", "all_devices": False, "can_end": True}),
    )
    assert result["type"] is FlowResultType.FORM
    assert result["errors"] == {"base": "no_recipients"}


async def test_blank_name(hass: HomeAssistant, avertly_entry: MockConfigEntry) -> None:
    """A name of only spaces would leave a nameless alarm type and device."""
    result = await hass.config_entries.subentries.async_init(
        (avertly_entry.entry_id, SUBENTRY_ALARM_TYPE), context={"source": SOURCE_USER}
    )
    result = await hass.config_entries.subentries.async_configure(
        result["flow_id"],
        alarm_type_form({"name": "   ", "level": "emergency", "all_devices": True, "can_end": True}),
    )
    assert result["errors"] == {"name": "name_missing"}


async def test_all_people_or_a_selection(hass: HomeAssistant, avertly_entry: MockConfigEntry) -> None:
    """All people together with chosen people would leave unclear who gets the alarm."""
    result = await hass.config_entries.subentries.async_init(
        (avertly_entry.entry_id, SUBENTRY_ALARM_TYPE), context={"source": SOURCE_USER}
    )
    result = await hass.config_entries.subentries.async_configure(
        result["flow_id"],
        alarm_type_form(
            {"name": "Fire", "level": "emergency", "all_devices": True, "people": ["person.anna"], "can_end": True}
        ),
    )
    assert result["errors"] == {"recipients": "all_devices_or_selection"}


async def test_service_device_apart_from_devices(
    hass: HomeAssistant, avertly_entry: MockConfigEntry, device_registry: dr.DeviceRegistry
) -> None:
    alarm_type_id = await add_alarm_type(hass, avertly_entry, name="Fire")
    device = device_registry.async_get_device_by_identifier((DOMAIN, alarm_type_id), avertly_entry.entry_id)
    assert (device.name, device.model, device.entry_type, device.config_subentry_id, device.serial_number) == (
        "Fire",
        "Alarm type",
        dr.DeviceEntryType.SERVICE,
        alarm_type_id,
        alarm_type_id,
    )
    assert device.sw_version == INTEGRATION_VERSION
    assert hass.states.get(SIREN).state == STATE_OFF


async def test_reconfigure(hass: HomeAssistant, avertly_entry: MockConfigEntry) -> None:
    """A changed type reloads the entry, so the siren follows its new name."""
    alarm_type_id = await add_alarm_type(hass, avertly_entry, name="Fire")
    result = await hass.config_entries.subentries.async_init(
        (avertly_entry.entry_id, SUBENTRY_ALARM_TYPE),
        context={"source": SOURCE_RECONFIGURE, "subentry_id": alarm_type_id},
    )
    result = await hass.config_entries.subentries.async_configure(
        result["flow_id"],
        alarm_type_form(
            {
                "name": "Fire alarm",
                "level": "alert",
                "all_devices": True,
                "end_when_acknowledged": "first",
                "can_end": False,
                "text": "Leave the house",
            }
        ),
    )
    assert result["reason"] == "reconfigure_successful"
    await hass.async_block_till_done()
    subentry = avertly_entry.subentries[alarm_type_id]
    assert subentry.title == "Fire alarm"
    assert subentry.data == {
        "level": "alert",
        "all_devices": True,
        "end_when_acknowledged": "first",
        "can_end": False,
        "text": "Leave the house",
    }
    assert hass.states.get(SIREN).attributes["friendly_name"] == "Fire alarm"


async def test_reconfigure_clears_emptied_fields(hass: HomeAssistant, avertly_entry: MockConfigEntry) -> None:
    """The form leaves an emptied field out; the old value must not come back as its default."""
    optional = {
        "title": "Fire",
        "text": "Leave the house",
        "icon": "mdi:fire",
        "color": "red",
        "sound": "glass",
        "ring_for": 30,
        "auto_end_after": 600,
    }
    alarm_type_id = await add_alarm_type(hass, avertly_entry, name="Fire", **optional)
    result = await hass.config_entries.subentries.async_init(
        (avertly_entry.entry_id, SUBENTRY_ALARM_TYPE),
        context={"source": SOURCE_RECONFIGURE, "subentry_id": alarm_type_id},
    )
    result = await hass.config_entries.subentries.async_configure(
        result["flow_id"], alarm_type_form({"name": "Fire", "level": "emergency", "all_devices": True, "can_end": True})
    )
    assert result["reason"] == "reconfigure_successful"
    assert avertly_entry.subentries[alarm_type_id].data == {
        "level": "emergency",
        "all_devices": True,
        "end_when_acknowledged": "never",
        "can_end": True,
    }


@pytest.mark.usefixtures("installation")
async def test_siren(
    hass: HomeAssistant, avertly_entry: MockConfigEntry, notify_calls: list[ServiceCall], key: Key
) -> None:
    """On triggers the type with the duration as auto end, off ends its alarms for everyone."""
    ended = async_capture_events(hass, EVENT_ENDED)
    alarm_type_id = await add_alarm_type(hass, avertly_entry, name="Fire")

    await hass.services.async_call("siren", "turn_on", {"entity_id": SIREN, "duration": 120}, blocking=True)
    data = received(notify_calls[0], key)["data"]
    assert (data["alarm_type"], data["title"], data["auto_end_after"]) == (alarm_type_id, "Fire", 120)
    state = hass.states.get(SIREN)
    assert state.state == STATE_ON
    assert {k: state.attributes[k] for k in ("alarm_id", "title", "level", "acknowledged_by", "active_alarms")} == {
        "alarm_id": data["alarm_id"],
        "title": "Fire",
        "level": "emergency",
        "acknowledged_by": [],
        "active_alarms": 1,
    }

    await hass.services.async_call("siren", "turn_off", {"entity_id": SIREN}, blocking=True)
    assert received(notify_calls[1], key)["type"] == "ended"
    assert ended[0].data["reason"] == "siren"
    assert hass.states.get(SIREN).state == STATE_OFF


@pytest.mark.usefixtures("installation")
async def test_look(
    hass: HomeAssistant, avertly_entry: MockConfigEntry, notify_calls: list[ServiceCall], key: Key
) -> None:
    """Icon and color reach the device; the siren shows the type's icon."""
    await add_alarm_type(hass, avertly_entry, name="Fire", icon="mdi:fire", color="deep-orange")
    assert hass.states.get(SIREN).attributes["icon"] == "mdi:fire"

    await hass.services.async_call("siren", "turn_on", {"entity_id": SIREN}, blocking=True)
    data = received(notify_calls[0], key)["data"]
    assert (data["icon"], data["color"]) == ("mdi:fire", "deep-orange")
    assert hass.states.get(SIREN).attributes["color"] == "deep-orange"


@pytest.mark.usefixtures("installation")
async def test_without_look(
    hass: HomeAssistant, avertly_entry: MockConfigEntry, notify_calls: list[ServiceCall], key: Key
) -> None:
    """Nothing chosen: the push leaves both out, so the app shows the level's look; the siren keeps its own icon."""
    await add_alarm_type(hass, avertly_entry, name="Fire")
    assert "icon" not in hass.states.get(SIREN).attributes

    await hass.services.async_call("siren", "turn_on", {"entity_id": SIREN}, blocking=True)
    data = received(notify_calls[0], key)["data"]
    assert "icon" not in data
    assert "color" not in data


@pytest.mark.usefixtures("installation")
async def test_sound(
    hass: HomeAssistant, avertly_entry: MockConfigEntry, notify_calls: list[ServiceCall], key: Key
) -> None:
    """Sound and ring time reach the device; the siren offers the sounds as tones."""
    await add_alarm_type(hass, avertly_entry, level="alert", sound="glass", ring_for=0)

    await hass.services.async_call("siren", "turn_on", {"entity_id": SIREN}, blocking=True)
    await hass.services.async_call("siren", "turn_on", {"entity_id": SIREN, "tone": "Marimba"}, blocking=True)
    sounds = [(d["sound"], d["ring_for"]) for d in (received(c, key)["data"] for c in notify_calls)]
    assert sounds == [("glass", 0), ("marimba", 0)]


@pytest.mark.usefixtures("installation")
async def test_without_sound(
    hass: HomeAssistant, avertly_entry: MockConfigEntry, notify_calls: list[ServiceCall], key: Key
) -> None:
    """Nothing chosen: the push leaves both out, so the app plays the level's sound up to its maximum."""
    await add_alarm_type(hass, avertly_entry)
    await hass.services.async_call("siren", "turn_on", {"entity_id": SIREN}, blocking=True)
    data = received(notify_calls[0], key)["data"]
    assert "sound" not in data
    assert "ring_for" not in data


async def test_info_has_no_sound(hass: HomeAssistant, avertly_entry: MockConfigEntry) -> None:
    """Info rings once through the device's notification channel, so a sound would do nothing."""
    result = await hass.config_entries.subentries.async_init(
        (avertly_entry.entry_id, SUBENTRY_ALARM_TYPE), context={"source": SOURCE_USER}
    )
    result = await hass.config_entries.subentries.async_configure(
        result["flow_id"],
        alarm_type_form({"name": "Mail", "level": "info", "all_devices": True, "can_end": True, "sound": "glass"}),
    )
    assert result["type"] is FlowResultType.FORM
    assert result["errors"] == {"ringing": "sound_not_for_info"}


async def test_only_material_design_icons(hass: HomeAssistant, avertly_entry: MockConfigEntry) -> None:
    """The app draws only mdi: icons, so others are refused instead of silently not shown."""
    result = await hass.config_entries.subentries.async_init(
        (avertly_entry.entry_id, SUBENTRY_ALARM_TYPE), context={"source": SOURCE_USER}
    )
    result = await hass.config_entries.subentries.async_configure(
        result["flow_id"],
        alarm_type_form(
            {"name": "Fire", "level": "emergency", "all_devices": True, "can_end": True, "icon": "hass:fire"}
        ),
    )
    assert result["type"] is FlowResultType.FORM
    assert result["errors"] == {"look": "icon_not_mdi"}


async def test_title_and_text_are_limited(hass: HomeAssistant, avertly_entry: MockConfigEntry) -> None:
    result = await hass.config_entries.subentries.async_init(
        (avertly_entry.entry_id, SUBENTRY_ALARM_TYPE), context={"source": SOURCE_USER}
    )
    result = await hass.config_entries.subentries.async_configure(
        result["flow_id"],
        alarm_type_form(
            {
                "name": "Fire",
                "level": "emergency",
                "all_devices": True,
                "can_end": True,
                "title": "x" * (MAX_TITLE_LENGTH + 1),
                "text": "x" * (MAX_TEXT_LENGTH + 1),
            }
        ),
    )
    assert result["errors"] == {"title": "title_too_long", "text": "text_too_long"}


async def test_sections_open_where_something_is_set(hass: HomeAssistant, avertly_entry: MockConfigEntry) -> None:
    """A new type shows only who gets it; a changed setting is never hidden in a closed section."""

    def collapsed(result: dict) -> dict[str, bool]:
        return {
            str(key): value.options["collapsed"]
            for key, value in result["data_schema"].schema.items()
            if hasattr(value, "options")
        }

    new = await hass.config_entries.subentries.async_init(
        (avertly_entry.entry_id, SUBENTRY_ALARM_TYPE), context={"source": SOURCE_USER}
    )
    assert collapsed(new) == {"recipients": False, "look": True, "ringing": True, "ending": True}

    alarm_type_id = await add_alarm_type(hass, avertly_entry, color="black")
    changed = await hass.config_entries.subentries.async_init(
        (avertly_entry.entry_id, SUBENTRY_ALARM_TYPE),
        context={"source": SOURCE_RECONFIGURE, "subentry_id": alarm_type_id},
    )
    assert collapsed(changed) == {"recipients": False, "look": False, "ringing": True, "ending": True}
