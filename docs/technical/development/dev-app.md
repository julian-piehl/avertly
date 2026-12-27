# Development build

How the development build "Avertly Dev" is told apart from the app, and the dev tools only it has.

- **Every build but the release** is the development build, package `de.rimuru.avertly.dev`: the debug build, and the release build shrunk with R8 for testing (`-Pavertly.debugSigned`, used by `dev/dev.py install --release`). Only a release build without that flag is `de.rimuru.avertly`: the release workflow's, and `dev/dev.py check`'s, which only proves that R8 works.
- **Next to the app:** it installs beside it, so the app can carry real alarms from a productive Home Assistant while the development build is tested against a test instance.

- **Never taken for the app:** a purple icon with a DEV band (`src/dev/res`, added to those builds), the name "Avertly Dev", a "Development version" band across the top of every screen (`AvertlyTheme`), on the alarm screen continued by a frame of purple and white stripes around it, so a test alarm shows at a glance whatever its color (no alarm color looks like stripes), every notification title starting with "DEV ·", and in HA the device's software version ending in "(Avertly Dev)". Channels need no own names: Android lists them under the app's name.
- **Its own pushes and login:** the app names its package (`BuildConfig.APPLICATION_ID`) when it registers; the integration accepts only these two packages and sends pushes and the fallback notification there ([../security.md](../security.md#push)). Its login callback is its package as scheme, through `/api/avertly/auth-callback/dev`.
- **One per device and Home Assistant:** pairing works per Companion device as before, so pairing one build with a Home Assistant replaces the other on that device; each alarm rings once.
- **Dev commands:** `dev/dev.py` only works with the development build and never touches the app ([Dev commands](dev-commands.md)). Unit and device tests run on it too, so they see its marks (`AppTest.marked`).

## Dev tools

Tapping the band opens the dev menu, on every screen including the alarm screen. While a tool changes how the app behaves, e.g. a fault, an amber badge on the band counts them ("active: 2"), so none is forgotten; the band itself stays purple, the mark of the development build; a tool reports that through `DevTools.activeCount`, the band never needs to know it. None of it reaches the app:

- **Own source set:** the tools' code, their screens, texts and the menu's manifest entry live in `src/dev` (`kotlin`, `res`, `AndroidManifest.xml`), which only the development builds are built from. The app's code knows only the `DevTools` interface with its hooks; the app is built with `src/app`, whose implementation does nothing, and the hooks' call sites check `BuildConfig.DEV_APP`, so R8 removes them too. Checked by searching the release APK's code, resources and manifest.
- **Tests** of the tools are in `src/testDebug`, which runs against the debug build.
- **English only:** the band, the "DEV ·" mark and the tools' texts are not translated; they are for development.

**Adding a dev tool:**

1. Its code and screen go in `src/dev/kotlin`, its texts in `src/dev/res/values/donottranslate.xml`, and a row for it in `DevMenuActivity`.
2. If it needs to act in the app's code, add a hook to `DevTools`: the real work in `RecordingDevTools`, an empty implementation in `NoDevTools` (`src/app`).
3. Call hooks in `src/main` only behind `if (BuildConfig.DEV_APP)`, so R8 also removes what the call builds, e.g. a label. Never name a class from `src/dev` in `src/main`: the app is built without it; the menu is started by its class name (`DevTools.MENU_ACTIVITY`).
4. Its tests go in `src/testDebug`. Then build the release APK and search its code, resources and manifest for the tool's names and texts: none may be there.

### Light or dark

"Device", "Light" or "Dark" for the app alone, to check a screen in both without changing the device's setting. It uses Android's own night mode per app (Android 12+): it applies at once, to system bars and resources too, and stays across restarts until set back. Older Android versions keep the device's setting.

### Hide dev marks

Hides the band and the alarm screen's stripes for 2 minutes, to see the screens and a test alarm as in the app. They come back on their own, and with a restart too, since nothing is saved (`DevMarks`), so the development build is never taken for the app for long; its name, icon and the "DEV ·" in notification titles stay. The menu can't be opened meanwhile, as the band is its way in. The screen below stays in place when the band comes back, so an open alarm screen keeps its page.

### Preview alarm screen

The real alarm screen with made-up alarms, to look at it without a test alarm's sound and vibration: an emergency, an alert, two alarms, a long text and an acknowledged one, in any alarm color or the level's own. Nothing rings, no notification appears and nothing reaches HA; acknowledging and ending act on the preview's alarms only, and like the real screen it closes once nothing is left. It shows without the band and stripes, since it can't be taken for a real alarm. It is a window of its own (`AlarmPreviewActivity`), so what the real one does beyond the screen is not there: showing above the lock screen, turning off in a pocket, holding the volume buttons. For those, a test alarm with the marks hidden.

### Faults

Switches that make things go wrong on purpose, to test the fallbacks. They stay on, across restarts too, until switched off (one by one or "Turn all off"), so a test can include restarting the app:

- **HA unreachable:** every API call fails before it is sent. Login and token refresh still work.
- **HA slow:** every API call waits 20 seconds first.
- **Status reports fail:** reports of alarm status get an error 500 without reaching HA.
- **Pushes 2 minutes late / 2 hours late:** every push counts as sent that much earlier, for the delay notice and the alarms that only notify; the later one wins.

The protocol is the API client's first interceptor and the faults its last: the protocol records every call's outcome, also one failing before it is sent (no address, the token refresh failed), and the faults act where the network would.

### Run now

Buttons for what otherwise runs on a schedule or after a push: self-test, key check, sound sync, expiring the access token (the next call refreshes it), revoking the login (the next token refresh gets HA's `invalid_grant`, so the app takes its real way out and has to be signed in again), and crashing the app, to test the [bug report](../system/bug-reports.md#in-the-app)'s crash path. Expiring and revoking start a self-test to make a call at once. Key rotation and the silent test are started in HA, with the device's "Renew key" and "Send silent test" buttons.

### Protocol

What passes between app and integration, newest first, to see what the app does and how long it takes:

- **Recorded:** every push as decrypted (also ignored ones, with the reason), and every call of the API client (method, path, status, duration, JSON bodies; other content such as sound files only by type and size). Pushes and calls on one alarm form one entry with the offset of each step since the push arrived, together with what the device did: ringing (with sound, call tone, vibration only or silently) and the alarm screen shown. A silent check's push and the self-test answering it form one too; everything else is an entry of its own. Filters: alarms, checks, other.
- **Kept:** in memory only, the last 200 entries, an alarm's first and latest 100 steps (the alarm screen fetches the details every 15 seconds); gone when the app restarts. Each entry can be copied as text, marked sensitive, so Android does not show it in its clipboard preview.
- **Secrets:** every `key` and `code` field is hidden as it is recorded, and a body that is not readable as JSON, such as one cut off at the size limit, is recorded only by its size. The login and token calls use another client, so they are not recorded ([../security.md](../security.md#logging)).
- **Reading:** entries open on a tap and stay open until tapped again, so opening one does not move the list. An open entry's header stays pinned at the top while its steps scroll by, so it closes from anywhere in them.
