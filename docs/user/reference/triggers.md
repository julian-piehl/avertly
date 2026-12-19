---
description: "Every Avertly trigger, condition and event for automations, with its fields, YAML keys and the data it provides."
---

# Triggers, conditions and events

Avertly's triggers and conditions are in the automation editor under **By type › Integrations › Avertly**. How to use them: [React to an alarm](../automations/react.md).

## Triggers

Every trigger has **Alarm types** (`alarm_types`): only alarms of these types; not set, every alarm, also those without alarm type.

| Trigger                                                        | Triggers when                                                             | Further fields                                                                                                                                    |
| -------------------------------------------------------------- | ------------------------------------------------------------------------- | ------------------------------------------------------------------------------------------------------------------------------------------------- |
| **Alarm triggered**<br>`avertly.alarm_triggered`               | an alarm is sent                                                          |                                                                                                                                                   |
| **Alarm acknowledged**<br>`avertly.alarm_acknowledged`         | someone acknowledges on their device                                      | **People** (`people`): only these people; not set, everyone                                                                                       |
| **Alarm not acknowledged**<br>`avertly.alarm_not_acknowledged` | an alarm is still active some time after it was sent and not acknowledged | **Duration** (`for`): how long after sending, default 2 minutes; **People** (`people`): only if none of them acknowledged; not set, if nobody did |
| **Alarm not delivered**<br>`avertly.alarm_not_delivered`       | an emergency or alert alarm hasn't reached a device within a minute       | **People** (`people`): only these people's devices; not set, every device                                                                         |
| **Alarm ended**<br>`avertly.alarm_ended`                       | an alarm ends                                                             | **Reason** (`reason`): `app`, `action`, `siren`, `auto_end`, `acknowledged`; not set, any way                                                     |
| **Alarm status changed**<br>`avertly.alarm_status`             | a device reports an alarm as delivered or displayed                       | **People** (`people`); **Status** (`status`): `delivered`, `displayed`; not set, both                                                             |

In YAML the fields go under `options`:

```yaml
triggers:
  - trigger: avertly.alarm_ended
    options:
      alarm_types:
        - siren.smoke
      reason:
        - auto_end
```

**Alarm not acknowledged** waits in Home Assistant's memory: an alarm sent before a restart doesn't trigger it.

### Trigger data

The actions read what happened as `trigger.` and the name, e.g. `{{ trigger.title }}`. Every trigger has:

| Name              | What it is                                                           |
| ----------------- | -------------------------------------------------------------------- |
| `alarm_id`        | the alarm                                                            |
| `alarm_type`      | the alarm type's ID, empty without alarm type                        |
| `alarm_type_name` | the alarm type's name                                                |
| `entity_id`       | the alarm type's siren, e.g. `siren.smoke`; empty without alarm type |
| `level`           | `emergency`, `alert` or `info`                                       |
| `title`, `text`   | as the alarm was sent                                                |
| `started`         | when it was sent, as ISO 8601 in UTC                                 |

Some add more:

| Trigger                                          | Further data                                                                                                                                             |
| ------------------------------------------------ | -------------------------------------------------------------------------------------------------------------------------------------------------------- |
| **Alarm triggered**                              | `people`: the recipients as person entities; `devices`: their device IDs                                                                                 |
| **Alarm acknowledged**, **Alarm status changed** | `person` (e.g. `person.alex`), `device_id` and `user_id` of the device; `status`; `acknowledged_people`: everyone who acknowledged so far, oldest first  |
| **Alarm not delivered**                          | `person`, `device_id` and `user_id` of the device not reached                                                                                            |
| **Alarm not acknowledged**                       | `acknowledged_people`: who acknowledged so far, e.g. someone other than the people the trigger names; `devices_not_delivered`: devices it hasn't reached |
| **Alarm ended**                                  | `reason`; `acknowledged_people`; `duration` in seconds; with `app` also `person` and `device_id` of who ended it                                         |

People are person entities; a device whose user has no person is left out of `people` and `acknowledged_people`. `device_name(trigger.device_id)` gives a device's name.

## Conditions

Both conditions have **Alarm types** (`alarm_types`): only alarms of these types; not set, every alarm, also those without alarm type.

| Condition                                              | True while                                                                                                                                 |
| ------------------------------------------------------ | ------------------------------------------------------------------------------------------------------------------------------------------ |
| **Alarm active**<br>`avertly.alarm_active`             | an alarm of the chosen types is active                                                                                                     |
| **Alarm acknowledged**<br>`avertly.alarm_acknowledged` | an active alarm of the chosen types has been acknowledged; **People** (`people`): only acknowledgements of these people; not set, anyone's |

```yaml
conditions:
  - condition: avertly.alarm_acknowledged
    options:
      alarm_types:
        - siren.smoke
      people:
        - person.alex
```

## Events

The triggers are built on events on Home Assistant's event bus. An automation can also use them with the **Manual event received** trigger, and **Settings › Tools › Events** shows them live. They carry the same data as the triggers above.

| Event                         | Fired when                                                          |
| ----------------------------- | ------------------------------------------------------------------- |
| `avertly_alarm_triggered`     | an alarm is sent                                                    |
| `avertly_alarm_status`        | a device reports an alarm as delivered, displayed or acknowledged   |
| `avertly_alarm_not_delivered` | an emergency or alert alarm hasn't reached a device within a minute |
| `avertly_alarm_ended`         | an alarm ends                                                       |

Test alarms from a device page fire no events and trigger nothing.
