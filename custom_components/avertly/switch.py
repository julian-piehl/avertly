"""Per installation: whether acknowledging on the user's other phones stops this one."""

from typing import Any

from homeassistant.components.switch import SwitchEntity
from homeassistant.const import EntityCategory
from homeassistant.core import HomeAssistant, callback
from homeassistant.helpers.dispatcher import async_dispatcher_connect
from homeassistant.helpers.entity_platform import AddConfigEntryEntitiesCallback

from .devices import phone_device_info
from .installations import SIGNAL_ADDED, SIGNAL_UPDATED, InstallationManager
from .runtime import AvertlyConfigEntry


async def async_setup_entry(
    hass: HomeAssistant, entry: AvertlyConfigEntry, async_add_entities: AddConfigEntryEntitiesCallback
) -> None:
    manager = entry.runtime_data.installations

    @callback
    def add(installation_id: str) -> None:
        if installation := manager.get(installation_id):
            async_add_entities(
                [FollowAcknowledgementsSwitch(manager, installation_id)], config_subentry_id=installation.subentry_id
            )

    for installation in manager.installations:
        if installation.paired:
            add(installation.installation_id)
    entry.async_on_unload(async_dispatcher_connect(hass, SIGNAL_ADDED, add))


class FollowAcknowledgementsSwitch(SwitchEntity):
    """On by default; off for a phone several people use, which should ring until acknowledged there."""

    _attr_has_entity_name = True
    _attr_translation_key = "follow_acknowledgements"
    _attr_entity_category = EntityCategory.CONFIG
    _attr_should_poll = False

    def __init__(self, manager: InstallationManager, installation_id: str) -> None:
        self._manager = manager
        self._installation_id = installation_id
        self._attr_unique_id = f"{installation_id}_follow_acknowledgements"
        self._attr_device_info = phone_device_info(installation_id)

    async def async_added_to_hass(self) -> None:
        self.async_on_remove(
            async_dispatcher_connect(self.hass, SIGNAL_UPDATED.format(self._installation_id), self.async_write_ha_state)
        )

    @property
    def available(self) -> bool:
        installation = self._manager.get(self._installation_id)
        return installation is not None and installation.paired

    @property
    def is_on(self) -> bool:
        installation = self._manager.get(self._installation_id)
        return installation is None or installation.follow_acknowledgements

    async def async_turn_on(self, **kwargs: Any) -> None:
        self._manager.async_set_follow_acknowledgements(self._installation_id, True)

    async def async_turn_off(self, **kwargs: Any) -> None:
        self._manager.async_set_follow_acknowledgements(self._installation_id, False)
