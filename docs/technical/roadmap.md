# Roadmap

## Versions

| Stage     | Scope                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                |
| --------- | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------ |
| Prototype | Broadcast through the Companion app, full-screen alarm with sound and vibration, encryption, tested on Samsung and Xiaomi; no login                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                  |
| Version 1 | Login through HA with two addresses, pairing, alarm types as subentries with sirens, three levels, acknowledge per person and end for everyone, status reports, key rotation, self-test and test button, English, German and Polish                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                  |
| Later     | Home detection without location: the app checks that the device at the local address really is the user's HA before sending the login, by challenge-response (app sends a fresh random challenge, the integration answers with a MAC from a key derived per RFC 5869 from the pairing key; replays useless, no shared clock needed unlike TOTP); needs a concept, spec and security review first; A general answer to HA when an alarm cannot be shown as it should (e.g. delivered but silent because Do Not Disturb mutes alarms, or no full screen), so HA can react, e.g. alert someone else; admin rules for the API (e.g. who may end alarms or register installations), live updates on the alarm screen ("X acknowledged") through an Avertly websocket command while an alarm is shown, replacing polling, an own sound for `info` alarms, labels as recipients, answer buttons on the alarm screen with a trigger "Alarm answered" (e.g. "Open door"), custom details such as sensor values, camera image, quick actions, display on TV, per-person settings, HA discovery, multiple HA instances, own relay as second channel, adding devices from HA with a code or QR code through "Add device" (devices are already subentries for it), also devices without an HA login through an own FCM project (each device then needs its own credentials instead of an HA login; messages would then go to Avertly, which shows a notification for every alarm, instead of passing as the Companion app's silent messages, so Firebase would not deprioritize them), Play Store |

## Implementation plan

Seven phases in order; each ends with a verifiable result. Phase 2 is the prototype; after phase 6 version 1 is done. From phase 3 on, each phase is a feature slice built on both sides at once, integration and app, and tested on a real device; the spec still comes first.

### Phase 0 – Scaffold

Already in place: layout docs, `LICENSE`, `AGENTS.md`, `.editorconfig`, Prettier, Tombi, Ruff (`pyproject.toml`), pre-commit, VS Code settings, `.gitignore`.

- [x] Python environment for integration and tests (pytest-homeassistant-custom-component)
- [x] Gradle project with version catalog; an empty Compose app starts
- [x] Kotlin formatter chosen and added to pre-commit: ktfmt
- [x] Gitea CI: lint, Python tests, Android build and unit tests
- [x] `dev/`: Docker Compose with HA test instance, Scalar and Prism (against a stub `spec/openapi.yaml`)
- [x] `README.md` filled, `CONTRIBUTING.md` with the development setup

**Done when** pre-commit, tests and build pass locally and in CI from a fresh clone.

### Phase 1 – Spec first

- [x] `spec/openapi.yaml` with endpoints and message schemas (Alarm, Ended, Key rotation, Pairing)
- [x] Test vectors in `spec/fixtures/`: key, plaintext, finished envelope
- [x] Kotlin models written after the spec and checked against shared examples (generators cannot express the push message union)
- [x] Crypto module in Python and Kotlin, both tested against the same vectors

**Done when** both sides encrypt and decrypt the test vectors identically.

### Phase 2 – Prototype

- [x] **Integration:** minimal config flow creates the key and shows it as text; one Companion device as target; `avertly.trigger` sends Alarm and Ended encrypted.
- [x] **App:** paste the key; receiver decrypts; full screen above the lock screen; ramping sound and vibration through the foreground service; fallback channel; permissions and battery exemption set up by hand; acknowledge and end locally.
- [x] **Test** on Samsung, results below under open checks: alarms arrive locked, in Doze, in silent mode, vibrate only and Do Not Disturb, and ring, vibrate and show full screen in all of them. Battery management after days of use, device calls, restarts and Xiaomi follow in phase 6.

**Done when** the alarm arrives reliably and without noticeable delay on the Samsung while locked and silenced.

### Phase 3 – Login and pairing

- [x] **Integration:** single config entry, client ID page, HTTP API with HA auth; registration, key endpoint, pairing by one-time code; installation as device with test button
- [x] **App:** OAuth login in a Custom Tab with PKCE; token handling; registration, pairing confirmation, key from the API
- [x] **Addresses like the Companion app:** internal address only on the home Wi-Fi (suggested during setup, needs precise location "all the time"), otherwise external; http only on the home Wi-Fi unless always allowed after a warning; addresses follow HA's settings until changed by hand
- [x] **Setup flow** after the Companion app's onboarding: welcome, server address with connection test, home network, login, addresses from HA, pairing with progress and status line, permission checklist with fix buttons, test alarm
- [x] **Settings** with the same permission checklist, current state and fix buttons; problems that need explanation reopen their setup step
- [x] **Bug reports:** _Report a problem_ in About instead of the hidden debug mode: the app's state, Android's view of it, crashes, exit reasons and both histories in one file fit for a public issue, and the bug form on GitHub filled in with a summary; HA keeps a history per device and its errors, and a crash raises a repair issue ([android-app.md](android-app.md#bug-reports), [security.md](security.md#bug-reports))
- [x] Keys and tokens excluded from Android backups (the whole app is)
- [x] Manual installation (Companion device plus pasted key) as a bridge for the prototype app, removed when this phase is done
- [x] `dev/dev.py api`: calls the API like the app, for quick tests

**Done when** the device signs in, registers and pairs without pasting a key, and the test button rings it.

### Phase 4 – Alarm types and alarms

- [x] **Spec:** alarm details per installation (`installation_id`), type name, who acknowledged and who ended
- [x] **Integration:** alarm types as subentries (level, texts, recipients incl. "all devices", auto-end, may the app end it), one service device with a siren each; `avertly.trigger` with alarm type and overrides or without type; recipients resolved to paired installations; alarm storage with cleanup (7 days, at most 100) that survives restarts; alarm endpoints (sync, details, status, end); events `avertly_alarm_triggered`, `_status` and `_ended`; siren attributes
- [x] **Automations:** Avertly triggers (triggered, acknowledged, status, ended) and conditions (active, acknowledged) in the automation editor; actions, triggers and conditions choose alarm types in a field, empty meaning every alarm; `wait_for` on `avertly.trigger`; ending needs an explicit choice
- [x] **App:** levels `emergency`, `alert` and `info`; alarm screen with details, acknowledge and end for everyone; several alarms at once without confusion; status reports and ending through WorkManager, sent at once when HA is likely reachable again instead of after the backoff; sync of active alarms
- [x] **Logbook:** the cause of every change as context (automation, action, person in the app), own entries for every alarm triggered, acknowledged (once per person) and ended, in HA's language
- [x] **Alarm notifications:** grouped with the most important first, colored by level, running time since the start, acknowledge and end for everyone as buttons, a short note when an alarm ends; an unacknowledged alarm's notification comes back when swiped away
- [x] **Active alarms and history** in the app: active alarms on the home screen; ended alarms kept encrypted for 7 days with times, who acknowledged and how they ended, completed from HA
- [x] Maximum ring time per level (`emergency` 5 minutes, `alert` 1 minute); until then an alarm rings until stopped or `auto_end_after`

**Done when** alarm types triggered through siren and action ring the right devices, and acknowledging and ending show up in HA.

### Phase 5 – Operation and maintenance

- [x] Key rotation: button in HA and every 90 days, Key rotation message, confirmation by the app; the device keeps the old key until HA confirmed the switch, and an hour after (see [protocol.md](protocol.md#keys))
- [x] Keys handed out once: the API returns each key a single time, a lost key or answer costs a new one, the key state holds no key material, at most 5 new keys per hour and a repair hint after more than 3 in a day (see [protocol.md](protocol.md#keys))
- [x] Self-test in the app with notification and guided repair; result reported to HA as repair issues and an _Alarm readiness_ sensor per device, and devices that stop reporting for 48 hours (see [android-app.md](android-app.md#self-test), [integration.md](integration.md#health))
- [x] **Entities for dashboards:** a service device "Avertly" with active alarms (number, the list as attribute), an event of every alarm and counters (alarms, unacknowledged); per alarm type an event and a counter; per device the person and the last contact (see [integration.md](integration.md#devices-and-entities))
- [x] Home network beyond Wi-Fi, like the Companion app: Ethernet and VPN switches (off by default; VPN with an http address after a warning), `BSSID:` entries for single access points, only the network Android routes through counts (see [architecture.md](architecture.md#login))
- [x] **Addresses closer to HA and the Companion app:** names "Local network" and "Internet" as in HA, Companion-like layout with its own Home network page, following HA per address with the origin shown, "Unencrypted connection (http)", Home Assistant Link from the integration, fallback to the next address; "Prioritize internal" deliberately left out (see [architecture.md](architecture.md#login))
- [x] Alarm screen with pocket protection (screen off while the proximity sensor is covered, slide to acknowledge, volume buttons ignored); test alarm with a 5 second countdown sent by HA, so the device can be locked to see the real full-screen behavior
- [x] Diagnostics, safe to share (see [integration.md](integration.md#diagnostics)); English and German on both sides, checked by a test and Android lint
- [x] Tests reviewed against the [core principles](principles.md#tests): app tests on Robolectric with a fake HA for the alarm path, the ringing service, key rotation and the self-test; Compose tests for the alarm screen and slider; duplicates removed (see [android-app.md](android-app.md#tests))
- [x] Self-test warns when Do Not Disturb mutes alarms (Total silence or a mode without the alarms exception), on the device and as a repair issue in HA (see [android-app.md](android-app.md#self-test))
- [x] Device tests for what Robolectric only simulates: full screen over the lock screen, real audio on the alarm stream; run locally with `dev/dev.py check --device emulator` and before every release (see [android-app.md](android-app.md#tests))

**Done when** everything can be played through on the device and in the HA test instance, and tests pass on both sides.

### Phase 6 – Harden and release

- [x] Bug form on GitHub and Discussions with the categories Q&A and Ideas, which the form links to
- [x] Polish in app and integration, and the app's language in Settings (Android 13+); a native speaker reviews it after the first release ([android-app.md](android-app.md))
- [x] Alarm look: icon and color per alarm type and alarm ([architecture.md](architecture.md#alarm-look))
- [x] Alarm sounds: a sound per level, sound and ring time per alarm type and alarm, own sounds uploaded in HA ([architecture.md](architecture.md#alarm-sounds))
- [x] Security review of app and integration against [security.md](security.md); its findings are fixed and the rules they showed missing are in security.md
- [x] Escalation in HA ([architecture](architecture.md#escalation)): fallback notification, event, logbook entry and trigger "not delivered", trigger "not acknowledged", more trigger data (`text`, `started`, `devices`, `people`, `acknowledged_people`, `duration`, `devices_not_delivered`)
- [x] Weekly silent test ([architecture](architecture.md#weekly-silent-test)): message type `check`, silent answer in the app, weekly schedule at any time of day, daily while in trouble, kept 24 hours for offline devices, delay measured by the app's clock since boot, repair issues and readiness problems `check_failed` and `check_slow`, sensors for the last test, its delay and the next
- [x] Faults and run-now buttons in the dev menu: HA unreachable or slow, failing status reports, late pushes; self-test, key check, sound sync, expired access token, revoked login ([development.md](development.md#faults))
- [x] Protocol in the development build: pushes as decrypted and API calls, joined by alarm or check with the times of their steps, in a dev menu the band at the top opens ([development.md](development.md#dev-tools))
- [x] Development build "Avertly Dev" (`de.rimuru.avertly.dev`) next to the app, marked on icon, every screen and notification, with its own pushes and login; the dev tools only touch it ([development.md](development.md#dev-app))
- [ ] End-to-end test on the Samsung before daily use (battery management after days of use, device call, restart without opening the app, power button turns the screen on during an alarm while the proximity sensor is covered); other devices only once problems are reported there
- [ ] Tests on Home Assistant 2026.11+: `pytest-homeassistant-custom-component` has no release for it yet (newest 0.13.375 pins 2026.10.4), so the tests run one version below the minimum; update once it does (the weekly upstream watch reports it)
- [x] Release pipeline ([versioning.md](versioning.md#releases)): `dev/release.py` prepares a release pull request (version, version code, changelog via git-cliff, compat fixtures), its merge publishes: signed APK, integration ZIP with `zip_release` in `hacs.json` (without it the Marketplace downloads the whole repository archive, app included), releases on Gitea and GitHub, GitHub gets `main` only up to the release instead of a push mirror
- [x] Upstream watch ([development.md](development.md#distribution-and-ci)): weekly hassfest against HA's development state and `dev/upstream.py` (relay quota exemption, test package for the HA minimum); a failure opens an issue
- [x] Commit scopes checked against the changed areas for everything the changelog lists, and the `Changelog:` trailer's value ([development.md](development.md#commits)), as the changelog is sorted by them
- [ ] Protect `v*` tags once Gitea 29 lets the Actions user create protected tags (go-gitea/gitea#40038); until then only merges into the protected `main` start a release
- [ ] User documentation in `docs/user/`, English only, helping with every flow and explaining what happens, not too technical; screenshots of the app and Home Assistant wherever they help, and diagrams, all generated by scripts (Roborazzi, Playwright, Mermaid) so a UI change only needs a rerun; written in batches of one commit each. Structure:
  - **Getting started:** requirements, install the integration, set up the app, the first alarm type, a test alarm, the first automation
  - **How Avertly works:** alarm levels, acknowledge and end, how an alarm reaches the device, what makes alarms reliable (every protection layer in plain words), privacy
  - **Setup in detail:** alarm types, people and devices (family, a wall tablet without its own person), sounds, home network and addresses, the app (screens, settings, language)
  - **Customizing:** the look per alarm type (icon, color, title, text), alarm colors, sounds, per alarm (overriding in the automation, with templates)
  - **Automations**, with UI and YAML: trigger alarms, end them, react to acknowledgement and delivery, wait in scripts; examples (smoke detector, water, doorbell, window)
  - **Blueprints** only for complicated, common flows, the basics belong in the manual: escalation (passing an alarm on when nobody acknowledges it; done, tested in `tests/test_blueprints.py`), maybe recipients by presence; in `blueprints/`, each with an "Import blueprint" link (my.home-assistant.io) to the file on GitHub
  - **Reference:** actions, triggers, conditions and events, entities, repair issues with their fixes
  - **Help:** manufacturer hints for reliable alarms, troubleshooting by symptom, FAQ, report a problem
- [x] App screenshots generated by `dev/dev.py screenshots` with Roborazzi (English, light and dark); the alarm screen so far, more screens as pages need them
- [x] Home Assistant screenshots with Playwright from `dev/dev.py screenshots ha`, in a throwaway instance with the demo setup; the Avertly page and the Trigger alarm action so far
- [ ] Rework the technical docs into a clear structure, planned on its own after the user docs
- [ ] Documentation site (`site/`, Starlight) at avertly.rimuru.de on Cloudflare, built and published on release; home page, user docs (`docs/user/`) and the technical docs (`docs/technical/`) as separate areas, read from `docs/`. Home page, fonts, `dev/dev.py docs` and the build in CI and `check` are in; open: publishing, once the user docs and the reworked technical docs are there
- [ ] Redesign the alarm screen: the hand-drawn mockup of the site's first draft looked better than the real screen. Ideas from it: a strong alarm color filling the screen (a gradient), the icon large in a soft circle, a bold title, actions as clear pill shapes; pocket protection and the slider stay. Design it first, then the site's hero shows the new screen
- [x] Safe for the ears ([android-app.md](android-app.md#alarms)): during a device or VoIP call discreet, as [architecture.md](architecture.md#levels) requires, with a quiet tone in the call audio; the time in the call does not count toward the ring time. With headphones the alarm plays on the speaker only and music pauses
- [ ] Android Auto: no sudden full volume through the car while driving; check on the Samsung where alarm sound goes in Android Auto (car mode), then e.g. a moderate prompt through the car and short tones, the device speaker silent. A car over plain Bluetooth counts as headphones
- [x] Ring time: the per-level caps (5 minutes emergency, 60 seconds alert) are now defaults; any alarm may ring up to 30 minutes (e.g. an emergency to find a lost device)
- [x] History: the test alarm started in the app is not kept there, tests sent from HA are. Clearing or deleting entries on the device alone is left out: they would still exist in HA and on other devices
- [ ] CI skips draft pull requests and runs once one is ready for review: waits for Gitea. Gitea Actions has no `ready_for_review` trigger; a draft is only a `WIP:` title prefix, so "ready" arrives as `edited`, and running on that would rerun CI on every title or description edit
- [x] Update notice ([versioning.md](versioning.md#how-the-app-learns-of-versions)): the app learns HA's version from the daily self-test answer, announces a newer one once and links to its release page; no automatic update. App and integration too old for each other are announced daily in the app and as a repair issue in HA
- [x] Logo: a siren cut out of a house instead of the alarm clock, every variant generated by `dev/logo.py` ([development.md](development.md#logo))
- [x] Trademark check of "Avertly": TMview shows nothing in class 9, a web search found no mark or product of that name (similar: AVERLY in the US, AVERTLE in India)
- [x] Hints for devices whose manufacturer holds apps back (dontkillmyapp.com), for both Avertly and the Companion app; the self-test also checks the Companion app's battery exemption and, for its Play Store version, Google Play services (GrapheneOS) ([android-app.md](android-app.md#receiving-and-alarming))

**Done when** version 1.0.0 is released on GitHub and installable through the Marketplace.

## Open checks

Test in the prototype:

- [x] Does `priority: high` take effect for `command_broadcast_intent`? Yes: on the Samsung, alarms arrive immediately in forced deep Doze (`dev/dev.py doze on`).
- [x] Does `ttl: 0` take effect, i.e. does an alarm sent while the device is offline stay undelivered instead of arriving later? No: it arrives once the device is back online. The Companion push relay skips a `ttl` of 0 (`if (req.body.data.ttl)` in `functions/android.js`), so Firebase's default of four weeks applies, and passes any other value to the Firebase Admin SDK, which counts milliseconds. The app's stale-alarm rules are the protection against late alarms.
- [ ] Does starting the foreground service through the battery exemption work reliably? Samsung: yes, also in Doze. Xiaomi in phase 6.
- [ ] How does the sound behave during a device call? Tested in phase 6.
- [x] Is ffmpeg available to the integration on Home Assistant OS, Container, Core and Supervised? Decides how often own sounds work. Yes on OS and Container, the two installation types HA offers ([integration.md](integration.md#own-sounds)).
- [ ] Watched weekly by `dev/upstream.py`: is `command_broadcast_intent` still on the Companion push relay's list of messages exempt from the daily quota (`functions/android.js` in `home-assistant/mobile-apps-fcm-push`)? Checked 2026-12-08: yes, neither counted nor blocked. If it drops off, alarms compete with all other notifications for 500 per device and day, and the push budget idea (count per device, only alarms near the limit) comes back.
- [x] Can HA reach the integration's own client ID page (hairpin)? Not needed: `redirect_uri` shares the host of `client_id`, so HA never fetches the page (see [architecture.md](architecture.md#login)).
- [x] Does a force-stopped Avertly still ring on the Samsung? Yes, as on the Android 16 emulator (explicit broadcast, see [android-app.md](android-app.md#receiving-and-alarming)).
- [x] Does a force-stopped Companion app keep the silent test from arriving, as the documented way to test its failure? Yes, on the Samsung: the message is lost for good, not delivered once the Companion app runs again (its notification history does not show it), so `check_failed` stays until the next test passes. The self-test now finds this state itself (`companion_running`).
- [ ] Are our pushes deprioritized? Firebase may lower high-priority messages that show no notification, and ours count as the Companion app's. Watch the silent test delay on real devices over weeks; if it grows, Avertly's own Firebase project (Later) is the fix.
- [x] Do Android builds and device connection work from WSL2 (wireless debugging)? Builds yes. Devices through Windows' `adb.exe` (`AVERTLY_ADB`): WSL's adb cannot reach the Windows emulator; devices pair over wireless debugging.

Clarify during setup:

- [x] Kotlin formatter: ktfmt with kotlinlang style, as a pre-commit hook that downloads a pinned, checksummed jar
- [x] Confirm that release-please cannot work with Gitea PRs (otherwise keep git-cliff): it only supports GitHub; git-cliff it is
- [ ] Before accepting outside contributions: a contributor agreement (CLA) that keeps the maintainer free to relicense; until then GitHub is a mirror and pull requests are not merged
- [x] Release signing: GitHub Releases first, with our own key kept outside the repository and backed up. For a later Play Store release, upload that same key to Play App Signing so existing installs keep updating
- [x] Is there an official way to visibly link devices of different integrations? Yes: `via_device_id` may point to another integration's device and shows as a clickable "Connected via" (only the old `via_device` parameter is deprecated).

## Ideas for later

- A cue in the headphones during an alarm: on the Samsung (Jabra Elite 85h over A2DP) any second sound on the headphones while the speaker plays, as alarm or as media sound, made the speaker siren stutter on some passes; find out why (a full audio log, Samsung's audio processing) before trying again.
- Deleting alarms from the history, in HA so they are gone on every device; who may delete (admins, or per alarm type like ending).
- Post-quantum app signing: Android 17 verifies a hybrid signature (classic key plus ML-DSA, scheme v3.2), older versions ignore it. Self-signed APKs cannot use it yet: neither `apksigner` nor the Android Gradle Plugin documents it, Google rolls it out through Play App Signing first. Once the tools support it, add the hybrid keys; the release key stays in the signing lineage, so installed apps keep updating. A check in `dev/upstream.py` could watch for the tool support.
- Several Home Assistant instances at once in one app (e.g. home and holiday home or parents' house): a login, key, pairing, addresses and home network per instance, alarms from all of them on one screen, marked with their instance.
- Full Android Auto and Wear OS support: the alarm on the car screen (Android Auto shows notifications only from apps that support it) and on the watch, with acknowledging there.

- More context with an alarm, designed together: sensor states HA names in the alarm, fetched by the app; camera pictures (fetched over the API, too large for a push), later video; quick actions that run something in HA from the alarm or the app, which needs a security concept first (which actions, unlocked device or not).
- Instructions per alarm type, step by step, as an element of their own on the alarm screen: what to do for people who don't know the house, e.g. family visiting ("go to my door, press this button to open it, go in …"); the alarm's text then stays for what happened and where.
- A building block for automations that waits for something to happen to an alarm sent earlier in the same automation (acknowledged by a chosen person, delivered, ended for a reason) before going on: like `wait_for` on the trigger action, but its own step and more versatile. HA's _Wait for a trigger_ with an Avertly trigger comes close, but can't be limited to the alarm the automation just sent.
- Changelog in the app after an update, as HA shows it.
- A skill for release notes of big releases: from the generated changelog section, an intro, highlights and entries described for users, written together in the release pull request ([development.md](development.md#changelog)).
- A script that makes promotional material: screenshots of the app in set states, designed pictures with text, maybe a short video.

- Links into the app (`avertly://settings/connection` and the like), to send someone straight to a page or to open the app from HA. Set aside for now: messengers do not make custom schemes clickable, clickable `https` links need a website that confirms the app, and links from HA open on whichever device shows HA, not necessarily the affected one. Links would only navigate, never trigger an action.
- A dedicated dashboard card, if HA's own cards turn out not to be enough. Most worth it: active alarms like the app's home screen (level color, running time, who acknowledged on which device, ending for everyone), which HA's cards only show as an attribute. Also possible: device readiness at a glance, buttons per alarm type. Costs a frontend part of its own (Lit, own build and tests) that follows HA's frontend changes.
