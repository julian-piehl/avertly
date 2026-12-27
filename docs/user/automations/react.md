# React to an alarm

Avertly tells Home Assistant what happens to an alarm: when it is sent, when someone acknowledges it, when it doesn't reach a device and when it ends. Automations can react to each of these, e.g. turn on the lights when the smoke alarm goes off, or tell everyone who is on it.

## Avertly's triggers

In the automation editor, select **Add trigger**, then **By type** and, at the end of the list under **Integrations**, **Avertly**:

| Trigger                    | Triggers when                                                                                                  |
| -------------------------- | -------------------------------------------------------------------------------------------------------------- |
| **Alarm triggered**        | an alarm is sent                                                                                               |
| **Alarm acknowledged**     | someone acknowledges an alarm on their device                                                                  |
| **Alarm not acknowledged** | an alarm is still active some time after it was sent and nobody, or none of the chosen people, acknowledged it |
| **Alarm not delivered**    | an emergency or alert alarm hasn't reached a device within a minute                                            |
| **Alarm ended**            | an alarm ends; **Reason** narrows it down to how                                                               |
| **Alarm status changed**   | a device reports that an alarm was delivered or displayed                                                      |

Each one can be limited to some **Alarm types**; not set, it triggers for every alarm, also those without alarm type. Some also have **People**, which limits them to these people; for **Alarm not acknowledged** it means none of them acknowledged ([all options](../reference/triggers.md)).

**Alarm not delivered** comes with a notification of its own: the device that wasn't reached gets one through the Home Assistant Companion app, which opens Avertly. The trigger is for anything beyond that, e.g. a call or a speaker announcement.

<details>
<summary>In YAML</summary>

The triggers are `avertly.alarm_triggered`, `avertly.alarm_acknowledged`, `avertly.alarm_not_acknowledged`, `avertly.alarm_not_delivered`, `avertly.alarm_ended` and `avertly.alarm_status`, with their fields under `options`:

```yaml
triggers:
  - trigger: avertly.alarm_not_acknowledged
    options:
      alarm_types:
        - siren.smoke
      for:
        minutes: 5
      people:
        - person.alex
        - person.sam
```

**Alarm not acknowledged** waits 2 minutes if `for` is left out. Its wait doesn't survive a restart of Home Assistant: an alarm sent before the restart doesn't trigger it.

</details>

## What a trigger tells you

The actions of the automation can use what happened, as `trigger.` followed by the name, in [templates](../customize/per-alarm.md#templates):

| Name                           | What it is                                                                                            | From                                  |
| ------------------------------ | ----------------------------------------------------------------------------------------------------- | ------------------------------------- |
| `alarm_id`                     | the alarm, e.g. to end exactly this one                                                               | every trigger                         |
| `title`, `text`, `level`       | as the alarm was sent                                                                                 | every trigger                         |
| `entity_id`, `alarm_type_name` | the alarm type's siren and its name; empty for an alarm without alarm type                            | every trigger                         |
| `person`                       | the person whose device it was, e.g. `person.alex`                                                    | acknowledged, not delivered, status   |
| `device_id`                    | the device in Home Assistant; `device_name(trigger.device_id)` gives its name                         | acknowledged, not delivered, status   |
| `acknowledged_people`          | everyone who acknowledged so far, oldest first                                                        | acknowledged, not acknowledged, ended |
| `devices_not_delivered`        | devices the alarm hasn't reached                                                                      | not acknowledged                      |
| `reason`, `duration`           | how the alarm ended (`app`, `action`, `siren`, `auto_end`, `acknowledged`) and after how many seconds | ended                                 |

Every trigger's fields and data: [Triggers, conditions and events](../reference/triggers.md).

## Examples

### Turn on the lights

When the smoke alarm goes off at night, the way out should be lit: trigger **Alarm triggered** with your smoke alarm type, action **Turn on light** with the hallway and stairs.

<details>
<summary>In YAML</summary>

```yaml
alias: Lights on for the smoke alarm
triggers:
  - trigger: avertly.alarm_triggered
    options:
      alarm_types:
        - siren.smoke
actions:
  - action: light.turn_on
    target:
      area_id:
        - hallway
        - stairs
    data:
      brightness_pct: 100
```

</details>

### Tell everyone who is on it

Acknowledging stops the alarm only on your own devices, so the others know someone is on it but not who. With the trigger **Alarm acknowledged** and a notification to the others, they learn it:

<details>
<summary>In YAML</summary>

```yaml
alias: Who is on it
triggers:
  - trigger: avertly.alarm_acknowledged
    options:
      alarm_types:
        - siren.smoke
actions:
  - action: notify.notify
    data:
      title: "{{ trigger.title }}"
      message: "{{ state_attr(trigger.person, 'friendly_name') }} is on it."
```

</details>

### An announcement when a device isn't reached

**Alarm not delivered** with an action that announces it on a speaker, e.g. **Speak**:

<details>
<summary>In YAML</summary>

```yaml
alias: Alarm not delivered
triggers:
  - trigger: avertly.alarm_not_delivered
actions:
  - action: tts.speak
    target:
      entity_id: tts.home_assistant_cloud
    data:
      media_player_entity_id: media_player.living_room
      message: "The alarm {{ trigger.title }} hasn't reached {{ device_name(trigger.device_id) }}."
```

</details>

### Turn the lights off again

Trigger **Alarm ended** with the same alarm type, action **Turn off light**.

## Conditions

Under **And if**, **Add condition**, **By type**, **Avertly** has two conditions:

- **Alarm active:** true while an alarm of the chosen alarm types is active.
- **Alarm acknowledged:** true while an active alarm of the chosen alarm types has been acknowledged, by anyone or by the chosen people.

E.g. the doorbell shouldn't ring as an alarm while the smoke alarm does: add the condition **Not** from the **Blocks** tab, and **Alarm active** with your smoke alarm type inside it.

<details>
<summary>In YAML</summary>

```yaml
alias: Doorbell
triggers:
  - trigger: state
    entity_id: binary_sensor.doorbell
    to: "on"
conditions:
  - condition: not
    conditions:
      - condition: avertly.alarm_active
        options:
          alarm_types:
            - siren.smoke
actions:
  - action: avertly.trigger
    data:
      alarm_type: siren.doorbell
```

</details>

## One automation for several alarm types

Give each trigger an ID with **Edit ID** in its three-dot menu, e.g. one **Alarm triggered** for smoke and one for water. The building block **Choose** then takes a different path per trigger with the condition **Triggered by**.
