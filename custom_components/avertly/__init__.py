"""Avertly: full-screen alarms for Home Assistant on Android."""

import logging
from datetime import datetime, timedelta

from homeassistant.const import Platform
from homeassistant.core import HomeAssistant, callback
from homeassistant.helpers import config_validation as cv
from homeassistant.helpers import device_registry as dr
from homeassistant.helpers.event import async_track_time_interval
from homeassistant.helpers.translation import async_load_integrations
from homeassistant.helpers.typing import ConfigType

from .alarm_types import alarm_types
from .alarms import AlarmManager
from .api import async_register_views
from .const import DOMAIN
from .devices import is_service_device
from .installations import InstallationManager
from .runtime import AvertlyConfigEntry, AvertlyData
from .services import async_setup_services

_LOGGER = logging.getLogger(__name__)

CONFIG_SCHEMA = cv.config_entry_only_config_schema(DOMAIN)
PLATFORMS = [Platform.BINARY_SENSOR, Platform.BUTTON, Platform.EVENT, Platform.SENSOR, Platform.SIREN, Platform.SWITCH]
CLEANUP_INTERVAL = timedelta(hours=1)


async def async_setup(hass: HomeAssistant, config: ConfigType) -> bool:
    """Set up actions and API; both find the loaded entry at call time."""
    async_setup_services(hass)
    async_register_views(hass)
    return True


async def async_setup_entry(hass: HomeAssistant, entry: AvertlyConfigEntry) -> bool:
    installations = InstallationManager(hass, entry)
    await installations.async_load()
    alarms = AlarmManager(hass, entry, installations)
    await alarms.async_load()
    entry.runtime_data = AvertlyData(installations, alarms, alarm_types(entry))
    # Logbook entries are described in HA's language from our translations
    await async_load_integrations(hass, {DOMAIN})

    @callback
    def cleanup(_: datetime) -> None:
        installations.async_remove_expired()
        installations.async_check_reporting()
        installations.async_renew_old_keys()
        alarms.async_cleanup()

    entry.async_on_unload(async_track_time_interval(hass, cleanup, CLEANUP_INTERVAL))
    entry.async_on_unload(entry.add_update_listener(_async_entry_updated))
    await hass.config_entries.async_forward_entry_setups(entry, PLATFORMS)
    return True


async def _async_entry_updated(hass: HomeAssistant, entry: AvertlyConfigEntry) -> None:
    """A changed alarm type sets up its entities again; phones come and go without a reload."""
    if alarm_types(entry) != entry.runtime_data.alarm_types:
        hass.config_entries.async_schedule_reload(entry.entry_id)
        return
    entry.runtime_data.installations.async_subentries_changed()


async def async_unload_entry(hass: HomeAssistant, entry: AvertlyConfigEntry) -> bool:
    if not await hass.config_entries.async_unload_platforms(entry, PLATFORMS):
        return False
    await entry.runtime_data.alarms.async_unload()
    await entry.runtime_data.installations.async_unload()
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
    """Deleting an installation's device removes the installation and its key.

    An alarm type's device goes with its subentry and the integration's own device with the entry, so
    neither can be deleted on its own.
    """
    if device.config_subentry_id is not None or is_service_device(entry, device):
        return False
    for domain, installation_id in device.identifiers:
        if domain == DOMAIN:
            entry.runtime_data.installations.async_remove(installation_id, remove_device=False)
    return True
