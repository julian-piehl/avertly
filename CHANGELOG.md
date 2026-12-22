# Changelog

What changed for users in each version of the Avertly app and integration. Each version lists its
breaking changes first, then per part (app, integration, protocol) what is new, changed, deprecated,
removed, fixed and more secure. Versions with a suffix such as `-beta.1` are test versions; the final
version's section covers its betas too.

## 1.0.0 · 2026-12-22

<p align="center">
  <img src="https://raw.githubusercontent.com/julian-piehl/avertly/v1.0.0/docs/user/screenshots/app/alarm.webp" width="230" alt="An emergency in red: Smoke in the kitchen, with the slider to acknowledge">
  <img src="https://raw.githubusercontent.com/julian-piehl/avertly/v1.0.0/docs/user/screenshots/app/alarm-water.webp" width="230" alt="An emergency in blue: Water in the basement">
  <img src="https://raw.githubusercontent.com/julian-piehl/avertly/v1.0.0/docs/user/screenshots/app/alarm-cat.webp" width="230" alt="An emergency in purple, by the cat's standards: Cat needs attention">
</p>

**The first release of Avertly:** the alarms of your Home Assistant as real alarms on Android. Full screen above the lock screen, loud through silent mode, until someone answers.

### ✨ Highlights

- **Three levels:** an emergency rings at full volume through silent mode and Do Not Disturb, an alert is full screen but follows the sound mode, info is a plain notification.
- **Alarm types:** each with its own icon, color, sound and texts, so a leak doesn't sound like a fire.
- **Every device, at home or away:** Home Assistant sees who got the alarm and who acknowledged it, and an automation can pass it on when nobody does.
- **Made for automations:** actions, triggers and conditions, and texts per alarm with templates.
- **Checks itself:** a daily self-test on every device and a weekly silent test through the real path, as repair issues with a fix in the app.
- **No cloud of ours:** alarms are encrypted for each device and carried by the Companion app you already have.

### Get started

You need Home Assistant 2026.11 or later, the Companion app on Android 8.0 or later, and an administrator account.

1. **Integration:** [open Avertly in the Marketplace](https://my.home-assistant.io/redirect/marketplace_repository/?owner=julian-piehl&repository=avertly&category=integration).
2. **App:** install `avertly-1.0.0.apk` from this release. Its certificate's SHA-256 fingerprint is `D4:31:CC:70:EE:25:28:77:79:DF:39:90:3F:B3:9F:00:45:DB:A5:C1:BA:B5:C0:3E:A1:42:4A:20:75:B0:9C:24`.
3. **First alarm:** [step by step in the docs](https://avertly.rimuru.de/docs/start/first-alarm/).

Found a bug? **Report a problem** in the app opens GitHub's bug form with the app version, device and Android filled in. Questions and ideas go to [Discussions](https://github.com/julian-piehl/avertly/discussions).
