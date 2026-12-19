"""Test alarm, silent test and key renewal buttons per installation."""

from homeassistant.components.button import ButtonEntity
from homeassistant.const import EntityCategory
from homeassistant.core import HomeAssistant
from homeassistant.helpers.entity_platform import AddConfigEntryEntitiesCallback

from .alarms import AlarmManager
from .entity import DeviceEntity, async_setup_devices
from .permissions import async_check_device_owner
from .runtime import AvertlyConfigEntry


async def async_setup_entry(
    hass: HomeAssistant, entry: AvertlyConfigEntry, async_add_entities: AddConfigEntryEntitiesCallback
) -> None:
    alarms = entry.runtime_data.alarms
    async_setup_devices(
        hass,
        entry,
        async_add_entities,
        lambda i: [
            TestAlarmButton(alarms, i),
            SilentTestButton(alarms.installations, i),
            RenewKeyButton(alarms.installations, i),
        ],
    )


class TestAlarmButton(DeviceEntity, ButtonEntity):
    """Rings the device through the normal path."""

    _key = "test_alarm"
    # A test tool, like the silent test: kept off generated dashboards, where it would ring someone's device
    _attr_entity_category = EntityCategory.DIAGNOSTIC

    def __init__(self, alarms: AlarmManager, installation_id: str) -> None:
        super().__init__(alarms.installations, installation_id)
        self._alarms = alarms

    async def async_press(self) -> None:
        installation = self._installation
        assert installation is not None
        await self._alarms.async_send_test(
            installation,
            self._alarms.text("test_alarm_title"),
            self._alarms.text("test_alarm_text"),
            context=self._context,
        )


class SilentTestButton(DeviceEntity, ButtonEntity):
    """Sends the weekly silent test now, e.g. to check a fix; the device shows nothing."""

    _key = "silent_test"
    _attr_entity_category = EntityCategory.DIAGNOSTIC

    async def async_press(self) -> None:
        installation = self._installation
        assert installation is not None
        await self._manager.async_send_check(installation)


class RenewKeyButton(DeviceEntity, ButtonEntity):
    """Gives the device a new key, e.g. if the old one may have leaked; also every 90 days by itself."""

    _key = "renew_key"
    _attr_entity_category = EntityCategory.CONFIG

    async def async_press(self) -> None:
        installation = self._installation
        assert installation is not None
        await async_check_device_owner(self.hass, installation.user_id, self._context)
        await self._manager.async_renew_key(self._installation_id)
