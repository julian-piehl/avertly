"""Avertly: full-screen alarms for Home Assistant on Android."""

from dataclasses import dataclass

from homeassistant.config_entries import ConfigEntry
from homeassistant.core import HomeAssistant
from homeassistant.helpers import config_validation as cv
from homeassistant.helpers.typing import ConfigType

from .const import CONF_DEVICE_ID, CONF_KEY, CONF_KID, DOMAIN
from .crypto import Key, b64decode
from .services import async_setup_services

CONFIG_SCHEMA = cv.config_entry_only_config_schema(DOMAIN)


@dataclass(frozen=True, slots=True)
class Target:
    """A phone that receives alarms."""

    device_id: str
    key: Key


type AvertlyConfigEntry = ConfigEntry[Target]


async def async_setup(hass: HomeAssistant, config: ConfigType) -> bool:
    """Set up the integration."""
    async_setup_services(hass)
    return True


async def async_setup_entry(hass: HomeAssistant, entry: AvertlyConfigEntry) -> bool:
    """Set up a target phone."""
    entry.runtime_data = Target(entry.data[CONF_DEVICE_ID], Key(entry.data[CONF_KID], b64decode(entry.data[CONF_KEY])))
    return True


async def async_unload_entry(hass: HomeAssistant, entry: AvertlyConfigEntry) -> bool:
    """Unload a target phone."""
    return True
