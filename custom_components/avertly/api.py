"""HTTP API under /api/avertly, written after spec/openapi.yaml."""

import functools
import json
from collections.abc import Awaitable, Callable
from http import HTTPStatus
from typing import Any

import probatio
from aiohttp import web
from homeassistant.components.http import KEY_HASS, KEY_HASS_USER, HomeAssistantView
from homeassistant.const import ATTR_ENTITY_PICTURE
from homeassistant.core import HomeAssistant
from homeassistant.helpers import device_registry as dr

from .const import API_BASE, APP_CALLBACK, DOMAIN, PERSON_DOMAIN, PERSON_USER_ID
from .crypto import b64encode
from .installations import ApiError, Installation, InstallationManager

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


def async_register_views(hass: HomeAssistant) -> None:
    for view in (
        ClientView,
        AuthCallbackView,
        InstallationsView,
        InstallationView,
        KeyView,
        PairingView,
        PairingConfirmView,
    ):
        hass.http.register_view(view())


def _error(err: ApiError) -> web.Response:
    headers = {"Retry-After": str(err.retry_after)} if err.retry_after else None
    return web.json_response({"error": err.code, "message": err.message}, status=err.status, headers=headers)


def _manager(request: web.Request) -> InstallationManager:
    """Views are registered once; the config entry may be missing or not loaded."""
    entries = request.app[KEY_HASS].config_entries.async_loaded_entries(DOMAIN)
    if not entries:
        raise ApiError(HTTPStatus.SERVICE_UNAVAILABLE, "not_ready", "Avertly is not set up.")
    return entries[0].runtime_data


async def _body(request: web.Request, schema: probatio.Schema) -> dict[str, Any]:
    try:
        return schema(await request.json())
    except (json.JSONDecodeError, probatio.Invalid) as err:
        raise ApiError(HTTPStatus.BAD_REQUEST, "invalid_request", str(err)) from None


def api[**P](handler: Callable[P, Awaitable[web.Response]]) -> Callable[P, Awaitable[web.Response]]:
    """Turns ApiError into the shared error body."""

    @functools.wraps(handler)
    async def wrapper(*args: P.args, **kwargs: P.kwargs) -> web.Response:
        try:
            return await handler(*args, **kwargs)
        except ApiError as err:
            return _error(err)

    return wrapper


class ClientView(HomeAssistantView):
    url = f"{API_BASE}/client"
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
    data = installation.as_api()
    # The device's current name in HA, which follows the Companion device or was set by the user
    if device := registry.async_get_device_by_identifier(
        (DOMAIN, installation.installation_id), _manager(request).entry.entry_id
    ):
        data["name"] = device.name_by_user or device.name or installation.name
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
        key = _manager(request).get_for_user(request[KEY_HASS_USER].id, installation_id).key
        return self.json({"current": {"kid": key.kid, "key": b64encode(key.secret)}})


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
