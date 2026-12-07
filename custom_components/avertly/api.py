"""HTTP API under /api/avertly, written after spec/openapi.yaml."""

import functools
import json
from collections.abc import Awaitable, Callable
from http import HTTPStatus
from typing import Any

import probatio
from aiohttp import web
from homeassistant.components.http import KEY_HASS, KEY_HASS_USER, HomeAssistantView
from homeassistant.core import HomeAssistant

from .const import API_BASE, APP_CALLBACK, DOMAIN
from .crypto import b64encode
from .installations import ApiError, InstallationManager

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


class InstallationsView(HomeAssistantView):
    url = f"{API_BASE}/installations"
    name = f"api:{DOMAIN}:installations"

    @api
    async def post(self, request: web.Request) -> web.Response:
        manager = _manager(request)
        body = await _body(request, REGISTRATION_SCHEMA)
        installation = manager.async_register(request[KEY_HASS_USER].id, **body)
        return self.json(installation.as_api(), HTTPStatus.CREATED)


class InstallationView(HomeAssistantView):
    url = f"{API_BASE}/installations/{{installation_id}}"
    name = f"api:{DOMAIN}:installation"

    @api
    async def get(self, request: web.Request, installation_id: str) -> web.Response:
        installation = _manager(request).get_for_user(request[KEY_HASS_USER].id, installation_id)
        return self.json(installation.as_api())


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
        return self.json(installation.as_api())
