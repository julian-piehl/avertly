"""Device information shared by the platforms, see docs/technical/integration.md#devices-and-entities."""

from typing import TYPE_CHECKING

from homeassistant.config_entries import ConfigEntry
from homeassistant.core import HomeAssistant
from homeassistant.helpers.device_registry import DeviceEntry, DeviceEntryType, DeviceInfo
from homeassistant.loader import async_get_integration

from .const import DOMAIN

if TYPE_CHECKING:
    from .alarm_types import AlarmType

MANUFACTURER = "Avertly"


async def async_version(hass: HomeAssistant) -> str:
    return str((await async_get_integration(hass, DOMAIN)).version)


def service_device_info(entry: ConfigEntry, version: str) -> DeviceInfo:
    """The integration's own device: whole-integration sensors now, its settings later.

    A service device without test button, so the device selectors never offer it.
    """
    return DeviceInfo(
        identifiers={(DOMAIN, entry.entry_id)},
        name="Avertly",
        manufacturer=MANUFACTURER,
        model="Integration",
        sw_version=version,
        entry_type=DeviceEntryType.SERVICE,
    )


def display_name(device: DeviceEntry) -> str | None:
    """The name HA shows: the user's, else the integration's."""
    return device.name_by_user or device.name


def is_service_device(entry: ConfigEntry, device: DeviceEntry) -> bool:
    return (DOMAIN, entry.entry_id) in device.identifiers


def alarm_type_device_info(alarm_type: AlarmType, version: str) -> DeviceInfo:
    """A service device per alarm type, clearly apart from the devices with their real details."""
    return DeviceInfo(
        identifiers={(DOMAIN, alarm_type.alarm_type_id)},
        name=alarm_type.name,
        manufacturer=MANUFACTURER,
        model="Alarm type",
        sw_version=version,
        # The ID that events carry as alarm_type, to copy for automations
        serial_number=alarm_type.alarm_type_id,
        entry_type=DeviceEntryType.SERVICE,
    )


def installation_device_info(installation_id: str) -> DeviceInfo:
    """The installation's device, which the installation manager keeps up to date."""
    return DeviceInfo(identifiers={(DOMAIN, installation_id)})
