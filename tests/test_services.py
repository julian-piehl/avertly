"""Actions avertly.trigger and avertly.end, including the broadcast sent to the Companion app."""

import pytest
from homeassistant.core import HomeAssistant, ServiceCall
from homeassistant.exceptions import HomeAssistantError, ServiceValidationError
from homeassistant.helpers import device_registry as dr
from pytest_homeassistant_custom_component.common import MockConfigEntry

from custom_components.avertly.const import DOMAIN
from custom_components.avertly.crypto import Key

from .conftest import NOTIFY_ACTION, received


async def trigger(hass: HomeAssistant, **data) -> str:
    response = await hass.services.async_call(DOMAIN, "trigger", data, blocking=True, return_response=True)
    return response["alarm_id"]


@pytest.mark.usefixtures("installation")
async def test_trigger(hass: HomeAssistant, notify_calls: list[ServiceCall], key: Key) -> None:
    alarm_id = await trigger(hass, title="Fire alarm", text="Kitchen", auto_end_after=600)

    message = received(notify_calls[0], key)
    assert message["type"] == "alarm"
    assert message["ts"] == message["data"]["started"]
    assert message["data"] | {"started": 0} == {
        "alarm_id": alarm_id,
        "alarm_type": "prototype",
        "level": "emergency",
        "title": "Fire alarm",
        "text": "Kitchen",
        "started": 0,
        "auto_end_after": 600,
    }


@pytest.mark.usefixtures("installation", "notify_calls")
async def test_trigger_rejects_alert(hass: HomeAssistant) -> None:
    """Alert is not part of the prototype."""
    with pytest.raises(Exception, match="level"):
        await trigger(hass, title="Doorbell", level="alert")


@pytest.mark.usefixtures("installation")
async def test_end(hass: HomeAssistant, notify_calls: list[ServiceCall], key: Key) -> None:
    first = await trigger(hass, title="One")
    second = await trigger(hass, title="Two")

    await hass.services.async_call(DOMAIN, "end", {"alarm_id": first}, blocking=True)
    assert received(notify_calls[2], key)["data"] == {"alarm_id": first}

    await hass.services.async_call(DOMAIN, "end", {}, blocking=True)
    assert [received(c, key)["data"]["alarm_id"] for c in notify_calls[3:]] == [second]

    await hass.services.async_call(DOMAIN, "end", {}, blocking=True)
    assert len(notify_calls) == 4


@pytest.mark.usefixtures("avertly_entry")
async def test_no_phone(hass: HomeAssistant) -> None:
    with pytest.raises(ServiceValidationError) as err:
        await trigger(hass, title="Fire")
    assert err.value.translation_key == "no_targets"


@pytest.mark.usefixtures("installation")
async def test_companion_action_missing(hass: HomeAssistant, companion_device: dr.DeviceEntry) -> None:
    """Without the Companion notify action the alarm cannot be sent."""
    hass.services.async_remove("notify", NOTIFY_ACTION)
    with pytest.raises(HomeAssistantError) as err:
        await trigger(hass, title="Fire")
    assert err.value.translation_key == "target_unavailable"
    assert err.value.translation_placeholders == {"device": companion_device.name}


async def test_unload(hass: HomeAssistant, avertly_entry: MockConfigEntry) -> None:
    assert await hass.config_entries.async_unload(avertly_entry.entry_id)
