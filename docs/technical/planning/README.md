# Roadmap

What is left before version 1.0, the checks still open, what may come later, and how a planned feature is designed before it is built. What is built is described on the other pages; this page holds only what is not.

## Before 1.0

**Done when** version 1.0.0 is released on GitHub and installable through the Marketplace.

- [ ] End-to-end test on the Samsung before daily use: battery management after days of use, a device call, a restart without opening the app, the power button turning the screen on during an alarm while the proximity sensor is covered. Other devices only once problems are reported there.
- [ ] Tests on Home Assistant 2026.11+: `pytest-homeassistant-custom-component` has no release for it yet (newest 0.13.375 pins 2026.10.4), so the tests run one version below the minimum; update once it does (the weekly upstream watch reports it).
- [ ] Protect `v*` tags once Gitea 29 lets the Actions user create protected tags (go-gitea/gitea#40038); until then only merges into the protected `main` start a release.
- [ ] User documentation in `docs/user/`: written; waiting for the maintainer's review.
- [ ] Rework the technical docs into a clear structure: in progress.
- [ ] Documentation site (`site/`, Starlight) at avertly.rimuru.de on Cloudflare: [deployment](../development/releases.md#documentation-site) set up. Open: the token and secrets in Cloudflare and Gitea, then a first run of "Deploy site" by hand or the first final release; whether Gitea starts it from the release workflow (a reusable workflow; otherwise the release workflow gets its own copy of the steps).
- [ ] Redesign the alarm screen: the hand-drawn mockup of the site's first draft looked better than the real screen. Ideas from it: a strong alarm color filling the screen (a gradient), the icon large in a soft circle, a bold title, actions as clear pill shapes; pocket protection and the slider stay. Design it first, then the site's hero shows the new screen.
- [ ] Android Auto: no sudden full volume through the car while driving. Check on the Samsung where alarm sound goes in Android Auto (car mode), then e.g. a moderate prompt through the car and short tones, the device speaker silent. A car over plain Bluetooth counts as headphones.
- [ ] CI skips draft pull requests and runs once one is ready for review: waits for Gitea. Gitea Actions has no `ready_for_review` trigger; a draft is only a `WIP:` title prefix, so "ready" arrives as `edited`, and running on that would rerun CI on every title or description edit.

## Open checks

- [ ] Does starting the foreground service through the battery exemption work reliably? Samsung: yes, also in Doze. Xiaomi: not tested yet.
- [ ] Watched weekly by `dev/upstream.py`: is `command_broadcast_intent` still on the Companion push relay's list of messages exempt from the daily quota (`functions/android.js` in `home-assistant/mobile-apps-fcm-push`)? Checked 2026-12-08: yes, neither counted nor blocked. If it drops off, alarms compete with all other notifications for 500 per device and day, and a push budget (count per device, only alarms near the limit) comes back.
- [ ] Are our pushes deprioritized? Firebase may lower high-priority messages that show no notification, and ours count as the Companion app's. Watch the silent test delay on real devices over weeks; if it grows, Avertly's own Firebase project (below) is the fix.
- [ ] Before accepting outside contributions: a contributor agreement (CLA) that keeps the maintainer free to relicense; until then GitHub is a mirror and pull requests are not merged.

## Later

Larger features after 1.0. Each gets a [feature page](#planned-features) once it is designed; smaller and vaguer ones are in [Ideas](ideas.md).

- **Home detection without location:** the app checks that the device at the local address really is the user's HA, by challenge-response (the app sends a fresh random challenge, the integration answers with a MAC from a key derived per RFC 5869 from the pairing key; replays useless, no shared clock needed unlike TOTP). It would replace the Wi-Fi name as the way to tell that the device is home, without location access. Needs a concept, spec and security review first.
- **Alarms that can't show as they should:** a general answer to HA when an alarm is delivered but silent (Do Not Disturb mutes alarms) or without full screen, so HA can react, e.g. alert someone else.
- **Live updates on the alarm screen** ("Alex acknowledged") through an Avertly websocket command while an alarm is shown, replacing polling.
- **Admin rules for the API,** e.g. who may end alarms or register devices.
- **Recipients:** labels as recipients; per-person settings.
- **On the alarm screen:** answer buttons with a trigger "Alarm answered" (e.g. "Open door"); custom details such as sensor values, a camera image and quick actions; an own sound for `info` alarms.
- **Elsewhere:** display on a TV; HA discovery; several HA instances in one app.
- **Adding devices from HA** with a code or QR code through "Add device" (devices are already subentries for it), also devices without an HA login through an own FCM project: each device then needs its own credentials instead of an HA login, and messages go to Avertly, which shows a notification for every alarm, instead of passing as the Companion app's silent messages, so Firebase would not deprioritize them.
- **An own relay** as a second channel.
- **Play Store.**

## Planned features

A feature is designed on a page of its own before it is built (AI assistants: the `plan-feature` and `build-feature` skills): `planning/features/<feature>.md`, linked here. The page is deleted once the feature is built and its content has moved into the pages that describe Avertly ([technical docs](../development/documentation.md#technical-docs)).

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

No feature is being designed right now.
