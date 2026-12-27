"""HTTP API under /api/avertly, written after spec/openapi.yaml."""

import functools
import json
from collections.abc import Awaitable, Callable
from contextlib import suppress
from http import HTTPStatus
from typing import Any
from urllib.parse import urlsplit

import probatio
from aiohttp import web
from homeassistant.auth.models import User
from homeassistant.components.http import KEY_HASS, KEY_HASS_REFRESH_TOKEN_ID, KEY_HASS_USER, HomeAssistantView
from homeassistant.const import ATTR_ENTITY_PICTURE
from homeassistant.const import __version__ as HA_VERSION
from homeassistant.core import HomeAssistant
from homeassistant.helpers import device_registry as dr

from .alarms import Alarm, person_of_user
from .const import (
    API_BASE,
    APP_CALLBACK_PATH,
    APP_DEV_PACKAGE,
    APP_PACKAGE,
    APP_PACKAGES,
    CHECK_AGE_MAX,
    CRASH_ERROR_MAX,
    CRASH_TRACE_MAX,
    DOMAIN,
    MAX_TEXT_LENGTH,
    MAX_TITLE_LENGTH,
    MIN_APP_VERSION,
    TEST_ALARM_MAX_DELAY,
    Status,
)
from .crypto import b64encode
from .devices import async_version, display_name
from .installations import ApiError, Installation, InstallationManager
from .runtime import AvertlyData, loaded_entry
from .sounds import read_sound

CLIENT_PATH = f"{API_BASE}/client"
CLIENT_PAGE = """<!DOCTYPE html>
<html><head><meta charset="utf-8"><title>Avertly</title>
<link rel="redirect_uri" href="auth-callback"></head>
<body>Avertly app login for Home Assistant.</body></html>
"""

# Fields shared by several bodies, with the limits of spec/openapi.yaml
APP_VERSION = probatio.All(str, probatio.Length(min=1, max=32))
ANDROID_VERSION = probatio.All(str, probatio.Length(min=1, max=16))
SDK_INT = probatio.All(int, probatio.Range(min=26))


def _schema(fields: dict[probatio.Marker, Any]) -> probatio.Schema:
    """Unknown fields are dropped, so newer apps can send more."""
    return probatio.Schema(fields, extra=probatio.REMOVE_EXTRA)


REGISTRATION_SCHEMA = _schema(
    {
        probatio.Required("name"): probatio.All(str, probatio.Length(min=1, max=64)),
        probatio.Required("app_package"): probatio.In(APP_PACKAGES),
        probatio.Required("app_version"): APP_VERSION,
        probatio.Required("device_model"): probatio.All(str, probatio.Length(min=1, max=64)),
        probatio.Required("android_version"): ANDROID_VERSION,
        probatio.Required("sdk_int"): SDK_INT,
    }
)
PAIRING_CONFIRMATION_SCHEMA = _schema({probatio.Required("code"): str})
KEY_CONFIRM_SCHEMA = _schema({probatio.Required("kid"): probatio.All(str, probatio.Match(r"^[A-Za-z0-9_-]{11}\Z"))})
STATUS_SCHEMA = _schema(
    {
        probatio.Required("installation_id"): str,
        # A newer app may report a status this version does not know; it is accepted and ignored
        probatio.Required("status"): probatio.All(str, probatio.Length(min=1, max=32)),
        probatio.Required("ts"): int,
    }
)
SELF_TEST_SCHEMA = _schema(
    {
        probatio.Required("ts"): int,
        probatio.Required("app_version"): APP_VERSION,
        probatio.Required("android_version"): ANDROID_VERSION,
        probatio.Required("sdk_int"): SDK_INT,
        probatio.Required("checks"): probatio.All(
            [
                _schema(
                    {
                        probatio.Required("name"): probatio.All(
                            str, probatio.Length(min=1, max=32), probatio.Match(r"^[a-z0-9_]+$")
                        ),
                        probatio.Required("ok"): bool,
                    }
                )
            ],
            probatio.Length(max=20),
        ),
        probatio.Optional("check_id"): probatio.All(str, probatio.Match(r"^[A-Za-z0-9_-]{22}\Z")),
        probatio.Optional("check_age"): probatio.All(int, probatio.Range(min=0, max=CHECK_AGE_MAX)),
    }
)
TEST_ALARM_SCHEMA = _schema(
    {
        probatio.Required("title"): probatio.All(str, probatio.Length(min=1, max=MAX_TITLE_LENGTH)),
        probatio.Optional("text"): probatio.All(str, probatio.Length(max=MAX_TEXT_LENGTH)),
        probatio.Optional("delay", default=0): probatio.All(int, probatio.Range(min=0, max=TEST_ALARM_MAX_DELAY)),
    }
)
END_SCHEMA = _schema({probatio.Required("installation_id"): str})
CRASH_SCHEMA = _schema(
    {
        probatio.Required("ts"): int,
        probatio.Required("error"): probatio.All(str, probatio.Length(min=1, max=CRASH_ERROR_MAX)),
        probatio.Optional("trace"): probatio.All(str, probatio.Length(max=CRASH_TRACE_MAX)),
    }
)


def async_register_views(hass: HomeAssistant) -> None:
    for view in (
        ClientView,
        AuthCallbackView,
        DevAuthCallbackView,
        InstallationsView,
        InstallationView,
        KeyView,
        KeyConfirmView,
        PairingView,
        PairingConfirmView,
        AlarmsView,
        AlarmView,
        AlarmStatusView,
        AlarmEndView,
        TestAlarmView,
        SelfTestView,
        ReportView,
        CrashView,
        SoundsView,
        SoundView,
    ):
        hass.http.register_view(view())


def _error(err: ApiError) -> web.Response:
    headers = {"Retry-After": str(err.retry_after)} if err.retry_after else None
    return web.json_response({"error": err.code, "message": err.message}, status=err.status, headers=headers)


def _data(request: web.Request) -> AvertlyData:
    """Views are registered once; the config entry may be missing or not loaded."""
    if (entry := loaded_entry(request.app[KEY_HASS])) is None:
        raise ApiError(HTTPStatus.SERVICE_UNAVAILABLE, "not_ready", "Avertly is not set up.")
    return entry.runtime_data


def _manager(request: web.Request) -> InstallationManager:
    return _data(request).installations


async def _body(request: web.Request, schema: probatio.Schema) -> dict[str, Any]:
    try:
        return schema(await request.json())
    except (json.JSONDecodeError, probatio.Invalid) as err:
        raise ApiError(HTTPStatus.BAD_REQUEST, "invalid_request", str(err)) from None


def _require_app_login(request: web.Request) -> None:
    """Only tokens issued through the Avertly app's login; a leaked token of another app of the same
    user (browser, Companion app, long-lived token) gives no access to keys or alarms.

    The client ID is the app's client page on whichever address it signed in through.
    """
    hass = request.app[KEY_HASS]
    token_id = request.get(KEY_HASS_REFRESH_TOKEN_ID)
    token = hass.auth.async_get_refresh_token(token_id) if token_id else None
    client_id = token.client_id if token else None
    if not client_id or urlsplit(client_id).path != CLIENT_PATH:
        raise ApiError(HTTPStatus.FORBIDDEN, "wrong_client", "Only the Avertly app may use this API.")


def api[**P](handler: Callable[P, Awaitable[web.Response]]) -> Callable[P, Awaitable[web.Response]]:
    """For the app's endpoints: checks the login, turns ApiError into the shared error body."""

    @functools.wraps(handler)
    async def wrapper(*args: P.args, **kwargs: P.kwargs) -> web.Response:
        request: web.Request = args[1]  # type: ignore[assignment]
        try:
            _require_app_login(request)
            response = await handler(*args, **kwargs)
        except ApiError as err:
            return _error(err)
        if installation_id := request.match_info.get("installation_id") or request.query.get("installation_id"):
            _manager(request).async_note_login(
                request[KEY_HASS_USER].id, installation_id, request[KEY_HASS_REFRESH_TOKEN_ID]
            )
        return response

    return wrapper


class ClientView(HomeAssistantView):
    url = CLIENT_PATH
    name = f"api:{DOMAIN}:client"
    requires_auth = False

    async def get(self, request: web.Request) -> web.Response:
        return web.Response(text=CLIENT_PAGE, content_type="text/html")


class AuthCallbackView(HomeAssistantView):
    url = f"{API_BASE}/auth-callback"
    name = f"api:{DOMAIN}:auth-callback"
    requires_auth = False
    package = APP_PACKAGE

    async def get(self, request: web.Request) -> web.Response:
        # As sent, still encoded: decoded, an encoded "&" in a value would split it
        location = f"{self.package}{APP_CALLBACK_PATH}?{request.rel_url.raw_query_string}"
        return web.Response(status=HTTPStatus.FOUND, headers={"Location": location})


class DevAuthCallbackView(AuthCallbackView):
    url = f"{API_BASE}/auth-callback/dev"
    name = f"api:{DOMAIN}:auth-callback-dev"
    package = APP_DEV_PACKAGE


def _user_picture(hass: HomeAssistant, user_id: str) -> str | None:
    """The picture of the person linked to the user."""
    person = person_of_user(hass, user_id)
    picture = person.attributes.get(ATTR_ENTITY_PICTURE) if person else None
    # Only HA's own paths: the app sends its token along
    return picture if isinstance(picture, str) and picture.startswith("/api/") else None


def _remote_ui_url(hass: HomeAssistant, user: User) -> str | None:
    """Home Assistant Link, under the same conditions as for HA's mobile app."""
    # Only imported when loaded: the cloud integration pulls in heavy requirements
    if user.local_only or "cloud" not in hass.config.components:
        return None
    from homeassistant.components import cloud

    if not cloud.async_active_subscription(hass):
        return None
    with suppress(cloud.CloudNotAvailable):
        return cloud.async_remote_ui_url(hass)
    return None


async def _versions(hass: HomeAssistant) -> dict[str, str]:
    """For the app to notice updates and incompatibilities, see docs/technical/development/releases.md."""
    return {
        "integration_version": await async_version(hass),
        "min_app_version": MIN_APP_VERSION,
        "ha_version": HA_VERSION,
    }


async def _as_api(request: web.Request, installation: Installation) -> dict[str, Any]:
    """The installation as the spec describes it; only its owner ever gets here."""
    registry = dr.async_get(request.app[KEY_HASS])
    data = (
        installation.as_api()
        | {"name": _manager(request).device_name(installation)}
        | await _versions(request.app[KEY_HASS])
    )
    user = request[KEY_HASS_USER]
    if user.name:
        data["user_name"] = user.name
    if picture := _user_picture(request.app[KEY_HASS], user.id):
        data["user_picture"] = picture
    if installation.companion_device_id and (companion := registry.async_get(installation.companion_device_id)):
        data["companion_device_name"] = display_name(companion)
    if remote_ui_url := _remote_ui_url(request.app[KEY_HASS], user):
        data["remote_ui_url"] = remote_ui_url
    return data


class InstallationsView(HomeAssistantView):
    url = f"{API_BASE}/installations"
    name = f"api:{DOMAIN}:installations"

    @api
    async def post(self, request: web.Request) -> web.Response:
        manager = _manager(request)
        body = await _body(request, REGISTRATION_SCHEMA)
        installation = manager.async_register(
            request[KEY_HASS_USER].id, **body, refresh_token_id=request[KEY_HASS_REFRESH_TOKEN_ID]
        )
        return self.json(await _as_api(request, installation), HTTPStatus.CREATED)


class InstallationView(HomeAssistantView):
    url = f"{API_BASE}/installations/{{installation_id}}"
    name = f"api:{DOMAIN}:installation"

    @api
    async def get(self, request: web.Request, installation_id: str) -> web.Response:
        installation = _manager(request).get_for_user(request[KEY_HASS_USER].id, installation_id)
        return self.json(await _as_api(request, installation))

    @api
    async def delete(self, request: web.Request, installation_id: str) -> web.Response:
        _manager(request).async_remove_for_user(request[KEY_HASS_USER].id, installation_id)
        return web.Response(status=HTTPStatus.NO_CONTENT)


class KeyView(HomeAssistantView):
    url = f"{API_BASE}/installations/{{installation_id}}/key"
    name = f"api:{DOMAIN}:key"

    @api
    async def get(self, request: web.Request, installation_id: str) -> web.Response:
        """Only the state, never key material, so stray envelopes can make the app check freely."""
        installation = _manager(request).get_for_user(request[KEY_HASS_USER].id, installation_id)
        kid = installation.key.kid if installation.key else None
        return self.json({"kid": kid, "renew": installation.renew_key or kid is None})

    @api
    async def post(self, request: web.Request, installation_id: str) -> web.Response:
        key = _manager(request).async_new_key(request[KEY_HASS_USER].id, installation_id)
        return self.json({"kid": key.kid, "key": b64encode(key.secret)}, HTTPStatus.CREATED)


class KeyConfirmView(HomeAssistantView):
    url = f"{API_BASE}/installations/{{installation_id}}/key/confirm"
    name = f"api:{DOMAIN}:key-confirm"

    @api
    async def post(self, request: web.Request, installation_id: str) -> web.Response:
        body = await _body(request, KEY_CONFIRM_SCHEMA)
        _manager(request).async_confirm_key(request[KEY_HASS_USER].id, installation_id, body["kid"])
        return web.Response(status=HTTPStatus.NO_CONTENT)


class PairingView(HomeAssistantView):
    url = f"{API_BASE}/installations/{{installation_id}}/pairing"
    name = f"api:{DOMAIN}:pairing"

    @api
    async def post(self, request: web.Request, installation_id: str) -> web.Response:
        await _manager(request).async_request_pairing(request[KEY_HASS_USER].id, installation_id)
        return web.Response(status=HTTPStatus.ACCEPTED)


class PairingConfirmView(HomeAssistantView):
    url = f"{API_BASE}/installations/{{installation_id}}/pairing/confirm"
    name = f"api:{DOMAIN}:pairing-confirm"

    @api
    async def post(self, request: web.Request, installation_id: str) -> web.Response:
        manager = _manager(request)
        body = await _body(request, PAIRING_CONFIRMATION_SCHEMA)
        installation = manager.async_confirm_pairing(request[KEY_HASS_USER].id, installation_id, body["code"])
        return self.json(await _as_api(request, installation))


class SelfTestView(HomeAssistantView):
    url = f"{API_BASE}/installations/{{installation_id}}/self-test"
    name = f"api:{DOMAIN}:self-test"

    @api
    async def post(self, request: web.Request, installation_id: str) -> web.Response:
        body = await _body(request, SELF_TEST_SCHEMA)
        _manager(request).async_report_self_test(
            request[KEY_HASS_USER].id,
            installation_id,
            body["app_version"],
            body["android_version"],
            body["sdk_int"],
            body["checks"],
            body.get("check_id"),
            body.get("check_age"),
        )
        return self.json(await _versions(request.app[KEY_HASS]))


class ReportView(HomeAssistantView):
    url = f"{API_BASE}/installations/{{installation_id}}/report"
    name = f"api:{DOMAIN}:report"

    @api
    async def get(self, request: web.Request, installation_id: str) -> web.Response:
        entries = _manager(request).report_for_user(request[KEY_HASS_USER].id, installation_id)
        return self.json({"entries": [e.as_dict() for e in entries]})


class CrashView(HomeAssistantView):
    url = f"{API_BASE}/installations/{{installation_id}}/crash"
    name = f"api:{DOMAIN}:crash"

    @api
    async def post(self, request: web.Request, installation_id: str) -> web.Response:
        body = await _body(request, CRASH_SCHEMA)
        _manager(request).async_report_crash(
            request[KEY_HASS_USER].id, installation_id, body["error"], body.get("trace")
        )
        return web.Response(status=HTTPStatus.NO_CONTENT)


class TestAlarmView(HomeAssistantView):
    url = f"{API_BASE}/installations/{{installation_id}}/test"
    name = f"api:{DOMAIN}:test-alarm"

    @api
    async def post(self, request: web.Request, installation_id: str) -> web.Response:
        body = await _body(request, TEST_ALARM_SCHEMA)
        alarm_id = await _data(request).alarms.async_test_from_app(
            request[KEY_HASS_USER].id, installation_id, body["title"], body.get("text"), body["delay"]
        )
        return self.json({"alarm_id": alarm_id}, status_code=HTTPStatus.ACCEPTED)


def _installation_query(request: web.Request) -> str:
    if not (installation_id := request.query.get("installation_id")):
        raise ApiError(HTTPStatus.BAD_REQUEST, "invalid_request", "installation_id is required.")
    return installation_id


def _alarm_as_api(request: web.Request, alarm: Alarm, installation_id: str) -> dict[str, Any]:
    """The alarm as the installation sees it."""
    alarms = _data(request).alarms
    data = alarm.content.as_dict() | {
        "ended": alarm.ended,
        "can_end": alarm.can_end,
        "acknowledged": Status.ACKNOWLEDGED in alarm.progress[installation_id],
        "acknowledged_by": alarms.acknowledged_by(alarm, installation_id),
        "acknowledged_on": alarms.acknowledged_on(alarm, installation_id),
        "acknowledged_elsewhere": alarms.acknowledged_elsewhere(alarm, installation_id),
    }
    if alarm.alarm_type_name:
        data["alarm_type_name"] = alarm.alarm_type_name
    if alarm.end_reason:
        data["end_reason"] = alarm.end_reason
    if alarm.ended_by:
        data["ended_by"] = alarm.ended_by
    return data


class AlarmsView(HomeAssistantView):
    url = f"{API_BASE}/alarms"
    name = f"api:{DOMAIN}:alarms"

    @api
    async def get(self, request: web.Request) -> web.Response:
        installation_id = _installation_query(request)
        active_only = request.query.get("active", "false").lower() == "true"
        alarms = _data(request).alarms.for_installation(
            request[KEY_HASS_USER].id, installation_id, active_only=active_only
        )
        return self.json({"alarms": [_alarm_as_api(request, a, installation_id) for a in alarms]})


class AlarmView(HomeAssistantView):
    url = f"{API_BASE}/alarms/{{alarm_id}}"
    name = f"api:{DOMAIN}:alarm"

    @api
    async def get(self, request: web.Request, alarm_id: str) -> web.Response:
        installation_id = _installation_query(request)
        alarm = _data(request).alarms.get_for_installation(request[KEY_HASS_USER].id, installation_id, alarm_id)
        return self.json(_alarm_as_api(request, alarm, installation_id))


class AlarmStatusView(HomeAssistantView):
    url = f"{API_BASE}/alarms/{{alarm_id}}/status"
    name = f"api:{DOMAIN}:alarm-status"

    @api
    async def post(self, request: web.Request, alarm_id: str) -> web.Response:
        body = await _body(request, STATUS_SCHEMA)
        if body["status"] in Status:
            _data(request).alarms.async_report(
                request[KEY_HASS_USER].id, body["installation_id"], alarm_id, Status(body["status"]), body["ts"]
            )
        return web.Response(status=HTTPStatus.NO_CONTENT)


class AlarmEndView(HomeAssistantView):
    url = f"{API_BASE}/alarms/{{alarm_id}}/end"
    name = f"api:{DOMAIN}:alarm-end"

    @api
    async def post(self, request: web.Request, alarm_id: str) -> web.Response:
        body = await _body(request, END_SCHEMA)
        await _data(request).alarms.async_end_from_app(request[KEY_HASS_USER].id, body["installation_id"], alarm_id)
        return web.Response(status=HTTPStatus.NO_CONTENT)


class SoundsView(HomeAssistantView):
    url = f"{API_BASE}/sounds"
    name = f"api:{DOMAIN}:sounds"

    @api
    async def get(self, request: web.Request) -> web.Response:
        # Only registered installations load sounds, like every other endpoint
        _manager(request).get_for_user(request[KEY_HASS_USER].id, _installation_query(request))
        return self.json({"sounds": [s.as_api() for s in _data(request).sounds]})


class SoundView(HomeAssistantView):
    url = f"{API_BASE}/sounds/{{sound_id}}"
    name = f"api:{DOMAIN}:sound"

    @api
    async def get(self, request: web.Request, sound_id: str) -> web.Response:
        _manager(request).get_for_user(request[KEY_HASS_USER].id, _installation_query(request))
        hass = request.app[KEY_HASS]
        # The ID must be a known sound before it becomes part of a path
        known = any(s.sound_id == sound_id for s in _data(request).sounds)
        if not known or (data := await hass.async_add_executor_job(read_sound, hass, sound_id)) is None:
            raise ApiError(HTTPStatus.NOT_FOUND, "not_found", "Unknown sound.")
        return web.Response(body=data, content_type="audio/ogg")
