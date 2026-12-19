"""Per installation: whether acknowledging on the user's other devices stops this one."""

from typing import Any

from homeassistant.components.switch import SwitchEntity
from homeassistant.const import EntityCategory
from homeassistant.core import HomeAssistant
from homeassistant.helpers.entity_platform import AddConfigEntryEntitiesCallback

from .entity import DeviceEntity, async_setup_devices
from .permissions import async_check_device_owner
from .runtime import AvertlyConfigEntry


async def async_setup_entry(
    hass: HomeAssistant, entry: AvertlyConfigEntry, async_add_entities: AddConfigEntryEntitiesCallback
) -> None:
    manager = entry.runtime_data.installations
    async_setup_devices(hass, entry, async_add_entities, lambda i: [FollowAcknowledgementsSwitch(manager, i)])


class FollowAcknowledgementsSwitch(DeviceEntity, SwitchEntity):
    """On by default; off for a device several people use, which should ring until acknowledged there."""

    _key = "follow_acknowledgements"
    _attr_entity_category = EntityCategory.CONFIG

    @property
    def is_on(self) -> bool:
        installation = self._installation
        return installation is None or installation.follow_acknowledgements

    async def async_turn_on(self, **kwargs: Any) -> None:
        await self._async_set(True)

    async def async_turn_off(self, **kwargs: Any) -> None:
        await self._async_set(False)

    async def _async_set(self, follow: bool) -> None:
        installation = self._installation
        assert installation is not None
        await async_check_device_owner(self.hass, installation.user_id, self._context)
        self._manager.async_set_follow_acknowledgements(self._installation_id, follow)
