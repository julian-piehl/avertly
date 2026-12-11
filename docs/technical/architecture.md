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
- Fallback if the service cannot start: a notification on a channel with a looping sound.
- The sound ramps up briefly (to avoid a shock); vibration always runs.
- During a phone call the app alerts the user, but discreetly.
- Sound and channel settings stay changeable afterwards.
- Auto-ending without reaction is configurable per alarm type.
- Different sounds per alarm type are planned, not required for version 1.
- The alarm screen must protect against accidental touches in a pocket: the screen turns off while the proximity sensor is covered, acknowledging needs a slide, volume buttons do nothing (see [android-app.md](android-app.md#alarms)).
- **Maximum ring time:** `emergency` rings for at most 5 minutes, `alert` for 1 minute; whoever does not hear it by then will not later. The alarm then stays on screen and in its notification, silent, until acknowledged or ended. Fixed in the app for now, per alarm type later.
- **Several alarms:** every active alarm is kept, with its own notification. Only one sound plays, and a new alarm never restarts it. A new alarm of the same or a higher level comes to the front with a short "New alarm" notice and "Alarm 1 of 2" in the header; a lower one only shows as "+1 more". "Acknowledge" applies to the shown alarm, "Acknowledge all" appears with more than one; the next alarm then rings only if its maximum ring time is not used up.
- **Status reports and ending** from the phone must not get lost: they are queued with WorkManager and retried once the network is back, also after the app process was killed or the phone restarted. On app start and for a delayed alarm the app syncs the active alarms from the API.

### Alarm look

Icon and color of an alarm are only its look; the level alone decides sound, Do Not Disturb and full screen. Both are optional, set per alarm type and overridable per alarm; without them, or with one the app does not know, the app shows the level's icon and color.

- **Icons** are Material Design Icons (`mdi:…`), picked with HA's own icon selector. The app draws them with the same library as the Companion app, so they look alike; other icon sets are refused, since the app could not show them.
- **Colors** are named like HA's theme colors (`red`, `deep-orange`, `blue-grey` …), chosen in a dropdown, since HA has no named color selector for forms. The app holds a light and a dark shade of each, generated by `dev/alarm_colors.py` from HA's value: the hue is kept in OKLCH (perceptually even), each role gets a fixed lightness, and every pair is checked for WCAG contrast (4.5:1 for text, 3:1 for the slider and for the mark on any surface), so the script fails instead of a color being unreadable.
- **Left out:** `primary` and `accent` depend on the theme; `white` and `light-grey` would look like black wherever the app needs a color with contrast (history, notification, slider), and a white alarm screen reads like any app.
- **Black** stays for alarms like "find my phone": a black alarm screen with white text in light and dark mode; where a contrasting color is needed it is the strongest neutral of the mode, black in light, white in dark.

## Reliability

Four safeguards work together:

1. **In-app fallback:** if the sound/vibration service fails, the looping notification channel takes over.
2. **App self-test:** checks permissions and the battery exemption, reports its status to HA (repair issues and an _Alarm readiness_ sensor per phone) and shows a notification on the phone with a guided repair, like the initial setup.
3. **Escalation from HA** (planned, phase 6): if no "delivered" status arrives, the integration escalates, among others with a regular critical Companion notification.
4. **Weekly silent end-to-end test** through the real path (planned, phase 6).

In addition, every device has a test-alarm button that uses the normal path.

## Login

The app signs in to HA with OAuth, like the Companion app. Login is part of version 1, not of the prototype.

- **Flow:** OAuth authorization code with PKCE (S256), in a browser tab.
- **Client ID and callback:** both served by the integration on the address the app signs in through: `client_id` = `<address>/api/avertly/client`, `redirect_uri` = `<address>/api/avertly/auth-callback`. The callback only forwards to `avertly://auth-callback`. Because both share one host, HA does not fetch the client page, so HA never has to reach its own address (hairpin). The client page still carries `<link rel="redirect_uri">` as a fallback. No external website is needed.
- **Only the app:** the API answers only tokens issued to this client ID, so other logins of the same user cannot use it ([security.md](security.md#api-integration)).
- **Several addresses:** HA compares `client_id` only as a string. The app signs in through whichever address is reachable, keeps that `client_id`, and refreshes tokens and calls the API through any address.
- **Addresses:** "Local network" and "Internet", named as in HA's own settings (Settings > System > Network > "Home Assistant URL"), chosen like the HA Companion app. One address is entered during setup (http or a local host counts as local network, anything else as Internet); discovery comes later.
  - **Following HA, per address** (`AddressSetting`): after login and on every start the app reads HA's own URLs (`/api/config`) and uses them. The address entered during setup counts only while HA has none in that slot ("Automatic"). The status shows the address HA last answered on, not just the first one to try, and names those tried before it in vain ("https://ha.example (home network). http://10.0.0.99:8123 didn't answer."); this is kept in memory only, and an answer from an address no longer to try does not count. An address entered in the settings is checked first with the same connection test as in setup, in a sheet that can be cancelled; if HA with Avertly does not answer, the sheet says why and offers "Save anyway", since a local address cannot answer away from home. An address changed in the settings keeps the user's value until the restore button next to its pencil ("Use Home Assistant's address") reverts just that one; HA's value is still remembered for it. Only then does the row also show HA's address ("Entered by you. Home Assistant has …"), so a second address appears only where there is a choice. Each address shows where it comes from: "From Home Assistant", "Home Assistant Link" or "Entered by you" (with "not set in Home Assistant" when HA has none), in the settings and in the setup summary. The Companion app does not follow HA at all.
  - **Home Assistant Link:** the integration hands out Nabu Casa's remote UI address with the installation ([integration.md](integration.md#installations)). Like HA itself, it stands in for the Internet address while HA has no own one; an own Internet address set in HA wins. No separate switch as in the Companion app: following HA already picks the Link where HA would.
  - **Order** (`AddressPolicy.candidates`), like the Companion app: at home the local address, then the Internet address; away only the Internet address (or the only address set); Home Assistant Link last as fallback. Addresses http may not go to right now are left out. A request moves on to the next address only when it cannot have reached HA (unknown host, refused, TLS refused, connect timeout), or for a GET, which changes nothing, so nothing is done twice. Token refresh and sign-out do the same.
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
