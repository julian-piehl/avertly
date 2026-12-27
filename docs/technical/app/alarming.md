# Receiving and alarming

How the app receives an alarm, rings, shows it and reports back to Home Assistant. What alarms do from the user's view, the same on every device, is in [Alarms](../system/alarms.md); this page is the Android side.

## Receiving

- **Receiver:** `de.rimuru.avertly.push.PushReceiver`, exported, action `de.rimuru.avertly.action.PUSH`. It decrypts, applies the payload checks and stale-alarm rules of the [protocol](../system/protocol.md), then starts the alarm.
- **Anyone may send to it;** only valid envelopes have an effect.
- **A force-stopped Avertly still receives:** the Companion app sends an explicit broadcast, which Android delivers to a stopped app ([protocol](../system/protocol.md#broadcast)).

## Full screen

- **Full-screen intent:** a notification with one opens the alarm activity above the lock screen and turns the screen on. Since Android 14 this needs the full-screen intent permission (`canUseFullScreenIntent`), which the user can revoke; setup links to its settings page.
- **While the device is in use** Android shows the alarm only as a banner. Like an incoming call, it becomes the full-screen alarm once the screen turns off: the service posts the alarm again as a new notification, because Android evaluates full-screen intents only for new notifications, not for updates.
- **Without notification permission** Android still lets the service ring but hides its notification, so neither the full-screen intent nor the stop action exist. Opening the app while an alarm rings shows the alarm screen with its stop button; the test alarm opens it directly the same way. Setup lists the permission as missing.

## Ringing

- **A foreground service** of type `mediaPlayback` plays, started from the background thanks to the battery optimization exemption. It exists once and plays for the most important alarm; a new alarm never restarts the sound.
- **Streams:** `emergency` on the alarm stream (`USAGE_ALARM`) at full volume, through silent mode and Do Not Disturb, with the previous alarm volume restored afterwards; it is kept on disk (`AlarmVolume`), so it comes back at the next start also if the process died while ringing. `alert` on the ring stream, so ringer volume, vibrate, silent and Do Not Disturb apply as set.
- **Do Not Disturb** lets alarms through as Android sets it up. Total silence, or a mode set to block alarms, mutes the alarm stream for every app, Avertly included, whatever its volume (seen on the Android 16 emulator). No app gets around that without the right to change Do Not Disturb itself, so the self-test reports it (`alarm_sound`): Android marks the alarm stream muted exactly then, and not under normal Do Not Disturb or "Alarms only".
- **Ring time:** the alarm's `ring_for`, else 5 minutes for `emergency` and 1 minute for `alert`; more than 30 minutes is cut to 30. Afterwards the alarm stays on screen and in its notification, silent. Acknowledging one alarm silences the others the same way (`silenced`), until a new alarm arrives. One that rings once plays its sound through without looping and vibrates once; without a sound, e.g. on vibrate, it is done after that vibration.
- **The sound** is the alarm's ([sounds](../system/sounds.md)), by default the app's own per level (`res/raw/sound_*`, from `dev/alarm_sounds.py`). A sound that can't play is replaced by the level's, then by the first system alarm sound; without any, vibration and the alarm screen remain.
- **Without a gap:** `SoundPlayer` sets up the player, and the Sounds page uses it too, so a preview sounds like the alarm. MediaPlayer's own looping restarts the decoder after every pass, an audible stumble; so a looping sound always has its next pass prepared in a second player, which Android starts without a gap (`setNextMediaPlayer`).
- **Only one sound at a time:** a single player, stopped before any new start. A higher level, or an alarm in front with another sound, takes the sound over instead of adding one; one with the same sound changes nothing. A new vibration replaces the running one, since a device has one vibration motor.
- **Failures:** a sound that fails while playing gives way to the next in the same order and is not tried again for that alarm, so one that always fails cannot loop; the service logs start, stop and failures, never contents.
- **Fallback channel:** if the service can't start, a notification on a channel with a looping sound takes over, one channel per level. An `emergency`'s rings the falling tone on the alarm stream and bypasses Do Not Disturb. An `alert`'s rings glass on the ring stream without the bypass, so it follows the device profile as the service would: vibrate and silent mute the ring stream, so it only vibrates, or on silent stays quiet. Once the service rings an alarm, that alarm's fallback notification is removed.
- **Power button:** Android cancels every app's vibration, alarms included, when the power button turns the screen off (not on timeout). The service starts it again right away, which Android then leaves running, and brings up the full-screen alarm.

## Safe for the ears

`Listening` follows the audio mode and the connected outputs while the service runs: on Android 12+ through listeners, below by reading the mode every second. It switches the moment a call starts or ends or headphones come or go.

- **In a call** (audio mode in call or in communication: device and VoIP calls and voice messages held to the ear; a device that only rings doesn't count):
  - nothing plays on the speaker and the alarm volume stays;
  - every 5 seconds a short call-waiting tone (`ToneGenerator`, 60 % of the call's volume) plays in the call audio, like a second incoming call; vibration and the alarm as a pop-up stay;
  - an `alert` does this only where it would sound at all (ringer on, no Do Not Disturb);
  - the time in the call doesn't count toward the ring time (`quiet_since`, `quiet_seconds` in the stored alarm), so an alarm that rang when the call started rings its remaining time loudly afterwards; one that rings once plays its one discreet round.
  - **Why the audio mode:** it needs no permission, while the call state API would need the "Phone" permission and misses VoIP calls.
- **With headphones** (wired, USB, Bluetooth, BLE, hearing aids, also line out): the sound goes to the device's speaker only (`setPreferredDevice`), at full volume, and the headphones get nothing. Android would play alarm sound on both at the same volume; Samsung already keeps it off Bluetooth headphones, others may not.
  - A car or a speaker over plain Bluetooth looks the same without the "Nearby devices" permission and is treated alike. Seen on the Samsung in Android Auto: the sound comes from the device's speaker only, and the car's music pauses.
  - Below Android 9, which can't route, the alarm volume is not raised while headphones are connected.
- **Nothing in the headphones at the same time:** on the Samsung, a cue in the headphones while the speaker played made the siren stutter on some passes, also as media sound; so a second sound on another output is left out ([ideas](../planning/ideas.md)).
- **Music pauses** while the alarm sound plays (transient audio focus) and resumes afterwards; in a call the call keeps it.

## Alarm screen

- **Pocket protection:** while the alarm screen is shown, the proximity sensor turns the screen off when covered, like during a device call (`PROXIMITY_SCREEN_OFF_WAKE_LOCK`), so nothing can be touched; taken out, it turns on again. The power button turns it on even while covered, and Android then ignores the sensor until it changes (`PowerManagerService.interceptPowerKeyDownInternal`), so a faulty sensor can't keep the screen dark.
- **Slider:** "Acknowledge" must be dragged almost across, against touches while taking the device out; a long press would trigger by accident just as easily. The label is short, so it fits beside the thumb in every language and looks centered; the thumb's arrow and its nudge show that it slides. It grows with its label at large font sizes and is excluded from the system's back gesture. Screen readers get it as a plain button.
- **Volume buttons** do nothing while an alarm on the screen rings, so a press in a pocket can't turn it down. With the screen turned off by the power button they reach the system as usual.
- **Look:** obviously an alarm, readable at a glance and half asleep, without dazzling at night. From top to bottom: the level and the alarm type ("Emergency · Fire", the type once the details are known), the icon in a circle of the alarm's color with a soft halo, the title, the text, and "Since 3:12 AM · 2 min"; at the bottom the slider and, where allowed, "End for everyone" as an outlined button. The background is a dark shade of the alarm's color, darker towards the bottom, with a glow of it behind the icon; only the circle and the slider's thumb show the color in full. The same in light and dark mode: a light alarm screen dazzles at night, the dark one works in both, and a bright screen in the alarm's color, the earlier look, did the same. Acknowledged, the background darkens, one line says who acknowledged ("Acknowledged by you and Anna"), and Close replaces the slider. Without an icon or color, or with ones this version doesn't know, the level's look stays ([look](../system/alarms.md#look)).
  - **Motion,** only while the alarm waits to be acknowledged: an emergency sends two rings from the icon's halo (3 s each, 1.5 s apart, fading in, growing to 1.6 times), since it needs you now; the glow breathes between 75 % and full every 4 s; the slider's thumb nudges 12 dp to the right after about a second, then every 6 s, so everyone sees that it slides. The text never moves. Acknowledged, or with animations turned off in Android's settings, nothing moves. All parts run on one clock (`AlarmMotion`), so the docs' screenshots freeze them at the same moment. Well below WCAG's limit of three flashes a second.
  - **Type:** Material 3's scale in `sp`, so the system font size applies: the title Display small (Headline medium from three lines), the text Title large, a text of more than two lines 18/28 and start-aligned, since centered lines read badly; everything else Body large. Spacing on the 8 dp grid.
  - **Nothing is cut off:** the level line ends in "…" only in the type's name; the title and text are shown in full. What doesn't fit scrolls, visibly: the icon shrinks first, then the text fades out at the lower edge, a scrollbar shows how much is left, and a button ("Show more") scrolls on. The level line and the actions never scroll.
  - Icons come from `io.github.timoptr:mdi-icons`, the Companion app's MDI catalog (about 1.1 MB of the APK).
  - Colors come from `ui/common/AlarmColors.kt`, generated by `dev/alarm_colors.py`.
- **Window sizes:** the layout follows the window, not the device (`alarmLayout`), so it also changes when a foldable opens or in split screen. The actions are at most 360 dp wide everywhere, so the slider asks the same thumb movement as on a phone, and a tablet can be acknowledged with one hand; content starts below the status bar and camera cutout and ends above the navigation bar, whose icons are light, as the screen is dark in light mode too. With several alarms, the pages slide across the whole width, beyond the margin, so an alarm leaves the screen at its edge.
  - **Phones in portrait and open foldables:** the alarm above, the actions below, in a column of at most 560 dp; below 700 dp height the icon is 64 dp instead of 128.
  - **Tablets in portrait** (600 × 960 dp and more): the same with a 160 dp icon and the type one step larger.
  - **Tablets in landscape** (840 dp wide and more): the icon and the alarm on the left, the actions on the right.
  - **Under 480 dp high,** phones in landscape: side by side without the icon; also under 480 dp wide, a flip phone's outer screen: no icon, the alarm scrolling above the actions, smaller type.
- **Details** (type name, who acknowledged, whether the app may end it) are fetched after the push; without them the alarm stays a simple alarm. While the alarm screen is visible they are refreshed every 15 seconds, never in the background.

## Acknowledge and end

- **Acknowledge** stops the ringing on this device, reports it and takes the alarm off the alarm screen, which closes once no unacknowledged alarm is left.
- **Afterwards** the alarm stays as an ongoing silent notification ("acknowledged by you") until it ends. Tapping it opens the alarm again, so it can still be ended for everyone and shows who else acknowledged.
- **Acknowledged on another device** of the same person: an `acknowledged` push stops it the same way without a report, and the alarm shows "acknowledged by you on <device>". The sync applies it too if the push got lost.
- **The device's own test alarm** ends when acknowledged, since nobody else takes part.
- **End for everyone** is offered only if the alarm type allows it, and asks for confirmation. On a locked device the button stays visible, but Android asks to unlock first ([security](../security.md#android)).

## Notifications

- **One per alarm,** grouped under a summary ("2 active alarms") once there are several, sorted like the alarm screen. The ringing one is the service's notification, colorized by Android.
- **Content:** the alarm's icon (as a white status bar mask) and color (the light mode's, since Android adapts it), else the level's; the alarm's title, so the alarm type name only appears in the history details; a running time since the alarm started. An info alarm's notification opens the app.
- **Buttons:** acknowledge, and end for everyone, which opens the alarm screen with the confirmation.
- **When an alarm ends,** its notification turns into a short silent note that disappears after 10 minutes: "Ended:" and the alarm's title (a prefix that reads right with any title in every language), and who ended it, automatically or in Home Assistant. Ending it on this device needs no note.
- **Swiping away:** since Android 14 users can dismiss even ongoing notifications while the device is unlocked, and nothing allowed prevents it. An unacknowledged alarm's notification is posted again right away, since acknowledging must stay a deliberate tap: HA and automations treat it as "someone is on it". An acknowledged alarm's notification stays gone.
- **No Live Updates** (Android 16): Google rules them out for alerts and for activities started by others.

## Reports to Home Assistant

- **Status reports and ending** go through WorkManager with a network constraint and retries: delivered when the push arrives, displayed when the alarm screen opens, acknowledged on the button.
- **A network is not HA:** away from home HA may answer only on the home network, and WorkManager's backoff (exponential from 15 seconds) grows to hours meanwhile. So waiting reports and ends start over at once (`AlarmWork.retryWaiting`, with REPLACE, which resets the backoff; only those that failed, never one that runs) whenever HA is likely reachable again:
  - another report or sync got an answer from HA;
  - the app comes to the front;
  - the default network changes while the process runs (`NetworkMonitor`).
- **Tags carry the input:** WorkManager tells only the tags of waiting work, not its input, so each request repeats its alarm, status and time as tags.
- **Sync** of the active alarms on app start (waiting for the network if needed) and after a delayed alarm: alarms ended in HA stop, missed ones follow the stale-alarm rules.

## Storage

- **Active alarms** are kept in a store saved to disk, encrypted like the history, so they survive the app process being killed: push content, details from the API, local status and the ring time used.
- **Storage never stands between a push and the ringing:**
  - a failed save keeps the alarm in memory, and the sync with HA fills the gap after a restart;
  - a damaged store file starts empty, and HA hands out key, alarms and login again;
  - a failing background task is logged by type only, instead of taking the process, and a ringing alarm, down.
