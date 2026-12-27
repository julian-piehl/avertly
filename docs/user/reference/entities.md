---
description: "Every device and entity Avertly adds to Home Assistant: alarm counters, events and sirens, and each device's readiness, tests and keys."
---

# Entities

Avertly adds devices and entities to Home Assistant, for dashboards, statistics and automations. They are on the Avertly integration's page, under each alarm type and each device.

## Avertly

The device **Avertly** stands for all alarms of the house:

| Entity                    | Example ID                             | What it shows                                                                                                                                                                                                                                           |
| ------------------------- | -------------------------------------- | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| **Active alarms**         | `sensor.avertly_active_alarms`         | how many alarms are active right now; the newest 20 as attribute `alarms`, each with `alarm_id`, `title`, `text`, `level`, `icon`, `color`, `alarm_type`, `alarm_type_name`, `entity_id`, `started`, `acknowledged_by`, `devices` and `devices_reached` |
| **Alarm**                 | `event.avertly_alarm`                  | every alarm, also those without alarm type: triggered, acknowledged, ended                                                                                                                                                                              |
| **Alarms**                | `sensor.avertly_alarms`                | how many alarms were sent, counting from when Avertly was set up                                                                                                                                                                                        |
| **Unacknowledged alarms** | `sensor.avertly_unacknowledged_alarms` | how many alarms ended without anyone reacting: nobody acknowledged and no person ended it in the app or in Home Assistant                                                                                                                               |

## Each alarm type

| Entity     | Example ID            | What it shows                                                                                        |
| ---------- | --------------------- | ---------------------------------------------------------------------------------------------------- |
| **Siren**  | `siren.smoke`         | on while an alarm of the type is active; turns alarms on and off ([The siren](actions.md#the-siren)) |
| **Alarm**  | `event.smoke_alarm`   | the type's alarms: triggered, acknowledged, ended                                                    |
| **Alarms** | `sensor.smoke_alarms` | how many alarms of the type were sent                                                                |

The **Alarm** events carry as attributes the alarm ID, title, level, icon, color and alarm type; **acknowledged** also who, **ended** the reason and who ended it. An event entity shows the time of the last one.

Test alarms from a device page don't count anywhere here: they test a device, they aren't alarms of the house.

## Each device

| Entity                        | What it shows                                                                                                                                                           | Shown by default |
| ----------------------------- | ----------------------------------------------------------------------------------------------------------------------------------------------------------------------- | ---------------- |
| **Alarm readiness**           | a problem while the device couldn't ring right now; the problems as attribute `problems`, the same as its [repair issues](repairs.md)                                   | yes              |
| **Person**                    | whose device it is                                                                                                                                                      | yes              |
| **Sync acknowledgements**     | whether acknowledging on another device of the same person stops this one ([Acknowledge and end](../how-it-works/acknowledge-and-end.md#several-devices-of-one-person)) | yes              |
| **Test alarm**                | sends a test alarm to this device only                                                                                                                                  | yes              |
| **Send silent test**          | tests the device right away, without it showing anything                                                                                                                | yes              |
| **Renew key**                 | gives the device a new key, e.g. if you fear the old one leaked; it also renews by itself every 90 days                                                                 | yes              |
| **Last silent test**          | when the device last answered the weekly silent test                                                                                                                    | yes              |
| **Silent test delivery time** | how long that test took to reach the device                                                                                                                             | yes              |
| **Next silent test**          | when the next one is due                                                                                                                                                | no               |
| **Last contact**              | when the app last contacted Home Assistant                                                                                                                              | no               |
| **Last key renewal**          | when the device got its current key                                                                                                                                     | no               |
| **Next key renewal**          | when it renews by itself                                                                                                                                                | no               |

**Test alarm** and **Send silent test** may be pressed by every user who isn't read-only. Only the device's own user and administrators may press **Renew key** and change **Sync acknowledgements**; anyone else gets "Only the device's own user or an administrator may change this setting."

To show one that's hidden by default, open it on the device page and turn on **Enabled** in its settings.

## Statistics

The **Alarms** counters keep long-term statistics, so a dashboard can show how many alarms there were per week or month: add a **Statistics graph** card with the counter, showing its change per week or month.

<details>
<summary>In YAML</summary>

```yaml
type: statistics-graph
title: Alarms per month
entities:
  - sensor.smoke_alarms
  - sensor.water_leak_alarms
stat_types:
  - change
period: month
chart_type: bar
days_to_show: 365
```

</details>

## On a dashboard

- **Alarm readiness** of every device on one card shows at a glance whether all devices can ring: an **Entities** card with them, or a **Tile** card per device.
- The siren as a **Tile** card turns the alarm type on and off by hand, e.g. for a panic button.
- **Active alarms** in a conditional card shows only while something is going on.

<details>
<summary>In YAML</summary>

```yaml
type: conditional
conditions:
  - condition: numeric_state
    entity: sensor.avertly_active_alarms
    above: 0
card:
  type: markdown
  content: >-
    {% for alarm in state_attr('sensor.avertly_active_alarms', 'alarms') %}
    **{{ alarm.title }}**: acknowledged by {{ alarm.acknowledged_by | join(', ') or 'nobody yet' }},
    reached {{ alarm.devices_reached }} of {{ alarm.devices }} devices
    {% endfor %}
```

</details>
