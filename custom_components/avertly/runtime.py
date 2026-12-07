"""What a loaded Avertly entry holds."""

from dataclasses import dataclass

from homeassistant.config_entries import ConfigEntry

from .alarms import AlarmManager
from .installations import InstallationManager


@dataclass(slots=True)
class AvertlyData:
    installations: InstallationManager
    alarms: AlarmManager


type AvertlyConfigEntry = ConfigEntry[AvertlyData]
