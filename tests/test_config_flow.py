"""Config flow and the manual installation in the options."""

from homeassistant.config_entries import SOURCE_USER
from homeassistant.core import HomeAssistant
from homeassistant.data_entry_flow import FlowResultType
from homeassistant.helpers import device_registry as dr
from pytest_homeassistant_custom_component.common import MockConfigEntry

from custom_components.avertly.const import DOMAIN, KEY_EXPORT_PREFIX
from custom_components.avertly.installations import InstallationManager


async def test_flow(hass: HomeAssistant) -> None:
    result = await hass.config_entries.flow.async_init(DOMAIN, context={"source": SOURCE_USER})
    result = await hass.config_entries.flow.async_configure(result["flow_id"], {})
    assert result["type"] is FlowResultType.CREATE_ENTRY
    assert (result["title"], result["data"]) == ("Avertly", {})


async def test_single_entry(hass: HomeAssistant, avertly_entry: MockConfigEntry) -> None:
    result = await hass.config_entries.flow.async_init(DOMAIN, context={"source": SOURCE_USER})
    assert result["type"] is FlowResultType.ABORT
    assert result["reason"] == "single_instance_allowed"


async def show_key(hass: HomeAssistant, entry: MockConfigEntry, device: dr.DeviceEntry) -> dict:
    result = await hass.config_entries.options.async_init(entry.entry_id)
    return await hass.config_entries.options.async_configure(result["flow_id"], {"device_id": device.id})


async def test_manual_installation(
    hass: HomeAssistant, avertly_entry: MockConfigEntry, manager: InstallationManager, companion_device: dr.DeviceEntry
) -> None:
    """Pick the phone, copy the key; opening it again shows the same key."""
    result = await show_key(hass, avertly_entry, companion_device)
    shown = result["description_placeholders"]["key"]
    assert shown.startswith(f"{KEY_EXPORT_PREFIX}.")

    result = await hass.config_entries.options.async_configure(result["flow_id"], {"copied": False})
    assert result["errors"] == {"copied": "not_copied"}
    assert manager.installations == []

    result = await hass.config_entries.options.async_configure(result["flow_id"], {"copied": True})
    assert result["type"] is FlowResultType.CREATE_ENTRY
    (installation,) = manager.installations
    assert installation.manual
    assert installation.companion_device_id == companion_device.id
    assert installation.key.export() == shown

    result = await show_key(hass, avertly_entry, companion_device)
    assert result["description_placeholders"]["key"] == shown
    await hass.config_entries.options.async_configure(result["flow_id"], {"copied": True})
    assert len(manager.installations) == 1
