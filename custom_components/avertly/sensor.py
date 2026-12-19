"""Sensors: active alarms and counters on the integration's own device and per alarm type, and per device
the person it belongs to and its last contact."""

from datetime import datetime
from typing import Any

from homeassistant.auth import EVENT_USER_UPDATED
from homeassistant.components.sensor import SensorDeviceClass, SensorEntity, SensorStateClass
from homeassistant.const import EVENT_STATE_CHANGED, EntityCategory, UnitOfTime
from homeassistant.core import Context, EventStateChangedData, HomeAssistant, callback
from homeassistant.helpers.device_registry import DeviceInfo
from homeassistant.helpers.dispatcher import async_dispatcher_connect
from homeassistant.helpers.entity_platform import AddConfigEntryEntitiesCallback
from homeassistant.util import dt as dt_util

from .alarm_types import alarm_types
from .alarms import SIGNAL_ALARMS_CHANGED, AlarmManager, person_of_user
from .const import KEY_MAX_AGE, PERSON_DOMAIN, Status
from .devices import alarm_type_device_info, async_version, service_device_info
from .entity import DeviceEntity, async_setup_devices
from .installations import SIGNAL_SEEN, SIGNAL_UPDATED
from .runtime import AvertlyConfigEntry

# The attribute list stays small: the recorder drops all attributes above 16 KiB
MAX_LISTED_ALARMS = 20


async def async_setup_entry(
    hass: HomeAssistant, entry: AvertlyConfigEntry, async_add_entities: AddConfigEntryEntitiesCallback
) -> None:
    alarms = entry.runtime_data.alarms
    manager = entry.runtime_data.installations
    version = await async_version(hass)
    service = service_device_info(entry, version)
    async_add_entities(
        [
            ActiveAlarmsSensor(alarms, f"{entry.entry_id}_active_alarms", service),
            AlarmCountSensor(alarms, f"{entry.entry_id}_alarms", service, "alarms", None),
            AlarmCountSensor(alarms, f"{entry.entry_id}_unacknowledged_alarms", service, "unacknowledged_alarms", None),
        ]
    )
    for alarm_type in alarm_types(entry):
        async_add_entities(
            [
                AlarmCountSensor(
                    alarms,
                    f"{alarm_type.alarm_type_id}_alarms",
                    alarm_type_device_info(alarm_type, version),
                    "alarms",
                    alarm_type.alarm_type_id,
                )
            ],
            config_subentry_id=alarm_type.alarm_type_id,
        )

    async_setup_devices(
        hass,
        entry,
        async_add_entities,
        lambda i: [
            PersonSensor(manager, i),
            LastContactSensor(manager, i),
            LastKeyRenewalSensor(manager, i),
            NextKeyRenewalSensor(manager, i),
            LastCheckSensor(manager, i),
            CheckDelaySensor(manager, i),
            NextCheckSensor(manager, i),
        ],
    )


class _AlarmSensor(SensorEntity):
    """Follows every change of the alarms."""

    _attr_has_entity_name = True
    _attr_should_poll = False

    def __init__(self, alarms: AlarmManager, unique_id: str, device_info: DeviceInfo) -> None:
        self._alarms = alarms
        self._attr_unique_id = unique_id
        self._attr_device_info = device_info

    async def async_added_to_hass(self) -> None:
        @callback
        def changed(_context: Context | None) -> None:
            self.async_write_ha_state()

        self.async_on_remove(async_dispatcher_connect(self.hass, SIGNAL_ALARMS_CHANGED, changed))


class ActiveAlarmsSensor(_AlarmSensor):
    """The number of active alarms; the alarms themselves as attribute, newest first, which explains it."""

    _attr_translation_key = "active_alarms"
    _attr_state_class = SensorStateClass.MEASUREMENT
    # The list changes with every report; history keeps the number only
    _unrecorded_attributes = frozenset({"alarms"})

    @property
    def native_value(self) -> int:
        return len(self._alarms.active_without_tests)

    @property
    def extra_state_attributes(self) -> dict[str, Any]:
        active = sorted(self._alarms.active_without_tests, key=lambda a: a.content.started, reverse=True)
        return {
            "alarms": [
                {
                    "alarm_id": alarm.alarm_id,
                    "title": alarm.content.title,
                    "text": alarm.content.text,
                    "level": alarm.content.level,
                    "icon": alarm.content.icon,
                    "color": alarm.content.color,
                    "alarm_type": alarm.content.alarm_type,
                    "alarm_type_name": alarm.alarm_type_name,
                    "entity_id": self._alarms.siren_of(alarm),
                    "started": dt_util.utc_from_timestamp(alarm.content.started).isoformat(),
                    "acknowledged_by": self._alarms.acknowledged_by(alarm),
                    "devices": len(alarm.progress),
                    "devices_reached": sum(Status.DELIVERED in p for p in alarm.progress.values()),
                }
                for alarm in active[:MAX_LISTED_ALARMS]
            ]
        }


class AlarmCountSensor(_AlarmSensor):
    """Alarms triggered, or ended without anyone acknowledging, since the sensor exists."""

    _attr_state_class = SensorStateClass.TOTAL

    def __init__(
        self, alarms: AlarmManager, unique_id: str, device_info: DeviceInfo, key: str, alarm_type_id: str | None
    ) -> None:
        super().__init__(alarms, unique_id, device_info)
        self._attr_translation_key = key
        self._alarm_type_id = alarm_type_id

    @property
    def native_value(self) -> int:
        counts = self._alarms.counts
        if self._alarm_type_id is not None:
            return counts.by_type.get(self._alarm_type_id, 0)
        return counts.unacknowledged if self._attr_translation_key == "unacknowledged_alarms" else counts.alarms


class LastContactSensor(DeviceEntity, SensorEntity):
    """When the app last talked to HA: a device that stays silent may no longer receive alarms."""

    _key = "last_contact"
    _signal = SIGNAL_SEEN
    _attr_device_class = SensorDeviceClass.TIMESTAMP
    _attr_entity_category = EntityCategory.DIAGNOSTIC
    # Noisy: changes with every request of the app; Alarm readiness covers dropping out
    _attr_entity_registry_enabled_default = False

    @property
    def native_value(self) -> datetime | None:
        installation = self._installation
        if installation is None or installation.last_seen is None:
            return None
        return dt_util.utc_from_timestamp(installation.last_seen)


class LastKeyRenewalSensor(DeviceEntity, SensorEntity):
    """When the device's current key became current; disabled by default."""

    _key = "last_key_renewal"
    _attr_device_class = SensorDeviceClass.TIMESTAMP
    _attr_entity_category = EntityCategory.DIAGNOSTIC
    # Hardly needed day to day; the diagnostics have it too
    _attr_entity_registry_enabled_default = False

    @property
    def native_value(self) -> datetime | None:
        installation = self._installation
        if installation is None or installation.key_created is None:
            return None
        return dt_util.utc_from_timestamp(installation.key_created)


class NextKeyRenewalSensor(DeviceEntity, SensorEntity):
    """When the device's key renews by itself; disabled by default."""

    _key = "next_key_renewal"
    _attr_device_class = SensorDeviceClass.TIMESTAMP
    _attr_entity_category = EntityCategory.DIAGNOSTIC
    # Hardly needed day to day; the diagnostics have it too
    _attr_entity_registry_enabled_default = False

    @property
    def native_value(self) -> datetime | None:
        installation = self._installation
        if installation is None or installation.key_created is None:
            return None
        return dt_util.utc_from_timestamp(installation.key_created + KEY_MAX_AGE)


class LastCheckSensor(DeviceEntity, SensorEntity):
    """When the device last answered the weekly silent test."""

    _key = "last_check"
    _attr_device_class = SensorDeviceClass.TIMESTAMP
    _attr_entity_category = EntityCategory.DIAGNOSTIC

    @property
    def native_value(self) -> datetime | None:
        installation = self._installation
        if installation is None or installation.last_check is None:
            return None
        return dt_util.utc_from_timestamp(installation.last_check)


class CheckDelaySensor(DeviceEntity, SensorEntity):
    """How long the last answered silent test took to reach the device; unknown if the app could not tell."""

    _key = "check_delay"
    _attr_device_class = SensorDeviceClass.DURATION
    _attr_native_unit_of_measurement = UnitOfTime.SECONDS
    _attr_entity_category = EntityCategory.DIAGNOSTIC

    @property
    def native_value(self) -> int | None:
        installation = self._installation
        return None if installation is None else installation.check_delay


class NextCheckSensor(DeviceEntity, SensorEntity):
    """When the device's next silent test is due; disabled by default."""

    _key = "next_check"
    _attr_device_class = SensorDeviceClass.TIMESTAMP
    _attr_entity_category = EntityCategory.DIAGNOSTIC
    # Hardly needed day to day; the diagnostics have it too
    _attr_entity_registry_enabled_default = False

    @property
    def native_value(self) -> datetime | None:
        installation = self._installation
        if installation is None or installation.next_check is None:
            return None
        return dt_util.utc_from_timestamp(installation.next_check)


class PersonSensor(DeviceEntity, SensorEntity):
    """The person's name, or the HA user's if no person is linked; the person entity as attribute."""

    _key = "person"
    _attr_entity_category = EntityCategory.DIAGNOSTIC

    async def async_added_to_hass(self) -> None:
        @callback
        def person_changed(data: EventStateChangedData) -> bool:
            return data["entity_id"].startswith(f"{PERSON_DOMAIN}.")

        async def refresh(*_: Any) -> None:
            await self._async_refresh()
            self.async_write_ha_state()

        # Its own refresh instead of the base's subscription: the user's name is read asynchronously
        self.async_on_remove(async_dispatcher_connect(self.hass, SIGNAL_UPDATED.format(self._installation_id), refresh))
        self.async_on_remove(self.hass.bus.async_listen(EVENT_STATE_CHANGED, refresh, event_filter=person_changed))
        self.async_on_remove(self.hass.bus.async_listen(EVENT_USER_UPDATED, refresh))
        await self._async_refresh()

    async def _async_refresh(self) -> None:
        installation = self._installation
        if installation is None:
            return
        if person := person_of_user(self.hass, installation.user_id):
            self._attr_native_value = person.name
            self._attr_extra_state_attributes = {"person": person.entity_id}
            return
        user = await self.hass.auth.async_get_user(installation.user_id)
        self._attr_native_value = user.name if user else None
        self._attr_extra_state_attributes = {"person": None}
