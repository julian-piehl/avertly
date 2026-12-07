"""Config flow: one Avertly entry; phones are added from the app."""

from typing import Any

from homeassistant.config_entries import ConfigFlow, ConfigFlowResult

from .const import DOMAIN


class AvertlyConfigFlow(ConfigFlow, domain=DOMAIN):
    """A single entry; installations register through the API after signing in."""

    VERSION = 2

    async def async_step_user(self, user_input: dict[str, Any] | None = None) -> ConfigFlowResult:
        if user_input is not None:
            return self.async_create_entry(title="Avertly", data={})
        return self.async_show_form(step_id="user")
