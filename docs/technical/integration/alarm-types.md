# Alarm types

How alarm types are stored, edited and shown in Home Assistant, and how their siren behaves. An alarm type is a template for a recurring situation; `avertly.trigger` can also send an alarm without one. Its fields for users: [Alarm types](../../user/setup/alarm-types.md).

## Subentry

- **One subentry "Alarm type" each,** added and changed in HA's UI (`user` and `reconfigure` steps). The stored data stays flat.
- **Fields:** name, level, title (defaults to the name), text, icon (`mdi:` only) and color ([look](../system/alarms.md#look)), sound and ring time ([sounds](../system/sounds.md#choosing-a-sound)), recipients, auto end, end when acknowledged (never, first, all) and whether anyone may end it for everyone ([acknowledge and end](../system/alarms.md#acknowledge-and-end)).
- **Sound and ring time are refused for `info`** ([sounds](../system/sounds.md#choosing-a-sound)).
- **Changes reload the entry** through an update listener. Active alarms are stored, so nothing is lost.
- **Overridden per alarm:** an alarm of a type with another title, text or recipients from `avertly.trigger` stays an alarm of that type ([actions](automations.md#actions)).

## Form

- **Order:** name, level, title and text on top, then sections in the order of `avertly.trigger`: recipients (always open), look, sound (`ringing`) and ending.
- **Sections open by themselves** where a setting differs from a new type's, so nothing changed hides in a closed section.
- **Stored values are suggestions, not defaults:** the form leaves an emptied optional field out, and a default would bring the old value back.
- **"End when acknowledged" defaults to never:** acknowledged means someone is on it, not that the cause is gone. A doorbell, which is done once someone answers, sets it.

## Device

- **A service device per alarm type,** so its siren and sensors have a device. HA doesn't require one per subentry, but a device belongs to at most one subentry, and a child device must share its parent's subentry, so child devices can't group the types.
- **Told apart from devices with the app:** named after the type, manufacturer Avertly, model "Alarm type" (in English, like the models of HA's own integrations), software version the integration version, serial number the alarm type ID that events carry as `alarm_type`. Devices with the app carry the real device's manufacturer and model instead.

## Siren

The siren is the alarm type in HA's own terms: dashboards, voice assistants and other integrations can trigger and end it without knowing Avertly.

- **Turning on** triggers the alarm type as configured. `duration` becomes `auto_end_after`; `tone` picks the sound for this alarm, a built-in sound by key or English name (HA can't translate tones) or an own sound by name or `own:<id>`, only for `emergency` and `alert` types.
- **Turning off** ends every active alarm of the type for everyone.
- **On** while an alarm of its type is active, also one sent with `avertly.trigger`. Its attributes show the newest active alarm (ID, title, text, level, color, start, who acknowledged) and how many alarms of the type are active.
- **Icon:** the alarm type's, or the siren's own without one.
