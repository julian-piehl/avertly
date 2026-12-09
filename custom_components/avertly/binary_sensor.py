"""Per phone: whether it can ring reliably, from its self-test reports and its last contact."""

from typing import Any

from homeassistant.components.binary_sensor import BinarySensorDeviceClass, BinarySensorEntity
from homeassistant.core import HomeAssistant, callback
from homeassistant.helpers.dispatcher import async_dispatcher_connect
from homeassistant.helpers.entity_platform import AddConfigEntryEntitiesCallback

from .devices import phone_device_info
from .health import problems
from .installations import SIGNAL_ADDED, SIGNAL_UPDATED, InstallationManager
from .runtime import AvertlyConfigEntry


async def async_setup_entry(
    hass: HomeAssistant, entry: AvertlyConfigEntry, async_add_entities: AddConfigEntryEntitiesCallback
) -> None:
    manager = entry.runtime_data.installations

    @callback
    def add(installation_id: str) -> None:
        if installation := manager.get(installation_id):
            async_add_entities([ReadinessSensor(manager, installation_id)], config_subentry_id=installation.subentry_id)

    for installation in manager.installations:
        if installation.paired:
            add(installation.installation_id)
    entry.async_on_unload(async_dispatcher_connect(hass, SIGNAL_ADDED, add))


class ReadinessSensor(BinarySensorEntity):
    """On (problem) while a check fails or the phone stopped reporting; the problems as attribute."""

    _attr_has_entity_name = True
    _attr_translation_key = "readiness"
    _attr_device_class = BinarySensorDeviceClass.PROBLEM
    _attr_should_poll = False

    def __init__(self, manager: InstallationManager, installation_id: str) -> None:
        self._manager = manager
        self._installation_id = installation_id
        self._attr_unique_id = f"{installation_id}_readiness"
        self._attr_device_info = phone_device_info(installation_id)

    async def async_added_to_hass(self) -> None:
        self.async_on_remove(
            async_dispatcher_connect(self.hass, SIGNAL_UPDATED.format(self._installation_id), self.async_write_ha_state)
        )

    def _problems(self) -> list[str] | None:
        installation = self._manager.get(self._installation_id)
        if installation is None or installation.failed_checks is None:
            return None
        return problems(installation.failed_checks, installation.last_seen)

    @property
    def is_on(self) -> bool | None:
        current = self._problems()
        return None if current is None else bool(current)

    @property
    def extra_state_attributes(self) -> dict[str, Any]:
        installation = self._manager.get(self._installation_id)
        # Not a problem: the old key keeps working until the app confirms the new one
        pending = installation is not None and installation.pending_key is not None
        return {"problems": self._problems() or [], "key_renewal_pending": pending}
