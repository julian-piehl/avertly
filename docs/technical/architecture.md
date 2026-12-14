# Architecture

Avertly turns Home Assistant (HA) alarms into real full-screen alarms on Android: shown above the lock screen like an incoming call, with actions, and ringing through silent mode when the alarm is critical.

It consists of two parts in this repository:

- **Integration** (`custom_components/avertly/`): manages alarm types, recipients and devices in HA and sends alarms.
- **Android app** (`android/`, package `de.rimuru.avertly`): receives alarms and shows them.

## Transport

Alarms travel through the official HA Companion app. The integration calls `notify.mobile_app_*` with a `command_broadcast_intent` addressed to the package `de.rimuru.avertly`. A dedicated relay may be added later as a second channel.

Alarm flow (two stages):

1. The integration sends a small encrypted broadcast through the Companion app.
2. The app starts ringing as soon as the broadcast arrives.
3. The app then fetches the details from the integration's HTTP API.
4. If fetching fails, the alarm stays a simple alarm with acknowledge.
5. The app reports status back: delivered, displayed, acknowledged.

**Pairing app ↔ Companion device:** automatic. After registration the integration sends a one-time code to every Companion device of the registering HA user. It is encrypted with the new installation's key, so only that app can read it; other phones drop the silent broadcast. The app confirms the code through the API, which links the installation to that Companion device. If the device was already linked, for example after reinstalling the app, the new installation replaces the old one. The app waits 30 seconds for the code, matching HA's resend cooldown, and says after 10 seconds that it takes longer than usual; only when nothing arrived does it point to the Companion app and offer to send again, so there is never a second run alongside the first.

**Acknowledge vs. end:**

- _Acknowledge_ applies to one person only; the alarm keeps ringing for everyone else.
- _End_ applies to everyone. For fire or burglary it is a deliberate action, not a side effect of acknowledging.

## Levels

Levels are configurable sets of properties and can be extended later. Three levels ship first:

| Level       | Purpose                                        | Silent / Do Not Disturb                             | Display                       |
| ----------- | ---------------------------------------------- | --------------------------------------------------- | ----------------------------- |
| `emergency` | Alert everyone immediately, e.g. fire          | Bypassed, except Total silence                      | Full screen, sound, vibration |
| `alert`     | Needs interaction, carries info, e.g. doorbell | Follows the phone profile: sound, vibrate or silent | Full screen anyway            |
| `info`      | Notice without urgency                         | Follows the phone profile                           | Normal notification           |

Sound and vibration:

- The app plays sound and vibration itself through a short-lived foreground service. Starting it from the background is allowed because the app holds the battery optimization exemption.
- Fallback if the service cannot start: a notification on a channel with a looping sound, one per level, so an `alert` still follows the phone profile.
- The sound plays at full volume from the start, like an emergency signal, and vibration always runs. There is no slow ramp up as in wake-up alarms: it would leave a sound played once or a short ring time quiet, and how loud an `alert` is already follows the ringer volume.
- During a phone call the app alerts the user, but discreetly.
- Sound and channel settings stay changeable afterwards.
- Auto-ending without reaction is configurable per alarm type.
- Sound and ring time are chosen per alarm type, see [Alarm sounds](#alarm-sounds).
- The alarm screen must protect against accidental touches in a pocket: the screen turns off while the proximity sensor is covered, acknowledging needs a slide, volume buttons do nothing (see [android-app.md](android-app.md#alarms)).
- **Maximum ring time:** `emergency` rings for at most 5 minutes, `alert` for 1 minute; whoever does not hear it by then will not later. The alarm then stays on screen and in its notification, silent, until acknowledged or ended. An alarm type can ring shorter, see [Alarm sounds](#alarm-sounds).
- **Several alarms:** every active alarm is kept, with its own notification. Only one sound plays, and a new alarm never restarts it. A new alarm of the same or a higher level comes to the front with a short "New alarm" notice and "Alarm 1 of 2" in the header; a lower one only shows as "+1 more". "Acknowledge" applies to the shown alarm, "Acknowledge all" appears with more than one; the next alarm then rings only if its maximum ring time is not used up.
- **Status reports and ending** from the phone must not get lost: they are queued with WorkManager and retried once the network is back, also after the app process was killed or the phone restarted. On app start and for a delayed alarm the app syncs the active alarms from the API.

### Alarm look

Icon and color of an alarm are only its look; the level decides Do Not Disturb and full screen, the sound is chosen apart (see [Alarm sounds](#alarm-sounds)). Both are optional, set per alarm type and overridable per alarm; without them, or with one the app does not know, the app shows the level's icon and color.

- **Icons** are Material Design Icons (`mdi:…`), picked with HA's own icon selector. The app draws them with the same library as the Companion app, so they look alike; other icon sets are refused, since the app could not show them.
- **Colors** are named like HA's theme colors (`red`, `deep-orange`, `blue-grey` …), chosen in a dropdown, since HA has no named color selector for forms. The app holds a light and a dark shade of each, generated by `dev/alarm_colors.py` from HA's value: the hue is kept in OKLCH (perceptually even), each role gets a fixed lightness, and every pair is checked for WCAG contrast (4.5:1 for text, 3:1 for the slider and for the mark on any surface), so the script fails instead of a color being unreadable.
- **Left out:** `primary` and `accent` depend on the theme; `white` and `light-grey` would look like black wherever the app needs a color with contrast (history, notification, slider), and a white alarm screen reads like any app.
- **Black** stays for alarms like "find my phone": a black alarm screen with white text in light and dark mode; where a contrasting color is needed it is the strongest neutral of the mode, black in light, white in dark.

### Alarm sounds

Each level has a sound of its own, so an alarm is recognizable by ear and sounds the same on every phone; an alarm type may choose another and ring shorter, overridable per alarm. The level still decides the stream (alarm or ring), Do Not Disturb and the maximum ring time.

- **Defaults:** `emergency` plays the falling tone of DIN 33404-3 (the German unified emergency signal, 1200 to 500 Hz once per second), unmistakable and unlike any wake-up sound; `alert` a glass-like two-tone chime; `info` a short marimba figure. The phone's ringtone is no default: an alert would sound like a call.
- **Test alarms** (HA's button, the app's test and its local test) are `emergency` alarms at full volume, so they prove the whole path, but play glass instead of the falling tone: the evacuation signal out of nowhere makes people panic and fear the test button, and the stream and volume, not the sound, are what a test proves. The falling tone can be heard on the Sounds page.
- **Who plays:** the alarm service plays `emergency` and `alert`, so looping, ring time and "only one sound at a time" stay in the app. `info` rings once through its notification channel, so it follows the phone's notification settings and can be changed there.
- **Choices:** `default` (the level's sound, decided by the app), a built-in sound, the phone's alarm sound or ringtone, or an own sound. Only `emergency` and `alert` can choose; an own sound for `info` would need the app to play it next to a silent notification and is left for later.
- **Stable names:** HA never stores the default, only `default`, so the defaults can change with an app update. Built-in sounds are named for their character (`falling_tone`, `glass`, `marimba`), not their role: who picks "glass" for a doorbell wants that sound. A sound may be improved under its name but never renamed or removed; an unknown name plays the default.
- **Channel sounds:** Android fixes a channel's sound when the channel is created. The info and fallback channels point to a raw resource by name (`channel_info`, `channel_fallback`, `channel_alert_fallback`; resource IDs change between builds), whose content can be replaced; a test checks that every name a channel uses exists. Dropping a name would need a new channel, losing the user's channel settings once.
- **Built-in sounds** are generated by `dev/alarm_sounds.py` (no license questions) as one loop each and encoded with ffmpeg to mono Ogg Opus, the same format as own sounds, so the app handles one format; without metadata, so the same ffmpeg version gives the same files.
- **Ring for:** the level's maximum (default), a number of seconds or once (one pass of the sound), never longer than the level's maximum. The alarm stays shown, silent, after the sound stops.
- **Own sounds** are added under the integration's Configure → Sounds: name and file upload, rename, delete. Each gets a random ID, so renaming breaks nothing; one still used by an alarm type cannot be deleted. The integration checks the upload (at most 5 MB, the file's signature must be MP3, Ogg, WAV, FLAC or M4A) and re-encodes it with HA's ffmpeg to mono Ogg Opus of at most 60 seconds, once per upload, one at a time on a single thread; only its own result is kept and sent, never the upload. At most 20 own sounds, since every phone keeps all of them. Without ffmpeg, adding a sound explains why it is not possible; everything else works.
- **On the phone:** own sounds are loaded in advance, not at alarm time, so an alarm never waits for the network: the app syncs the list (ID, name, size, SHA-256) and downloads what is missing, right after pairing, on a `sounds_changed` push and with regular syncs. Every file is checked against what HA announced before it is kept. A sound HA removed is deleted only once no active alarm on the phone names it, so it never disappears while it plays or before a waiting alarm rings. A sound's file never changes under its ID: a new upload gets a new ID. An own sound not loaded when an alarm comes plays the level's default; the self-test reports it. How the app does it: [android-app.md](android-app.md#alarms).
- **Listening:** a Sounds page in the app plays every sound and shows whether each own sound is loaded ([android-app.md](android-app.md#alarms)).
- **Siren:** offers the same sounds through HA's `tone`.

## Reliability

Four safeguards work together:

1. **In-app fallback:** if the sound/vibration service fails, the looping notification channel takes over.
2. **App self-test:** checks permissions and the battery exemption, reports its status to HA (repair issues and an _Alarm readiness_ sensor per phone) and shows a notification on the phone with a guided repair, like the initial setup.
3. **Escalation from HA** (planned, phase 6), see below.
4. **Weekly silent end-to-end test** through the real path, see below.

In addition, every device has a test-alarm button that uses the normal path.

### Escalation (planned)

- **Fallback notification:** 60 s after an `emergency` or `alert` alarm was sent, every phone that has not reported "delivered" gets one critical notification through its Companion app (Android: `ttl: 0`, `priority: high`, `channel: alarm_stream`, a fixed `tag`, `clickAction: app://de.rimuru.avertly`). Its text is generic ("Avertly: Möglicherweise ein Alarm", "Tippe, um Avertly zu öffnen."), like a messenger's "You may have new messages": Companion notifications pass Firebase unencrypted, so no alarm content. Tapping it opens Avertly, which syncs on every start, from closed and from the background alike, and rings a missed alarm younger than an hour. It is cleared (`clear_notification`, same `tag`) once the phone reports delivered or acknowledged, or the alarm ends.
- **Once, never repeated:** a repeat travels the same path as the first and would only use up the Companion's daily notification quota.
- **Limit:** the fallback shares the alarm's path (Firebase, Companion). It helps when Avertly on the phone fails (stopped, killed, key lost), not when the phone is offline; escalating to other people is up to automations.
- **For automations:** at the same moment as the fallback the integration fires `avertly_alarm_not_delivered` per phone and writes it to the logbook; the triggers "Alarm not delivered" and "Alarm not acknowledged" and a blueprint "escalate when nobody acknowledges" build on it ([integration.md](integration.md#automations)).
- Test alarms get no fallback: they check exactly this path and must show its failure.

### Weekly silent test

- **What:** once a week per phone, at a random time of day, night included (the first on a random day of the week after pairing, so phones paired together do not test together), stored so a restart does not skip or repeat it and sent by the hourly upkeep, the integration sends a new encrypted message type `check` through the normal path. Unlike alarms it is kept 24 hours (`ttl`) for a phone that is offline. The app shows and plays nothing, runs its self-test and reports receipt, result and how long it held the check to HA.
- **Not daily:** the app's own daily self-test stays independent of HA, as the sign of life that tells "offline" from "the push path is broken". Each check is a high-priority Firebase message that shows nothing, and Firebase may deprioritize an app's high-priority messages that lead to no visible notification ([FCM docs](https://firebase.google.com/docs/cloud-messaging/android/message-priority)); our messages count as the Companion app's, so few silent ones are better. While a test fails or is slow it is repeated daily until it passes.
- **Covers** delivery through Firebase and the Companion app, waking the app, decryption and the way back to HA. **Not covered:** sound, the foreground service and the full-screen display; the test-alarm button checks those.
- **Failed** if the check could not be sent (tried again every hour), or if the app has not answered 30 minutes after its first contact with HA since the check was sent: the phone was online, so the check was lost or not handled. A late answer still counts. Then a repair issue and the _Alarm readiness_ problem `check_failed`, cleared by the answer. A phone that is offline is no failure here; the 48-hour rule (`not_reporting`) already covers it. Without any contact for the 24 hours Firebase keeps the check, a new one is sent.
- **Slow:** the delay is the time from sending to the answer minus the time the app held the check (`check_age`, by the phone's clock since boot, so a wrong wall clock does not matter). Above 60 seconds a test is slow and repeated the next day; two slow ones in a row are the problem `check_slow` (repair issue of severity warning: alarms still ring, but late), cleared by the next test that arrives in time. A single slow one is often a phone that was offline for a moment, which the app cannot tell apart.
- **On the phone's device:** _Last silent test_ (last answered one), _Silent test delay_ (its delay), _Next silent test_ (disabled by default) and _Send silent test_, which sends one at once.
- **Against slow delivery:** measuring comes first. Not recommended: the Companion app's persistent connection, which delivers without Firebase but costs much battery when always on and helps only at home when limited to the home network. If measurements show deprioritization, Avertly's own Firebase project would help: messages would go to Avertly, which shows a notification for every alarm; see the roadmap.

## Login

The app signs in to HA with OAuth, like the Companion app. Login is part of version 1, not of the prototype.

- **Flow:** OAuth authorization code with PKCE (S256), in a browser tab.
- **Client ID and callback:** both served by the integration on the address the app signs in through: `client_id` = `<address>/api/avertly/client`, `redirect_uri` = `<address>/api/avertly/auth-callback`. The callback only forwards to `de.rimuru.avertly:/auth-callback`. Because both share one host, HA does not fetch the client page, so HA never has to reach its own address (hairpin). The client page still carries `<link rel="redirect_uri">` as a fallback. No external website is needed.
- **Only the app:** the API answers only tokens issued to this client ID, so other logins of the same user cannot use it ([security.md](security.md#api-integration)).
- **Several addresses:** HA compares `client_id` only as a string. The app signs in through whichever address is reachable, keeps that `client_id`, and refreshes tokens and calls the API through any address.
- **Addresses:** "Local network" and "Internet", named as in HA's own settings (Settings > System > Network > "Home Assistant URL"), chosen like the HA Companion app. One address is entered during setup (http or a local host counts as local network, anything else as Internet); discovery comes later.
  - **Following HA, per address** (`AddressSetting`): after login and on every start the app reads HA's own URLs (`/api/config`) and uses them; after the first setup, a change to an address in use waits for the user's OK in a sheet, and until then the status card and the address row show HA's new one ([security.md](security.md#transport)). The address entered during setup counts only while HA has none in that slot ("Automatic"). The status shows the address HA last answered on, not just the first one to try, and names those tried before it in vain ("https://ha.example (home network). http://10.0.0.99:8123 didn't answer."); this is kept in memory only, and an answer from an address no longer to try does not count. An address entered in the settings is checked first with the same connection test as in setup, in a sheet that can be cancelled; if HA with Avertly does not answer, the sheet says why and offers "Save anyway", since a local address cannot answer away from home. An address changed in the settings keeps the user's value until the restore button next to its pencil ("Use Home Assistant's address") reverts just that one; HA's value is still remembered for it. Only then does the row also show HA's address ("Entered by you. Home Assistant has …"), so a second address appears only where there is a choice. Each address shows where it comes from: "From Home Assistant", "Home Assistant Link" or "Entered by you" (with "not set in Home Assistant" when HA has none), in the settings and in the setup summary. The Companion app does not follow HA at all.
  - **Home Assistant Link:** the integration hands out Nabu Casa's remote UI address with the installation ([integration.md](integration.md#installations)). Like HA itself, it stands in for the Internet address while HA has no own one; an own Internet address set in HA wins. No separate switch as in the Companion app: following HA already picks the Link where HA would.
  - **Order** (`AddressPolicy.candidates`), like the Companion app: at home the local address, then the Internet address; away only the Internet address (or the only address set); Home Assistant Link last as fallback. Addresses http may not go to right now are left out. A request moves on to the next address only when it cannot have reached HA (unknown host, refused, TLS refused, connect timeout), or for a GET, which changes nothing, so nothing is done twice. Token refresh, sign-out and the login do the same.
  - The local address is never tried away from home, even over https, so no token goes to a stranger's device with the same local IP. "Prioritize internal" from the Companion app is not taken over for that reason.
  - Home network, like the Companion app (`HomeNetworks`): a configured Wi-Fi by name, or one access point by a `BSSID:` entry in the same list (as in the Companion app); Ethernet and VPN if switched on (both off by default). Only the network Android routes through counts, so a Wi-Fi connected in the background while mobile data or a VPN carries the traffic does not; Ethernet and VPN need no location access. Android does not tell which VPN is active, so any VPN counts; with an http address the VPN switch needs a confirmed warning ([security.md](security.md#transport)).
  - During setup the app suggests the current Wi-Fi as home network. In the settings, Connection shows the two addresses, then a "Home network" row opening its own page like the Companion app (Wi-Fi list with `BSSID:` hint; above it, only while something is missing, a "Location access" card with why Wi-Fi names need it, before anything is entered; without location access the Wi-Fi field says the current Wi-Fi would be suggested with it; "VPN connected" and "Ethernet connected", a warning to add only own networks), and, only while an address uses http, "Unencrypted connection (http)" right below the addresses, as it is about where that address may be used: "Only on the home network (recommended)" or "Everywhere (not recommended)", each with what it means, the latter only after its warning is confirmed.
  - Reading the SSID requires precise location and location turned on; in the background (pushes, API calls) only with "Allow all the time", which the Companion app requires for the same reason. Setup asks in that order; settings and the status on the main page flag anything missing ("only this time", approximate only, location off) with a fix. After a second denial Android no longer shows its dialog, so the fix button opens the app settings instead.
  - If only one address is set, the app always uses it.
- **Integration missing:** when HA answers but not the integration's client page, the address step shows how to install it, with buttons that open the user's own HA through HA's built-in redirects (`<address>/_my_redirect/…`, no detour over my.home-assistant.io): "Install from the Marketplace" (`marketplace_repository`; installing opens the setup right away when HA can load the integration without restart), "Add integration" (`config_flow_start`) for an installed one, and the installation guide in the README. The app cannot tell "not installed" from "installed, not added", since the API only exists once added, so both are offered. Repository and domain come from `SOURCE_URL` and `IntegrationLinks`.
- **Setup flow** (after the Companion app's onboarding): welcome, address with connection test, home network, login, addresses from HA, pairing, permission checklist, test alarm. The home network comes before the login for everyone. It is optional: an https address can skip it; an http address, which may only be used on the home network, continues without it only by allowing http everywhere after the warning. Several home networks can be entered, the current Wi-Fi is suggested, typing a name needs no location access; the Ethernet and VPN switches sit below, and with only those the step needs no location access at all. An interrupted setup resumes at login or pairing; the settings screen shows the same checklist with a fix for every failing item.
- **Opening Home Assistant:** the main page opens the Companion app with `homeassistant://navigate?server=<name>`. The name is HA's `location_name`, the Companion app's default server name. With one server the Companion app ignores it; with several, a name that matches no server makes it show its server picker, never a wrong server. Only for a server renamed in the Companion app, an optional setting under Connection → Advanced overrides the name. The Companion app's internal server ID is never exposed, so there is no exact way.
- **App structure:** after setup, the main page shows the status card (green, or the problems with their fixes, with the test alarm), the Home Assistant button, active alarms and the recent ones; settings live behind the gear icon on separate pages: Connection, Alarm reliability, Account, About (debug mode). The main page shows causes, not their consequences: a home network that is not recognized hides the blocked address and the unreachable server it causes. One-tap problems (notifications, alarm channels, full screen, battery) are fixed on the status card, and Alarm reliability lists the same four with their fixes; problems that need explanation reopen the matching setup step on its own ("repair mode": no progress, back and success return to the main page): home network and location, login, pairing. A missing address opens Connection scrolled to the addresses.
- **Licenses:** About shows the GPL notice (copyright, no warranty, link to the license), the source code on the public GitHub mirror (`SOURCE_URL` in `app/build.gradle.kts`) and every bundled library with its version and license as chips; a tap opens a sheet with the full license text, readable offline, title and text centered like in the Companion app; the bundled license texts hold one paragraph per line so they flow on a phone (Apache 2.0 verbatim from SPDX's license-list-data, which the AboutLibraries plugin would download too; BSD from protobuf with only its line breaks joined, as it carries protobuf's copyright). The list is generated at build time by AboutLibraries in offline mode; license texts the build cannot download come from `android/app/config/licenses/`, entries without a Gradle dependency (Material Symbols) from `config/libraries/`. A new dependency under another license needs its text there.
- **Plain http:** like the Companion app, a choice between "http only on the home network" and "always allow http". The latter shows a clear warning that must be confirmed.
- **Token lifetime:** access tokens last 30 minutes. Refresh tokens expire after 90 days without use; every use extends the period, and the daily self-test keeps them fresh. Re-login should practically never be needed.
- **Multiple HA instances:** not for now; maybe later (e.g. as an emergency contact at friends' homes).
