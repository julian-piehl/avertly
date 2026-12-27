"""Alarms: recipients, storage, progress and ending, see docs/technical/integration/data.md#alarms."""

import asyncio
import logging
import time
from collections.abc import Iterable, Mapping
from dataclasses import asdict, dataclass, field
from http import HTTPStatus
from typing import Any

from homeassistant.components.logbook import DOMAIN as LOGBOOK_DOMAIN
from homeassistant.components.logbook import async_log_entry
from homeassistant.components.siren import DOMAIN as SIREN_DOMAIN
from homeassistant.config_entries import ConfigEntry
from homeassistant.core import CALLBACK_TYPE, Context, HomeAssistant, State, callback
from homeassistant.exceptions import HomeAssistantError, ServiceValidationError
from homeassistant.helpers import device_registry as dr
from homeassistant.helpers import entity_registry as er
from homeassistant.helpers.dispatcher import async_dispatcher_send
from homeassistant.helpers.event import async_call_later
from homeassistant.helpers.storage import Store
from homeassistant.helpers.translation import async_get_cached_translations
from homeassistant.util import dt as dt_util

from .const import (
    ALARM_RETENTION,
    ATTR_ALL_DEVICES,
    ATTR_DEVICES,
    ATTR_PEOPLE,
    DOMAIN,
    EVENT_ENDED,
    EVENT_NOT_DELIVERED,
    EVENT_STATUS,
    EVENT_TRIGGERED,
    FALLBACK_AFTER,
    MAX_STORED_ALARMS,
    PERSON_DOMAIN,
    PERSON_USER_ID,
    STORAGE_FOLDER,
    TEST_ALARM_AUTO_END,
    TEST_ALARM_COOLDOWN,
    TEST_ALARM_SOUND,
    TEST_ALARM_TYPE,
    AlarmColor,
    EndReason,
    EndWhen,
    Level,
    Status,
)
from .history import INSTALLATION, describe
from .installations import ApiError, Installation, InstallationManager
from .messages import AlarmContent, PushMessage, acknowledged_message, alarm_message, ended_message, new_id
from .permissions import TriggerLimit
from .push import async_clear_notification, async_send_fallback

_LOGGER = logging.getLogger(__name__)

WAIT_ACKNOWLEDGED = "acknowledged"
WAIT_ENDED = "ended"
WAIT_TIMEOUT = "timeout"

STORAGE_VERSION = 1
STORAGE_KEY = f"{STORAGE_FOLDER}/alarms"
SAVE_DELAY = 1

# Fired whenever an alarm starts, changes or ends; sirens follow it
SIGNAL_ALARMS_CHANGED = f"{DOMAIN}_alarms_changed"
# Fired with (event type, alarm, attributes) when an alarm is triggered, acknowledged by a person or ended
SIGNAL_ALARM_EVENT = f"{DOMAIN}_alarm_event"
ALARM_EVENT_TRIGGERED = "triggered"
ALARM_EVENT_ACKNOWLEDGED = "acknowledged"
ALARM_EVENT_ENDED = "ended"
ALARM_EVENT_TYPES = [ALARM_EVENT_TRIGGERED, ALARM_EVENT_ACKNOWLEDGED, ALARM_EVENT_ENDED]


@dataclass(slots=True)
class Counts:
    """Counters for long-term statistics since the sensors exist; test alarms are left out."""

    alarms: int = 0
    unacknowledged: int = 0
    # Alarm type ID → alarms
    by_type: dict[str, int] = field(default_factory=dict)


@dataclass(frozen=True, slots=True)
class Recipients:
    """Who an alarm goes to: everyone, people (person entity IDs) and devices (Avertly device IDs)."""

    all_devices: bool = False
    people: tuple[str, ...] = ()
    devices: tuple[str, ...] = ()

    @property
    def ambiguous(self) -> bool:
        """All devices together with chosen people or devices: whether the choice should narrow it is unclear."""
        return self.all_devices and bool(self.people or self.devices)

    @classmethod
    def from_data(cls, data: Mapping[str, Any]) -> Recipients:
        """From an alarm type's data or an action call."""
        return cls(
            all_devices=data.get(ATTR_ALL_DEVICES, False),
            people=tuple(data.get(ATTR_PEOPLE, ())),
            devices=tuple(data.get(ATTR_DEVICES, ())),
        )


@dataclass(slots=True, kw_only=True)
class Alarm:
    """A sent alarm and how far each recipient got."""

    content: AlarmContent
    alarm_type_name: str | None
    can_end: bool
    end_when_acknowledged: EndWhen = EndWhen.NEVER
    # Installation ID → status → Unix seconds it was first reported
    progress: dict[str, dict[Status, int]]
    ended: int | None = None
    end_reason: EndReason | None = None
    ended_by: str | None = None
    # Whether the devices that did not report delivered got the fallback notification; done once
    delivery_checked: bool = False
    # Installations that got the fallback notification and have not cleared it yet
    fallback: list[str] = field(default_factory=list)
    # Auto-end and delivery check timers while active; not stored
    timer: CALLBACK_TYPE | None = field(default=None, repr=False)
    delivery_timer: CALLBACK_TYPE | None = field(default=None, repr=False)

    @property
    def alarm_id(self) -> str:
        return self.content.alarm_id

    @property
    def active(self) -> bool:
        return self.ended is None

    @property
    def acknowledged(self) -> bool:
        """On any device."""
        return any(Status.ACKNOWLEDGED in progress for progress in self.progress.values())

    @property
    def is_test(self) -> bool:
        """Checks one device, no alarm of the house: only the logbook and the app show it."""
        return self.content.alarm_type == TEST_ALARM_TYPE

    def to_store(self) -> dict[str, Any]:
        return {
            "content": self.content.as_dict(),
            "alarm_type_name": self.alarm_type_name,
            "can_end": self.can_end,
            "end_when_acknowledged": self.end_when_acknowledged,
            "progress": {i: {s.value: ts for s, ts in p.items()} for i, p in self.progress.items()},
            "ended": self.ended,
            "end_reason": self.end_reason,
            "ended_by": self.ended_by,
            "delivery_checked": self.delivery_checked,
            "fallback": self.fallback,
        }

    @classmethod
    def from_store(cls, data: dict[str, Any]) -> Alarm:
        content = dict(data["content"])
        content["level"] = Level(content["level"])
        if "color" in content:
            content["color"] = AlarmColor(content["color"])
        return cls(
            content=AlarmContent(**content),
            alarm_type_name=data["alarm_type_name"],
            can_end=data["can_end"],
            end_when_acknowledged=EndWhen(data["end_when_acknowledged"]),
            progress={i: {Status(s): ts for s, ts in p.items()} for i, p in data["progress"].items()},
            ended=data["ended"],
            end_reason=EndReason(data["end_reason"]) if data["end_reason"] else None,
            ended_by=data["ended_by"],
            delivery_checked=data["delivery_checked"],
            fallback=data["fallback"],
        )


def siren_unique_id(alarm_type_id: str) -> str:
    return f"{alarm_type_id}_siren"


def person_of_user(hass: HomeAssistant, user_id: str) -> State | None:
    """The state of the person linked to the user; read each time, so changes show up."""
    return next((s for s in hass.states.async_all(PERSON_DOMAIN) if s.attributes.get(PERSON_USER_ID) == user_id), None)


class AlarmManager:
    """Sends alarms to their recipients and keeps them until they are cleaned up."""

    def __init__(self, hass: HomeAssistant, entry: ConfigEntry, installations: InstallationManager) -> None:
        self.hass = hass
        self.entry = entry
        self.installations = installations
        # Installation ID → Unix time of the last test alarm from the app
        self._last_test: dict[str, float] = {}
        self._store: Store[dict[str, Any]] = Store(hass, STORAGE_VERSION, STORAGE_KEY, private=True)
        self._alarms: dict[str, Alarm] = {}
        self.counts = Counts()
        # Futures of `avertly.trigger` calls waiting for an alarm, woken on each change of it
        self._waiters: dict[str, set[asyncio.Future[None]]] = {}
        self.trigger_limit = TriggerLimit(hass)

    async def async_load(self) -> None:
        data = await self._store.async_load() or {}
        self._alarms = {a.alarm_id: a for a in map(Alarm.from_store, data.get("alarms", []))}
        self.counts = Counts(**data.get("counts", {}))
        self.async_cleanup()
        for alarm in self.active:
            self._async_schedule_auto_end(alarm)
            self._async_schedule_delivery_check(alarm)

    def _data(self) -> dict[str, Any]:
        return {"alarms": [a.to_store() for a in self._alarms.values()], "counts": asdict(self.counts)}

    @callback
    def _async_changed(self, context: Context | None = None) -> None:
        """Save and tell sirens and conditions; [context] is the cause, for the logbook."""
        self._store.async_delay_save(self._data, SAVE_DELAY)
        async_dispatcher_send(self.hass, SIGNAL_ALARMS_CHANGED, context)

    async def async_unload(self) -> None:
        for waiters in self._waiters.values():
            for waiter in waiters:
                if not waiter.done():
                    waiter.set_exception(HomeAssistantError(translation_domain=DOMAIN, translation_key="not_loaded"))
        for alarm in self._alarms.values():
            for timer in (alarm.timer, alarm.delivery_timer):
                if timer:
                    timer()
        await self._store.async_save(self._data())

    # Queries

    @property
    def all(self) -> list[Alarm]:
        """Active and ended alarms, as kept (ALARM_RETENTION, MAX_STORED_ALARMS)."""
        return list(self._alarms.values())

    @property
    def active(self) -> list[Alarm]:
        return [a for a in self._alarms.values() if a.active]

    @property
    def active_without_tests(self) -> list[Alarm]:
        """Active alarms without test alarms."""
        return [a for a in self.active if not a.is_test]

    def active_of_type(self, alarm_type: str) -> list[Alarm]:
        return [a for a in self.active if a.content.alarm_type == alarm_type]

    def get(self, alarm_id: str) -> Alarm | None:
        return self._alarms.get(alarm_id)

    def for_installation(self, user_id: str, installation_id: str, *, active_only: bool = False) -> list[Alarm]:
        """Alarms addressed to the user's installation, newest first."""
        self.installations.get_for_user(user_id, installation_id)
        alarms = [a for a in self._alarms.values() if installation_id in a.progress and (a.active or not active_only)]
        return sorted(alarms, key=lambda a: a.content.started, reverse=True)

    def get_for_installation(self, user_id: str, installation_id: str, alarm_id: str) -> Alarm:
        """The alarm if it was sent to the user's installation; others are invisible (404)."""
        self.installations.get_for_user(user_id, installation_id)
        alarm = self._alarms.get(alarm_id)
        if alarm is None or installation_id not in alarm.progress:
            raise ApiError(HTTPStatus.NOT_FOUND, "not_found", "Unknown alarm.")
        return alarm

    def acknowledged_by(self, alarm: Alarm, asking: str | None = None) -> list[str]:
        """Names of those who acknowledged, oldest first; a person with several devices once.

        Without the user of the `asking` installation, whose devices `acknowledged_on` names.
        """
        own = self._user_of(asking)
        names: dict[str, str] = {}
        for installation_id in self._acknowledged(alarm):
            if own is not None and self._user_of(installation_id) == own:
                continue
            names.setdefault(self._who(installation_id).get("person") or installation_id, self.name_of(installation_id))
        return list(names.values())

    def acknowledged_on(self, alarm: Alarm, asking: str) -> list[str]:
        """Device names of the asking user's other devices that acknowledged, oldest first."""
        own = self._user_of(asking)
        return [
            self.installations.device_name(installation)
            for installation_id in self._acknowledged(alarm)
            if installation_id != asking
            and (installation := self.installations.get(installation_id)) is not None
            and installation.user_id == own
        ]

    def acknowledged_elsewhere(self, alarm: Alarm, installation_id: str) -> bool:
        """Another device of the same user acknowledged, and this one follows such acknowledgements."""
        installation = self.installations.get(installation_id)
        return (
            installation is not None
            and installation.follow_acknowledgements
            and Status.ACKNOWLEDGED not in alarm.progress.get(installation_id, {})
            and bool(self.acknowledged_on(alarm, installation_id))
        )

    @staticmethod
    def _acknowledged(alarm: Alarm) -> list[str]:
        """Installations that acknowledged, oldest first."""
        return [
            i
            for _, i in sorted(
                (p[Status.ACKNOWLEDGED], i) for i, p in alarm.progress.items() if Status.ACKNOWLEDGED in p
            )
        ]

    def _user_of(self, installation_id: str | None) -> str | None:
        installation = self.installations.get(installation_id) if installation_id else None
        return installation.user_id if installation else None

    def name_of(self, installation_id: str) -> str:
        """The person's name, or the device's for an installation without a person."""
        installation = self.installations.get(installation_id)
        if installation is None:
            return installation_id
        if person := person_of_user(self.hass, installation.user_id):
            return person.name
        return self.installations.device_name(installation)

    # Recipients

    def resolve(self, recipients: Recipients) -> list[Installation]:
        """Paired installations the recipients stand for, without duplicates."""
        paired = [i for i in self.installations.installations if i.paired]
        if recipients.all_devices:
            return paired
        users = {
            state.attributes.get(PERSON_USER_ID)
            for entity_id in recipients.people
            if (state := self.hass.states.get(entity_id)) is not None
        }
        registry = dr.async_get(self.hass)
        devices = {
            installation_id
            for device_id in recipients.devices
            if (device := registry.async_get(device_id)) is not None
            for domain, installation_id in device.identifiers
            if domain == DOMAIN
        }
        return [i for i in paired if i.user_id in users or i.installation_id in devices]

    # Changes

    async def async_trigger(
        self,
        content: AlarmContent,
        targets: Iterable[Installation],
        *,
        alarm_type_name: str | None,
        can_end: bool,
        end_when_acknowledged: EndWhen = EndWhen.NEVER,
        context: Context | None = None,
    ) -> Alarm:
        """Send the alarm to every target; fails only if it reached none. [context] is the cause."""
        await self.trigger_limit.async_count(context)
        context = context or Context()
        targets = [t for t in targets if await self._async_user_active(t.user_id)]
        if not targets:
            raise ServiceValidationError(translation_domain=DOMAIN, translation_key="no_recipients")
        try:
            message = alarm_message(content, ts=content.started)
        except ValueError:
            raise ServiceValidationError(translation_domain=DOMAIN, translation_key="title_too_long") from None
        # Known before sending: a fast device may report back while others are still being sent to
        alarm = Alarm(
            content=content,
            alarm_type_name=alarm_type_name,
            can_end=can_end,
            end_when_acknowledged=end_when_acknowledged,
            progress={i.installation_id: {} for i in targets},
        )
        self._alarms[alarm.alarm_id] = alarm
        errors = await self._async_send_all(targets, message, "Alarm")
        reached = [i for i, error in zip(targets, errors, strict=True) if error is None]
        for installation, error in zip(targets, errors, strict=True):
            if error is not None:
                del alarm.progress[installation.installation_id]
        if not reached:
            del self._alarms[alarm.alarm_id]
            error = next(e for e in errors if e is not None)
            if isinstance(error, HomeAssistantError):
                raise error
            raise HomeAssistantError(str(error)) from error
        self._async_schedule_auto_end(alarm)
        self._async_schedule_delivery_check(alarm)
        self._async_fire(
            EVENT_TRIGGERED,
            alarm,
            context,
            devices=[d for i in reached if (d := self.installations.device_id(i))],
            people=self._people([i.installation_id for i in reached]),
        )
        self._async_log(alarm, "triggered", context)
        if not alarm.is_test:
            self.counts.alarms += 1
            by_type = self.counts.by_type
            by_type[alarm.content.alarm_type] = by_type.get(alarm.content.alarm_type, 0) + 1
        self._async_announce(ALARM_EVENT_TRIGGERED, alarm)
        self.async_cleanup()
        self._async_changed(context)
        return alarm

    @callback
    def async_report(self, user_id: str, installation_id: str, alarm_id: str, status: Status, ts: int) -> None:
        """Store a status the first time it is reported; an acknowledgement implies the earlier ones."""
        alarm = self.get_for_installation(user_id, installation_id, alarm_id)
        # Caused by the device's user, which the logbook shows
        context = Context(user_id=user_id)
        progress = alarm.progress[installation_id]
        # The device's clock may be off: keep the time between the start and now
        ts = min(max(ts, alarm.content.started), int(time.time()))
        reached = list(Status)[: list(Status).index(status) + 1]
        new = [s for s in reached if s not in progress]
        self.installations.history.add(
            installation_id,
            "status",
            f"{alarm_id} {status.value} at +{ts - alarm.content.started} s" + ("" if new else " (known)"),
        )
        if not new:
            return
        if Status.ACKNOWLEDGED in new and not self._acknowledged_by_person_of(alarm, installation_id):
            self._async_log(alarm, "acknowledged", context, who=self.name_of(installation_id))
            self._async_announce(ALARM_EVENT_ACKNOWLEDGED, alarm, acknowledged_by=self.name_of(installation_id))
        for reported in new:
            progress[reported] = ts
            self._async_fire(
                EVENT_STATUS,
                alarm,
                context,
                status=reported,
                **self._who(installation_id),
                acknowledged_people=self.acknowledged_people(alarm),
            )
        self._async_changed(context)
        self._async_wake(alarm)
        if Status.DELIVERED in new and installation_id in alarm.fallback:
            self.entry.async_create_background_task(
                self.hass, self._async_clear_fallback(alarm, [installation_id]), f"{DOMAIN} clear fallback"
            )
        # After the end the devices know it is over; nothing more to tell them
        if Status.ACKNOWLEDGED not in new or not alarm.active:
            return
        if self._ends_on_acknowledgement(alarm):
            self.entry.async_create_background_task(
                self.hass, self.async_end(alarm, EndReason.ACKNOWLEDGED, context=context), f"{DOMAIN} end"
            )
        else:
            self.entry.async_create_background_task(
                self.hass, self._async_tell_own_devices(alarm, installation_id), f"{DOMAIN} acknowledged"
            )

    async def _async_tell_own_devices(self, alarm: Alarm, installation_id: str) -> None:
        """Stops the user's other devices that follow acknowledgements and still ring."""
        source = self.installations.get(installation_id)
        if source is None:
            return
        message = acknowledged_message(alarm.alarm_id, self.installations.device_name(source))
        others = [
            other
            for other_id in alarm.progress
            if other_id != installation_id
            and (other := self.installations.get(other_id)) is not None
            and other.user_id == source.user_id
            and self.acknowledged_elsewhere(alarm, other_id)
        ]
        await self._async_send_all(others, message, "Acknowledgement")

    def _ends_on_acknowledgement(self, alarm: Alarm) -> bool:
        match alarm.end_when_acknowledged:
            case EndWhen.FIRST:
                return True
            case EndWhen.ALL:
                # A device stopped by its user's acknowledgement elsewhere counts as acknowledged
                return all(
                    Status.ACKNOWLEDGED in progress or self.acknowledged_elsewhere(alarm, installation_id)
                    for installation_id, progress in alarm.progress.items()
                )
        return False

    async def _async_user_active(self, user_id: str) -> bool:
        """Whether the user exists and is active."""
        user = await self.hass.auth.async_get_user(user_id)
        return user is not None and user.is_active

    async def async_send_test(
        self,
        installation: Installation,
        title: str,
        text: str | None,
        context: Context | None = None,
        alarm_id: str | None = None,
    ) -> Alarm:
        """A test alarm to one device through the normal path; it ends when acknowledged."""
        content = AlarmContent(
            alarm_id=alarm_id or new_id(),
            alarm_type=TEST_ALARM_TYPE,
            level=Level.EMERGENCY,
            sound=TEST_ALARM_SOUND,
            title=title,
            text=text,
            started=int(time.time()),
            auto_end_after=TEST_ALARM_AUTO_END,
        )
        return await self.async_trigger(
            content,
            [installation],
            alarm_type_name=None,
            can_end=True,
            end_when_acknowledged=EndWhen.FIRST,
            context=context,
        )

    async def async_test_from_app(
        self, user_id: str, installation_id: str, title: str, text: str | None, delay: int = 0
    ) -> str:
        """The test alarm's ID; with a delay it is sent later, so the device can be locked first."""
        installation = self.installations.get_for_user(user_id, installation_id)
        if not installation.paired:
            raise ApiError(HTTPStatus.CONFLICT, "not_paired", "The installation is not paired.")
        now = time.time()
        if (wait := self._last_test.get(installation_id, -TEST_ALARM_COOLDOWN) + TEST_ALARM_COOLDOWN - now) > 0:
            raise ApiError(
                HTTPStatus.TOO_MANY_REQUESTS,
                "rate_limited",
                "Too many test alarms; try again later.",
                retry_after=max(1, round(wait)),
            )
        self._last_test[installation_id] = now + delay
        context = Context(user_id=user_id)
        if not delay:
            return (await self.async_send_test(installation, title, text, context)).alarm_id
        alarm_id = new_id()

        async def send() -> None:
            # Removed or unpaired in the meantime: nothing to ring
            if (target := self.installations.get(installation_id)) is None or not target.paired:
                return
            try:
                await self.async_send_test(target, title, text, context, alarm_id)
            except HomeAssistantError as err:
                _LOGGER.warning(
                    "Test alarm not sent to %s: %s", target.name, err, extra={INSTALLATION: installation_id}
                )

        @callback
        def later(_: Any) -> None:
            self.entry.async_create_background_task(self.hass, send(), f"{DOMAIN} test alarm")

        self.entry.async_on_unload(async_call_later(self.hass, delay, later))
        return alarm_id

    async def async_end_from_app(self, user_id: str, installation_id: str, alarm_id: str) -> None:
        alarm = self.get_for_installation(user_id, installation_id, alarm_id)
        if not alarm.can_end:
            raise ApiError(HTTPStatus.FORBIDDEN, "forbidden", "This alarm cannot be ended from the app.")
        await self.async_end(alarm, EndReason.APP, installation_id=installation_id, context=Context(user_id=user_id))

    async def async_end(
        self,
        alarm: Alarm,
        reason: EndReason,
        *,
        installation_id: str | None = None,
        context: Context | None = None,
    ) -> None:
        """End for everyone; devices that cannot be reached stop at their maximum ring time."""
        if not alarm.active:
            return
        # Without a cause from outside, the ended event becomes the cause of the siren turning off
        context = context or Context()
        alarm.ended = int(time.time())
        alarm.end_reason = reason
        who = self._who(installation_id) if installation_id else {}
        alarm.ended_by = self.name_of(installation_id) if installation_id else None
        for timer in (alarm.timer, alarm.delivery_timer):
            if timer:
                timer()
        alarm.timer = alarm.delivery_timer = None
        self._async_fire(
            EVENT_ENDED,
            alarm,
            context,
            reason=reason,
            **who,
            acknowledged_people=self.acknowledged_people(alarm),
            duration=alarm.ended - alarm.content.started,
        )
        self._async_log(alarm, f"ended_{reason}", context, who=alarm.ended_by or "")
        # Nobody reacted: no acknowledgement, and no person ended it (in the app or in HA, which
        # records the user; automations and the auto end have none)
        if not alarm.is_test and not self._acknowledged(alarm) and context.user_id is None:
            self.counts.unacknowledged += 1
        self._async_announce(ALARM_EVENT_ENDED, alarm, reason=reason, ended_by=alarm.ended_by)
        self._async_changed(context)
        self._async_wake(alarm)
        recipients = [i for i in map(self.installations.get, alarm.progress) if i is not None]
        await asyncio.gather(
            self._async_send_all(recipients, ended_message(alarm.alarm_id), "End of alarm"),
            self._async_clear_fallback(alarm, list(alarm.fallback)),
        )

    async def _async_send_all(
        self, targets: list[Installation], message: PushMessage, what: str
    ) -> list[BaseException | None]:
        """Send to all at once, so one slow or failing device holds up none of the others; the error per target."""
        results = await asyncio.gather(
            *(self.installations.async_send(i, message) for i in targets), return_exceptions=True
        )
        errors = [r if isinstance(r, BaseException) else None for r in results]
        for installation, error in zip(targets, errors, strict=True):
            if error is not None:
                _LOGGER.warning(
                    "%s not sent to %s: %s",
                    what,
                    self.installations.device_name(installation),
                    error,
                    extra={INSTALLATION: installation.installation_id},
                )
        return errors

    async def async_wait(self, alarm: Alarm, until: str, timeout: float) -> str:
        """Wait for the first acknowledgement or the end: `acknowledged`, `ended` or `timeout`."""

        def outcome() -> str | None:
            if until == WAIT_ACKNOWLEDGED and alarm.acknowledged:
                return WAIT_ACKNOWLEDGED
            return None if alarm.active else WAIT_ENDED

        timed_out = False

        @callback
        def expire(_: Any) -> None:
            nonlocal timed_out
            timed_out = True
            self._async_wake(alarm)

        # HA's timer rather than asyncio.timeout, like auto-end
        cancel = async_call_later(self.hass, timeout, expire)
        waiters = self._waiters.setdefault(alarm.alarm_id, set())
        try:
            while (result := outcome()) is None:
                if timed_out:
                    return WAIT_TIMEOUT
                waiter = self.hass.loop.create_future()
                waiters.add(waiter)
                try:
                    await waiter
                finally:
                    waiters.discard(waiter)
        finally:
            cancel()
            if not waiters:
                self._waiters.pop(alarm.alarm_id, None)
        return result

    @callback
    def _async_wake(self, alarm: Alarm) -> None:
        for waiter in self._waiters.get(alarm.alarm_id, ()):
            if not waiter.done():
                waiter.set_result(None)

    @callback
    def async_cleanup(self) -> None:
        """Drop ended alarms after the retention time, and the oldest ended ones beyond the limit."""
        cutoff = time.time() - ALARM_RETENTION
        ended = sorted((a for a in self._alarms.values() if not a.active), key=lambda a: a.ended or 0)
        expired = [a for a in ended if (a.ended or 0) < cutoff]
        keep = max(0, MAX_STORED_ALARMS - len(self.active))
        excess = ended[: max(0, len(ended) - keep)]
        for alarm in {a.alarm_id: a for a in expired + excess}.values():
            del self._alarms[alarm.alarm_id]

    @callback
    def _async_schedule_auto_end(self, alarm: Alarm) -> None:
        if not alarm.active or alarm.content.auto_end_after is None:
            return
        delay = max(0, alarm.content.started + alarm.content.auto_end_after - time.time())

        @callback
        def auto_end(_: Any) -> None:
            alarm.timer = None
            self.entry.async_create_background_task(
                self.hass, self.async_end(alarm, EndReason.AUTO_END), f"{DOMAIN} auto end"
            )

        alarm.timer = async_call_later(self.hass, delay, auto_end)

    @callback
    def _async_schedule_delivery_check(self, alarm: Alarm) -> None:
        """Emergency and alert alarms only: the others do not ring, and a test alarm must show a broken path."""
        if (
            not alarm.active
            or alarm.delivery_checked
            or alarm.is_test
            or alarm.content.level not in (Level.EMERGENCY, Level.ALERT)
        ):
            return
        delay = max(0, alarm.content.started + FALLBACK_AFTER - time.time())

        @callback
        def check(_: Any) -> None:
            alarm.delivery_timer = None
            self._async_check_delivery(alarm)

        alarm.delivery_timer = async_call_later(self.hass, delay, check)

    @callback
    def _async_check_delivery(self, alarm: Alarm) -> None:
        """Once: every device without "delivered" gets the fallback notification, and automations hear of it."""
        alarm.delivery_checked = True
        missing = [i for i, progress in alarm.progress.items() if Status.DELIVERED not in progress]
        alarm.fallback = [i for i in missing if self.installations.get(i) is not None]
        context = Context()
        for installation_id in missing:
            self._async_fire(EVENT_NOT_DELIVERED, alarm, context, **self._who(installation_id))
            self._async_log(alarm, "not_delivered", context, device=self._device_name(installation_id))
        self._async_changed(context)
        if alarm.fallback:
            self.entry.async_create_background_task(self.hass, self._async_send_fallback(alarm), f"{DOMAIN} fallback")

    def _device_name(self, installation_id: str) -> str:
        installation = self.installations.get(installation_id)
        return self.installations.device_name(installation) if installation else installation_id

    @staticmethod
    def _fallback_tag(alarm: Alarm) -> str:
        return f"{DOMAIN}_{alarm.alarm_id}"

    async def _async_send_fallback(self, alarm: Alarm) -> None:
        title, text = self.text("fallback_title"), self.text("fallback_text")

        async def send(installation_id: str) -> None:
            installation = self.installations.get(installation_id)
            if installation is None or installation.companion_device_id is None:
                return
            try:
                await async_send_fallback(
                    self.hass,
                    installation.companion_device_id,
                    installation.app_package,
                    title,
                    text,
                    self._fallback_tag(alarm),
                )
            except HomeAssistantError as err:
                self.installations.history.add(
                    installation_id, "fallback", f"{alarm.alarm_id} not sent: {describe(err)}"
                )
                _LOGGER.warning(
                    "Fallback notification not sent to %s: %s",
                    installation.name,
                    err,
                    extra={INSTALLATION: installation_id},
                )
            else:
                self.installations.history.add(installation_id, "fallback", f"{alarm.alarm_id} sent")

        await asyncio.gather(*(send(i) for i in alarm.fallback))

    async def _async_clear_fallback(self, alarm: Alarm, installation_ids: list[str]) -> None:
        """Removes the fallback notification from these devices; one that misses it keeps it until opened."""
        alarm.fallback = [i for i in alarm.fallback if i not in installation_ids]
        self._store.async_delay_save(self._data, SAVE_DELAY)

        async def clear(installation_id: str) -> None:
            installation = self.installations.get(installation_id)
            if installation is None or installation.companion_device_id is None:
                return
            try:
                await async_clear_notification(self.hass, installation.companion_device_id, self._fallback_tag(alarm))
            except HomeAssistantError as err:
                _LOGGER.warning(
                    "Fallback notification not cleared on %s: %s",
                    installation.name,
                    err,
                    extra={INSTALLATION: installation_id},
                )
            else:
                self.installations.history.add(installation_id, "fallback", f"{alarm.alarm_id} cleared")

        await asyncio.gather(*(clear(i) for i in installation_ids))

    def _who(self, installation_id: str) -> dict[str, Any]:
        """Event data about the device and person behind an installation, which itself stays out."""
        installation = self.installations.get(installation_id)
        if installation is None:
            return {}
        person = person_of_user(self.hass, installation.user_id)
        return {
            "device_id": self.installations.device_id(installation),
            "user_id": installation.user_id,
            "person": person.entity_id if person else None,
        }

    def acknowledged_people(self, alarm: Alarm) -> list[str]:
        """Person entities who acknowledged, oldest first."""
        return self._people(self._acknowledged(alarm))

    def devices_not_delivered(self, alarm: Alarm) -> list[str]:
        """Device IDs of the devices that have not reported delivered."""
        return [
            device_id
            for installation_id, progress in alarm.progress.items()
            if Status.DELIVERED not in progress
            and (installation := self.installations.get(installation_id)) is not None
            and (device_id := self.installations.device_id(installation))
        ]

    def _people(self, installation_ids: Iterable[str]) -> list[str]:
        """Person entities behind the installations, each once, in order; installations without person are left out."""
        people: dict[str, None] = {}
        for installation_id in installation_ids:
            if person := self._who(installation_id).get("person"):
                people[person] = None
        return list(people)

    @callback
    def _acknowledged_by_person_of(self, alarm: Alarm, installation_id: str) -> bool:
        """Whether the person behind the installation already acknowledged on another device."""
        person = self._who(installation_id).get("person")
        return person is not None and any(
            Status.ACKNOWLEDGED in progress and self._who(other).get("person") == person
            for other, progress in alarm.progress.items()
            if other != installation_id
        )

    @callback
    def _async_announce(self, event_type: str, alarm: Alarm, **attributes: Any) -> None:
        """For the event entities: what happened, with what a dashboard shows about it."""
        if alarm.is_test:
            return
        attributes = {
            "alarm_id": alarm.alarm_id,
            "title": alarm.content.title,
            "level": alarm.content.level,
            "icon": alarm.content.icon,
            "color": alarm.content.color,
            "alarm_type": alarm.content.alarm_type,
            "alarm_type_name": alarm.alarm_type_name,
            **attributes,
        }
        async_dispatcher_send(self.hass, SIGNAL_ALARM_EVENT, event_type, alarm, attributes)

    def siren_of(self, alarm: Alarm) -> str | None:
        """The alarm type's siren, which stands for it in automations; none without alarm type."""
        return er.async_get(self.hass).async_get_entity_id(
            SIREN_DOMAIN, DOMAIN, siren_unique_id(alarm.content.alarm_type)
        )

    def text(self, key: str, **placeholders: str) -> str:
        """A text from the translations' `common` section, in HA's language."""
        strings = async_get_cached_translations(
            self.hass, self.hass.config.language, "common", DOMAIN
        ) or async_get_cached_translations(self.hass, "en", "common", DOMAIN)
        return strings.get(f"component.{DOMAIN}.common.{key}", key).format(**placeholders)

    @callback
    def _async_log(self, alarm: Alarm, key: str, context: Context, **placeholders: str) -> None:
        """A logbook entry named after the alarm's title, at its siren; in `common`, as translation
        files have no logbook section."""
        if LOGBOOK_DOMAIN not in self.hass.config.components:
            return
        message = self.text(f"logbook_{key}", **placeholders)
        async_log_entry(self.hass, alarm.content.title, message, DOMAIN, self.siren_of(alarm), context)

    def _async_fire(self, event: str, alarm: Alarm, context: Context, **data: Any) -> None:
        """The bus events, which the triggers are built on; a device's test must not start automations."""
        if alarm.is_test:
            return
        self.hass.bus.async_fire(
            event,
            {
                "alarm_id": alarm.alarm_id,
                "alarm_type": alarm.content.alarm_type,
                "alarm_type_name": alarm.alarm_type_name,
                "entity_id": self.siren_of(alarm),
                "level": alarm.content.level,
                "title": alarm.content.title,
                "text": alarm.content.text,
                "started": dt_util.utc_from_timestamp(alarm.content.started).isoformat(),
                **data,
            },
            context=context,
        )
