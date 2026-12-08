"""Per installation: the person (or HA user) the phone belongs to."""

from typing import Any

from homeassistant.auth import EVENT_USER_UPDATED
from homeassistant.components.sensor import SensorEntity
from homeassistant.const import EVENT_STATE_CHANGED, EntityCategory
from homeassistant.core import EventStateChangedData, HomeAssistant, callback
from homeassistant.helpers.device_registry import DeviceInfo
from homeassistant.helpers.dispatcher import async_dispatcher_connect
from homeassistant.helpers.entity_platform import AddConfigEntryEntitiesCallback

from .alarms import person_of_user
from .const import DOMAIN, PERSON_DOMAIN
from .installations import SIGNAL_ADDED, SIGNAL_UPDATED, InstallationManager
from .runtime import AvertlyConfigEntry


async def async_setup_entry(
    hass: HomeAssistant, entry: AvertlyConfigEntry, async_add_entities: AddConfigEntryEntitiesCallback
) -> None:
    manager = entry.runtime_data.installations

    @callback
    def add(installation_id: str) -> None:
        async_add_entities([PersonSensor(manager, installation_id)])

    async_add_entities(PersonSensor(manager, i.installation_id) for i in manager.installations)
    entry.async_on_unload(async_dispatcher_connect(hass, SIGNAL_ADDED, add))


class PersonSensor(SensorEntity):
    """The person's name, or the HA user's if no person is linked; the person entity as attribute."""

    _attr_has_entity_name = True
    _attr_translation_key = "person"
    _attr_entity_category = EntityCategory.DIAGNOSTIC
    _attr_should_poll = False

    def __init__(self, manager: InstallationManager, installation_id: str) -> None:
        self._manager = manager
        self._installation_id = installation_id
        self._attr_unique_id = f"{installation_id}_person"
        self._attr_device_info = DeviceInfo(identifiers={(DOMAIN, installation_id)})

    async def async_added_to_hass(self) -> None:
        @callback
        def person_changed(data: EventStateChangedData) -> bool:
            return data["entity_id"].startswith(f"{PERSON_DOMAIN}.")

        async def refresh(*_: Any) -> None:
            await self._async_refresh()
            self.async_write_ha_state()

        self.async_on_remove(async_dispatcher_connect(self.hass, SIGNAL_UPDATED.format(self._installation_id), refresh))
        self.async_on_remove(self.hass.bus.async_listen(EVENT_STATE_CHANGED, refresh, event_filter=person_changed))
        self.async_on_remove(self.hass.bus.async_listen(EVENT_USER_UPDATED, refresh))
        await self._async_refresh()

    async def _async_refresh(self) -> None:
        installation = self._manager.get(self._installation_id)
        if installation is None:
            return
        if person := person_of_user(self.hass, installation.user_id):
            self._attr_native_value = person[1]
            self._attr_extra_state_attributes = {"person": person[0]}
            return
        user = await self.hass.auth.async_get_user(installation.user_id)
        self._attr_native_value = user.name if user else None
        self._attr_extra_state_attributes = {"person": None}
