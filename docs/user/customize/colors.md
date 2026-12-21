# Alarm colors

The color of an alarm fills its alarm screen and marks it in the notification and the history. Only the look: the level decides whether it rings through silent mode, and the sound is chosen apart.

Pick it in the alarm type's settings under **Look**, or for a single alarm in the automation, with the value from the pictures below:

```yaml
actions:
  - action: avertly.trigger
    data:
      alarm_type: siren.water
      color: blue
```

Without a color of its own, an alarm shows its level's: an emergency is `red`, an alert `deep-orange`, an info `blue` (info shows no alarm screen, only a notification in that color).

![Screenshot of the alarm screen in every color: red, pink, purple, deep-purple, indigo, blue, light-blue, cyan, teal, green, light-green, lime, yellow, amber, orange, deep-orange, brown, blue-grey, dark-grey, grey and black](../screenshots/app/alarm-colors-light.webp#gh-light-mode-only)
![Screenshot of the alarm screen in every color: red, pink, purple, deep-purple, indigo, blue, light-blue, cyan, teal, green, light-green, lime, yellow, amber, orange, deep-orange, brown, blue-grey, dark-grey, grey and black](../screenshots/app/alarm-colors-dark.webp#gh-dark-mode-only)

The alarm screen looks the same in light and dark mode: a dark shade of the color, so it does not dazzle at night, with the icon's circle and the slider in the color itself. Yellow, lime and amber keep a bright circle, since darker they would look olive. `black` is a true black screen, e.g. for "find my device".
