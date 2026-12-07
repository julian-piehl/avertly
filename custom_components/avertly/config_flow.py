"""Config flow: one Avertly entry; options add installations manually until login works."""

from typing import Any

import probatio
from homeassistant.config_entries import ConfigEntry, ConfigFlow, ConfigFlowResult, OptionsFlow
from homeassistant.core import callback
from homeassistant.helpers import device_registry as dr
from homeassistant.helpers.selector import BooleanSelector, DeviceSelector, DeviceSelectorConfig

from .const import COMPANION_DOMAIN, DOMAIN
from .crypto import Key

CONF_DEVICE_ID = "device_id"
CONF_COPIED = "copied"
KEY_STEP_SCHEMA = probatio.Schema({probatio.Required(CONF_COPIED, default=False): BooleanSelector()})


class AvertlyConfigFlow(ConfigFlow, domain=DOMAIN):
    """A single entry; installations come from the app or the options."""

    VERSION = 2

    @staticmethod
    @callback
    def async_get_options_flow(config_entry: ConfigEntry) -> OptionsFlow:
        return AvertlyOptionsFlow()

    async def async_step_user(self, user_input: dict[str, Any] | None = None) -> ConfigFlowResult:
        if user_input is not None:
            return self.async_create_entry(title="Avertly", data={})
        return self.async_show_form(step_id="user")


class AvertlyOptionsFlow(OptionsFlow):
    """Manual installation: pick the Companion device, paste the shown key into the app.

    The bridge for the prototype app until login and pairing work (phase 3). For a device that
    already has a manual installation it shows that key again.
    """

    def __init__(self) -> None:
        self._device: dr.DeviceEntry | None = None
        self._key: Key | None = None

    async def async_step_init(self, user_input: dict[str, Any] | None = None) -> ConfigFlowResult:
        if user_input is not None:
            self._device = dr.async_get(self.hass).async_get(user_input[CONF_DEVICE_ID])
            existing = self.config_entry.runtime_data.by_companion_device(user_input[CONF_DEVICE_ID])
            self._key = existing.key if existing is not None and existing.manual else Key.generate()
            return await self.async_step_key()
        return self.async_show_form(
            step_id="init",
            data_schema=probatio.Schema(
                {probatio.Required(CONF_DEVICE_ID): DeviceSelector(DeviceSelectorConfig(integration=COMPANION_DOMAIN))}
            ),
        )

    async def async_step_key(self, user_input: dict[str, Any] | None = None) -> ConfigFlowResult:
        assert self._device is not None and self._key is not None
        errors = {}
        if user_input is not None:
            if user_input[CONF_COPIED]:
                manager = self.config_entry.runtime_data
                existing = manager.by_companion_device(self._device.id)
                if existing is None or existing.key != self._key:
                    name = self._device.name_by_user or self._device.name or ""
                    manager.async_add_manual(self._device.id, name, self._key)
                return self.async_create_entry(data={})
            errors[CONF_COPIED] = "not_copied"
        return self.async_show_form(
            step_id="key",
            data_schema=KEY_STEP_SCHEMA,
            description_placeholders={"key": self._key.export()},
            errors=errors,
        )
