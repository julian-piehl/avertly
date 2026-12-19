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

## Light mode

![Screenshot of the alarm screen in every color, light mode: red, pink, purple, deep-purple, indigo, blue, light-blue, cyan, teal, green, light-green, lime, yellow, amber, orange, deep-orange, brown, blue-grey, dark-grey, grey and black](../screenshots/app/alarm-colors-light.png)

## Dark mode

Most colors are a little darker, so the screen does not glare at night; yellow and orange tones stay bright, since darker they would look olive or brown.

![Screenshot of the alarm screen in every color, dark mode, in the same order](../screenshots/app/alarm-colors-dark.png)

Text and slider switch between light and dark per color, whichever is easier to read on it. `black` stays a black screen in both modes, e.g. for "find my device".
