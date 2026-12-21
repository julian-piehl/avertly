# Alarm levels

Every alarm has one of three levels, which decide how far it may go to reach you: whether it rings on silent, whether it takes the whole screen and how long it rings. Icon, color and sound are separate choices, see [Icons and texts](../customize/icons-and-texts.md), [Alarm colors](../customize/colors.md) and [Sounds](../customize/sounds.md).

## Emergency

For moments when everyone has to react at once: smoke, a burglary, water in the basement.

- Rings at full volume, also when the device is on silent or vibrate and in Do Not Disturb. Only Total silence, or a Do Not Disturb mode set to block alarms, mutes it; the app warns you while one of them is on.
- Shows full screen above the lock screen, like an incoming call.
- Rings for 5 minutes, unless the alarm type sets another time of up to 30 minutes. After that the alarm stays on the screen, silent, until someone acknowledges or ends it.
- Plays by default the falling tone of the German unified emergency signal (DIN 33404-3), unlike any ringtone or wake-up sound. An alarm type can choose another sound.

## Alert

For something that needs you, but may follow how your device is set: the doorbell, the freezer door left open.

- Rings like a call: with the ringer's volume, only vibrating on vibrate, quiet on silent or in Do Not Disturb.
- Shows full screen above the lock screen anyway, so you see it as soon as you look at the device.
- Rings for 1 minute, unless the alarm type sets another time, by default with a glass-like chime.

## Info

A notice without urgency: the washing machine is done.

- A normal notification with a short marimba sound, played once. It follows the device's notification settings, where you can also change its sound (Avertly's category **Information**).
- No alarm screen; tapping the notification opens the app.
- Sound and ring time can't be chosen in Home Assistant.

## In a call or with headphones

An alarm never plays loudly at your ear:

- **In a call,** device or internet call, nothing plays on the speaker. You hear a short tone in the call every 5 seconds, like a second incoming call, and the device vibrates. If the alarm isn't acknowledged by the end of the call, it rings out loud again.
- **With headphones** the alarm plays on the device's speaker only, at full volume. Music pauses and resumes afterwards.

## Several alarms at once

Every alarm stays until it is acknowledged or ended, but only one sound plays. A new alarm of the same or a higher level comes to the front; a lower one waits behind the current one. With several alarms, a row at the top shows how many there are, with **Previous** and **Next** to move between them. Each alarm is acknowledged on its own, but acknowledging one silences the others until they are acknowledged too; a new alarm rings again.

![Screenshot of the alarm screen with two alarms: "Alarm 1 of 2" and Next above "Smoke in the kitchen"](../screenshots/app/alarm-several.webp)
