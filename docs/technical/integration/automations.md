# Actions, triggers and events

## Actions

Actions, triggers and conditions choose alarm types through their sirens in a field (see [Automations](#triggers-and-conditions) for why not as target). Who may call them, end which alarms and how often: [../security.md](../security.md#actions-and-entities-integration).

| Action            | Alarm types               | Fields                                                                                                                                                                          | Effect                                                                                               |
| ----------------- | ------------------------- | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- | ---------------------------------------------------------------------------------------------------- |
| `avertly.trigger` | `alarm_type`: one or none | `title`, `text`, `level`, `icon`, `color`, `sound`, `ring_for`, `all_devices`, `people`, `devices`, `auto_end_after`, `end_when_acknowledged`, `can_end`, `wait_for`, `timeout` | Sends an alarm; returns the `alarm_id` as response data, with `wait_for` also the outcome            |
| `avertly.end`     | `alarm_types`             | `alarm_id`, `all_alarms`                                                                                                                                                        | Ends the active alarms of the chosen types, the given alarm, or with `all_alarms` every active alarm |

- **With an alarm type** every field defaults to the type's configuration and can be overridden, the level too (e.g. the doorbell only as a notification at night), also whether acknowledging or the app ends it: whoever may trigger may also end any alarm through `avertly.end`, so this grants nothing, and it only applies to this one alarm.
- **Sound** and ring time only apply to `emergency` and `alert`; for an `info` alarm the call's are dropped, not sent, since the device would ignore them.
- **Without alarm type** (no `alarm_type`): `title` is required, `level` defaults to `emergency`, recipients to all people; anyone may end it for everyone and it does not end on acknowledgement unless the call says so. The push carries the alarm type `custom`; the test button uses `test`.
- **No defaults in `services.yaml`:** the automation editor fills in a field's `default` when the action is added, which would override the alarm type's level and ending and start waiting without a timeout. What an unset field means is in its description instead; a test keeps the file free of defaults.
- **Sections:** in the UI the fields beyond title, text and level sit in collapsed sections (recipients, look, sound, ending, waiting), as in the alarm type form, so `timeout`, shown as "Wait at most", stands next to `wait_for` and apart from `auto_end_after`; the call data stays flat.
- **Waiting** like `assist_satellite.ask_question`: with `wait_for` (`acknowledged` or `ended`) the action returns only when the first person acknowledges, the alarm ends or `timeout` passes. The response adds `result` (`acknowledged`, `ended` or `timeout`), `acknowledged_by` and `end_reason`. Waiting for `acknowledged` also returns when the alarm ends unacknowledged.
- **Ending needs an explicit choice:** without `alarm_types`, `alarm_id` or `all_alarms` the action fails rather than ending every alarm. Turning off an alarm type's siren ends its alarms as well.
- A siren that is no Avertly alarm type is an error, never an alarm without type.
- **Alarm types and alarm ID together** end both: everything named is ended. `all_alarms` with anything else simply ends all.

## Triggers and conditions

Avertly ships its own triggers and conditions for the automation editor, like the purpose-specific triggers of HA's own integrations (`triggers.yaml`, `trigger.py`, `conditions.yaml`, `condition.py`), so automations need neither IDs nor YAML.

| Trigger                          | Options                                                                        |
| -------------------------------- | ------------------------------------------------------------------------------ |
| `avertly.alarm_triggered`        | `alarm_types`                                                                  |
| `avertly.alarm_acknowledged`     | `alarm_types`, `people`                                                        |
| `avertly.alarm_status`           | `alarm_types`, `people`, `status` (`delivered`, `displayed`)                   |
| `avertly.alarm_ended`            | `alarm_types`, `reason` (`app`, `action`, `siren`, `auto_end`, `acknowledged`) |
| `avertly.alarm_not_acknowledged` | `alarm_types`, `for` (required, default 2 min), `people`                       |
| `avertly.alarm_not_delivered`    | `alarm_types`, `people`                                                        |

- **Alarm not acknowledged** fires once per alarm that is still active `for` after it was triggered and acknowledged by none of `people` (not set: by nobody), e.g. _Anna has not acknowledged after 2 minutes → alarm Bob_. Its data are the triggered event's plus `acknowledged_people` and `devices_not_delivered` (device IDs) at that moment. Like HA's own `for`, the wait does not survive a restart of HA; the condition "Alarm acknowledged" can check afterwards.
- **Alarm not delivered** fires per device when an `emergency` or `alert` alarm has no "delivered" 60 s after sending, together with the [fallback notification](../system/reliability.md#fallback-notification). `people` are the devices' owners.

- **Every option is optional; empty or missing means all:** no `alarm_types` is every alarm, alarms without type included; no `people` is everyone; no `status` or `reason` is every status or reason. In the editor these fields are off unless ticked, so an automation saved without them also catches statuses and reasons added later; ticked, they start with every value checked.
- **Alarm types are a field, not a target**, like the filters of KNX's and MQTT's triggers: HA's editor flags a trigger without target as an error even when the integration accepts it, and "every alarm" could not be expressed otherwise. The field picks sirens only, not devices, areas or labels; the actions use the same field so all blocks read alike. Rejected: a required target with a label on all sirens as "all alarms" (new types need the label, alarms without type never match), an optional target (the editor's warning) and a switch "all alarms" next to the target (still flagged).
- **Conditions:** `avertly.alarm_active` (alarm types) and `avertly.alarm_acknowledged` (alarm types, people) check the active alarms, e.g. _Wait 2 minutes → If not acknowledged → call the neighbour_. The siren's own `is_on` condition works too for a single type.
- **Trigger variables** carry the event's data (alarm ID, type, siren, title, level, device, person, reason) for later steps.
- **Different paths** per alarm type use HA's own building blocks: one trigger per type with a trigger ID, then _Choose_ with "Triggered by", or one trigger for all alarms and conditions on `trigger.entity_id` or `trigger.level`.
- **Waiting for a reply** uses `wait_for` on `avertly.trigger`, or the _Wait for trigger_ block with an Avertly trigger.
- **Answer buttons** on the alarm screen (e.g. "Open door") with a trigger "Alarm answered" come later; see the roadmap.

## Events

The triggers are built on these events. They stay for YAML users and carry `alarm_id`, `alarm_type`, `alarm_type_name`, `entity_id` (the alarm type's siren, `null` for alarms without type), `level`, `title`, `text` and `started` (ISO 8601, UTC):

| Event                         | When                                                   | Extra data                                                                                                                                          |
| ----------------------------- | ------------------------------------------------------ | --------------------------------------------------------------------------------------------------------------------------------------------------- |
| `avertly_alarm_triggered`     | An alarm was sent                                      | `devices` (device IDs), `people` (person entities), `recipients` (installation IDs)                                                                 |
| `avertly_alarm_status`        | A device reported delivered, displayed or acknowledged | `status`, `installation_id`, `device_id` (its Avertly device in HA), `user_id`, `person`, `acknowledged_people`                                     |
| `avertly_alarm_not_delivered` | A device did not report delivered within 60 s          | the device's `installation_id`, `device_id`, `user_id`, `person`                                                                                    |
| `avertly_alarm_ended`         | The alarm ended                                        | `reason` (`app`, `action`, `siren`, `auto_end`, `acknowledged`), with `app` also the device and person; `acknowledged_people`, `duration` (seconds) |

- **For automations, not installations:** recipients are named as `devices` and `people`, since installation IDs mean nothing in automations; `recipients` stays for existing ones. `people` and `acknowledged_people` list person entities, each once, oldest acknowledgement first; a device whose user has no person is left out of them.
