"""Test alarm button per installation."""

import time

from homeassistant.components.button import ButtonEntity
from homeassistant.core import HomeAssistant, callback
from homeassistant.helpers.device_registry import DeviceInfo
from homeassistant.helpers.dispatcher import async_dispatcher_connect
from homeassistant.helpers.entity_platform import AddConfigEntryEntitiesCallback

from .alarms import AlarmManager
from .const import DOMAIN, TEST_ALARM_TYPE, Level
from .installations import SIGNAL_ADDED, SIGNAL_UPDATED
from .messages import AlarmContent, new_id
from .runtime import AvertlyConfigEntry


async def async_setup_entry(
    hass: HomeAssistant, entry: AvertlyConfigEntry, async_add_entities: AddConfigEntryEntitiesCallback
) -> None:
    alarms = entry.runtime_data.alarms

    @callback
    def add(installation_id: str) -> None:
        async_add_entities([TestAlarmButton(alarms, installation_id)])

    async_add_entities(TestAlarmButton(alarms, i.installation_id) for i in alarms.installations.installations)
    entry.async_on_unload(async_dispatcher_connect(hass, SIGNAL_ADDED, add))


class TestAlarmButton(ButtonEntity):
    """Rings the phone through the normal path."""

    _attr_has_entity_name = True
    _attr_translation_key = "test_alarm"

    def __init__(self, alarms: AlarmManager, installation_id: str) -> None:
        self._alarms = alarms
        self._manager = alarms.installations
        self._installation_id = installation_id
        self._attr_unique_id = f"{installation_id}_test_alarm"
        self._attr_device_info = DeviceInfo(identifiers={(DOMAIN, installation_id)})

    async def async_added_to_hass(self) -> None:
        self.async_on_remove(
            async_dispatcher_connect(self.hass, SIGNAL_UPDATED.format(self._installation_id), self.async_write_ha_state)
        )

    @property
    def available(self) -> bool:
        installation = self._manager.get(self._installation_id)
        return installation is not None and installation.paired

    async def async_press(self) -> None:
        installation = self._manager.get(self._installation_id)
        assert installation is not None
        started = int(time.time())
        content = AlarmContent(
            alarm_id=new_id(),
            alarm_type=TEST_ALARM_TYPE,
            level=Level.EMERGENCY,
            title="Avertly test alarm",
            text="Sent from Home Assistant",
            started=started,
        )
        await self._alarms.async_trigger(content, [installation], alarm_type_name=None, can_end=True)
