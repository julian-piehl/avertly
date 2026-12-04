"""Config flow: one entry per target phone (prototype, see docs/technical/integration.md)."""

from typing import Any

import voluptuous as vol
from homeassistant.config_entries import ConfigEntry, ConfigFlow, ConfigFlowResult, OptionsFlow
from homeassistant.core import callback
from homeassistant.helpers import device_registry as dr
from homeassistant.helpers.selector import BooleanSelector, DeviceSelector, DeviceSelectorConfig

from .const import COMPANION_DOMAIN, CONF_DEVICE_ID, CONF_KEY, CONF_KID, DOMAIN
from .crypto import Key, b64decode, b64encode

CONF_COPIED = "copied"
KEY_STEP_SCHEMA = vol.Schema({vol.Required(CONF_COPIED, default=False): BooleanSelector()})


class AvertlyConfigFlow(ConfigFlow, domain=DOMAIN):
    """Pick the Companion device, then show the generated key."""

    VERSION = 1

    def __init__(self) -> None:
        self._device_id = ""
        self._key = Key.generate()

    @staticmethod
    @callback
    def async_get_options_flow(config_entry: ConfigEntry) -> OptionsFlow:
        return AvertlyOptionsFlow()

    async def async_step_user(self, user_input: dict[str, Any] | None = None) -> ConfigFlowResult:
        if user_input is not None:
            self._device_id = user_input[CONF_DEVICE_ID]
            await self.async_set_unique_id(self._device_id)
            self._abort_if_unique_id_configured()
            return await self.async_step_key()
        return self.async_show_form(
            step_id="user",
            data_schema=vol.Schema(
                {vol.Required(CONF_DEVICE_ID): DeviceSelector(DeviceSelectorConfig(integration=COMPANION_DOMAIN))}
            ),
        )

    async def async_step_key(self, user_input: dict[str, Any] | None = None) -> ConfigFlowResult:
        errors = {}
        if user_input is not None:
            if user_input[CONF_COPIED]:
                device = dr.async_get(self.hass).async_get(self._device_id)
                title = (device.name_by_user or device.name) if device else None
                return self.async_create_entry(
                    title=title or self._device_id,
                    data={
                        CONF_DEVICE_ID: self._device_id,
                        CONF_KID: self._key.kid,
                        CONF_KEY: b64encode(self._key.secret),
                    },
                )
            errors[CONF_COPIED] = "not_copied"
        return self.async_show_form(
            step_id="key",
            data_schema=KEY_STEP_SCHEMA,
            description_placeholders={"key": self._key.export()},
            errors=errors,
        )


class AvertlyOptionsFlow(OptionsFlow):
    """Show the key again."""

    async def async_step_init(self, user_input: dict[str, Any] | None = None) -> ConfigFlowResult:
        if user_input is not None:
            return self.async_create_entry(data={})
        key = Key(self.config_entry.data[CONF_KID], b64decode(self.config_entry.data[CONF_KEY]))
        return self.async_show_form(step_id="init", description_placeholders={"key": key.export()})
