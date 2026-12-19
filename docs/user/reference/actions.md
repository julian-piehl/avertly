---
description: 'Every field of the actions "Avertly: Trigger alarm" and "Avertly: End alarm" with its YAML key and what happens when it isn''t set, plus the siren and every error message.'
---

# Actions

Avertly has two actions, for automations, scripts and dashboard buttons. How to use them: [Trigger and end alarms](../automations/trigger-and-end.md).

## Avertly: Trigger alarm

`avertly.trigger` sends an alarm: of an alarm type, whose settings the fields change for this alarm, or without alarm type, with a title of its own. Every field is optional; a field that isn't set keeps the alarm type's setting.

| Field                                                 | Values                                                                                                                    | Not set                                                     |
| ----------------------------------------------------- | ------------------------------------------------------------------------------------------------------------------------- | ----------------------------------------------------------- |
| **Alarm type**<br>`alarm_type`                        | the alarm type's siren, e.g. `siren.smoke`                                                                                | an alarm without alarm type                                 |
| **Title**<br>`title`                                  | 1 to 100 characters                                                                                                       | the alarm type's; required without alarm type               |
| **Text**<br>`text`                                    | up to 500 characters                                                                                                      | the alarm type's                                            |
| **Level**<br>`level`                                  | `emergency`, `alert`, `info` ([Alarm levels](../how-it-works/levels.md))                                                  | the alarm type's, without alarm type `emergency`            |
| **All devices**<br>`all_devices`                      | `true`: every device with Avertly, also of users without a person                                                         | the alarm type's recipients, without alarm type all devices |
| **People**<br>`people`                                | person entities, e.g. `person.alex`: all their devices                                                                    | as **All devices**                                          |
| **Devices**<br>`devices`                              | device IDs, on their own or in addition to the people's                                                                   | as **All devices**                                          |
| **Icon**<br>`icon`                                    | `mdi:` and an icon name, e.g. `mdi:fire`                                                                                  | the alarm type's                                            |
| **Color**<br>`color`                                  | `red`, `orange`, `blue` … ([Alarm colors](../customize/colors.md))                                                        | the alarm type's                                            |
| **Sound**<br>`sound`                                  | `falling_tone`, `glass`, `marimba`, `device_alarm`, `device_ringtone`, or an own sound ([Sounds](../customize/sounds.md)) | the alarm type's                                            |
| **Ring for**<br>`ring_for`                            | seconds, 0 to 1800; 0 plays the sound once                                                                                | the alarm type's, else 5 minutes for emergency, 1 for alert |
| **Auto end after**<br>`auto_end_after`                | seconds                                                                                                                   | the alarm type's, without alarm type never                  |
| **Ends when acknowledged**<br>`end_when_acknowledged` | `never`, `first`, `all`                                                                                                   | the alarm type's, without alarm type `never`                |
| **Anyone may end it for everyone**<br>`can_end`       | `true`, `false`                                                                                                           | the alarm type's, without alarm type `true`                 |
| **Wait for**<br>`wait_for`                            | `acknowledged`, `ended` ([Wait for an answer](../automations/wait.md))                                                    | returns at once                                             |
| **Wait at most**<br>`timeout`                         | seconds, 1 to 86400; required with **Wait for**                                                                           |                                                             |

**All devices** can't be combined with **People** or **Devices**. Recipients that turn out to be nobody, e.g. a person without a device with Avertly, are an error. All fields take [templates](../customize/per-alarm.md#templates).

### Response

With **Response variable** set, the action returns:

| Name              | What it is                                                                             |
| ----------------- | -------------------------------------------------------------------------------------- |
| `alarm_id`        | the alarm, e.g. for **Avertly: End alarm**                                             |
| `result`          | only with **Wait for**: `acknowledged`, `ended` or `timeout`                           |
| `acknowledged_by` | only with **Wait for**: names of those who acknowledged, oldest first                  |
| `end_reason`      | only with **Wait for**: `app`, `action`, `siren`, `auto_end`, `acknowledged`, or empty |

<details>
<summary>In YAML</summary>

```yaml
action: avertly.trigger
data:
  alarm_type: siren.smoke
  text: "Smoke in the {{ area_name(trigger.entity_id) }}."
  people:
    - person.alex
  wait_for: acknowledged
  timeout: 300
response_variable: outcome
```

</details>

## Avertly: End alarm

`avertly.end` ends alarms for everyone. Choose exactly what to end:

| Field                                 | Ends                                                                  |
| ------------------------------------- | --------------------------------------------------------------------- |
| **Alarm types**<br>`alarm_types`      | all active alarms of these alarm types                                |
| **Alarm ID**<br>`alarm_id`            | this alarm, e.g. from a trigger or the response of the trigger action |
| **All active alarms**<br>`all_alarms` | every active alarm, when `true`                                       |

Automations and administrators may end every alarm; other users only alarms whose alarm type allows **Anyone may end it for everyone**.

<details>
<summary>In YAML</summary>

```yaml
action: avertly.end
data:
  alarm_types:
    - siren.smoke
```

</details>

## The siren

Every alarm type has a siren entity, e.g. `siren.smoke`, so it also works from dashboards and with Home Assistant's own siren actions:

- **Turn on** sends an alarm of the type. **Duration** sets **Auto end after** and **Tone** the sound for this alarm.
- **Turn off** ends all active alarms of the type, with the same rights as **Avertly: End alarm**.
- The siren is on while an alarm of the type is active.

## Error messages

| Message                                                                  | What to do                                                                                                                                                                 |
| ------------------------------------------------------------------------ | -------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| The alarm reaches no device with Avertly.                                | Check the recipients: the people need a device with Avertly, signed in with their user.                                                                                    |
| An alarm without an alarm type needs a title.                            | Set **Title**, or choose an alarm type.                                                                                                                                    |
| The title is too long for a push message.                                | Shorten the title; long details go into **Text**.                                                                                                                          |
| Choose either all devices, or people and devices.                        | Use **All devices** alone, or **People** and **Devices**.                                                                                                                  |
| Waiting needs a timeout.                                                 | Set **Wait at most** together with **Wait for**.                                                                                                                           |
| Unknown sound.                                                           | The own sound was removed under **Avertly › Configure**: choose another.                                                                                                   |
| Choose alarm types, an alarm ID or all active alarms.                    | **Avertly: End alarm** needs one of its fields.                                                                                                                            |
| Only an administrator or an automation may end these alarms for everyone | The alarm type doesn't let everyone end it: [Acknowledge and end](../how-it-works/acknowledge-and-end.md#end-for-everyone).                                                |
| Too many alarms                                                          | Users who aren't administrators may send only a few alarms in a short time.                                                                                                |
| The Companion app of … cannot be reached through a notify action.        | That device's Companion app has no notify action in Home Assistant: open it and sign in again.                                                                             |
| Unknown alarm.                                                           | **Alarm ID** matches no alarm Avertly knows: use the ID that the alarm's trigger or event carries.                                                                         |
| Only Avertly alarm types can be chosen.                                  | **Alarm type** and **Alarm types** take only the sirens of Avertly's alarm types.                                                                                          |
| Avertly is not set up.                                                   | The integration isn't loaded: check under **Settings › Devices & services › Avertly** why. An action waiting for an answer gets it too when Avertly is reloaded meanwhile. |
