"""Config flow: one Avertly entry; alarm types are its subentries, phones are added from the app."""

import re
from typing import Any

import probatio
from homeassistant.config_entries import (
    ConfigEntry,
    ConfigFlow,
    ConfigFlowResult,
    ConfigSubentryFlow,
    SubentryFlowResult,
)
from homeassistant.const import CONF_NAME
from homeassistant.core import callback
from homeassistant.data_entry_flow import section
from homeassistant.helpers.selector import (
    BooleanSelector,
    DeviceSelector,
    DeviceSelectorConfig,
    EntityFilterSelectorConfig,
    EntitySelector,
    EntitySelectorConfig,
    IconSelector,
    NumberSelector,
    NumberSelectorConfig,
    NumberSelectorMode,
    SelectSelector,
    SelectSelectorConfig,
    SelectSelectorMode,
    TextSelector,
    TextSelectorConfig,
)

from .const import (
    ATTR_ALL_PEOPLE,
    ATTR_AUTO_END_AFTER,
    ATTR_CAN_END,
    ATTR_COLOR,
    ATTR_END_WHEN_ACKNOWLEDGED,
    ATTR_ICON,
    ATTR_LEVEL,
    ATTR_PEOPLE,
    ATTR_PHONES,
    ATTR_RING_FOR,
    ATTR_SOUND,
    ATTR_TEXT,
    ATTR_TITLE,
    DOMAIN,
    ICON_PATTERN,
    MAX_RING_FOR,
    PERSON_DOMAIN,
    RINGING_LEVELS,
    SUBENTRY_ALARM_TYPE,
    SUBENTRY_PHONE,
    AlarmColor,
    BuiltInSound,
    EndWhen,
    Level,
)

MAX_AUTO_END = 24 * 60 * 60

# Phones are the Avertly devices with a test button; alarm types have a siren instead
PHONE_SELECTOR = DeviceSelector(
    DeviceSelectorConfig(
        integration=DOMAIN, entity=EntityFilterSelectorConfig(integration=DOMAIN, domain="button"), multiple=True
    )
)
PEOPLE_SELECTOR = EntitySelector(EntitySelectorConfig(domain=PERSON_DOMAIN, multiple=True))
LEVEL_SELECTOR = SelectSelector(SelectSelectorConfig(options=[*Level], translation_key=ATTR_LEVEL))
COLOR_SELECTOR = SelectSelector(
    SelectSelectorConfig(options=[*AlarmColor], translation_key=ATTR_COLOR, mode=SelectSelectorMode.DROPDOWN)
)
SOUND_SELECTOR = SelectSelector(
    SelectSelectorConfig(options=[*BuiltInSound], translation_key=ATTR_SOUND, mode=SelectSelectorMode.DROPDOWN)
)
RING_FOR_SELECTOR = NumberSelector(
    NumberSelectorConfig(min=0, max=MAX_RING_FOR, unit_of_measurement="s", mode=NumberSelectorMode.BOX)
)
END_WHEN_SELECTOR = SelectSelector(SelectSelectorConfig(options=[*EndWhen], translation_key=ATTR_END_WHEN_ACKNOWLEDGED))
AUTO_END_SELECTOR = NumberSelector(
    NumberSelectorConfig(min=1, max=MAX_AUTO_END, unit_of_measurement="s", mode=NumberSelectorMode.BOX)
)


# Sections of the alarm type form, in the order of avertly.trigger's; the stored data stays flat
SECTION_RECIPIENTS = "recipients"
SECTION_LOOK = "look"
SECTION_SOUND = "ringing"
SECTION_ENDING = "ending"
SECTIONS = {
    SECTION_RECIPIENTS: (ATTR_ALL_PEOPLE, ATTR_PEOPLE, ATTR_PHONES),
    SECTION_LOOK: (ATTR_ICON, ATTR_COLOR),
    SECTION_SOUND: (ATTR_SOUND, ATTR_RING_FOR),
    SECTION_ENDING: (ATTR_AUTO_END_AFTER, ATTR_END_WHEN_ACKNOWLEDGED, ATTR_CAN_END),
}


def _schema(defaults: dict[str, Any]) -> probatio.Schema:
    """The form, filled from flat data."""

    def default(key: str) -> dict[str, Any]:
        return {"default": defaults[key]} if key in defaults else {}

    def collapsed(name: str) -> bool:
        """Open where something differs from a new type, so a changed setting is not hidden."""
        return all(defaults.get(key) == NEW_TYPE_DEFAULTS.get(key) for key in SECTIONS[name])

    return probatio.Schema(
        {
            probatio.Required(CONF_NAME, **default(CONF_NAME)): TextSelector(),
            probatio.Required(ATTR_LEVEL, **default(ATTR_LEVEL)): LEVEL_SELECTOR,
            probatio.Optional(ATTR_TITLE, **default(ATTR_TITLE)): TextSelector(),
            probatio.Optional(ATTR_TEXT, **default(ATTR_TEXT)): TextSelector(TextSelectorConfig(multiline=True)),
            # Always open: who gets the alarm is part of every alarm type
            probatio.Required(SECTION_RECIPIENTS): section(
                probatio.Schema(
                    {
                        probatio.Required(ATTR_ALL_PEOPLE, **default(ATTR_ALL_PEOPLE)): BooleanSelector(),
                        probatio.Optional(ATTR_PEOPLE, **default(ATTR_PEOPLE)): PEOPLE_SELECTOR,
                        probatio.Optional(ATTR_PHONES, **default(ATTR_PHONES)): PHONE_SELECTOR,
                    }
                ),
                {"collapsed": False},
            ),
            probatio.Required(SECTION_LOOK): section(
                probatio.Schema(
                    {
                        probatio.Optional(ATTR_ICON, **default(ATTR_ICON)): IconSelector(),
                        probatio.Optional(ATTR_COLOR, **default(ATTR_COLOR)): COLOR_SELECTOR,
                    }
                ),
                {"collapsed": collapsed(SECTION_LOOK)},
            ),
            probatio.Required(SECTION_SOUND): section(
                probatio.Schema(
                    {
                        probatio.Optional(ATTR_SOUND, **default(ATTR_SOUND)): SOUND_SELECTOR,
                        probatio.Optional(ATTR_RING_FOR, **default(ATTR_RING_FOR)): RING_FOR_SELECTOR,
                    }
                ),
                {"collapsed": collapsed(SECTION_SOUND)},
            ),
            probatio.Required(SECTION_ENDING): section(
                probatio.Schema(
                    {
                        probatio.Optional(ATTR_AUTO_END_AFTER, **default(ATTR_AUTO_END_AFTER)): AUTO_END_SELECTOR,
                        probatio.Required(
                            ATTR_END_WHEN_ACKNOWLEDGED,
                            default=defaults.get(ATTR_END_WHEN_ACKNOWLEDGED, EndWhen.NEVER),
                        ): END_WHEN_SELECTOR,
                        probatio.Required(ATTR_CAN_END, **default(ATTR_CAN_END)): BooleanSelector(),
                    }
                ),
                {"collapsed": collapsed(SECTION_ENDING)},
            ),
        }
    )


def _flat(user_input: dict[str, Any]) -> dict[str, Any]:
    """The form's input without its sections."""
    flat = {k: v for k, v in user_input.items() if k not in SECTIONS}
    for name in SECTIONS:
        flat |= user_input.get(name, {})
    return flat


NEW_TYPE_DEFAULTS = {
    ATTR_LEVEL: Level.EMERGENCY,
    ATTR_ALL_PEOPLE: True,
    ATTR_END_WHEN_ACKNOWLEDGED: EndWhen.NEVER,
    ATTR_CAN_END: True,
}


def _validate(user_input: dict[str, Any]) -> tuple[str, dict[str, Any], dict[str, str]]:
    """Name, subentry data and errors; [user_input] is flat."""
    data = {k: v for k, v in user_input.items() if k != CONF_NAME and v not in (None, "", [])}
    for key in (ATTR_AUTO_END_AFTER, ATTR_RING_FOR):
        if key in data:
            data[key] = int(data[key])
    errors = {}
    if ATTR_ICON in data and not re.fullmatch(ICON_PATTERN, data[ATTR_ICON]):
        # Fields inside a section report under its name, as in HA's own flows
        errors[SECTION_LOOK] = "icon_not_mdi"
    if data[ATTR_LEVEL] not in RINGING_LEVELS and (ATTR_SOUND in data or ATTR_RING_FOR in data):
        errors[SECTION_SOUND] = "sound_not_for_info"
    if not data[ATTR_ALL_PEOPLE] and not data.get(ATTR_PEOPLE) and not data.get(ATTR_PHONES):
        errors["base"] = "no_recipients"
    return user_input[CONF_NAME].strip(), data, errors


class AvertlyConfigFlow(ConfigFlow, domain=DOMAIN):
    """A single entry; installations register through the API after signing in."""

    VERSION = 2

    @classmethod
    @callback
    def async_get_supported_subentry_types(cls, config_entry: ConfigEntry) -> dict[str, type[ConfigSubentryFlow]]:
        return {SUBENTRY_ALARM_TYPE: AlarmTypeFlow, SUBENTRY_PHONE: PhoneFlow}

    async def async_step_user(self, user_input: dict[str, Any] | None = None) -> ConfigFlowResult:
        if user_input is not None:
            return self.async_create_entry(title="Avertly", data={})
        return self.async_show_form(step_id="user")


class PhoneFlow(ConfigSubentryFlow):
    """Phones are added in the app, which signs in and pairs; the integration then creates the subentry."""

    async def async_step_user(self, user_input: dict[str, Any] | None = None) -> SubentryFlowResult:
        return self.async_abort(reason="add_in_app")


class AlarmTypeFlow(ConfigSubentryFlow):
    """Add or change an alarm type: a template with level, texts and recipients."""

    async def async_step_user(self, user_input: dict[str, Any] | None = None) -> SubentryFlowResult:
        errors: dict[str, str] = {}
        if user_input is not None:
            user_input = _flat(user_input)
            name, data, errors = _validate(user_input)
            if not errors:
                return self.async_create_entry(title=name, data=data)
        return self.async_show_form(step_id="user", data_schema=_schema(user_input or NEW_TYPE_DEFAULTS), errors=errors)

    async def async_step_reconfigure(self, user_input: dict[str, Any] | None = None) -> SubentryFlowResult:
        subentry = self._get_reconfigure_subentry()
        errors: dict[str, str] = {}
        if user_input is not None:
            user_input = _flat(user_input)
            name, data, errors = _validate(user_input)
            if not errors:
                # The entry's update listener reloads it, so the siren follows the change
                return self.async_update_and_abort(self._get_entry(), subentry, title=name, data=data)
        return self.async_show_form(
            step_id="reconfigure",
            data_schema=_schema(user_input or {CONF_NAME: subentry.title, **subentry.data}),
            errors=errors,
        )
