"""The entities of a paired device, see docs/technical/integration.md#devices-and-entities."""

from collections.abc import Callable, Iterable
from typing import ClassVar

from homeassistant.core import HomeAssistant, callback
from homeassistant.helpers.dispatcher import async_dispatcher_connect
from homeassistant.helpers.entity import Entity
from homeassistant.helpers.entity_platform import AddConfigEntryEntitiesCallback

from .devices import installation_device_info
from .installations import SIGNAL_ADDED, SIGNAL_UPDATED, Installation, InstallationManager
from .runtime import AvertlyConfigEntry


@callback
def async_setup_devices(
    hass: HomeAssistant,
    entry: AvertlyConfigEntry,
    async_add_entities: AddConfigEntryEntitiesCallback,
    create: Callable[[str], Iterable[Entity]],
) -> None:
    """Adds `create(installation_id)` for each paired device, now and whenever one gets paired."""
    manager = entry.runtime_data.installations

    @callback
    def add(installation_id: str) -> None:
        if installation := manager.get(installation_id):
            async_add_entities(create(installation_id), config_subentry_id=installation.subentry_id)

    for installation in manager.installations:
        if installation.paired:
            add(installation.installation_id)
    entry.async_on_unload(async_dispatcher_connect(hass, SIGNAL_ADDED, add))


class DeviceEntity(Entity):
    """An entity of one installation's device in HA; `_key` is its translation key and ends its unique ID."""

    _attr_has_entity_name = True
    _attr_should_poll = False
    _key: ClassVar[str]
    # The installation's signal the state follows
    _signal: ClassVar[str] = SIGNAL_UPDATED

    def __init__(self, manager: InstallationManager, installation_id: str) -> None:
        self._manager = manager
        self._installation_id = installation_id
        self._attr_translation_key = self._key
        self._attr_unique_id = f"{installation_id}_{self._key}"
        self._attr_device_info = installation_device_info(installation_id)

    @property
    def _installation(self) -> Installation | None:
        return self._manager.get(self._installation_id)

    @property
    def available(self) -> bool:
        return self._installation is not None

    async def async_added_to_hass(self) -> None:
        self.async_on_remove(
            async_dispatcher_connect(self.hass, self._signal.format(self._installation_id), self.async_write_ha_state)
        )
