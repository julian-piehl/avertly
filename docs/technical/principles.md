# Core principles

Binding for everyone working on Avertly, people and AI assistants alike. When rules elsewhere seem to conflict with these, these win; ask instead of guessing.

## An alarm may save a life

- **Reliability before features.** A missed alarm is the worst failure. Every path has a fallback, and a doubtful case rings rather than stays silent.
- **Never wait before ringing.** Ringing does not depend on the network, the API or anything else that can hang.
- **Stable over clever.** Prefer the proven, documented way over a smart one; change the alarm path only with tests that prove it still works.
- **Updates never break a working setup.** From the first release on, every change to stored data (HA storage, config entries and subentries, app stores) or to the protocol ships with its migration or a backward-compatible reader, and a test that upgrades the previous version's data. Until then, development versions are not migrated.
- **App and integration stay compatible in both directions.** An older app works with a newer integration and a newer app with an older one, since users update them separately; if a change cannot be made compatible, both sides say so instead of failing silently ([development/releases.md](development/releases.md)).

## Built on what users already run

- **No server of ours.** Every user runs only their own HA and the official HA Companion app; push goes through the Companion app's channel.
- **Near-zero battery use.** The app has no permanent background service; it only wakes up when a push arrives, plus a daily self-test.

## Security without compromise

- [security.md](security.md) is binding for every change. Where we do something ourselves (crypto, login, keys), we follow the RFCs and platform guidelines exactly.
- **Encrypted end to end:** push services and the Companion app only see that something is sent to Avertly ([system/protocol.md](system/protocol.md)).
- Secrets (keys, tokens, codes, alarm contents) never reach logs, debug output, diagnostics or anything shared.

## Native, honest and quiet

- **Native:** in HA it behaves like HA's own integrations (devices, entities, actions, triggers, repairs, diagnostics); on Android like a good Android app. Before building something, check how HA, Android, the Companion app and well-known projects do it, and follow that.
- **Honest:** never show a state the app does not know. "Couldn't check" is not "failed", and a promise ("alarms still arrive") is only made when it is true.
- **Understandable and not annoying:** short texts a user grasps at once; no logbook spam, no notifications without a reason, no warnings that come up so often that they get ignored.

## Way of working

- **Discuss before deciding.** Open questions, larger or hard-to-reverse changes and anything unclear are agreed with the maintainer first. Rejected options are not offered again without saying so.
- **Look things up, never invent.** Current docs of HA, Android and libraries over memory; facts that cannot be verified are marked as such.
- **Spec first, docs as source of truth.** `spec/openapi.yaml` changes before API code; `docs/technical/` changes in the same commit as the code it describes.
- **Consistent:** reuse constants, helpers and wording instead of writing them out again.
- **Shared logic lives once, plain code stays plain.** Logic that must behave the same in several places (a check, a setup, a calculation) goes into one function, so a fix reaches all of them; copies drift apart. A few obvious lines may repeat. No base classes, interfaces or generic layers just to avoid repetition: share with a plain function or class once copies would have to change together.

## Tests

- **Critical parts completely:** the alarm path (push, decrypt, ring, show, acknowledge, report), crypto, keys, login and address policy. Everything else where a test protects real behavior.
- **Smart, not grown:** one behavior per test, tested through the public interface, not implementation details. No test checks the same thing twice; tests that no longer match the code are fixed or removed, not kept.
- **Fakes over mocks,** as in the HA Companion app and Google's Now in Android: small interfaces with test versions (`Clock`, `KeyRing`). Turbine for Flows, `runTest` instead of waiting.
- **The right level:** plain JVM tests first; Robolectric with Compose UI tests for Android APIs and screens on the JVM; tests on an emulator only for what needs real Android (foreground service, audio, full screen).
- **Both sides against the same fixtures** (`spec/fixtures/`), so app and integration cannot drift apart.
