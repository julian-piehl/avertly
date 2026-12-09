"""Per phone: whether it can ring reliably, from its self-test reports and its last contact."""

from typing import Any

from homeassistant.components.binary_sensor import BinarySensorDeviceClass, BinarySensorEntity
from homeassistant.core import HomeAssistant
from homeassistant.helpers.entity_platform import AddConfigEntryEntitiesCallback

from .entity import PhoneEntity, async_setup_phones
from .health import problems
from .runtime import AvertlyConfigEntry


async def async_setup_entry(
    hass: HomeAssistant, entry: AvertlyConfigEntry, async_add_entities: AddConfigEntryEntitiesCallback
) -> None:
    manager = entry.runtime_data.installations
    async_setup_phones(hass, entry, async_add_entities, lambda i: [ReadinessSensor(manager, i)])


class ReadinessSensor(PhoneEntity, BinarySensorEntity):
    """On (problem) while a check fails or the phone stopped reporting; the problems as attribute."""

    _key = "readiness"
    _attr_device_class = BinarySensorDeviceClass.PROBLEM

    def _problems(self) -> list[str] | None:
        installation = self._installation
        if installation is None or installation.failed_checks is None:
            return None
        return problems(installation.failed_checks, installation.last_seen)

    @property
    def is_on(self) -> bool | None:
        current = self._problems()
        return None if current is None else bool(current)

    @property
    def extra_state_attributes(self) -> dict[str, Any]:
        installation = self._installation
        # Not a problem: the old key keeps working until the app confirms the new one
        pending = installation is not None and installation.pending_key is not None
        return {"problems": self._problems() or [], "key_renewal_pending": pending}
