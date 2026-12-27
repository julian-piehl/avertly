# Changelog

What changed for users in each version of the Avertly app and integration. Each version lists its
breaking changes first, then per part (app, integration, protocol) what is new, changed, deprecated,
removed, fixed and more secure. Versions with a suffix such as `-beta.1` are test versions; the final
version's section covers its betas too.

## 1.0.1 · 2026-12-27

Hey everyone!

This one is mostly fixes, but one of them matters a lot: **if your device runs Android 17, please update.** Android 17 blocks apps from the local network until you allow it, so Avertly couldn't reach Home Assistant at a local address anymore. Alarms still arrived, only the app itself couldn't talk to HA. It hit me on my own device right after the Android update, so I'm pretty sure I'm not the only one.

After 1.0.0 I also went through the whole code once more and found quite a few smaller things that could go wrong, like an alarm that didn't ring when Android's Keystore failed, or sign out leaving data behind. Nobody reported any of them, and now nobody has to.

Thanks to everyone who tried Avertly in its first week, it means a lot to me! If something bugs you or you have an idea, big or small, tell me in [Discussions](https://github.com/julian-piehl/avertly/discussions), or use **Report a problem** in the app for bugs.

Take care, and until next time!

Here's everything in detail:

### 📱 App

#### ✨ New

- **Sync your sounds right away:** the Sounds page has a new **Load from Home Assistant** button for when you don't want to wait. Your own sounds still sync on their own, with pushes and the daily self-test, only no longer at every app start. Avertly starts for every push and background job, and each start asked HA for your sounds again, so while HA was away it kept retrying over and over.

#### 🔧 Changed

- **Account picture downloaded less often:** only when it changes in HA, and kept at the size it's shown.

#### 🐛 Fixed

- **Home Assistant out of reach on Android 17:** Android 17 blocked Avertly from the local network. Now setup asks for local network access before testing a local address. When it's missing, **Local network** shows up in the permission checklist and on the status card, with a button to allow it.
- **No ring when the Keystore failed:** an alarm didn't ring when Android's Keystore couldn't save it. Now it rings anyway.
- **Alarm volume stuck up:** if Avertly was killed while ringing, the volume stayed at the alarm's level. It comes back now.
- **Alarm screen switching away:** when one of several alarms ended, the screen could leave the one you were looking at and show a stray "new alarm" hint. Now it stays on yours.
- **Info notifications twice:** a sync could show an info notification a second time. Now it shows once.
- **Made-up acknowledgement times:** the history could show an acknowledgement time it didn't actually know. Now it leaves it out.
- **Setup losing its step:** rotating the screen during setup could throw you back a step. Now you stay where you are.
- **Sign out and reset leaving data behind:** the shared report file, queued work and the cache were left on the device, and leaving the screen too early could stop the rest. Now everything is deleted.
- **A broken sound on repeat:** a sound that failed while playing started again and again. Now the next one plays instead, and own sounds without a length are refused.
- **Old files in the bug report:** the bug report kept files older than 7 days on the device and could mix up your home network with other local networks. Now it deletes them and tells the networks apart.
- **48 hour warning missing on open screens:** when HA was unreachable for 48 hours, a screen that was already open didn't show it. Now it does.
- **Account page missing the Companion app:** if you installed the Companion app in the meantime, the account page didn't notice. Now it picks it up.
- **Bug form in the GitHub app:** the bug form opened in the GitHub app, where it doesn't work. Now it opens in the browser.

### 🏠 Integration

#### 🐛 Fixed

- **Local network as a repair issue:** a device blocked from the local network now shows up in Repairs as "local network blocked", with the fix in the app.
- **Pushes after an alarm ended:** an acknowledgement that came in after the end still sent pushes. Now they stop with the alarm.
- **Escalation blueprint stopping too early:** it stopped when any alarm ended. Now it only stops for its own.
- **Installation IDs in events:** events showed installation IDs. Now they name devices and people, and diagnostics also show how many people an alarm type reaches.
- **Alarm types named only with spaces:** an alarm type could get a name of only spaces. Now it needs at least one real character.

### 🔌 Protocol

#### 🐛 Fixed

- **Local network in the self-test:** the self-test reports it as its own check, `local_network`.

---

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
