"""Config flow: one Avertly entry; alarm types are its subentries, devices are added from the app."""

import re
from functools import partial
from typing import Any

import probatio
from homeassistant.config_entries import (
    ConfigEntry,
    ConfigFlow,
    ConfigFlowResult,
    ConfigSubentryFlow,
    OptionsFlow,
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
    FileSelector,
    FileSelectorConfig,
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

from .alarm_types import alarm_types
from .alarms import Recipients
from .const import (
    ATTR_ALL_DEVICES,
    ATTR_AUTO_END_AFTER,
    ATTR_CAN_END,
    ATTR_COLOR,
    ATTR_DEVICES,
    ATTR_END_WHEN_ACKNOWLEDGED,
    ATTR_ICON,
    ATTR_LEVEL,
    ATTR_PEOPLE,
    ATTR_RING_FOR,
    ATTR_SOUND,
    ATTR_TEXT,
    ATTR_TITLE,
    DOMAIN,
    ICON_PATTERN,
    MAX_RING_FOR,
    MAX_TEXT_LENGTH,
    MAX_TITLE_LENGTH,
    PERSON_DOMAIN,
    RINGING_LEVELS,
    SUBENTRY_ALARM_TYPE,
    SUBENTRY_DEVICE,
    AlarmColor,
    EndWhen,
    Level,
)
from .messages import new_id
from .sounds import (
    MAX_SOUNDS,
    OPTION_SOUNDS,
    Sound,
    SoundError,
    encoder,
    new_sound,
    read_upload,
    sound_options,
    sounds,
    store_sound,
)

MAX_AUTO_END = 24 * 60 * 60

# Devices are the Avertly devices with a test button; alarm types have a siren instead
DEVICE_SELECTOR = DeviceSelector(
    DeviceSelectorConfig(
        integration=DOMAIN, entity=EntityFilterSelectorConfig(integration=DOMAIN, domain="button"), multiple=True
    )
)
PEOPLE_SELECTOR = EntitySelector(EntitySelectorConfig(domain=PERSON_DOMAIN, multiple=True))
LEVEL_SELECTOR = SelectSelector(SelectSelectorConfig(options=[*Level], translation_key=ATTR_LEVEL))
COLOR_SELECTOR = SelectSelector(
    SelectSelectorConfig(options=[*AlarmColor], translation_key=ATTR_COLOR, mode=SelectSelectorMode.DROPDOWN)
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
    SECTION_RECIPIENTS: (ATTR_ALL_DEVICES, ATTR_PEOPLE, ATTR_DEVICES),
    SECTION_LOOK: (ATTR_ICON, ATTR_COLOR),
    SECTION_SOUND: (ATTR_SOUND, ATTR_RING_FOR),
    SECTION_ENDING: (ATTR_AUTO_END_AFTER, ATTR_END_WHEN_ACKNOWLEDGED, ATTR_CAN_END),
}


def _sound_selector(own: list[Sound]) -> SelectSelector:
    return SelectSelector(
        SelectSelectorConfig(
            options=sound_options(own),  # type: ignore[typeddict-item]
            translation_key=ATTR_SOUND,
            mode=SelectSelectorMode.DROPDOWN,
        )
    )


def _schema(defaults: dict[str, Any], own: list[Sound]) -> probatio.Schema:
    """The form, filled from flat data."""

    def default(key: str) -> dict[str, Any]:
        return {"default": defaults[key]} if key in defaults else {}

    def suggested(key: str) -> dict[str, Any]:
        """Only fills the field: the form leaves out an emptied one, which a default would refill."""
        return {"description": {"suggested_value": defaults[key]}} if key in defaults else {}

    def collapsed(name: str) -> bool:
        """Open where something differs from a new type, so a changed setting is not hidden."""
        return all(defaults.get(key) == NEW_TYPE_DEFAULTS.get(key) for key in SECTIONS[name])

    return probatio.Schema(
        {
            probatio.Required(CONF_NAME, **default(CONF_NAME)): TextSelector(),
            probatio.Required(ATTR_LEVEL, **default(ATTR_LEVEL)): LEVEL_SELECTOR,
            probatio.Optional(ATTR_TITLE, **suggested(ATTR_TITLE)): TextSelector(),
            probatio.Optional(ATTR_TEXT, **suggested(ATTR_TEXT)): TextSelector(TextSelectorConfig(multiline=True)),
            # Always open: who gets the alarm is part of every alarm type
            probatio.Required(SECTION_RECIPIENTS): section(
                probatio.Schema(
                    {
                        probatio.Required(ATTR_ALL_DEVICES, **default(ATTR_ALL_DEVICES)): BooleanSelector(),
                        probatio.Optional(ATTR_PEOPLE, **suggested(ATTR_PEOPLE)): PEOPLE_SELECTOR,
                        probatio.Optional(ATTR_DEVICES, **suggested(ATTR_DEVICES)): DEVICE_SELECTOR,
                    }
                ),
                {"collapsed": False},
            ),
            probatio.Required(SECTION_LOOK): section(
                probatio.Schema(
                    {
                        probatio.Optional(ATTR_ICON, **suggested(ATTR_ICON)): IconSelector(),
                        probatio.Optional(ATTR_COLOR, **suggested(ATTR_COLOR)): COLOR_SELECTOR,
                    }
                ),
                {"collapsed": collapsed(SECTION_LOOK)},
            ),
            probatio.Required(SECTION_SOUND): section(
                probatio.Schema(
                    {
                        probatio.Optional(ATTR_SOUND, **suggested(ATTR_SOUND)): _sound_selector(own),
                        probatio.Optional(ATTR_RING_FOR, **suggested(ATTR_RING_FOR)): RING_FOR_SELECTOR,
                    }
                ),
                {"collapsed": collapsed(SECTION_SOUND)},
            ),
            probatio.Required(SECTION_ENDING): section(
                probatio.Schema(
                    {
                        probatio.Optional(ATTR_AUTO_END_AFTER, **suggested(ATTR_AUTO_END_AFTER)): AUTO_END_SELECTOR,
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
    ATTR_ALL_DEVICES: True,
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
    for key, limit in ((ATTR_TITLE, MAX_TITLE_LENGTH), (ATTR_TEXT, MAX_TEXT_LENGTH)):
        if len(data.get(key, "")) > limit:
            errors[key] = f"{key}_too_long"
    if Recipients.from_data(data).ambiguous:
        errors[SECTION_RECIPIENTS] = "all_devices_or_selection"
    elif not data[ATTR_ALL_DEVICES] and not data.get(ATTR_PEOPLE) and not data.get(ATTR_DEVICES):
        errors["base"] = "no_recipients"
    return user_input[CONF_NAME].strip(), data, errors


class AvertlyConfigFlow(ConfigFlow, domain=DOMAIN):
    """A single entry; installations register through the API after signing in."""

    VERSION = 2
    # 2: recipients and sounds name devices, not devices (all_devices, devices, device_alarm, device_ringtone)
    MINOR_VERSION = 2

    @classmethod
    @callback
    def async_get_supported_subentry_types(cls, config_entry: ConfigEntry) -> dict[str, type[ConfigSubentryFlow]]:
        return {SUBENTRY_ALARM_TYPE: AlarmTypeFlow, SUBENTRY_DEVICE: DeviceFlow}

    @staticmethod
    @callback
    def async_get_options_flow(config_entry: ConfigEntry) -> OptionsFlow:
        return AvertlyOptionsFlow()

    async def async_step_user(self, user_input: dict[str, Any] | None = None) -> ConfigFlowResult:
        if user_input is not None:
            return self.async_create_entry(title="Avertly", data={})
        return self.async_show_form(step_id="user")


class DeviceFlow(ConfigSubentryFlow):
    """Devices are added in the app, which signs in and pairs; the integration then creates the subentry."""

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
        return self.async_show_form(
            step_id="user",
            data_schema=_schema(user_input or NEW_TYPE_DEFAULTS, sounds(self._get_entry())),
            errors=errors,
        )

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
            data_schema=_schema(user_input or {CONF_NAME: subentry.title, **subentry.data}, sounds(self._get_entry())),
            errors=errors,
        )


ATTR_FILE = "file"
ATTR_REMOVE = "remove"
# Menu entries sound_0 … sound_19, labelled through placeholders: the frontend translates only
# entries it knows by key, and the sounds are known only at runtime
SOUND_SLOT = "sound_"
# Browsers offer audio files first; the integration still checks every file's signature
FILE_SELECTOR = FileSelector(FileSelectorConfig(accept="audio/*"))


class AvertlyOptionsFlow(OptionsFlow):
    """Configure: what Avertly offers to change, so far own sounds.

    See docs/technical/system/sounds.md#in-the-integration.
    """

    # Sound IDs in the order of the last Sounds menu, so a menu entry finds its sound
    _listed: tuple[str, ...] = ()
    _editing: str | None = None

    def __getattr__(self, name: str) -> Any:
        """`async_step_sound_<n>`: the n-th sound of the Sounds menu, all edited by one step."""
        slot = name.removeprefix(f"async_step_{SOUND_SLOT}")
        if slot != name and slot.isdigit() and int(slot) < len(self._listed):
            return partial(self.async_step_edit_sound, sound_id=self._listed[int(slot)])
        raise AttributeError(name)

    async def async_step_init(self, user_input: dict[str, Any] | None = None) -> ConfigFlowResult:
        return self.async_show_menu(step_id="init", menu_options=["sounds"])

    async def async_step_sounds(self, user_input: dict[str, Any] | None = None) -> ConfigFlowResult:
        """Own sounds by name, see docs/technical/system/sounds.md; `init` goes back."""
        own = sorted(sounds(self.config_entry), key=lambda s: s.name.casefold())
        self._listed = tuple(s.sound_id for s in own)
        slots = [f"{SOUND_SLOT}{n}" for n in range(len(own))]
        return self.async_show_menu(
            step_id="sounds",
            menu_options=["add_sound", *slots, "init"],
            description_placeholders={slot: s.name for slot, s in zip(slots, own, strict=True)},
        )

    def _saved(self, own: list[Sound]) -> ConfigFlowResult:
        """Options as a whole; the update listener sets up sirens and actions again."""
        return self.async_create_entry(data={**self.config_entry.options, OPTION_SOUNDS: [s.as_option() for s in own]})

    def _name_error(self, name: str, own: list[Sound]) -> str | None:
        if not name:
            return "name_missing"
        if any(s.name.casefold() == name.casefold() for s in own):
            return "name_taken"
        return None

    async def async_step_add_sound(self, user_input: dict[str, Any] | None = None) -> ConfigFlowResult:
        own = sounds(self.config_entry)
        errors: dict[str, str] = {}
        if len(own) >= MAX_SOUNDS:
            return self.async_abort(reason="too_many_sounds", description_placeholders={"max": str(MAX_SOUNDS)})
        if user_input is not None:
            name = user_input[CONF_NAME].strip()
            if error := self._name_error(name, own):
                errors[CONF_NAME] = error
            else:
                try:
                    upload = await self.hass.async_add_executor_job(read_upload, self.hass, user_input[ATTR_FILE])
                    encoded = await encoder(self.hass).async_encode(upload)
                except SoundError as err:
                    errors[ATTR_FILE] = err.code
                else:
                    added = new_sound(new_id(), name, encoded)
                    await self.hass.async_add_executor_job(store_sound, self.hass, added.sound_id, encoded)
                    return self._saved([*own, added])
        return self.async_show_form(
            step_id="add_sound",
            data_schema=self.add_suggested_values_to_schema(
                probatio.Schema(
                    {probatio.Required(CONF_NAME): TextSelector(), probatio.Required(ATTR_FILE): FILE_SELECTOR}
                ),
                {CONF_NAME: user_input[CONF_NAME]} if user_input else {},
            ),
            errors=errors,
        )

    async def async_step_edit_sound(
        self, user_input: dict[str, Any] | None = None, *, sound_id: str | None = None
    ) -> ConfigFlowResult:
        """Rename or remove one sound; entered from its entry in the Sounds menu."""
        if sound_id is not None:
            self._editing = sound_id
        own = sounds(self.config_entry)
        if (edited := next((s for s in own if s.sound_id == self._editing), None)) is None:
            return self.async_abort(reason="sound_gone")
        errors: dict[str, str] = {}
        placeholders = {"sound": edited.name}
        if user_input is not None:
            if user_input.get(ATTR_REMOVE):
                if users := [t.name for t in alarm_types(self.config_entry) if t.sound == edited.value]:
                    # An alarm type would play the default without anyone having chosen it
                    errors["base"] = "sound_in_use"
                    placeholders["alarm_types"] = ", ".join(sorted(users))
                else:
                    # The file goes when the entry is set up again, so a failed save loses nothing
                    return self._saved([s for s in own if s.sound_id != edited.sound_id])
            else:
                name = user_input[CONF_NAME].strip()
                others = [s for s in own if s.sound_id != edited.sound_id]
                if error := self._name_error(name, others):
                    errors[CONF_NAME] = error
                else:
                    return self._saved([Sound(**{**s.as_option(), "name": name}) if s is edited else s for s in own])
        return self.async_show_form(
            step_id="edit_sound",
            data_schema=self.add_suggested_values_to_schema(
                probatio.Schema(
                    {
                        probatio.Required(CONF_NAME): TextSelector(),
                        probatio.Optional(ATTR_REMOVE, default=False): BooleanSelector(),
                    }
                ),
                user_input or {CONF_NAME: edited.name},
            ),
            errors=errors,
            description_placeholders=placeholders,
        )
