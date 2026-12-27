# Login and pairing

How the app gets to Home Assistant: the setup flow, the OAuth login, which address it uses where, the home network, and how pairing links it to its Companion device. The rules behind it are in [security](../security.md#login-app) and [transport security](../security.md#transport).

## Setup flow

After the Companion app's own onboarding: welcome (which sends to the Play Store first while the Companion app is missing), address with a connection test, home network, login, addresses from HA, pairing, the way back (only while HA has no Internet address), permission checklist, test alarm.

- **The home network comes before the login** and is optional. Only an http Internet address goes on without one by allowing http everywhere after its warning.
- **No home network needed:** during setup, the network on which the connection test just reached HA counts as home (`HomeMonitor.trustForSetup`), until setup ends or the device changes networks. **Why** that is safe: the login is the user's own act at an address they just tested; the app never tries the local address away from home by itself. A resumed setup or a new login tests the local address again first.
- **The way back:** after pairing, when HA has neither an Internet address nor Home Assistant Link, a step says that acknowledgements then reach HA only at home, and automations waiting for them wait until then. Its Internet row takes an address right there, checked like one entered in the settings; **Set it in Home Assistant** opens HA's network settings (`_my_redirect/network`) instead, checked again on return to the app. It offers the home network when none is set. "Continue without" goes on, so nothing is forced. **Why** after pairing: only then is Home Assistant Link known.
- **An interrupted setup** resumes at login or pairing. The settings show the same checklist, with a fix for every failing item.
- **Integration missing:** when HA answers but the integration's client page does not, the address step shows how to install it, with buttons that open the user's own HA through HA's built-in redirects (`<address>/_my_redirect/…`, no detour over my.home-assistant.io): "Install from the Marketplace" (`marketplace_repository`; installing opens the setup right away when HA can load the integration without restart), "Add integration" (`config_flow_start`) for an installed one, and the installation guide in the README. **Why** both: the app cannot tell "not installed" from "installed, not added", since the API only exists once added. Repository and domain come from `SOURCE_URL` and `IntegrationLinks`.

## Login

The app signs in to HA with OAuth, like the Companion app: the authorization code flow with PKCE (S256), in a browser tab. No external website is involved.

- **Client ID and callback** are both served by the integration, on the address the app signs in through: `client_id` = `<address>/api/avertly/client`, `redirect_uri` = `<address>/api/avertly/auth-callback`, which only forwards to `de.rimuru.avertly:/auth-callback`. The development build uses `<address>/api/avertly/auth-callback/dev`, forwarding to its own scheme `de.rimuru.avertly.dev:/auth-callback`.
- **Why on the same host:** HA then does not fetch the client page, so it never has to reach its own address (hairpin). The page still carries `<link rel="redirect_uri">` as a fallback.
- **Only the app:** the API answers only tokens issued to this client ID, so other logins of the same user cannot use it ([security](../security.md#api-integration)).
- **Any address afterwards:** HA compares `client_id` only as a string. The app signs in through whichever address is reachable, keeps that `client_id`, and refreshes tokens and calls the API through any address.
- **Tokens:** access tokens last 30 minutes. Refresh tokens expire after 90 days without use; every use extends that, and the daily self-test keeps them in use, so signing in again is practically never needed.

## Addresses

Two, named as in HA's own settings (**Settings › System › Network**): "Local network" and "Internet", used like the Companion app does. One is entered during setup: http or a local host counts as local network, anything else as Internet.

- **Following HA, per address** (`AddressSetting`): after login and on every start the app reads HA's own addresses (`/api/config`) and uses them. The address entered during setup counts only while HA has none in that slot ("Automatic"). After the first setup, a change to an address in use waits for the user's OK in a sheet; until then the status card and the address row show HA's new one ([security](../security.md#transport)). The Companion app does not follow HA at all.
- **Entered by you:** an address entered in the settings is checked first with the setup's connection test, in a sheet that can be cancelled; if HA with Avertly doesn't answer, the sheet says why and offers "Save anyway", since a local address cannot answer away from home. It keeps the user's value until the restore button next to its pencil ("Use Home Assistant's address") reverts just that one; HA's value is still remembered meanwhile. Only then does the row show HA's address too ("Entered by you. Home Assistant has …"), so a second address appears only where there is a choice.
- **Where each comes from** shows in the settings and the setup summary: "From Home Assistant", "Home Assistant Link" or "Entered by you", with "not set in Home Assistant" when HA has none.
- **Home Assistant Link:** the integration hands out Nabu Casa's remote address with the installation ([integration data](../integration/data.md#installations)). Like HA itself, it stands in for the Internet address while HA has none of its own; an Internet address set in HA wins. No switch for it as in the Companion app: following HA already picks the Link where HA would.
- **Order** (`AddressPolicy.candidates`), like the Companion app: at home the local address, then the Internet address; away only the Internet address, never the local one, also when it is the only address; Home Assistant Link last. Addresses http may not go to right now are left out.
- **Why the local address is never tried away from home,** even over https and even as the only address: no token goes to a stranger's device that happens to have the same local IP. The Companion app's "Prioritize internal" is not taken over for that reason.
- **Moving on to the next address** only when a request cannot have reached HA (unknown host, refused, TLS refused, connect timeout), or for a GET, which changes nothing; so nothing is ever done twice. Token refresh, sign-out and the login do the same.
- **The status** shows the address HA last answered on, not just the first one to try, and names those tried before it in vain ("https://ha.example (home network). http://10.0.0.99:8123 didn't answer."). This is kept in memory only, and an answer from an address no longer to try does not count.

## Home network

Like the Companion app (`HomeNetworks`): Wi-Fi networks by name, or one access point by a `BSSID:` entry in the same list, and Ethernet and VPN if switched on (both off by default).

- **Only the network Android routes through counts,** so a Wi-Fi connected in the background while mobile data or a VPN carries the traffic does not. Android does not tell which VPN is active, so any VPN counts; with an http address, the VPN switch needs a confirmed warning ([security](../security.md#transport)).
- **Location access:** reading the Wi-Fi's name needs precise location with location turned on, and in the background (pushes, API calls) "Allow all the time", which the Companion app requires for the same reason. Setup asks in that order; the settings and the status card flag what is missing ("only this time", approximate only, location off) with a fix. After a second denial Android no longer shows its dialog, so the fix opens the app's settings instead. Ethernet, VPN and typing a name need no location access.
- **In setup** the current Wi-Fi is suggested; several networks can be entered, with the Ethernet and VPN switches below.
- **In the settings,** Connection shows the two addresses, then a "Home network" row opening its own page like the Companion app: the Wi-Fi list with a `BSSID:` hint; above it, only while something is missing, a "Location access" card that says why Wi-Fi names need it; without location access the Wi-Fi field says the current Wi-Fi would be suggested with it; then "VPN connected" and "Ethernet connected", and a warning to add only your own networks.

## Local network access

Since Android 17, an app targeting it reaches the local network only with the runtime permission `ACCESS_LOCAL_NETWORK` (group "Nearby devices"); without it, connections there time out. Apps targeting an older Android keep access, which is why other apps ask only now.

- **Needed while an address is local** (`AddressPolicy.needsLocalNetwork`): the "Local network" address is set, or the Internet address has a local host (private or link-local IP, `.local`, a name without a dot). **Why** not always: with only an Internet address or Home Assistant Link the app never talks to the local network, so it does not ask. Android does not say which addresses count; an address routed to another subnet was seen to work without it.
- **In setup** the address step says that Android asks next, then asks before testing a local address and tests whatever the answer. If the test fails without the permission, it says Android blocks the local network, with **Allow** (the app settings after a second denial).
- **Afterwards** the permission checklist, the status card ("Local network blocked", which then stands in for "not reachable") and the self-test (`local_network`) flag it while needed.

## Plain http

Like the Companion app, a choice between "Only on the home network (recommended)" and "Everywhere (not recommended)", each with what it means; the latter only after its warning is confirmed. It sits in Connection right below the addresses, and only while the Internet address uses http, as it is about where that address may be used away from home. The local address stays on the home network either way.

## Pairing

Links the app's installation to its Companion device, automatically, since alarms reach the app through that device.

1. After registration the integration sends a one-time code to every Companion device of the registering HA user, encrypted with the new installation's key: only that app can read it, and the other devices drop the silent broadcast.
2. The app confirms the code through the API, which links the installation to that Companion device. A device linked before, e.g. after reinstalling the app, gets the new installation in place of the old one.
3. The app waits 30 seconds for the code, matching HA's cooldown before it sends a new one, and says after 10 seconds that it takes longer than usual. Only when nothing arrived does it point to the Companion app and offer to send again, so there is never a second run alongside the first.

Pairing needs a confirmed key (`409 no_key`), so the app gets its first key before it, the same way as every later one ([protocol](protocol.md#keys)).
