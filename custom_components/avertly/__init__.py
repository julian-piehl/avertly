"""Avertly: full-screen alarms for Home Assistant on Android."""

import logging
import shutil
from datetime import datetime, timedelta
from functools import partial

from homeassistant.const import Platform
from homeassistant.core import HomeAssistant, callback
from homeassistant.helpers import config_validation as cv
from homeassistant.helpers import device_registry as dr
from homeassistant.helpers.event import async_track_time_interval
from homeassistant.helpers.storage import STORAGE_DIR
from homeassistant.helpers.translation import async_load_integrations
from homeassistant.helpers.typing import ConfigType

from .alarm_types import alarm_types
from .alarms import AlarmManager
from .api import async_register_views
from .const import DOMAIN, STORAGE_FOLDER
from .devices import is_service_device
from .history import async_collect_errors
from .installations import InstallationManager
from .runtime import AvertlyConfigEntry, AvertlyData
from .services import async_setup_services, async_update_trigger_description
from .sounds import remove_unused, sounds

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
    collector = async_collect_errors(installations.history)
    entry.async_on_unload(lambda: logging.getLogger().removeHandler(collector))
    await installations.async_load()
    alarms = AlarmManager(hass, entry, installations)
    await alarms.async_load()
    entry.runtime_data = AvertlyData(installations, alarms, alarm_types(entry), sounds(entry))
    await hass.async_add_executor_job(remove_unused, hass, {s.sound_id for s in entry.runtime_data.sounds})
    await async_update_trigger_description(hass, entry.runtime_data.sounds)
    # Logbook entries are described in HA's language from our translations
    await async_load_integrations(hass, {DOMAIN})

    @callback
    def cleanup(_: datetime) -> None:
        installations.async_hourly()
        alarms.async_cleanup()

    entry.async_on_unload(async_track_time_interval(hass, cleanup, CLEANUP_INTERVAL))
    entry.async_on_unload(entry.add_update_listener(_async_entry_updated))
    await hass.config_entries.async_forward_entry_setups(entry, PLATFORMS)
    return True


async def _async_entry_updated(hass: HomeAssistant, entry: AvertlyConfigEntry) -> None:
    """A changed alarm type or sound sets up the entities again; devices come and go without a reload."""
    sounds_changed = sounds(entry) != entry.runtime_data.sounds
    if sounds_changed:
        await entry.runtime_data.installations.async_sounds_changed()
    if sounds_changed or alarm_types(entry) != entry.runtime_data.alarm_types:
        hass.config_entries.async_schedule_reload(entry.entry_id)
        return
    entry.runtime_data.installations.async_subentries_changed()


async def async_unload_entry(hass: HomeAssistant, entry: AvertlyConfigEntry) -> bool:
    if not await hass.config_entries.async_unload_platforms(entry, PLATFORMS):
        return False
    await entry.runtime_data.alarms.async_unload()
    await entry.runtime_data.installations.async_unload()
    return True


async def async_remove_entry(hass: HomeAssistant, entry: AvertlyConfigEntry) -> None:
    """Alarms, devices with their keys and own sounds go with the integration; unloading saved them last."""
    await hass.async_add_executor_job(
        partial(shutil.rmtree, hass.config.path(STORAGE_DIR, STORAGE_FOLDER), ignore_errors=True)
    )


async def async_remove_config_entry_device(
    hass: HomeAssistant, entry: AvertlyConfigEntry, device: dr.DeviceEntry
) -> bool:
    """Deleting an installation's device removes the installation, its key and the app's login.

    An alarm type's device goes with its subentry and the integration's own device with the entry, so
    neither can be deleted on its own.
    """
    if device.config_subentry_id is not None or is_service_device(entry, device):
        return False
    for domain, installation_id in device.identifiers:
        if domain == DOMAIN:
            entry.runtime_data.installations.async_remove(installation_id, remove_device=False, revoke_login=True)
    return True
