# Actions, triggers and events

How Avertly's actions, triggers, conditions and events are built, and why they look the way they do. Every field, option and data key is listed in the user Reference: [Actions](../../user/reference/actions.md) and [Triggers, conditions and events](../../user/reference/triggers.md). Who may call the actions and end which alarms: [security](../security.md#actions-and-entities-integration).

## Alarm types as a field

Actions, triggers and conditions all choose alarm types through their sirens in a field (`alarm_type`, `alarm_types`), not as a target.

- **Why not a target:** HA's editor flags a trigger without a target as an error even when the integration accepts it, and "every alarm" could not be expressed otherwise. KNX's and MQTT's triggers use a field for the same reason.
- **Sirens only:** the field picks Avertly sirens, not devices, areas or labels. A siren that is no Avertly alarm type is an error, never an alarm without type.
- **Same in every block,** so actions, triggers and conditions read alike.
- **Rejected:**
  - a required target with a label on all sirens as "all alarms": new types need the label, alarms without type never match;
  - an optional target: the editor's warning;
  - a switch "all alarms" next to the target: still flagged.

## Actions

- **`avertly.trigger` overrides per alarm:** with an alarm type, every field defaults to the type's setting and can be changed for this alarm, the level too (e.g. the doorbell only as a notification at night), and also whether acknowledging or the app ends it. **Why** that grants nothing: whoever may trigger may also end any alarm through `avertly.end`.
- **Without alarm type:** `title` is required; the defaults are in the Reference. The push carries the alarm type `custom`; the test button uses `test`.
- **Sound and ring time for `info`** are dropped, not sent ([sounds](../system/sounds.md#choosing-a-sound)).
- **No defaults in `services.yaml`:** the automation editor fills in a field's `default` when the action is added, which would override the alarm type's level and ending, and would start waiting. What an unset field means is in its description instead; a test keeps the file free of defaults.
- **Sections:** in the UI the fields beyond title, text and level sit in collapsed sections (recipients, look, sound, ending, waiting), as in the alarm type form. `timeout`, shown as "Wait at most", stands next to `wait_for` and apart from `auto_end_after`. The call data stays flat.
- **Waiting,** like `assist_satellite.ask_question`: with `wait_for` the action returns only when the first person acknowledges, the alarm ends or `timeout` passes, and adds the outcome to its response. `timeout` is required with it, so a forgotten alarm never blocks an automation forever.
- **`avertly.end` needs an explicit choice:** without `alarm_types`, `alarm_id` or `all_alarms` it fails rather than ending every alarm. Alarm types and an alarm ID together end everything named; `all_alarms` with anything else ends all.

## Triggers and conditions

Own triggers and conditions for the automation editor, like the purpose-specific ones of HA's own integrations (`triggers.yaml`, `trigger.py`, `conditions.yaml`, `condition.py`), so automations need neither IDs nor YAML.

- **Empty means all:** every option is optional. No `alarm_types` is every alarm, alarms without type included; no `people` is everyone; no `status` or `reason` is every status or reason. In the editor these fields are off unless ticked, so an automation saved without them also catches statuses and reasons added later; ticked, they start with every value checked.
- **Alarm not acknowledged** fires once per alarm still active `for` after it was triggered and not acknowledged by any of `people` (not set: by nobody), e.g. _Anna has not acknowledged after 2 minutes → alarm Bob_. Like HA's own `for`, the wait doesn't survive a restart of HA; the condition "Alarm acknowledged" can check afterwards.
- **Alarm not delivered** fires per device together with the [fallback notification](../system/reliability.md#fallback-notification).
- **Conditions** check the active alarms; the siren's own `is_on` condition works too for a single type.
- **Different paths per alarm type** use HA's own building blocks: one trigger per type with a trigger ID, then _Choose_ with "Triggered by", or one trigger for all alarms with conditions on its data.

## Events

The triggers are built on events on HA's bus (`avertly_alarm_*`), which stay for YAML users.

- **For automations, not installations:** recipients are named as `devices` and `people`, since installation IDs mean nothing in automations. Installation IDs appear in no event (`_who`).
- **People** in `people` and `acknowledged_people` are person entities, each once, oldest acknowledgement first. A device whose user has no person is left out of them.
- **Test alarms send no events,** so triggers never react to them ([entities](entities.md#test-alarms)).
