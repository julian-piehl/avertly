"""What a loaded Avertly entry holds."""

from dataclasses import dataclass

from homeassistant.config_entries import ConfigEntry
from homeassistant.core import HomeAssistant

from .alarm_types import AlarmType
from .alarms import AlarmManager
from .const import DOMAIN
from .installations import InstallationManager
from .sounds import Sound


@dataclass(slots=True)
class AvertlyData:
    installations: InstallationManager
    alarms: AlarmManager
    # As set up; a change needs a reload, other subentry changes (devices) do not
    alarm_types: list[AlarmType]
    # As set up; a change sets up the sirens again for their tones
    sounds: list[Sound]


type AvertlyConfigEntry = ConfigEntry[AvertlyData]


def loaded_entry(hass: HomeAssistant) -> AvertlyConfigEntry | None:
    entries: list[AvertlyConfigEntry] = hass.config_entries.async_loaded_entries(DOMAIN)
    return entries[0] if entries else None
