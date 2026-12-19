# Change an alarm per automation

An alarm type sets how its alarms look and sound. The action **Avertly: Trigger alarm** can change any of it for a single alarm, and fill it with templates, so one alarm type serves every smoke detector in the house.

## How the settings combine

```mermaid
flowchart LR
    L[Level defaults] --> T[Alarm type] --> A[Automation] --> P[What the device shows]
```

Each step only changes what it sets. A field the automation leaves out comes from the alarm type, and a field the alarm type leaves empty comes from the level: an emergency without its own color is red, without its own sound it plays the falling tone.

In the action's form, tick a field to change it; unticked fields stay as the alarm type has them.

## What an automation can change

- **Title** and **Text:** what the alarm says, see [Icons and texts](icons-and-texts.md).
- **Level:** emergency, alert or info, see [Alarm levels](../how-it-works/levels.md). Another level also brings its own defaults for everything the alarm type leaves empty: color, icon, sound and ring time.
- **Recipients:** all devices, or the devices of chosen people, chosen devices, or both, see [Choosing recipients](../setup/people-and-devices.md#choosing-recipients).
- **Look:** **Icon** ([Icons and texts](icons-and-texts.md#icon)) and **Color** ([Alarm colors](colors.md)).
- **Sound:** **Sound** and **Ring for**, see [Sounds](sounds.md).
- **Ending:** **Auto end after**, **Ends when acknowledged** and **Anyone may end it for everyone**, see [Acknowledge and end](../how-it-works/acknowledge-and-end.md).

An alarm without alarm type works too: leave **Alarm type** unticked and give it a **Title**. It is an emergency to all devices unless the action sets otherwise.

<details>
<summary>In YAML</summary>

Every field the action offers, with example values; leave out what should stay as the alarm type has it.

```yaml
action: avertly.trigger
data:
  alarm_type: siren.smoke
  title: Fire
  text: Smoke detector in the kitchen went off.
  level: emergency # emergency, alert or info
  people: # or all_devices: true, or devices: […]
    - person.alex
  icon: mdi:fire
  color: red # the names on the colors page
  sound: falling_tone # see the sounds page
  ring_for: 600 # seconds, at most 1800; 0 plays once
  auto_end_after: 3600 # seconds
  end_when_acknowledged: never # never, first or all
  can_end: true
```

</details>

Every field with its values: [Actions](../reference/actions.md).

## Templates

Templates fill in a value when the alarm is sent: the room, the sensor, a value, the time. They go in the action's YAML; in the automation editor, open the action's three-dot menu and select **Edit in YAML**.

One alarm type "Smoke" for all smoke detectors; the automation names the room and the time:

```yaml
actions:
  - action: avertly.trigger
    data:
      alarm_type: siren.smoke
      text: "Smoke detector in the {{ area_name(trigger.entity_id) or 'house' }} went off at {{ now().strftime('%H:%M') }}."
```

A sensor's value in the text:

```yaml
actions:
  - action: avertly.trigger
    data:
      alarm_type: siren.freezer
      text: "The freezer is at {{ states('sensor.freezer_temperature') }} °C."
```

The back door as an alert while someone is home, as an emergency when nobody is:

```yaml
actions:
  - action: avertly.trigger
    data:
      alarm_type: siren.burglary
      level: "{{ 'emergency' if states('zone.home') | int(0) == 0 else 'alert' }}"
```

A template's result must be a value the field takes: a title of 1 to 100 characters, a color from [Alarm colors](colors.md), an icon starting with `mdi:`. Otherwise the action fails with an error and **no alarm is sent**. Try a template under **Settings › Tools › Template** before relying on it; templates that use `trigger` only work when the automation is triggered, not when you run its actions by hand.
