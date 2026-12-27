# Screens

How the app's screens are laid out and behave after setup: the home screen with its status card, the settings pages, fixes, confirmations and the account. Setup is in [Login and pairing](../system/login.md#setup-flow), the alarm screen in [Alarming](alarming.md#alarm-screen).

## Structure

- **Main page:** the status card (green, or the problems with their fixes, with the test alarm), the Home Assistant button, the active alarms and the recent ones.
- **Settings** sit behind the gear icon in the top bar, since they are only needed for setup or when something is wrong: Connection, Alarm reliability, Sounds, Account, About (with Report a problem), and Language.
- **Back** returns to the page something was opened from; the few pages use a small back stack of their own.

## Home screen

The home screen is about alarms: the status card, the active alarms while there are any (live running time; a tap opens the alarm screen, also for an acknowledged one), and the last three alarms with "show all" for the history.

### Status card

- **Green, "Ready for alarms",** while nothing keeps alarms from working, with the address HA last answered on ([addresses](../system/login.md#addresses)).
- **Causes, not their consequences:** a home network that is not recognized hides the blocked address and the unreachable HA it causes, since recognizing it is the one fix.
- **Problems** show only the first in full, often the cause of the others, and the rest behind "N more problems". A problem row (`CheckRow`) keeps the fix button next to the title while the title fits on one line beside it, else below; the detail text always gets the full width.
- **Neutral rows** (info icon) for what is worth knowing while alarms still work:
  - **HA not reachable:** the card stays "Ready for alarms", since the device can't tell whether only its own way to HA is broken (alarms still arrive by push) or HA itself is down. Only after 48 hours without any answer from HA, like HA's "not reporting" limit, does it become a problem.
  - **No internet** on the device (Android's validated default network) replaces it: alarms arrive once it is back online.
  - **Only reachable at home:** neither the app nor HA has an Internet address, nor is there Home Assistant Link, so acknowledgements wait until the device is home again. It stays, also next to problems. Its fix, **Add Internet address**, opens the Connection page with the addresses highlighted; under the empty Internet row, **Set it in Home Assistant** opens HA's network settings instead, which then reach every app. Away from home that is no problem; without a home network the local address is never used, which is a problem with the home network as its fix.
  - **New addresses from HA** wait for a decision, also next to problems ([security](../security.md#transport)).
- **Too old:** an app or integration too old for the other is a problem; a newer integration in HA is a card below the status card instead ([Updates](#updates)).

### Test alarm

- **A button in the status card,** which it proves: it asks HA to send a test alarm to this device and waits up to 30 seconds for it, so the whole way (HA, Companion app, push, app) is tested.
- **"Test with locked device",** behind the arrow of the split button, asks HA to send it 5 seconds later (`delay`) and counts down, so the device can be locked to see the real full-screen alarm. HA waits rather than the app, which Android may pause once locked.
- **If HA can't be reached or nothing arrives,** it says so and offers the local test, which rings this device only, like HA's test as an `emergency` with the glass sound. The local test also stays under Alarm reliability, for sound and screen without a network.
- **Setup's last step** uses the same test; below it, "Open Home Assistant".

### Checking with HA

- **When:** on every return to the app, every network change (another network, mobile data to Wi-Fi, internet back) and whenever the addresses to try change (an address entered or reverted, the http choice, the home network, location access back). So the status never shows an answer that came through another address; a new check replaces one still running.
- **Offline:** the app keeps HA's last answer about the installation (device and user name, Companion device, pairing state; no secrets), so names stay visible. "Not linked" appears only when HA answers so, and a check that can't run shows as "couldn't check" instead of failed.

## History

- **Kept on the device** for 7 days, at most 100 alarms (`HistoryPolicy`), like in HA, with the times only the device knows: arrived, shown, acknowledged by you.
- **Completed from HA** when opened (`GET /alarms?active=false`): who acknowledged, when and how it ended, and alarms sent to this device that never arrived. Without HA it shows what the device knows.
- **The app's own test alarm** is not kept: HA never knew of it.
- **No deleting on the device:** HA would bring entries back, and they still exist there and on other devices ([ideas](../planning/ideas.md)).

## Updates

A card below the status card while HA runs a newer Avertly, with the release page (it leaves the app) and "Not now", which hides it until the next version ([releases](../development/releases.md#how-the-app-learns-of-versions)).

## Opening Home Assistant

- **Through the Companion app:** `homeassistant://navigate?server=<name>`, with HA's `location_name`, the Companion app's default server name.
- **Never a wrong server:** with one server the Companion app ignores the name; with several, a name that matches no server makes it show its server picker.
- **A server renamed in the Companion app** needs the optional setting under Connection › Advanced. The Companion app's internal server ID is never exposed, so there is no exact way.

## Problems and fixes

- **Defined once:** fixes for what alarms need from Android (`rememberPermissionFix`) serve the setup checklist, the status card and Alarm reliability alike. Each opens Avertly's own page for it; a turned-off alarm channel opens that channel itself. Do Not Disturb first explains in a sheet what to change, because Android's page doesn't say.
- **One tap** for notifications, alarm channels, full screen, battery and local network access, right on the status card; Alarm reliability lists the same.
- **Repair mode** for problems that need explaining: the matching setup step opens on its own, without progress, and back or success return to the main page. That covers login and pairing.
- **Addresses and home network:** a missing home network opens the Home network page, also when there is no address because the only ones use http or are local and no home network is set; the text names that cause. Missing location access opens a sheet with only the location rows, which closes once home can be recognized. A missing address opens Connection scrolled to the addresses.

## Buttons and confirmations

- **No popups:** actions that can't be undone (sign out, end an alarm for everyone, continue without home network) ask in a bottom sheet (`ConfirmSheet`), within thumb reach.
- **Settings that need a warning** (http everywhere, VPN as home network with an http address) ask in the same sheet. The option shows the old value until confirmed, so the screen never shows something not in effect.
- **Choices** show what each option means right below it.
- **Leaving the app:** buttons that open another app or a web page (Play Store, browser, Companion app, HA in the Companion app) carry the arrow icon: `OpensElsewhere` as a button's content, `fixOpensElsewhere` on a `CheckRow`, `opensElsewhere` on a status card row. Android's own permission dialogs and settings pages a fix opens don't, since they are part of the fix and back returns to Avertly; neither does the login, which returns by itself.

## Account

- **Sign out and reset** removes this device in HA, revokes the login and deletes everything Avertly keeps on the device: key, settings, installation, active alarms and history, own sounds, the push state, log and crashes, a shared bug report, waiting reports for HA and its notifications; a ringing alarm stops. Each part goes on its own, so one that fails leaves no other behind, and leaving the screen does not stop it halfway. Afterwards the app is as freshly installed. Its sheet says in bold red that all Avertly data on the device is deleted.
- **While HA is asked** the sheet stays open with progress. If HA can't be reached, it explains that the device stays in HA, still getting alarms it can't show, and offers "Sign out anyway" with where to delete it in HA.
- **Without a login** (ended in HA or expired) the account page shows it as a problem, like the status card, with "Sign in", and the button becomes **Reset**: the device can't be removed in HA then, which its sheet says up front, with where to delete it there.
- **Signing in again** keeps key and pairing, which belong to the installation, not the login. Only if HA no longer knows the device as paired (deleted there, which also ends the login) does the sign-in go straight on to pairing with a new key, instead of leaving a second problem on the status card.

## About

- **What it shows:** the version, Report a problem, the source code, the license, the bundled libraries' licenses, and the GPL's notices (copyright, no warranty).
- **Seven quick taps on the version** bring a black cat from behind the right edge: it pats the version row twice, looks at you, knocks the row off the screen, blinks slowly and purrs (a soft vibration), then leaves and the row drops back (`CatPeek`, after Android's taps on the build number). An easter egg: nothing else changes, and no text gives it away. While the cat has the row, it draws a recorded copy of it above everything, so the card doesn't clip it; with animations turned off in the system, it only purrs.
