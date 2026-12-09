"""App installations: registration, keys, pairing and their devices, see docs/technical/protocol.md."""

import logging
import time
from collections import deque
from dataclasses import dataclass, field, fields
from http import HTTPStatus
from types import MappingProxyType
from typing import Any

from homeassistant.config_entries import ConfigEntry, ConfigSubentry
from homeassistant.core import Event, HomeAssistant, callback
from homeassistant.exceptions import HomeAssistantError
from homeassistant.helpers import device_registry as dr
from homeassistant.helpers import entity_registry as er
from homeassistant.helpers import issue_registry as ir
from homeassistant.helpers.dispatcher import async_dispatcher_send
from homeassistant.helpers.storage import Store

from .const import (
    COMPANION_DOMAIN,
    COMPANION_USER_ID,
    DOMAIN,
    KEY_MAX_AGE,
    LAST_SEEN_STEP,
    MAX_UNPAIRED,
    PAIRING_CODE_TTL,
    PAIRING_COOLDOWN,
    PAIRING_MAX_ATTEMPTS,
    PAIRING_PUSHES_PER_HOUR,
    SUBENTRY_PHONE,
    UNPAIRED_TTL,
)
from .crypto import Key, b64decode, b64encode
from .health import async_delete_issues, async_sync_issues, not_reporting, problems
from .messages import PushMessage, key_rotation_message, new_id, pairing_message
from .push import async_send

_LOGGER = logging.getLogger(__name__)

STORAGE_VERSION = 1
STORAGE_KEY = f"{DOMAIN}.installations"
SAVE_DELAY = 1
HOUR = 60 * 60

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
    """An Avertly app on one phone."""

    installation_id: str
    user_id: str
    name: str
    created: int
    key: Key
    app_version: str | None = None
    device_model: str | None = None
    android_version: str | None = None
    sdk_int: int | None = None
    companion_device_id: str | None = None
    # Acknowledging on another phone of the same user stops this one too; off for shared phones
    follow_acknowledgements: bool = True
    # Unix seconds of the app's last request, to see when a phone dropped out
    last_seen: int | None = None
    # The phone's config subentry, created once paired
    subentry_id: str | None = None
    # Names of the checks the last self-test report failed; None until the first report
    failed_checks: list[str] | None = None
    # A new key waiting for the app's confirmation; pushes use `key` until then
    pending_key: Key | None = None
    # Unix seconds the current key became current, for the automatic renewal
    key_created: int | None = None

    @property
    def paired(self) -> bool:
        return self.companion_device_id is not None

    def as_api(self) -> dict[str, Any]:
        return {"installation_id": self.installation_id, "name": self.name, "paired": self.paired}

    def to_store(self) -> dict[str, Any]:
        return {
            "installation_id": self.installation_id,
            "user_id": self.user_id,
            "name": self.name,
            "created": self.created,
            "kid": self.key.kid,
            "key": b64encode(self.key.secret),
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
        }

    @classmethod
    def from_store(cls, data: dict[str, Any]) -> Installation:
        # Fields of earlier versions, e.g. `manual` of the pasted-key bridge, are dropped
        values = {k: v for k, v in data.items() if k in _STORED_FIELDS}
        pending = Key(data["pending_kid"], b64decode(data["pending_key"])) if data.get("pending_kid") else None
        return cls(key=Key(data["kid"], b64decode(data["key"])), pending_key=pending, **values)


_STORED_FIELDS = {f.name for f in fields(Installation)} - {"key", "pending_key"}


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


class InstallationManager:
    """Owns the installations of the config entry, their devices and pairing state."""

    def __init__(self, hass: HomeAssistant, entry: ConfigEntry) -> None:
        self.hass = hass
        self.entry = entry
        self._store: Store[dict[str, Any]] = Store(hass, STORAGE_VERSION, STORAGE_KEY, private=True)
        self._installations: dict[str, Installation] = {}
        self._pairings: dict[str, Pairing] = {}
        self._limits = _Limits()

    async def async_load(self) -> None:
        data = await self._store.async_load() or {}
        self._installations = {i["installation_id"]: Installation.from_store(i) for i in data.get("installations", [])}
        registry = dr.async_get(self.hass)
        for installation in self._installations.values():
            if installation.paired:
                # Also moves phones of earlier versions, which had no subentry, into one
                self._async_ensure_subentry(installation)
                self._async_update_device(installation)
            elif device := registry.async_get_device_by_identifier(
                (DOMAIN, installation.installation_id), self.entry.entry_id
            ):
                # Phones show up in HA once paired; earlier versions created the device at registration
                registry.async_remove_device(device.id)
        self.async_remove_expired()
        self.async_check_reporting()
        self.async_renew_old_keys()
        self.entry.async_on_unload(
            self.hass.bus.async_listen(dr.EVENT_DEVICE_REGISTRY_UPDATED, self._async_device_updated)
        )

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
        return installation

    def device_id(self, installation: Installation) -> str | None:
        """ID of the installation's Avertly device."""
        device = dr.async_get(self.hass).async_get_device_by_identifier(
            (DOMAIN, installation.installation_id), self.entry.entry_id
        )
        return device.id if device else None

    def device_name(self, installation: Installation) -> str:
        """The device's current name in HA, which follows the Companion device or was set by the user."""
        device = dr.async_get(self.hass).async_get_device_by_identifier(
            (DOMAIN, installation.installation_id), self.entry.entry_id
        )
        return (device.name_by_user or device.name or installation.name) if device else installation.name

    def by_companion_device(self, device_id: str) -> Installation | None:
        return next((i for i in self._installations.values() if i.companion_device_id == device_id), None)

    # Changes

    @callback
    def async_register(
        self, user_id: str, name: str, app_version: str, device_model: str, android_version: str, sdk_int: int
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
            key=Key.generate(),
            key_created=int(time.time()),
            app_version=app_version,
            device_model=device_model,
            android_version=android_version,
            sdk_int=sdk_int,
        )
        self._async_add(installation)
        return installation

    @callback
    def _async_add(self, installation: Installation) -> None:
        self._installations[installation.installation_id] = installation
        self._async_save()

    @callback
    def async_remove(self, installation_id: str, *, remove_device: bool = True) -> None:
        """Remove an installation and with it its key; its device too unless HA removes it already."""
        if (installation := self._installations.pop(installation_id, None)) is None:
            return
        self._pairings.pop(installation_id, None)
        self._limits.last_request.pop(installation_id, None)
        async_delete_issues(self.hass, installation_id)
        if remove_device:
            if installation.subentry_id in self.entry.subentries:
                # Takes the device and its entities with it
                self.hass.config_entries.async_remove_subentry(self.entry, installation.subentry_id)
            else:
                registry = dr.async_get(self.hass)
                if device := registry.async_get_device_by_identifier((DOMAIN, installation_id), self.entry.entry_id):
                    registry.async_remove_device(device.id)
        self._async_save()

    @callback
    def async_subentries_changed(self) -> None:
        """A phone's subentry was deleted in HA, which removed its device: the installation goes too."""
        for installation in self.installations:
            if installation.subentry_id is not None and installation.subentry_id not in self.entry.subentries:
                self.async_remove(installation.installation_id, remove_device=False)

    @callback
    def _async_ensure_subentry(self, installation: Installation) -> None:
        if installation.subentry_id in self.entry.subentries:
            return
        subentry = ConfigSubentry(
            data=MappingProxyType({"installation_id": installation.installation_id}),
            subentry_type=SUBENTRY_PHONE,
            title=self.device_name(installation),
            unique_id=installation.installation_id,
        )
        self.hass.config_entries.async_add_subentry(self.entry, subentry)
        installation.subentry_id = subentry.subentry_id
        self._async_save()

    # Health

    @callback
    def async_report_self_test(
        self, user_id: str, installation_id: str, app_version: str, android_version: str, sdk_int: int, checks: list
    ) -> None:
        installation = self.get_for_user(user_id, installation_id)
        installation.app_version = app_version
        installation.android_version = android_version
        installation.sdk_int = sdk_int
        installation.failed_checks = sorted({c["name"] for c in checks if not c["ok"]})
        if installation.paired:
            self._async_update_device(installation)
        self._async_save()
        self._async_health_changed(installation)

    @callback
    def async_check_reporting(self) -> None:
        """Hourly: phones that just dropped out get their issue and a problem on their sensor."""
        issues = ir.async_get(self.hass)
        for installation in self.installations:
            issue_id = f"{installation.installation_id}_not_reporting"
            if (
                installation.paired
                and not_reporting(installation.last_seen)
                and issues.async_get_issue(DOMAIN, issue_id) is None
            ):
                self._async_health_changed(installation)

    @callback
    def _async_health_changed(self, installation: Installation) -> None:
        if installation.paired:
            async_sync_issues(
                self.hass,
                installation.installation_id,
                self.device_name(installation),
                problems(installation.failed_checks, installation.last_seen),
            )
        async_dispatcher_send(self.hass, SIGNAL_UPDATED.format(installation.installation_id))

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
            self.async_remove(previous.installation_id)
        installation.companion_device_id = companion_device_id

    @callback
    def _async_update_device(self, installation: Installation) -> None:
        """The paired phone's device in its subentry; name, manufacturer and model follow the Companion device."""
        registry = dr.async_get(self.hass)
        companion = registry.async_get(installation.companion_device_id) if installation.companion_device_id else None
        existing = registry.async_get_device_by_identifier((DOMAIN, installation.installation_id), self.entry.entry_id)
        if existing is not None and existing.config_subentry_id != installation.subentry_id:
            registry.async_update_device(existing.id, new_config_subentry_id=installation.subentry_id)
            entities = er.async_get(self.hass)
            for entity in er.async_entries_for_device(entities, existing.id, include_disabled_entities=True):
                entities.async_update_entity(entity.entity_id, config_subentry_id=installation.subentry_id)
        device = registry.async_get_or_create(
            config_entry_id=self.entry.entry_id,
            config_subentry_id=installation.subentry_id,
            identifiers={(DOMAIN, installation.installation_id)},
            name=(companion.name_by_user or companion.name) if companion else installation.name,
            manufacturer=companion.manufacturer if companion else None,
            model=companion.model if companion else installation.device_model,
            sw_version=installation.app_version,
            hw_version=f"Android {installation.android_version}" if installation.android_version else None,
            serial_number=installation.installation_id,
            via_device_id=companion.id if companion else None,
        )
        self._async_update_title(installation, device)

    @callback
    def _async_update_title(self, installation: Installation, device: dr.DeviceEntry) -> None:
        """The subentry, a section of the integration page, is named like the phone's device."""
        subentry = self.entry.subentries.get(installation.subentry_id or "")
        name = device.name_by_user or device.name or installation.name
        if subentry is not None and subentry.title != name:
            self.hass.config_entries.async_update_subentry(self.entry, subentry, title=name)
            # Issues name the phone too
            self._async_health_changed(installation)

    @callback
    def _async_device_updated(self, event: Event[dr.EventDeviceRegistryUpdatedData]) -> None:
        """A renamed Companion device renames the phone; a renamed phone device its subentry."""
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
                await async_send(self.hass, device_id, installation.key, pairing_message(code))
            except HomeAssistantError as err:
                _LOGGER.debug("Pairing push to %s failed: %s", device_id, err)
            else:
                sent += 1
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
        device_id = pairing.codes.get(code)
        if device_id is None:
            pairing.attempts += 1
            if pairing.attempts >= PAIRING_MAX_ATTEMPTS:
                del self._pairings[installation_id]
            raise _invalid_code()
        del self._pairings[installation_id]
        self._async_link(installation, device_id)
        # Only now the phone shows up in HA, in its own subentry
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

    # Sending

    # Keys

    async def async_renew_key(self, installation_id: str) -> None:
        """A new pending key; the app fetches and confirms it, see protocol.md#keys.

        Renewing again while one is pending replaces it. If the push gets lost, the app picks the
        key up at its next contact, so a failed send is no error.
        """
        installation = self.get(installation_id)
        if installation is None or not installation.paired:
            raise HomeAssistantError("Only paired phones have a key to renew")
        installation.pending_key = Key.generate()
        self._async_save()
        async_dispatcher_send(self.hass, SIGNAL_UPDATED.format(installation_id))
        _LOGGER.info("Key renewal started for %s", self.device_name(installation))
        try:
            await self.async_send(installation, key_rotation_message(installation.pending_key.kid))
        except HomeAssistantError as err:
            _LOGGER.warning("Key rotation push to %s failed, the app picks it up later: %s", installation.name, err)

    @callback
    def async_confirm_key(self, user_id: str, installation_id: str, kid: str) -> None:
        """The app stored the pending key: switch to it and forget the old one."""
        installation = self.get_for_user(user_id, installation_id)
        if installation.pending_key and kid == installation.pending_key.kid:
            installation.key = installation.pending_key
            installation.pending_key = None
            installation.key_created = int(time.time())
            self._async_save()
            async_dispatcher_send(self.hass, SIGNAL_UPDATED.format(installation_id))
            _LOGGER.info("Key renewed for %s", self.device_name(installation))
        elif kid != installation.key.kid:
            # The current key again is a retry after a lost response
            raise ApiError(HTTPStatus.BAD_REQUEST, "unknown_kid", "This key is not pending.")

    @callback
    def async_renew_old_keys(self) -> None:
        """Hourly: keys older than KEY_MAX_AGE renew by themselves."""
        now = time.time()
        for installation in self.installations:
            if installation.key_created is None:
                # Keys of earlier versions count from the update
                installation.key_created = int(now)
                self._async_save()
            elif installation.paired and not installation.pending_key and now - installation.key_created > KEY_MAX_AGE:
                self.entry.async_create_background_task(
                    self.hass,
                    self.async_renew_key(installation.installation_id),
                    f"{DOMAIN} renew key",
                )

    async def async_send(self, installation: Installation, message: PushMessage) -> None:
        if installation.companion_device_id is None:
            raise HomeAssistantError(f"{installation.name} is not paired")
        await async_send(self.hass, installation.companion_device_id, installation.key, message)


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


def companion_user_id(hass: HomeAssistant, device_id: str) -> str | None:
    """HA user of the Companion app registration that owns the device."""
    device = dr.async_get(hass).async_get(device_id)
    entry = hass.config_entries.async_get_entry(device.config_entry_id) if device else None
    if entry is None or entry.domain != COMPANION_DOMAIN:
        return None
    return entry.data.get(COMPANION_USER_ID)
