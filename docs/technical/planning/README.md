# Roadmap

What is left before version 1.0, what waits for others, the checks still open, what may come later, and how a planned feature is designed before it is built. What is built is described on the other pages; this page holds only what is not.

## Before 1.0

**Done when** version 1.0.0 is released on GitHub and installable through the Marketplace.

Nothing left but the release itself.

## Waiting for others

Not needed for 1.0; each waits for a release elsewhere, and says what holds until then.

- [ ] Tests on Home Assistant 2026.11+: `pytest-homeassistant-custom-component` has no release for it yet (newest 0.13.375 pins 2026.10.4), so the tests run one version below the minimum; update once it does (the weekly upstream watch reports it).
- [ ] Protect `v*` tags once Gitea 29 lets the Actions user create protected tags (go-gitea/gitea#40038); until then only merges into the protected `main` start a release.
- [ ] CI skips draft pull requests and runs once one is ready for review: waits for Gitea. Gitea Actions has no `ready_for_review` trigger; a draft is only a `WIP:` title prefix, so "ready" arrives as `edited`, and running on that would rerun CI on every title or description edit. Until then CI runs on drafts too.

## Open checks

- [ ] Does starting the foreground service through the battery exemption work reliably? Samsung: yes, also in Doze. Xiaomi: not tested yet.
- [ ] Are our pushes deprioritized? Firebase may lower high-priority messages that show no notification, and ours count as the Companion app's. Watch the silent test delay on real devices over weeks; if it grows, [delivery routes](features/delivery-routes.md) are the fix, Web Push among them, whose messages go to Avertly itself.
- [ ] Does a flip phone's outer screen show an alarm's full-screen intent, or only after unfolding (Samsung, Motorola)? The alarm screen has a layout for it either way.

## Later

Larger features after 1.0. Each gets a [feature page](#planned-features) once it is designed; smaller and vaguer ones are in [Ideas](ideas.md).

- **Home detection without location:** the app checks that the device at the local address really is the user's HA, by challenge-response (the app sends a fresh random challenge, the integration answers with a MAC from a key derived per RFC 5869 from the pairing key; replays useless, no shared clock needed unlike TOTP). It would replace the Wi-Fi name as the way to tell that the device is home, without location access. Needs a concept, spec and security review first.
- **Alarms that can't show as they should:** a general answer to HA when an alarm is delivered but silent (Do Not Disturb mutes alarms) or without full screen, so HA can react, e.g. alert someone else.
- **Live updates on the alarm screen** ("Alex acknowledged") through the app's WebSocket to HA while an alarm is shown, replacing polling; follows [delivery routes](features/delivery-routes.md).
- **Admin rules for the API,** e.g. who may end alarms or register devices.
- **Recipients:** labels as recipients; per-person settings.
- **Details on the alarm screen:** instructions, sensor values, actions and a timeline below the alarm ([collected ideas and sketches](features/alarm-details/README.md)).
- **More screens:** the alarm where people are, beyond the device's own screen.
  - Android Auto: the alarm on the car screen, acknowledged there. Android Auto shows notifications only from apps that support it; until then the alarm plays on the device's speaker and the car's music pauses ([app/alarming.md](../app/alarming.md#safe-for-the-ears)).
  - Wear OS: the alarm on the watch, vibrating, acknowledged there.
  - Android TV: the alarm full screen on the TV; it has no touch screen, so it needs a way to acknowledge that can't be pressed by accident ([ideas](ideas.md)).
  - Possibly desktops (Windows, macOS, Linux): a separate app without Android, so without the Companion app's push; it would receive alarms through [delivery routes](features/delivery-routes.md), the WebSocket. A big step, not soon.
- **Elsewhere:** HA discovery; several HA instances in one app.
- **A device key instead of the HA login,** with adding devices from HA: a signing key in the Android Keystore, which never leaves the device, logs the app in with a challenge-response after setup; the app then revokes its HA login, so a stolen device gives access to Avertly only, not to the HA account (for an admin: all of HA). The same key lets devices without an HA login join, added with a code or QR code through "Add device" (devices are already subentries for it), receiving alarms through [delivery routes](features/delivery-routes.md) other than the Companion app. The HA login in the app is then deprecated like envelope version 1; the WebSocket's `auth` already carries a scheme for it.
- **More stores:**
  - Google Play: the release workflow also builds the AAB, signed with the same key (Play App Signing with the existing key, so all sources share one signature), and uploads it. At first to a test track, since a new developer account needs a closed test with 12 testers for 14 days before production; the full screen intent and the battery exemption need declarations in the Play Console.
  - IzzyOnDroid, which takes the APKs from the GitHub releases.
  - F-Droid, which builds from source; with reproducible builds its version carries the same signature.
- **The Marketplace's default list,** so Avertly shows up in its search: a pull request to its catalog (`hacs/default`) with links to passing runs of `validate.yaml` on GitHub, alongside other work, since review takes months. Until then it installs as a custom repository.

## Planned features

A feature is designed on a page of its own before it is built (AI assistants: the `plan-feature` and `build-feature` skills): `planning/features/<feature>.md`, or `planning/features/<feature>/README.md` with its images beside it, linked here. Ideas for a larger feature that is not due yet may get such a page early, marked as collected ideas and linked from [Later](#later). The page is deleted once the feature is built and its content has moved into the pages that describe Avertly ([technical docs](../development/documentation.md#technical-docs)).

```markdown
# <Feature>

What it is for, in one sentence.

## Goal

The problem it solves, and for whom.

## What the user sees

In the app, in Home Assistant, in automations.

## Design

### Integration

### App

### Protocol

New messages, fields and endpoints; how they stay compatible.

## Rejected

Other ways considered, and why not.

## Open questions

## Steps

- [ ] One step per commit or batch, each verifiable.
```

- [Delivery routes](features/delivery-routes.md): the Companion app, Web Push and a WebSocket side by side, so one working route is enough.
