# Sounds

How emergency and alert alarms ring: a built-in sound, the device's own alarm sound or ringtone, or a sound of your own. Info alarms play their notification sound once instead; you can change it in the device's notification settings for Avertly, category **Information** ([Alarm levels](../how-it-works/levels.md#info)).

## Built-in sounds

- **Falling tone (DIN 33404):** the default for emergencies. The German unified emergency signal, a tone falling once per second, unlike any ringtone or wake-up sound.
- **Glass:** the default for alerts, a glass-like two-tone chime. Test alarms play it too, so a test doesn't sound like a real emergency.
- **Marimba:** a short marimba figure, the sound info alarms play.
- **Device's alarm sound:** the default alarm sound set in the device's sound settings.
- **Device's ringtone:** the device's ringtone. An alert with it sounds like a call.

To hear them, open the app's **Settings › Sounds**: it plays every built-in sound and every sound of your own.

## Choose a sound

- **For an alarm type:** in its settings under **Sound**, see [Alarm types](../setup/alarm-types.md#sound). There you also set how long it rings.
- **For a single alarm:** in the automation, under **Sound** in the action **Avertly: Trigger alarm**, see [Change an alarm per automation](per-alarm.md).

Only emergency and alert alarms ring with the chosen sound: an info alarm type can't choose one, and an automation's sound is left out when the alarm is an info. The sound loops for the ring time: 5 minutes for an emergency and 1 minute for an alert, unless the alarm type or the automation sets another, at most 30 minutes.

<details>
<summary>In YAML</summary>

Built-in sounds are named `falling_tone`, `glass`, `marimba`, `device_alarm` and `device_ringtone`. A sound of your own is `own:` and its ID: choose it in the action's UI mode, then switch to YAML to see it. `ring_for` is in seconds; `0` plays the sound once, without repeating.

```yaml
action: avertly.trigger
data:
  alarm_type: siren.burglary
  sound: device_alarm
  ring_for: 120
```

</details>

## Your own sounds

Add them once in Home Assistant; every device loads them in advance, so they play without a network.

1. Open the [Avertly page](https://my.home-assistant.io/redirect/integration/?domain=avertly) and select the cog icon in the **Avertly** row at the top of the list (**Configure** when you hover over it).
2. Select **Sounds**, then **Add sound**.
3. Enter a **Name**, choose the **File** and select **Submit**.

The sound then shows up by its name wherever you choose a sound.

- **Files:** MP3, Ogg, WAV, FLAC or M4A, at most 5 MB and 60 seconds. Avertly converts the file once and keeps only its own copy. At most 20 sounds of your own.
- **Short is best:** the sound loops while the alarm rings, so a few seconds that repeat well work better than a song. Silence at its end becomes a pause between repeats.
- **Converting needs ffmpeg** in Home Assistant, which Home Assistant OS and Container include. Without it, adding a sound tells you so; everything else works.

### On the devices

Each device downloads new sounds soon after they are added, and checks again regularly. Until it has a sound, an alarm with that sound plays the level's default sound instead; the app shows "Own alarm sounds not loaded yet" meanwhile. **Settings › Sounds** in the app marks each sound of your own that the device hasn't loaded yet; **Load from Home Assistant** there loads them right away.

### Rename or remove

Under **Configure › Sounds**, choose the sound.

- **Renaming** changes only the name: alarm types and automations keep using the sound.
- **Removing** isn't possible while an alarm type uses it; choose another sound there first. An automation that still names a removed sound fails with an error, so change it too. Devices delete the sound at their next sync, but never while an alarm is playing it.
