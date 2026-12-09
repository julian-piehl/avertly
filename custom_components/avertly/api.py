"""HTTP API under /api/avertly, written after spec/openapi.yaml."""

import functools
import json
from collections.abc import Awaitable, Callable
from http import HTTPStatus
from typing import Any
from urllib.parse import urlsplit

import probatio
from aiohttp import web
from homeassistant.components.http import KEY_HASS, KEY_HASS_REFRESH_TOKEN_ID, KEY_HASS_USER, HomeAssistantView
from homeassistant.const import ATTR_ENTITY_PICTURE
from homeassistant.core import HomeAssistant
from homeassistant.helpers import device_registry as dr

from .alarms import Alarm
from .const import API_BASE, APP_CALLBACK, DOMAIN, PERSON_DOMAIN, PERSON_USER_ID, TEST_ALARM_MAX_DELAY, Status
from .crypto import b64encode
from .installations import ApiError, Installation, InstallationManager
from .runtime import AvertlyData

CLIENT_PAGE = """<!DOCTYPE html>
<html><head><meta charset="utf-8"><title>Avertly</title>
<link rel="redirect_uri" href="auth-callback"></head>
<body>Avertly app login for Home Assistant.</body></html>
"""

REGISTRATION_SCHEMA = probatio.Schema(
    {
        probatio.Required("name"): probatio.All(str, probatio.Length(min=1, max=64)),
        probatio.Required("app_version"): str,
        probatio.Required("device_model"): str,
        probatio.Required("android_version"): probatio.All(str, probatio.Length(min=1, max=16)),
        probatio.Required("sdk_int"): probatio.All(int, probatio.Range(min=26)),
    },
    extra=probatio.REMOVE_EXTRA,
)
PAIRING_CONFIRMATION_SCHEMA = probatio.Schema({probatio.Required("code"): str}, extra=probatio.REMOVE_EXTRA)
KEY_CONFIRM_SCHEMA = probatio.Schema(
    {probatio.Required("kid"): probatio.All(str, probatio.Match(r"^[A-Za-z0-9_-]{11}\Z"))},
    extra=probatio.REMOVE_EXTRA,
)
STATUS_SCHEMA = probatio.Schema(
    {
        probatio.Required("installation_id"): str,
        probatio.Required("status"): probatio.Coerce(Status),
        probatio.Required("ts"): int,
    },
    extra=probatio.REMOVE_EXTRA,
)
SELF_TEST_SCHEMA = probatio.Schema(
    {
        probatio.Required("ts"): int,
        probatio.Required("app_version"): probatio.All(str, probatio.Length(min=1, max=32)),
        probatio.Required("android_version"): probatio.All(str, probatio.Length(min=1, max=16)),
        probatio.Required("sdk_int"): probatio.All(int, probatio.Range(min=26)),
        probatio.Required("checks"): probatio.All(
            [
                probatio.Schema(
                    {
                        probatio.Required("name"): probatio.All(
                            str, probatio.Length(min=1, max=32), probatio.Match(r"^[a-z0-9_]+$")
                        ),
                        probatio.Required("ok"): bool,
                    },
                    extra=probatio.REMOVE_EXTRA,
                )
            ],
            probatio.Length(max=20),
        ),
    },
    extra=probatio.REMOVE_EXTRA,
)
END_SCHEMA = probatio.Schema({probatio.Required("installation_id"): str}, extra=probatio.REMOVE_EXTRA)


def async_register_views(hass: HomeAssistant) -> None:
    for view in (
        ClientView,
        AuthCallbackView,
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
    ):
        hass.http.register_view(view())


def _error(err: ApiError) -> web.Response:
    headers = {"Retry-After": str(err.retry_after)} if err.retry_after else None
    return web.json_response({"error": err.code, "message": err.message}, status=err.status, headers=headers)


def _data(request: web.Request) -> AvertlyData:
    """Views are registered once; the config entry may be missing or not loaded."""
    entries = request.app[KEY_HASS].config_entries.async_loaded_entries(DOMAIN)
    if not entries:
        raise ApiError(HTTPStatus.SERVICE_UNAVAILABLE, "not_ready", "Avertly is not set up.")
    return entries[0].runtime_data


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
        try:
            _require_app_login(args[1])  # type: ignore[arg-type]
            return await handler(*args, **kwargs)
        except ApiError as err:
            return _error(err)

    return wrapper


CLIENT_PATH = f"{API_BASE}/client"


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

    async def get(self, request: web.Request) -> web.Response:
        return web.Response(status=HTTPStatus.FOUND, headers={"Location": f"{APP_CALLBACK}?{request.query_string}"})


def _user_picture(hass: HomeAssistant, user_id: str) -> str | None:
    """The picture of the person linked to the user; read on every request, so changes show up."""
    for state in hass.states.async_all(PERSON_DOMAIN):
        if state.attributes.get(PERSON_USER_ID) == user_id:
            picture = state.attributes.get(ATTR_ENTITY_PICTURE)
            # Only HA's own paths: the app sends its token along
            return picture if isinstance(picture, str) and picture.startswith("/api/") else None
    return None


def _as_api(request: web.Request, installation: Installation) -> dict[str, Any]:
    """The installation as the spec describes it; only its owner ever gets here."""
    registry = dr.async_get(request.app[KEY_HASS])
    data = installation.as_api() | {"name": _manager(request).device_name(installation)}
    user = request[KEY_HASS_USER]
    if user.name:
        data["user_name"] = user.name
    if picture := _user_picture(request.app[KEY_HASS], user.id):
        data["user_picture"] = picture
    if installation.companion_device_id and (companion := registry.async_get(installation.companion_device_id)):
        data["companion_device_name"] = companion.name_by_user or companion.name
    return data


class InstallationsView(HomeAssistantView):
    url = f"{API_BASE}/installations"
    name = f"api:{DOMAIN}:installations"

    @api
    async def post(self, request: web.Request) -> web.Response:
        manager = _manager(request)
        body = await _body(request, REGISTRATION_SCHEMA)
        installation = manager.async_register(request[KEY_HASS_USER].id, **body)
        return self.json(_as_api(request, installation), HTTPStatus.CREATED)


class InstallationView(HomeAssistantView):
    url = f"{API_BASE}/installations/{{installation_id}}"
    name = f"api:{DOMAIN}:installation"

    @api
    async def get(self, request: web.Request, installation_id: str) -> web.Response:
        installation = _manager(request).get_for_user(request[KEY_HASS_USER].id, installation_id)
        return self.json(_as_api(request, installation))


class KeyView(HomeAssistantView):
    url = f"{API_BASE}/installations/{{installation_id}}/key"
    name = f"api:{DOMAIN}:key"

    @api
    async def get(self, request: web.Request, installation_id: str) -> web.Response:
        installation = _manager(request).get_for_user(request[KEY_HASS_USER].id, installation_id)
        keys = {"current": installation.key, "pending": installation.pending_key}
        return self.json({name: {"kid": k.kid, "key": b64encode(k.secret)} for name, k in keys.items() if k})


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
        return self.json(_as_api(request, installation))


TEST_ALARM_SCHEMA = probatio.Schema(
    {
        probatio.Required("title"): probatio.All(str, probatio.Length(min=1, max=100)),
        probatio.Optional("text"): probatio.All(str, probatio.Length(max=500)),
        probatio.Optional("delay", default=0): probatio.All(int, probatio.Range(min=0, max=TEST_ALARM_MAX_DELAY)),
    }
)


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
        _data(request).alarms.async_report(
            request[KEY_HASS_USER].id, body["installation_id"], alarm_id, body["status"], body["ts"]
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
