"""Avertly: full-screen alarms for Home Assistant on Android."""

import logging
from datetime import datetime, timedelta

from homeassistant.config_entries import ConfigEntry
from homeassistant.const import Platform
from homeassistant.core import HomeAssistant, callback
from homeassistant.helpers import config_validation as cv
from homeassistant.helpers import device_registry as dr
from homeassistant.helpers.event import async_track_time_interval
from homeassistant.helpers.typing import ConfigType

from .api import async_register_views
from .const import DOMAIN
from .installations import InstallationManager
from .services import async_setup_services

_LOGGER = logging.getLogger(__name__)

CONFIG_SCHEMA = cv.config_entry_only_config_schema(DOMAIN)
PLATFORMS = [Platform.BUTTON]
CLEANUP_INTERVAL = timedelta(hours=1)

type AvertlyConfigEntry = ConfigEntry[InstallationManager]


async def async_setup(hass: HomeAssistant, config: ConfigType) -> bool:
    """Set up actions and API; both find the loaded entry at call time."""
    async_setup_services(hass)
    async_register_views(hass)
    return True


async def async_setup_entry(hass: HomeAssistant, entry: AvertlyConfigEntry) -> bool:
    manager = InstallationManager(hass, entry)
    await manager.async_load()
    entry.runtime_data = manager

    @callback
    def remove_expired(_: datetime) -> None:
        manager.async_remove_expired()

    entry.async_on_unload(async_track_time_interval(hass, remove_expired, CLEANUP_INTERVAL))
    await hass.config_entries.async_forward_entry_setups(entry, PLATFORMS)
    return True


async def async_unload_entry(hass: HomeAssistant, entry: AvertlyConfigEntry) -> bool:
    if not await hass.config_entries.async_unload_platforms(entry, PLATFORMS):
        return False
    await entry.runtime_data.async_unload()
    return True


async def async_migrate_entry(hass: HomeAssistant, entry: AvertlyConfigEntry) -> bool:
    """Prototype entries (one per phone) are not migrated, see docs/technical/integration.md."""
    if entry.version == 1:
        _LOGGER.error("Remove the Avertly prototype entry %s and set Avertly up again", entry.title)
        return False
    return True


async def async_remove_config_entry_device(
    hass: HomeAssistant, entry: AvertlyConfigEntry, device: dr.DeviceEntry
) -> bool:
    """Deleting an installation's device removes the installation and its key."""
    for domain, installation_id in device.identifiers:
        if domain == DOMAIN:
            entry.runtime_data.async_remove(installation_id, remove_device=False)
    return True
