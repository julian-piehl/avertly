"""Test alarm and key renewal buttons per installation."""

from homeassistant.components.button import ButtonEntity
from homeassistant.const import EntityCategory
from homeassistant.core import HomeAssistant, callback
from homeassistant.helpers.dispatcher import async_dispatcher_connect
from homeassistant.helpers.entity_platform import AddConfigEntryEntitiesCallback

from .alarms import AlarmManager
from .devices import phone_device_info
from .installations import SIGNAL_ADDED, SIGNAL_UPDATED
from .runtime import AvertlyConfigEntry


async def async_setup_entry(
    hass: HomeAssistant, entry: AvertlyConfigEntry, async_add_entities: AddConfigEntryEntitiesCallback
) -> None:
    alarms = entry.runtime_data.alarms

    @callback
    def add(installation_id: str) -> None:
        if installation := alarms.installations.get(installation_id):
            async_add_entities(
                [TestAlarmButton(alarms, installation_id), RenewKeyButton(alarms, installation_id)],
                config_subentry_id=installation.subentry_id,
            )

    for installation in alarms.installations.installations:
        if installation.paired:
            add(installation.installation_id)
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
        self._attr_device_info = phone_device_info(installation_id)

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
        await self._alarms.async_send_test(
            installation, "Avertly test alarm", "Sent from Home Assistant", context=self._context
        )


class RenewKeyButton(TestAlarmButton):
    """Gives the phone a new key, e.g. if the old one may have leaked; also every 90 days by itself."""

    _attr_translation_key = "renew_key"
    _attr_entity_category = EntityCategory.CONFIG

    def __init__(self, alarms: AlarmManager, installation_id: str) -> None:
        super().__init__(alarms, installation_id)
        self._attr_unique_id = f"{installation_id}_renew_key"

    async def async_press(self) -> None:
        await self._manager.async_renew_key(self._installation_id)
