---
description: "Acknowledging silences your own device and tells Home Assistant you saw the alarm; ending stops it on every device. How else alarms end, and what several devices of one person do."
---

# Acknowledge and end

An alarm can be acknowledged or ended, and the two mean different things:

- **Acknowledge** says "I've got it". The alarm stops ringing on your device, and Home Assistant learns who acknowledged it. Everyone else's device keeps ringing.
- **End for everyone** says "it's over". The alarm stops on every device.

For a fire or a burglary that difference matters: one person who saw the alarm shouldn't silence it for the whole family. Ending is a deliberate step of its own.

## Acknowledge

Drag the slider at the bottom of the alarm screen across. It has to go almost all the way, so a touch while taking the device out of a pocket doesn't count. The alarm screen then closes, and the alarm stays as a silent notification until it ends. Opening it shows who acknowledged so far:

![Screenshot of an acknowledged smoke alarm: "Acknowledged by you" below the times, and a Close button instead of the slider](../screenshots/app/alarm-acknowledged-light.png#gh-light-mode-only)
![Screenshot of an acknowledged smoke alarm: "Acknowledged by you" below the times, and a Close button instead of the slider](../screenshots/app/alarm-acknowledged-dark.png#gh-dark-mode-only)

While an alarm rings, the volume buttons do nothing, and the screen turns off while the device is in a pocket or bag, so nothing can be pressed by accident.

## End for everyone

**End for everyone** is on the alarm screen and in the alarm's notification, and asks once more before it ends the alarm. On a locked device, Android asks you to unlock first.

Whether recipients may end an alarm is set per alarm type with **Anyone may end it for everyone**, on by default. Turned off, only Home Assistant administrators and automations can end it, e.g. for a burglary alarm that only the alarm system may end.

## How else an alarm ends

- **In Home Assistant:** with the action **Avertly: End alarm**, in an automation or a script, e.g. once the smoke detector is clear again. Turning off the alarm type's siren does the same.
- **By itself:** with **Auto end after** in the alarm type, if nobody ended it before.
- **On acknowledgement:** **Ends when acknowledged** in the alarm type: never (the default), on the first acknowledgement (e.g. the doorbell: done as soon as someone saw it), or once everyone acknowledged.

When an alarm ends, its notification turns into a short note saying who ended it, which disappears after 10 minutes. The app keeps ended alarms for 7 days in its history.

## Several devices of one person

Someone with Avertly on several devices, signed in with the same Home Assistant user, only needs to acknowledge once: their other devices stop ringing too and show on which device it was acknowledged. Other people's devices keep ringing.

A device that several people share, such as a wall tablet, is signed in with only one of them. So that it keeps ringing until someone acknowledges on the tablet itself, turn off **Sync acknowledgements** on its device in Home Assistant.

## In Home Assistant

Home Assistant knows at every moment who acknowledged an alarm and how it ended. The logbook shows it, and automations can react to it, e.g. call the neighbor when nobody acknowledged within 2 minutes.
