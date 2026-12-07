"""Actions avertly.trigger and avertly.end, including the broadcast sent to the Companion app."""

import pytest
from homeassistant.core import HomeAssistant, ServiceCall
from homeassistant.exceptions import HomeAssistantError, ServiceValidationError
from homeassistant.helpers import device_registry as dr
from pytest_homeassistant_custom_component.common import MockConfigEntry, async_capture_events

from custom_components.avertly.const import DOMAIN, EVENT_ENDED, EVENT_TRIGGERED
from custom_components.avertly.crypto import Key
from custom_components.avertly.installations import Installation

from .conftest import NOTIFY_ACTION, add_alarm_type, received

SIREN = "siren.fire"


async def trigger(hass: HomeAssistant, **data) -> str:
    response = await hass.services.async_call(DOMAIN, "trigger", data, blocking=True, return_response=True)
    return response["alarm_id"]


async def test_ad_hoc_alarm(
    hass: HomeAssistant, installation: Installation, notify_calls: list[ServiceCall], key: Key
) -> None:
    """Without an alarm type: own title and level, to all people."""
    triggered = async_capture_events(hass, EVENT_TRIGGERED)
    alarm_id = await trigger(hass, title="Doorbell", text="Front door", level="alert", auto_end_after=600)

    message = received(notify_calls[0], key)
    assert message["type"] == "alarm"
    assert message["ts"] == message["data"]["started"]
    assert message["data"] | {"started": 0} == {
        "alarm_id": alarm_id,
        "alarm_type": "custom",
        "level": "alert",
        "title": "Doorbell",
        "text": "Front door",
        "started": 0,
        "auto_end_after": 600,
    }
    assert triggered[0].data == {
        "alarm_id": alarm_id,
        "alarm_type": "custom",
        "alarm_type_name": None,
        "level": "alert",
        "title": "Doorbell",
        "recipients": [installation.installation_id],
    }


@pytest.mark.usefixtures("installation", "notify_calls")
async def test_ad_hoc_alarm_needs_a_title(hass: HomeAssistant) -> None:
    with pytest.raises(ServiceValidationError) as err:
        await trigger(hass, text="No title")
    assert err.value.translation_key == "title_required"


@pytest.mark.usefixtures("installation")
async def test_alarm_type_with_overrides(
    hass: HomeAssistant, avertly_entry: MockConfigEntry, notify_calls: list[ServiceCall], key: Key
) -> None:
    """The type's settings, with title and text changed in the call."""
    alarm_type_id = await add_alarm_type(hass, avertly_entry, name="Fire", text="Leave the house", auto_end_after=300)
    await trigger(hass, alarm_type=SIREN, title="Fire in the kitchen")

    data = received(notify_calls[0], key)["data"]
    assert (data["alarm_type"], data["level"], data["title"], data["text"], data["auto_end_after"]) == (
        alarm_type_id,
        "emergency",
        "Fire in the kitchen",
        "Leave the house",
        300,
    )


@pytest.mark.usefixtures("installation", "notify_calls")
async def test_alarm_type_level_cannot_change(hass: HomeAssistant, avertly_entry: MockConfigEntry) -> None:
    """Otherwise a fire alarm could quietly become a notification."""
    await add_alarm_type(hass, avertly_entry)
    with pytest.raises(ServiceValidationError) as err:
        await trigger(hass, alarm_type=SIREN, level="info")
    assert err.value.translation_key == "level_with_alarm_type"


@pytest.mark.usefixtures("installation", "notify_calls")
async def test_unknown_alarm_type(hass: HomeAssistant) -> None:
    with pytest.raises(ServiceValidationError) as err:
        await trigger(hass, alarm_type="siren.kitchen")
    assert err.value.translation_key == "unknown_alarm_type"


@pytest.mark.usefixtures("installation")
async def test_end(hass: HomeAssistant, notify_calls: list[ServiceCall], key: Key) -> None:
    ended = async_capture_events(hass, EVENT_ENDED)
    first = await trigger(hass, title="One")
    second = await trigger(hass, title="Two")

    await hass.services.async_call(DOMAIN, "end", {"alarm_id": first}, blocking=True)
    assert received(notify_calls[2], key)["data"] == {"alarm_id": first}
    assert (ended[0].data["alarm_id"], ended[0].data["reason"]) == (first, "action")

    await hass.services.async_call(DOMAIN, "end", {}, blocking=True)
    assert [received(c, key)["data"]["alarm_id"] for c in notify_calls[3:]] == [second]

    # Nothing active any more, and an ended alarm stays ended
    await hass.services.async_call(DOMAIN, "end", {}, blocking=True)
    await hass.services.async_call(DOMAIN, "end", {"alarm_id": first}, blocking=True)
    assert len(notify_calls) == 4


@pytest.mark.usefixtures("installation")
async def test_end_unknown_alarm(hass: HomeAssistant) -> None:
    with pytest.raises(ServiceValidationError) as err:
        await hass.services.async_call(DOMAIN, "end", {"alarm_id": "unknown"}, blocking=True)
    assert err.value.translation_key == "unknown_alarm"


@pytest.mark.usefixtures("avertly_entry")
async def test_no_phone(hass: HomeAssistant) -> None:
    with pytest.raises(ServiceValidationError) as err:
        await trigger(hass, title="Fire")
    assert err.value.translation_key == "no_recipients"


@pytest.mark.usefixtures("installation")
async def test_companion_action_missing(hass: HomeAssistant, companion_device: dr.DeviceEntry) -> None:
    """Without the Companion notify action the alarm reaches nobody."""
    hass.services.async_remove("notify", NOTIFY_ACTION)
    with pytest.raises(HomeAssistantError) as err:
        await trigger(hass, title="Fire")
    assert err.value.translation_key == "target_unavailable"
    assert err.value.translation_placeholders == {"device": companion_device.name}


async def test_unload(hass: HomeAssistant, avertly_entry: MockConfigEntry) -> None:
    assert await hass.config_entries.async_unload(avertly_entry.entry_id)
