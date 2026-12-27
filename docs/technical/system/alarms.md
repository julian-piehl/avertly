# Alarms

How an alarm behaves on both sides: its level, how it rings, several at once, how it is acknowledged and ended, and how it looks. The user's view of the same is in [How Avertly works](../../user/how-it-works/levels.md); how the app does it is in [app/alarming.md](../app/alarming.md).

## Levels

The level decides how far an alarm may go to reach someone. Icon, color and sound are separate choices.

| Level       | For                                       | Silent mode and Do Not Disturb                            | Shows as                      |
| ----------- | ----------------------------------------- | --------------------------------------------------------- | ----------------------------- |
| `emergency` | everyone has to react at once, e.g. smoke | rings through both, except Total silence                  | full screen, sound, vibration |
| `alert`     | someone should answer, e.g. the doorbell  | follows the device's sound profile: ring, vibrate, silent | full screen                   |
| `info`      | a notice without urgency                  | follows the device's sound profile                        | a normal notification         |

## Ringing

- **The app plays** sound and vibration itself, in a short-lived foreground service, so it controls the stream, the volume and how long; `emergency` on the alarm stream, `alert` on the ring stream. Starting it from the background is allowed because the app is exempt from battery optimization. If the service cannot start, a notification channel with a looping sound takes over ([app/alarming.md](../app/alarming.md#ringing)).
- **Full volume from the start**, and vibration always runs. **Why** no slow ramp as in wake-up alarms: it would leave a sound played once, or a short ring time, quiet; and an `alert` already follows the ringer volume.
- **Ring time:** `emergency` rings 5 minutes, `alert` 1 minute; whoever has not heard it by then will not later. An alarm type or a single alarm can choose another, up to 30 minutes, or once through ([sounds](sounds.md)). `info` rings once through its notification channel. After the ring time the alarm stays on screen and in its notification, silent, until it is acknowledged or ended.
- **Never at full volume at the ear:** during a call the alarm is a discreet tone in the call and the time does not count; with headphones it plays on the device's speaker only, and music pauses ([app/alarming.md](../app/alarming.md#safe-for-the-ears)).
- **Safe in a pocket:** the screen turns off while the proximity sensor is covered, acknowledging takes a slide, and the volume buttons do nothing while it rings ([app/alarming.md](../app/alarming.md#alarm-screen)).

## Several alarms

- Every active alarm is kept, with its own notification, and only one sound plays at a time; a new alarm never restarts it.
- The alarm screen shows the unacknowledged alarms as pages, the highest level first and the newest first within a level, with a row above them: "Alarm 1 of 2" between **Previous** and **Next**, each only where there is an alarm to go to. Moving acknowledges nothing; swiping works too. Dots instead of the row would not say that you can swipe, or how. A new alarm of the same or a higher level comes to the front with a short "New alarm" notice; a lower one waits behind. The shown alarm stays shown when others end or arrive behind it.
- **Acknowledge** applies to the alarm shown only: each alarm is acknowledged after it was seen, since HA reports who saw what. Acknowledging one silences sound and vibration for all others on the device; they stay on the screen until each is acknowledged. An alarm that arrives later rings again.
  - Why no "Acknowledge all": it acknowledged alarms nobody had looked at, and a second slider below the first was easy to hit by mistake.

## Acknowledge and end

- **Acknowledge** is per person: "I've got it". It stops the ringing on that person's device, and on their other devices too unless one turned off _Sync acknowledgements_; everyone else's device keeps ringing.
- **End** is for everyone: "it's over". **Why** two steps: for smoke or a burglary, ending has to be a deliberate act, never a side effect of acknowledging.
- **Who may end:** an alarm type decides whether everyone may end its alarms for everyone, in the app and through HA; otherwise only administrators and automations may ([security](../security.md#actions-and-entities-integration)).
- **Ending by itself:** an alarm type, or a single alarm, can end it after a time (`auto_end_after`), on the first acknowledgement, or once every recipient acknowledged (`end_when_acknowledged`: `never`, `first`, `all`). **Why** not on acknowledgement by default: acknowledged means someone is on it, not that the cause is gone.
- **Reaching the devices:** an ended alarm is sent to every device that received it. A device that misses it stops at its ring time anyway, and drops the alarm at its next sync.

## Look

Icon and color are only the alarm's look: the level still decides Do Not Disturb and full screen, and the sound is chosen apart. Both are optional, set per alarm type and overridable per alarm. Without them, or with one the app does not know, the app uses the level's: `red` for emergency, `deep-orange` for alert, `blue` for info, so an alarm looks the same whether its color is set or not, on the alarm screen, in notifications, in the history and in the docs' screenshots.

- **Icons** are Material Design Icons (`mdi:…`), picked with HA's icon selector. The app draws them with the Companion app's library, so they look alike; other icon sets are refused, as the app could not show them.
- **Colors** are HA's theme colors by name (`red`, `deep-orange`, `blue-grey` …), chosen from a list, since HA has no selector for named colors in forms. The user docs show every one: [Alarm colors](../../user/customize/colors.md).
- **How the colors are made:** `dev/alarm_colors.py` derives the alarm screen's colors from HA's color in OKLCH, one set for light and dark mode: an alarm mostly comes at night, and a bright screen would dazzle. The background is a dark shade of the color, darker towards the bottom; each color keeps its place in lightness, only lowered, so light and dark colors stay apart. The glow behind the icon, the icon's circle and the slider's thumb carry the color most, the slider's track is off-white with a hint of it. Yellow, lime and amber keep a bright circle with a dark icon, and yellow's and amber's dark tones turn 22° towards orange, since darkened they look olive. The script checks WCAG contrast for every pair (4.5:1 for text, 3:1 for the icon, the slider's thumb and the mark on any surface) and fails rather than produce an unreadable color; `--preview` writes a page with the screen in every color to check by eye.
- **Left out:** `primary` and `accent` depend on the theme. `white` and `light-grey` would look like black wherever the app needs a color with contrast (history, notification, slider), and a white alarm screen reads like any other app.
- **Black** is for alarms like "find my device": a true black alarm screen, dark on OLED displays, with a light grey circle and slider, nothing pure white. Where it marks an alarm outside its screen, it is the strongest neutral of the mode: black in light, white in dark.
