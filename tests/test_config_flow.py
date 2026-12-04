"""Config and options flow."""

from homeassistant.config_entries import SOURCE_USER
from homeassistant.core import HomeAssistant
from homeassistant.data_entry_flow import FlowResultType
from homeassistant.helpers import device_registry as dr
from pytest_homeassistant_custom_component.common import MockConfigEntry

from custom_components.avertly.const import CONF_DEVICE_ID, CONF_KEY, CONF_KID, DOMAIN, KEY_EXPORT_PREFIX
from custom_components.avertly.crypto import Key, b64decode


async def test_flow(hass: HomeAssistant, companion_device: dr.DeviceEntry) -> None:
    """Pick the device, see the key, confirm it was copied."""
    result = await hass.config_entries.flow.async_init(DOMAIN, context={"source": SOURCE_USER})
    assert result["step_id"] == "user"

    result = await hass.config_entries.flow.async_configure(result["flow_id"], {CONF_DEVICE_ID: companion_device.id})
    assert result["step_id"] == "key"
    shown = result["description_placeholders"]["key"]

    result = await hass.config_entries.flow.async_configure(result["flow_id"], {"copied": False})
    assert result["errors"] == {"copied": "not_copied"}
    assert result["description_placeholders"]["key"] == shown

    result = await hass.config_entries.flow.async_configure(result["flow_id"], {"copied": True})
    assert result["type"] is FlowResultType.CREATE_ENTRY
    assert result["title"] == companion_device.name
    data = result["data"]
    assert data[CONF_DEVICE_ID] == companion_device.id
    assert shown == Key(data[CONF_KID], b64decode(data[CONF_KEY])).export()
    assert shown.startswith(f"{KEY_EXPORT_PREFIX}.")


async def test_device_already_configured(
    hass: HomeAssistant, companion_device: dr.DeviceEntry, avertly_entry: MockConfigEntry
) -> None:
    result = await hass.config_entries.flow.async_init(DOMAIN, context={"source": SOURCE_USER})
    result = await hass.config_entries.flow.async_configure(result["flow_id"], {CONF_DEVICE_ID: companion_device.id})
    assert result["type"] is FlowResultType.ABORT
    assert result["reason"] == "already_configured"


async def test_options_show_key(hass: HomeAssistant, avertly_entry: MockConfigEntry, key: Key) -> None:
    result = await hass.config_entries.options.async_init(avertly_entry.entry_id)
    assert result["description_placeholders"]["key"] == key.export()
    result = await hass.config_entries.options.async_configure(result["flow_id"], {})
    assert result["type"] is FlowResultType.CREATE_ENTRY
