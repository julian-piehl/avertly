# Trigger and end alarms

An automation sends an alarm with the action **Avertly: Trigger alarm** and ends it with **Avertly: End alarm**. The [alarm type](../setup/alarm-types.md) sets how the alarm looks, how it sounds and who gets it. The automation can change any of that for a single alarm, e.g. name the room in the title or send it to other people: [Change an alarm per automation](../customize/per-alarm.md).

## Trigger an alarm from a sensor

1. Open your [automations](https://my.home-assistant.io/redirect/automations/), or go to **Settings › Automations & scenes**, and select **Create automation**, then **Create new automation**.
2. Under **When**, select **Add trigger** and search for what the sensor reports, e.g. **Smoke detected**, **Moisture detected** or **Door opened**. Choose your sensor; several sensors in one trigger work too.
3. Under **Then do**, select **Add action** and choose **Avertly: Trigger alarm**. Tick **Alarm type** and choose yours. Leave the other fields unticked: they would change the alarm type's settings for this alarm ([Change an alarm per automation](../customize/per-alarm.md)).
4. Select **Save** and give the automation a name.

<details>
<summary>In YAML</summary>

```yaml
alias: Smoke alarm
triggers:
  - trigger: air_quality.smoke_detected
    target:
      entity_id:
        - binary_sensor.smoke_detector_kitchen
        - binary_sensor.smoke_detector_bedroom
actions:
  - action: avertly.trigger
    data:
      alarm_type: siren.smoke
```

In YAML, the alarm type is named by its siren: `siren.smoke` for the type "Smoke".

</details>

With several sensors in one trigger, the alarm can name the one that went off: [Templates](../customize/per-alarm.md#templates).

## Examples

### Water leak

An emergency as soon as a water sensor gets wet: trigger **Moisture detected**, action with your alarm type for water.

<details>
<summary>In YAML</summary>

```yaml
alias: Water leak
triggers:
  - trigger: moisture.detected
    target:
      entity_id: binary_sensor.water_sensor_basement
actions:
  - action: avertly.trigger
    data:
      alarm_type: siren.water_leak
```

</details>

### Back door while nobody is home

Trigger **Door opened**. Under **And if**, add a condition that nobody is home: the state of **Home** (`zone.home`, the number of people at home) is `0`. Then the alarm type for a burglary.

<details>
<summary>In YAML</summary>

```yaml
alias: Back door while nobody is home
triggers:
  - trigger: door.opened
    target:
      entity_id: binary_sensor.back_door
conditions:
  - condition: state
    entity_id: zone.home
    state: "0"
actions:
  - action: avertly.trigger
    data:
      alarm_type: siren.burglary
```

</details>

### Window left open

An info alarm, a normal notification, when a window has been open for 30 minutes: trigger **Window opened** with its duration set to 30 minutes, and an alarm type with level **Info**.

<details>
<summary>In YAML</summary>

```yaml
alias: Window left open
triggers:
  - trigger: window.opened
    target:
      entity_id: binary_sensor.bedroom_window
    options:
      for: "00:30:00"
actions:
  - action: avertly.trigger
    data:
      alarm_type: siren.window_open
```

</details>

## End an alarm

An alarm rings until someone ends it, in the app with **End for everyone** or in Home Assistant with the action **Avertly: End alarm**. Automations may end every alarm, also those whose alarm type doesn't let recipients end it.

The action ends, for everyone:

- **Alarm types:** all active alarms of these alarm types, e.g. the smoke alarm once every detector is clear again.
- **Alarm ID:** one alarm, e.g. from a trigger's data or the response of **Avertly: Trigger alarm** ([Wait for an answer](wait.md)).
- **All active alarms:** every alarm; it has to be ticked on purpose.

<details>
<summary>In YAML</summary>

```yaml
alias: Smoke gone
triggers:
  - trigger: air_quality.smoke_cleared
    target:
      entity_id: binary_sensor.smoke_detector_kitchen
actions:
  - action: avertly.end
    data:
      alarm_types:
        - siren.smoke
```

</details>

Think twice before ending an alarm automatically: it also stops it for people who haven't seen it yet. An alarm can also end by itself, after a time or once someone acknowledged it, set in its alarm type: [How else an alarm ends](../how-it-works/acknowledge-and-end.md#how-else-an-alarm-ends).
