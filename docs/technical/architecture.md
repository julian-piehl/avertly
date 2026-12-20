# Architecture

Avertly turns Home Assistant (HA) alarms into real full-screen alarms on Android: shown above the lock screen like an incoming call, with actions, and ringing through silent mode when the alarm is critical.

It consists of two parts in this repository:

- **Integration** (`custom_components/avertly/`): manages alarm types, recipients and devices in HA and sends alarms.
- **Android app** (`android/`, package `de.rimuru.avertly`; the development build `de.rimuru.avertly.dev`): receives alarms and shows them.

## Transport

Alarms travel through the official HA Companion app. The integration calls `notify.mobile_app_*` with a `command_broadcast_intent` addressed to the package `de.rimuru.avertly`, or `de.rimuru.avertly.dev` for a device with the development build ([development/dev-app.md](development/dev-app.md)); the app names its package when it registers. A dedicated relay may be added later as a second channel.

Alarm flow (two stages):

1. The integration sends a small encrypted broadcast through the Companion app.
2. The app starts ringing as soon as the broadcast arrives.
3. The app then fetches the details from the integration's HTTP API.
4. If fetching fails, the alarm stays a simple alarm with acknowledge.
5. The app reports status back: delivered, displayed, acknowledged.
