"""App installations: registration, keys, pairing and their devices, see docs/technical/system/protocol.md."""

import hmac
import logging
import random
import time
from collections import deque
from dataclasses import dataclass, field
from datetime import timedelta
from http import HTTPStatus
from types import MappingProxyType
from typing import Any

from homeassistant.auth import EVENT_USER_REMOVED
from homeassistant.config_entries import ConfigEntry, ConfigSubentry
from homeassistant.core import Event, HomeAssistant, callback
from homeassistant.exceptions import HomeAssistantError
from homeassistant.helpers import device_registry as dr
from homeassistant.helpers.dispatcher import async_dispatcher_send
from homeassistant.helpers.storage import Store
from homeassistant.util import dt as dt_util

from .const import (
    APP_DEV_PACKAGE,
    APP_PACKAGE,
    CHECK_AGAIN_DAYS,
    CHECK_ANSWER_WITHIN,
    CHECK_EVERY_DAYS,
    CHECK_SLOW_AFTER,
    CHECK_SLOW_TIMES,
    CHECK_TTL,
    COMPANION_DOMAIN,
    COMPANION_USER_ID,
    CRASH_REPEAT,
    DOMAIN,
    KEY_HANDOUTS_PER_HOUR,
    KEY_MAX_AGE,
    LAST_SEEN_STEP,
    MAX_UNPAIRED,
    PAIRING_CODE_TTL,
    PAIRING_COOLDOWN,
    PAIRING_MAX_ATTEMPTS,
    PAIRING_PUSHES_PER_HOUR,
    STORAGE_FOLDER,
    SUBENTRY_DEVICE,
    UNPAIRED_TTL,
)
from .crypto import Key, b64decode, b64encode
from .devices import display_name
from .health import async_crash_issue, async_delete_issues, async_sync_issues, issued_problems, not_reporting, problems
from .history import INSTALLATION, Entry, History, describe
from .messages import (
    PushMessage,
    check_message,
    key_rotation_message,
    new_id,
    pairing_message,
    sounds_changed_message,
)
from .push import async_send

_LOGGER = logging.getLogger(__name__)

STORAGE_VERSION = 1
STORAGE_KEY = f"{STORAGE_FOLDER}/installations"
SAVE_DELAY = 1
HOUR = 60 * 60
DAY = 24 * HOUR

SIGNAL_ADDED = f"{DOMAIN}_installation_added"
SIGNAL_UPDATED = f"{DOMAIN}_installation_updated_{{}}"
# The app made a request; kept apart from SIGNAL_UPDATED, which would refresh every entity
SIGNAL_SEEN = f"{DOMAIN}_installation_seen_{{}}"


class ApiError(Exception):
    """An API failure with the shared error body."""

    def __init__(self, status: HTTPStatus, code: str, message: str, *, retry_after: int | None = None) -> None:
        super().__init__(message)
        self.status = status
        self.code = code
        self.message = message
        self.retry_after = retry_after


def _invalid_code() -> ApiError:
    return ApiError(HTTPStatus.BAD_REQUEST, "invalid_code", "The pairing code is unknown or expired.")


@dataclass(slots=True, kw_only=True)
class Installation:
    """An Avertly app on one device."""

    installation_id: str
    user_id: str
    name: str
    created: int
    # The key pushes use; None until the app confirmed its first one
    key: Key | None = None
    # The app or its development build; pushes and the fallback notification go to it
    app_package: str = APP_PACKAGE
    app_version: str | None = None
    device_model: str | None = None
    android_version: str | None = None
    sdk_int: int | None = None
    companion_device_id: str | None = None
    # Acknowledging on another device of the same user stops this one too; off for shared devices
    follow_acknowledgements: bool = True
    # Unix seconds of the app's last request, to see when a device dropped out
    last_seen: int | None = None
    # The device's config subentry, created once paired
    subentry_id: str | None = None
    # Names of the checks the last self-test report failed; None until the first report
    failed_checks: list[str] | None = None
    # A new key handed out and waiting for the app's confirmation; pushes use `key` until then
    pending_key: Key | None = None
    # Unix seconds the current key became current, for the automatic renewal
    key_created: int | None = None
    # HA asks the app for a new key: the renew button or the key's age
    renew_key: bool = False
    # Unix seconds of the keys handed out within the last day, for the rate limit and the hint
    key_handouts: list[int] = field(default_factory=list)
    # The HA login the app last used, revoked when the device is removed in HA
    refresh_token_id: str | None = None
    # Unix seconds the next silent test is due
    next_check: int | None = None
    # The silent test sent last and when, until the app answers it
    check_id: str | None = None
    check_sent: int | None = None
    # Unix seconds of the app's first contact after that test was sent
    check_contact: int | None = None
    # Unix seconds of the last answered silent test
    last_check: int | None = None
    # Seconds the last answered silent test took to reach the app; None if the app could not tell
    check_delay: int | None = None
    # Slow silent tests in a row
    slow_checks: int = 0
    # The last silent test was not sent, or the app contacted HA without answering it
    check_failed: bool = False

    @property
    def paired(self) -> bool:
        return self.companion_device_id is not None

    @property
    def check_slow(self) -> bool:
        return self.slow_checks >= CHECK_SLOW_TIMES

    def as_api(self) -> dict[str, Any]:
        return {"installation_id": self.installation_id, "name": self.name, "paired": self.paired}

    def to_store(self) -> dict[str, Any]:
        return {
            "installation_id": self.installation_id,
            "user_id": self.user_id,
            "name": self.name,
            "created": self.created,
            "kid": self.key.kid if self.key else None,
            "key": b64encode(self.key.secret) if self.key else None,
            "app_package": self.app_package,
            "app_version": self.app_version,
            "device_model": self.device_model,
            "android_version": self.android_version,
            "sdk_int": self.sdk_int,
            "companion_device_id": self.companion_device_id,
            "follow_acknowledgements": self.follow_acknowledgements,
            "last_seen": self.last_seen,
            "subentry_id": self.subentry_id,
            "failed_checks": self.failed_checks,
            "pending_kid": self.pending_key.kid if self.pending_key else None,
            "pending_key": b64encode(self.pending_key.secret) if self.pending_key else None,
            "key_created": self.key_created,
            "renew_key": self.renew_key,
            "key_handouts": self.key_handouts,
            "refresh_token_id": self.refresh_token_id,
            "next_check": self.next_check,
            "check_id": self.check_id,
            "check_sent": self.check_sent,
            "check_contact": self.check_contact,
            "last_check": self.last_check,
            "check_delay": self.check_delay,
            "slow_checks": self.slow_checks,
            "check_failed": self.check_failed,
        }

    @classmethod
    def from_store(cls, data: dict[str, Any]) -> Installation:
        values = dict(data)
        return cls(
            key=_key(values.pop("kid"), values.pop("key")),
            pending_key=_key(values.pop("pending_kid"), values.pop("pending_key")),
            **values,
        )

    def recent_key_handouts(self, now: float) -> list[int]:
        return [t for t in self.key_handouts if t > now - DAY]


def _app_version(installation: Installation) -> str | None:
    """The app's version as HA shows it, naming the development build so it is not taken for the app."""
    if installation.app_version and installation.app_package == APP_DEV_PACKAGE:
        return f"{installation.app_version} (Avertly Dev)"
    return installation.app_version


def _key(kid: str | None, secret: str | None) -> Key | None:
    return Key(kid, b64decode(secret)) if kid and secret else None


@dataclass(slots=True)
class Pairing:
    """Codes sent for one installation: code to the Companion device it was sent to."""

    codes: dict[str, str]
    expires: float
    attempts: int = 0


@dataclass(slots=True)
class _Limits:
    """In-memory rate limits; a restart resets them, which only allows one extra burst."""

    last_request: dict[str, float] = field(default_factory=dict)
    user_pushes: dict[str, deque[float]] = field(default_factory=dict)
    last_crash: dict[str, float] = field(default_factory=dict)


class InstallationManager:
    """Owns the installations of the config entry, their devices and pairing state."""

    def __init__(self, hass: HomeAssistant, entry: ConfigEntry) -> None:
        self.hass = hass
        self.entry = entry
        self._store: Store[dict[str, Any]] = Store(hass, STORAGE_VERSION, STORAGE_KEY, private=True)
        self._installations: dict[str, Installation] = {}
        self._pairings: dict[str, Pairing] = {}
        self._limits = _Limits()
        self.history = History()

    async def async_load(self) -> None:
        data = await self._store.async_load() or {}
        self._installations = {i["installation_id"]: Installation.from_store(i) for i in data.get("installations", [])}
        for installation in self._installations.values():
            if installation.paired:
                # The Companion device may have changed while HA was down
                self._async_update_device(installation)
        self.async_hourly()
        self.entry.async_on_unload(
            self.hass.bus.async_listen(dr.EVENT_DEVICE_REGISTRY_UPDATED, self._async_device_updated)
        )
        self.entry.async_on_unload(self.hass.bus.async_listen(EVENT_USER_REMOVED, self._async_user_removed))

    @callback
    def _async_user_removed(self, event: Event) -> None:
        """A removed user's devices go with them; HA revokes their logins itself."""
        for installation in self.installations:
            if installation.user_id == event.data["user_id"]:
                self.async_remove(installation.installation_id)

    def _data(self) -> dict[str, Any]:
        return {"installations": [i.to_store() for i in self._installations.values()]}

    @callback
    def _async_save(self) -> None:
        self._store.async_delay_save(self._data, SAVE_DELAY)

    async def async_unload(self) -> None:
        """Write pending changes; a reload would otherwise load the old state."""
        await self._store.async_save(self._data())

    # Queries

    @property
    def installations(self) -> list[Installation]:
        return list(self._installations.values())

    def get(self, installation_id: str) -> Installation | None:
        return self._installations.get(installation_id)

    def get_for_user(self, user_id: str, installation_id: str) -> Installation:
        """The installation if it belongs to the user; others are invisible (404)."""
        installation = self._installations.get(installation_id)
        if installation is None or installation.user_id != user_id:
            raise ApiError(HTTPStatus.NOT_FOUND, "not_found", "Unknown installation.")
        # Only the app asks for its own installation, so this is its last contact
        now = int(time.time())
        # A clock set back counts as a new contact, else it would stand still until it caught up
        if installation.last_seen is None or not 0 <= now - installation.last_seen < LAST_SEEN_STEP:
            was_silent = not_reporting(installation.last_seen)
            installation.last_seen = now
            self._async_save()
            async_dispatcher_send(self.hass, SIGNAL_SEEN.format(installation_id))
            if was_silent:
                self._async_health_changed(installation)
        if installation.check_sent is not None and installation.check_contact is None:
            installation.check_contact = now
            self._async_save()
        return installation

    def _device(self, installation_id: str) -> dr.DeviceEntry | None:
        """The installation's Avertly device; it exists once paired."""
        return dr.async_get(self.hass).async_get_device_by_identifier((DOMAIN, installation_id), self.entry.entry_id)

    def device_id(self, installation: Installation) -> str | None:
        device = self._device(installation.installation_id)
        return device.id if device else None

    def device_name(self, installation: Installation) -> str:
        """The device's current name in HA, which follows the Companion device or was set by the user."""
        device = self._device(installation.installation_id)
        return (display_name(device) if device else None) or installation.name

    def by_companion_device(self, device_id: str) -> Installation | None:
        return next((i for i in self._installations.values() if i.companion_device_id == device_id), None)

    # Changes

    @callback
    def async_register(
        self,
        user_id: str,
        name: str,
        app_version: str,
        device_model: str,
        android_version: str,
        sdk_int: int,
        *,
        app_package: str = APP_PACKAGE,
        refresh_token_id: str | None = None,
    ) -> Installation:
        self.async_remove_expired()
        unpaired = sorted(
            (i for i in self._installations.values() if i.user_id == user_id and not i.paired),
            key=lambda i: i.created,
        )
        for oldest in unpaired[: max(0, len(unpaired) - MAX_UNPAIRED + 1)]:
            self.async_remove(oldest.installation_id)
        installation = Installation(
            installation_id=new_id(),
            user_id=user_id,
            name=name,
            created=int(time.time()),
            app_package=app_package,
            app_version=app_version,
            device_model=device_model,
            android_version=android_version,
            sdk_int=sdk_int,
            refresh_token_id=refresh_token_id,
        )
        self._async_add(installation)
        return installation

    @callback
    def _async_add(self, installation: Installation) -> None:
        self._installations[installation.installation_id] = installation
        self._async_save()

    @callback
    def async_note_login(self, user_id: str, installation_id: str, refresh_token_id: str) -> None:
        """Remembers the HA login the installation's app used last."""
        installation = self._installations.get(installation_id)
        if (
            installation is not None
            and installation.user_id == user_id
            and installation.refresh_token_id != refresh_token_id
        ):
            installation.refresh_token_id = refresh_token_id
            self._async_save()

    @callback
    def async_remove(self, installation_id: str, *, remove_device: bool = True, revoke_login: bool = False) -> None:
        """Remove an installation and with it its key; its device too unless HA removes it already.

        [revoke_login] also revokes the HA login the app used last, unless another installation uses it.
        """
        if (installation := self._installations.pop(installation_id, None)) is None:
            return
        if revoke_login:
            self._async_revoke_login(installation)
        self._pairings.pop(installation_id, None)
        self._limits.last_request.pop(installation_id, None)
        self._limits.last_crash.pop(installation_id, None)
        self.history.forget(installation_id)
        async_delete_issues(self.hass, installation_id)
        if remove_device:
            if installation.subentry_id in self.entry.subentries:
                # Takes the device and its entities with it
                self.hass.config_entries.async_remove_subentry(self.entry, installation.subentry_id)
            elif device := self._device(installation_id):
                dr.async_get(self.hass).async_remove_device(device.id)
        self._async_save()

    @callback
    def _async_revoke_login(self, installation: Installation) -> None:
        token_id = installation.refresh_token_id
        if token_id is None or any(i.refresh_token_id == token_id for i in self._installations.values()):
            return
        if (token := self.hass.auth.async_get_refresh_token(token_id)) is not None:
            self.hass.auth.async_remove_refresh_token(token)

    @callback
    def async_remove_for_user(self, user_id: str, installation_id: str) -> None:
        """Remove one of the user's own installations; another user's is invisible (404)."""
        installation = self._installations.get(installation_id)
        if installation is None or installation.user_id != user_id:
            raise ApiError(HTTPStatus.NOT_FOUND, "not_found", "Unknown installation.")
        self.async_remove(installation_id)

    @callback
    def async_subentries_changed(self) -> None:
        """A device's subentry was deleted in HA, which removed its device: the installation goes too."""
        for installation in self.installations:
            if installation.subentry_id is not None and installation.subentry_id not in self.entry.subentries:
                self.async_remove(installation.installation_id, remove_device=False, revoke_login=True)

    @callback
    def _async_ensure_subentry(self, installation: Installation) -> None:
        if installation.subentry_id in self.entry.subentries:
            return
        subentry = ConfigSubentry(
            data=MappingProxyType({"installation_id": installation.installation_id}),
            subentry_type=SUBENTRY_DEVICE,
            title=self.device_name(installation),
            unique_id=installation.installation_id,
        )
        self.hass.config_entries.async_add_subentry(self.entry, subentry)
        installation.subentry_id = subentry.subentry_id
        self._async_save()

    # Health

    @callback
    def async_report_self_test(
        self,
        user_id: str,
        installation_id: str,
        app_version: str,
        android_version: str,
        sdk_int: int,
        checks: list,
        check_id: str | None = None,
        check_age: int | None = None,
    ) -> None:
        """Stores the report; with the `check_id` of the silent test sent last, that test passed, and
        `check_age`, the seconds the app held it, gives its delay."""
        installation = self.get_for_user(user_id, installation_id)
        installation.app_version = app_version
        installation.android_version = android_version
        installation.sdk_int = sdk_int
        installation.failed_checks = sorted({c["name"] for c in checks if not c["ok"]})
        if (
            check_id is not None
            and installation.check_id is not None
            and hmac.compare_digest(check_id.encode(), installation.check_id.encode())
        ):
            now = int(time.time())
            installation.check_delay = None if check_age is None else max(0, now - installation.check_sent - check_age)
            if installation.check_delay is not None:
                installation.slow_checks = (
                    installation.slow_checks + 1 if installation.check_delay > CHECK_SLOW_AFTER else 0
                )
            installation.next_check = self._check_time(
                CHECK_AGAIN_DAYS if installation.slow_checks else CHECK_EVERY_DAYS
            )
            installation.check_id = installation.check_sent = installation.check_contact = None
            installation.check_failed = False
            installation.last_check = now
            self.history.add(installation_id, "silent_test", f"answered, delay {installation.check_delay} s")
        failed = ", ".join(installation.failed_checks) or "none"
        self.history.add(
            installation_id, "self_test", f"app {app_version}, Android {android_version}, failed: {failed}"
        )
        if installation.paired:
            self._async_update_device(installation)
        self._async_save()
        self._async_health_changed(installation)

    def report_for_user(self, user_id: str, installation_id: str) -> list[Entry]:
        """The installation's history, for its own app only."""
        self.get_for_user(user_id, installation_id)
        return self.history.of(installation_id)

    @callback
    def async_report_crash(self, user_id: str, installation_id: str, error: str, trace: str | None) -> None:
        """Adds the crash to the history and tells the admin; one within a minute of the last only counts,
        so a crash loop neither floods the history nor the repairs."""
        installation = self.get_for_user(user_id, installation_id)
        now = time.time()
        last = self._limits.last_crash.get(installation_id)
        self._limits.last_crash[installation_id] = now
        if last is not None and now - last < CRASH_REPEAT:
            return
        self.history.add(installation_id, "crash", f"{error} at {trace}" if trace else error)
        if installation.paired:
            async_crash_issue(self.hass, installation_id, self.device_name(installation))

    @callback
    def async_check_health(self) -> None:
        """Hourly: issues that time alone changes, e.g. a device that dropped out or a day of new keys that passed."""
        for installation in self.installations:
            if installation.paired and set(self._problems(installation)) != issued_problems(
                self.hass, installation.installation_id
            ):
                self._async_health_changed(installation)

    @staticmethod
    def _problems(installation: Installation) -> list[str]:
        return problems(
            installation.failed_checks,
            installation.last_seen,
            installation.check_failed,
            installation.check_slow,
            len(installation.recent_key_handouts(time.time())),
        )

    @callback
    def _async_health_changed(self, installation: Installation) -> None:
        if installation.paired:
            async_sync_issues(
                self.hass,
                installation.installation_id,
                self.device_name(installation),
                self._problems(installation),
            )
        async_dispatcher_send(self.hass, SIGNAL_UPDATED.format(installation.installation_id))

    @callback
    def async_hourly(self) -> None:
        """Upkeep at load and every hour."""
        self.async_remove_expired()
        self.async_evaluate_checks()
        self.async_check_health()
        self.async_renew_old_keys()
        self.async_send_due_checks()

    @callback
    def async_remove_expired(self) -> None:
        cutoff = time.time() - UNPAIRED_TTL
        for installation in self.installations:
            if not installation.paired and installation.created < cutoff:
                self.async_remove(installation.installation_id)

    @callback
    def _async_link(self, installation: Installation, companion_device_id: str) -> None:
        """Link to a Companion device; an installation linked to it before is replaced (reinstall)."""
        previous = self.by_companion_device(companion_device_id)
        if previous is not None and previous.installation_id != installation.installation_id:
            _LOGGER.info("Installation %s replaces %s", installation.name, previous.name)
            self.async_remove(previous.installation_id, revoke_login=True)
        installation.companion_device_id = companion_device_id
        if installation.next_check is None:
            installation.next_check = self._first_check_time()

    @callback
    def _async_update_device(self, installation: Installation) -> None:
        """The paired installation's device in its subentry; name, maker and model follow the Companion device."""
        registry = dr.async_get(self.hass)
        companion = registry.async_get(installation.companion_device_id) if installation.companion_device_id else None
        device = registry.async_get_or_create(
            config_entry_id=self.entry.entry_id,
            config_subentry_id=installation.subentry_id,
            identifiers={(DOMAIN, installation.installation_id)},
            name=(display_name(companion) if companion else None) or installation.name,
            manufacturer=companion.manufacturer if companion else None,
            model=companion.model if companion else installation.device_model,
            sw_version=_app_version(installation),
            hw_version=f"Android {installation.android_version}" if installation.android_version else None,
            serial_number=installation.installation_id,
            via_device_id=companion.id if companion else None,
        )
        self._async_update_title(installation, device)

    @callback
    def _async_update_title(self, installation: Installation, device: dr.DeviceEntry) -> None:
        """The subentry, a section of the integration page, is named like the installation's device in HA."""
        subentry = self.entry.subentries.get(installation.subentry_id or "")
        name = display_name(device) or installation.name
        if subentry is not None and subentry.title != name:
            self.hass.config_entries.async_update_subentry(self.entry, subentry, title=name)
            # Issues name the device too
            self._async_health_changed(installation)

    @callback
    def _async_device_updated(self, event: Event[dr.EventDeviceRegistryUpdatedData]) -> None:
        """A renamed Companion device renames the device; a renamed installation device its subentry."""
        if event.data["action"] != "update":
            return
        device_id = event.data["device_id"]
        if installation := self.by_companion_device(device_id):
            self._async_update_device(installation)
            return
        device = dr.async_get(self.hass).async_get(device_id)
        if device is None or device.config_entry_id != self.entry.entry_id:
            return
        for domain, installation_id in device.identifiers:
            if domain == DOMAIN and (installation := self.get(installation_id)):
                self._async_update_title(installation, device)

    # Pairing

    async def async_request_pairing(self, user_id: str, installation_id: str) -> None:
        installation = self.get_for_user(user_id, installation_id)
        if installation.paired:
            raise ApiError(HTTPStatus.CONFLICT, "already_paired", "The installation is already paired.")
        if (key := installation.key) is None:
            raise ApiError(HTTPStatus.CONFLICT, "no_key", "Confirm a key before pairing.")
        now = time.time()
        if (wait := self._limits.last_request.get(installation_id, -PAIRING_COOLDOWN) + PAIRING_COOLDOWN - now) > 0:
            raise _rate_limited(wait)
        devices = companion_devices(self.hass, user_id)
        if not devices:
            raise ApiError(
                HTTPStatus.CONFLICT, "no_companion_device", "The user has no Home Assistant Companion app device."
            )
        pushes = self._limits.user_pushes.setdefault(user_id, deque())
        while pushes and pushes[0] <= now - HOUR:
            pushes.popleft()
        if len(pushes) + len(devices) > PAIRING_PUSHES_PER_HOUR:
            raise _rate_limited(pushes[0] + HOUR - now if pushes else HOUR)

        self._limits.last_request[installation_id] = now
        codes = {new_id(): device_id for device_id in devices}
        self._pairings[installation_id] = Pairing(codes, now + PAIRING_CODE_TTL)
        sent = 0
        for code, device_id in codes.items():
            pushes.append(now)
            try:
                await async_send(self.hass, device_id, installation.app_package, key, pairing_message(code))
            except HomeAssistantError as err:
                _LOGGER.debug("Pairing push to %s failed: %s", device_id, err)
                self.history.add(installation_id, "push", f"pairing not sent: {describe(err)}")
            else:
                sent += 1
                self.history.add(installation_id, "push", "pairing sent")
        if not sent:
            raise ApiError(
                HTTPStatus.CONFLICT, "no_companion_device", "No Companion app device of the user is reachable."
            )

    @callback
    def async_confirm_pairing(self, user_id: str, installation_id: str, code: str) -> Installation:
        installation = self.get_for_user(user_id, installation_id)
        pairing = self._pairings.get(installation_id)
        if pairing is None or pairing.expires < time.time():
            self._pairings.pop(installation_id, None)
            raise _invalid_code()
        # Constant time, like every comparison of a secret
        device_id = next(
            (device for known, device in pairing.codes.items() if hmac.compare_digest(known.encode(), code.encode())),
            None,
        )
        if device_id is None:
            pairing.attempts += 1
            if pairing.attempts >= PAIRING_MAX_ATTEMPTS:
                del self._pairings[installation_id]
            raise _invalid_code()
        del self._pairings[installation_id]
        self._async_link(installation, device_id)
        # Only now the device shows up in HA, in its own subentry
        self._async_ensure_subentry(installation)
        self._async_update_device(installation)
        self._async_save()
        async_dispatcher_send(self.hass, SIGNAL_ADDED, installation_id)
        return installation

    @callback
    def async_set_follow_acknowledgements(self, installation_id: str, follow: bool) -> None:
        if (installation := self.get(installation_id)) is None:
            return
        installation.follow_acknowledgements = follow
        self._async_save()
        async_dispatcher_send(self.hass, SIGNAL_UPDATED.format(installation_id))

    # Keys

    @callback
    def async_new_key(self, user_id: str, installation_id: str) -> Key:
        """A new pending key, handed out this once; see docs/technical/system/protocol.md#keys.

        A later call replaces a pending key that was never confirmed, e.g. because its answer got lost.
        """
        installation = self.get_for_user(user_id, installation_id)
        now = time.time()
        recent = installation.recent_key_handouts(now)
        if len(last_hour := [t for t in recent if t > now - HOUR]) >= KEY_HANDOUTS_PER_HOUR:
            raise _rate_limited(last_hour[0] + HOUR - now)
        installation.pending_key = Key.generate()
        installation.key_handouts = [*recent, int(now)]
        self._async_save()
        _LOGGER.info("New key handed out to %s", self.device_name(installation))
        self.history.add(installation_id, "key", f"new key {installation.pending_key.kid} handed out")
        self._async_health_changed(installation)
        return installation.pending_key

    @callback
    def async_confirm_key(self, user_id: str, installation_id: str, kid: str) -> None:
        """The app stored the pending key: switch to it and forget the old one."""
        installation = self.get_for_user(user_id, installation_id)
        if installation.pending_key and kid == installation.pending_key.kid:
            installation.key = installation.pending_key
            installation.pending_key = None
            installation.key_created = int(time.time())
            installation.renew_key = False
            self._async_save()
            async_dispatcher_send(self.hass, SIGNAL_UPDATED.format(installation_id))
            _LOGGER.info("Key renewed for %s", self.device_name(installation))
            self.history.add(installation_id, "key", f"key {kid} confirmed")
        elif installation.key is None or kid != installation.key.kid:
            # The current key again is a retry after a lost response
            raise ApiError(HTTPStatus.BAD_REQUEST, "unknown_kid", "This key is not pending.")

    async def async_renew_key(self, installation_id: str) -> None:
        """Asks the app for a new key; pushes keep the current one until the app confirmed it.

        If the push gets lost, the app sees the request at its next key check, so a failed send is no error.
        """
        installation = self.get(installation_id)
        if installation is None or not installation.paired:
            raise HomeAssistantError("Only paired devices have a key to renew")
        installation.renew_key = True
        self._async_save()
        async_dispatcher_send(self.hass, SIGNAL_UPDATED.format(installation_id))
        _LOGGER.info("Key renewal asked of %s", self.device_name(installation))
        self.history.add(installation_id, "key", "renewal asked")
        try:
            await self.async_send(installation, key_rotation_message())
        except HomeAssistantError as err:
            _LOGGER.warning(
                "Key renewal push to %s failed, the app sees it later: %s",
                installation.name,
                err,
                extra={INSTALLATION: installation_id},
            )

    @callback
    def async_renew_old_keys(self) -> None:
        """Hourly: keys older than KEY_MAX_AGE renew by themselves."""
        now = time.time()
        for installation in self.installations:
            if (
                installation.paired
                and not installation.renew_key
                and installation.key_created is not None
                and now - installation.key_created > KEY_MAX_AGE
            ):
                self.entry.async_create_background_task(
                    self.hass,
                    self.async_renew_key(installation.installation_id),
                    f"{DOMAIN} renew key",
                )

    # Silent test

    @staticmethod
    def _check_time(in_days: int) -> int:
        """A random moment of the day [in_days] days from today in HA's time zone."""
        day = dt_util.now().date() + timedelta(days=in_days)
        start = dt_util.start_of_local_day(day)
        end = dt_util.start_of_local_day(day + timedelta(days=1))
        return int(random.uniform(start.timestamp(), end.timestamp()))

    def _check_again_soon(self, installation: Installation) -> None:
        """Tests daily instead of weekly while a test fails or is slow."""
        soon = self._check_time(CHECK_AGAIN_DAYS)
        if installation.next_check is None or soon < installation.next_check:
            installation.next_check = soon

    @classmethod
    def _first_check_time(cls) -> int:
        """On a random day of the coming week, so devices paired together do not test together."""
        return cls._check_time(random.randint(1, CHECK_EVERY_DAYS))

    @callback
    def async_evaluate_checks(self) -> None:
        """Hourly: a device that has not answered the silent test well after contacting HA since failed it;
        one that made no contact while Firebase kept the test gets it again."""
        now = time.time()
        for installation in self.installations:
            if installation.check_sent is None or installation.check_failed:
                continue
            if installation.check_contact is not None:
                if now > installation.check_contact + CHECK_ANSWER_WITHIN:
                    installation.check_failed = True
                    self.history.add(installation.installation_id, "silent_test", "failed: contact but no answer")
                    self._check_again_soon(installation)
                    self._async_save()
                    self._async_health_changed(installation)
            elif now > installation.check_sent + CHECK_TTL:
                self.history.add(installation.installation_id, "silent_test", "expired without contact, sent again")
                installation.check_id = installation.check_sent = None
                installation.next_check = int(now)
                self._async_save()

    @callback
    def async_send_due_checks(self) -> None:
        """Hourly: sends the due silent tests; a device paired before they existed gets its first date."""
        now = time.time()
        for installation in self.installations:
            if not installation.paired:
                continue
            if installation.next_check is None:
                installation.next_check = self._first_check_time()
                self._async_save()
            elif installation.next_check <= now:
                self.entry.async_create_background_task(
                    self.hass, self._async_send_due_check(installation), f"{DOMAIN} silent test"
                )

    async def _async_send_due_check(self, installation: Installation) -> None:
        try:
            await self.async_send_check(installation)
        except HomeAssistantError as err:
            _LOGGER.warning(
                "Silent test to %s not sent, trying again in an hour: %s",
                installation.name,
                err,
                extra={INSTALLATION: installation.installation_id},
            )

    async def async_send_check(self, installation: Installation) -> None:
        """Sends the silent test now and moves the next a week ahead; one that cannot be sent fails the test
        and stays due."""
        check_id = new_id()
        try:
            await self.async_send(installation, check_message(check_id), ttl=CHECK_TTL)
        except HomeAssistantError:
            if not installation.check_failed:
                installation.check_failed = True
                self._async_save()
                self._async_health_changed(installation)
            raise
        installation.check_id = check_id
        installation.check_sent = int(time.time())
        installation.check_contact = None
        # Daily while in trouble; the answer sets the next by its own result
        trouble = installation.check_failed or installation.slow_checks
        installation.next_check = self._check_time(CHECK_AGAIN_DAYS if trouble else CHECK_EVERY_DAYS)
        self._async_save()
        async_dispatcher_send(self.hass, SIGNAL_UPDATED.format(installation.installation_id))

    async def async_sounds_changed(self) -> None:
        """Tells every paired device to sync own sounds; one that misses it catches up at its next sync."""
        for installation in self.installations:
            if not installation.paired:
                continue
            try:
                await self.async_send(installation, sounds_changed_message())
            except HomeAssistantError as err:
                _LOGGER.warning(
                    "Sounds push to %s failed, the app syncs later: %s",
                    installation.name,
                    err,
                    extra={INSTALLATION: installation.installation_id},
                )

    # Sending

    async def async_send(self, installation: Installation, message: PushMessage, ttl: int = 0) -> None:
        about = f" {alarm_id}" if (alarm_id := message.data.get("alarm_id")) else ""
        try:
            if installation.companion_device_id is None or installation.key is None:
                raise HomeAssistantError(f"{installation.name} is not paired")
            await async_send(
                self.hass, installation.companion_device_id, installation.app_package, installation.key, message, ttl
            )
        except HomeAssistantError as err:
            self.history.add(installation.installation_id, "push", f"{message.type}{about} not sent: {describe(err)}")
            raise
        self.history.add(installation.installation_id, "push", f"{message.type}{about} sent")


def _rate_limited(wait: float) -> ApiError:
    return ApiError(
        HTTPStatus.TOO_MANY_REQUESTS,
        "rate_limited",
        "Too many pairing requests; try again later.",
        retry_after=max(1, round(wait)),
    )


def _companion_entries(hass: HomeAssistant) -> list[ConfigEntry]:
    return hass.config_entries.async_entries(COMPANION_DOMAIN)


def companion_devices(hass: HomeAssistant, user_id: str) -> list[str]:
    """Device IDs of the user's Companion app registrations."""
    registry = dr.async_get(hass)
    return [
        device.id
        for entry in _companion_entries(hass)
        if entry.data.get(COMPANION_USER_ID) == user_id
        for device in dr.async_entries_for_config_entry(registry, entry.entry_id)
    ]
