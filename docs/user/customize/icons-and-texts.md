# Icons and texts

What an alarm says and shows: its title, its text and its icon. Set them in the alarm type under **Text and level** and **Look**, or for a single alarm in the automation, see [Change an alarm per automation](per-alarm.md). The color is on a page of its own: [Alarm colors](colors.md).

## Title and text

- **Title:** shown large on the alarm screen, as the notification's title, in the history and in the note that says the alarm ended. Empty in the alarm type: its name. At most 100 characters.
- **Text:** shown below the title, on the alarm screen and in the notification. At most 500 characters. A long text may reach the device shortened, ending in "…", so put what matters first.

A short title that says what happened reads well in all these places, and the text says where and anything else worth knowing:

- **Title:** `Fire`
- **Text:** `Smoke detector in the living room went off.`

An alarm type's title and text are fixed. To name the room or a sensor's value, fill them in the automation with templates: [Change an alarm per automation](per-alarm.md#templates).

## Icon

The icon is shown large above the title on the alarm screen, in the notification and the status bar, and in the history.

- **Which icons:** any icon of [Material Design Icons](https://pictogrammers.com/library/mdi/), the set Home Assistant uses, written as `mdi:` and its name, e.g. `mdi:fire`, `mdi:water-alert` or `mdi:doorbell`. The alarm type's **Icon** field lets you search them by name. Icons of other sets, e.g. from a custom icon pack, are not accepted.
- **Empty:** the level's icon: an exclamation mark in a circle for emergency, a ringing bell for alert, an "i" in a circle for info.
- **A brand-new icon** that your version of the app doesn't know yet shows the level's icon until the app is updated.

<details>
<summary>In YAML</summary>

```yaml
action: avertly.trigger
data:
  alarm_type: siren.water_leak
  title: Water in the basement
  text: Close the main water valve.
  icon: mdi:pipe-leak
```

</details>
