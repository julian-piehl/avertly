---
description: "A template per recurring alarm, such as smoke or a water leak, with its text, level, recipients, look, sound and how it ends."
---

# Alarm types

An alarm type is a template for a recurring alarm: smoke, a water leak, the doorbell. It holds everything about the alarm (texts, level, recipients, look, sound, how it ends), so an automation only has to name it. [Your first alarm](../start/first-alarm.md) walks through creating one; this page explains every option.

## Add, change, remove

On the [Avertly page](https://my.home-assistant.io/redirect/integration/?domain=avertly) in Home Assistant, each alarm type is a row of its own:

- **Add:** select **Add alarm type**.
- **Change:** select the cog icon in the alarm type's row (**Change alarm type** when you hover over it). Changes apply to the next alarm; alarms that are ringing stay as they are.
- **Rename** or **Delete:** open the three-dot menu in the same row. Automations that name a deleted alarm type fail with an error, so change them first.

![Screenshot of the Avertly page in Home Assistant: Add alarm type at the top, below it each alarm type in a box of its own with a cog icon and a three-dot menu; the menu of Burglary is open with Rename and Delete](../screenshots/ha/alarm-type-menu-light.png#gh-light-mode-only)
![Screenshot of the Avertly page in Home Assistant: Add alarm type at the top, below it each alarm type in a box of its own with a cog icon and a three-dot menu; the menu of Burglary is open with Rename and Delete](../screenshots/ha/alarm-type-menu-dark.png#gh-dark-mode-only)

Each alarm type gets a device of its own, named after it, with a counter of its alarms and an event entity for dashboards and statistics. Alarm types are set up only here, not in YAML; automations in YAML name them, see [Your first alarm](../start/first-alarm.md).

## Text and level

- **Name:** shown in Home Assistant and in the app's history, e.g. `Fire`.
- **Level:** **Emergency**, **Alert** or **Info**; what each does on the device: [Alarm levels](../how-it-works/levels.md).
- **Title:** shown large on the alarm screen. Empty: the name.
- **Text:** details below the title. Empty: no text.

## Recipients

Who gets the alarm: **All devices** (the default), or the devices of chosen **People**, chosen **Devices**, or both. How the choices combine: [Choosing recipients](people-and-devices.md#choosing-recipients).

## Look

- **Icon:** shown on the alarm screen, in the notification and in the history. Any icon of Material Design Icons (`mdi:`). Empty: the level's icon. More: [Icons and texts](../customize/icons-and-texts.md).
- **Color:** colors the alarm screen, the notification and the history. Empty: the level's color, red for emergency, deep orange for alert, blue for info. All colors: [Alarm colors](../customize/colors.md).

## Sound

Only for emergency and alert; info alarms play their notification sound once.

- **Sound:** a built-in sound, the device's alarm sound or ringtone, or one of your own. Empty: the level's sound, the falling tone for emergency and glass for alert. All sounds, and how to add your own: [Sounds](../customize/sounds.md).
- **Ring for:** seconds the device rings, at most 30 minutes; `0` plays the sound once without repeating. Empty: 5 minutes for emergency, 1 minute for alert. The alarm stays on the screen after it stops ringing.

## Ending

- **Auto end after:** ends the alarm for everyone after this time if nobody ended it, up to 24 hours (86400 seconds). Empty: never by itself.
- **Ends when acknowledged:** **Never** (the default), **On the first acknowledgement**, e.g. for the doorbell, or **When everyone acknowledged**.
- **Anyone may end it for everyone:** on by default. Turned off, only administrators and automations may end it, not the recipients in the app.

More on this: [Acknowledge and end](../how-it-works/acknowledge-and-end.md).

## One type or several?

Make one alarm type per situation that should look, sound or reach people differently, not one per sensor. All smoke detectors can share the type "Smoke": the automation names the room in the title, see [Change an alarm per automation](../customize/per-alarm.md). An automation can also send an alarm without any type, with its own title and level.
