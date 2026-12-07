# Roadmap

## Versions

| Stage     | Scope                                                                                                                                                                                                                                                      |
| --------- | ---------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| Prototype | Broadcast through the Companion app, full-screen alarm with sound and vibration, encryption, tested on Samsung and Xiaomi; no login                                                                                                                        |
| Version 1 | Login through HA with two addresses, pairing, alarm types as subentries with sirens, three levels, acknowledge per person and end for everyone, status reports, key rotation, self-test and test button, English and German                                |
| Later     | Update message ("X acknowledged"), different sounds per alarm type, labels as recipients, camera image and sensor details, quick actions, display on TV, per-person settings, HA discovery, multiple HA instances, own relay as second channel, Play Store |

## Implementation plan

Six phases in order; each ends with a verifiable result. Phase 2 is the prototype; after phase 5 version 1 is done.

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
- [x] **Test** on Samsung, results below under open checks: alarms arrive locked, in Doze, in silent mode, vibrate only and Do Not Disturb, and ring, vibrate and show full screen in all of them. Battery management after days of use, phone calls, restarts and Xiaomi follow in phase 5.

**Done when** the alarm arrives reliably and without noticeable delay on the Samsung while locked and silenced.

### Phase 3 – Integration V1

- [ ] Config flow, client ID page, HTTP API with HA auth
- [ ] Registration, pairing via one-time code, app installation as device with test button
- [ ] Alarm types as subentries with siren, level and recipients
- [ ] `avertly.trigger`, event entities, sensors, counters, logbook
- [ ] Key management with rotation button, status reports, sync
- [ ] Repair issues, diagnostics, English and German translations

**Done when** tests pass and everything can be played through in the HA test instance.

### Phase 4 – App V1

- [ ] OAuth login with two addresses, home network rules and http choice; token handling
- [ ] Initial setup with guided permissions, pairing
- [ ] Alarm screen with levels, pocket protection, fetching details
- [ ] Report status, sync alarms, key rotation
- [ ] Self-test with notification and guided repair
- [ ] Test alarm with a short countdown, so the phone can be locked to see the real full-screen behavior
- [ ] Maximum ring time per alarm level, e.g. 5 minutes: whoever doesn't hear it by then won't later; until then an alarm rings until stopped or `auto_end_after`
- [ ] English and German

**Done when** the app can be played through against the Prism mock and the HA test instance, and emulator tests pass.

### Phase 5 – Harden and release

- [ ] Escalation in HA, weekly silent test
- [ ] End-to-end test on real phones before daily use: Samsung (battery management after days of use, phone call, restart without opening the app) and Xiaomi (all phase 2 cases, Autostart, battery saver)
- [ ] Release pipeline: changelog via git-cliff, signed APK (signing key as Gitea secret), integration ZIP with `hacs.json`, GitHub release via API, push mirror
- [ ] User docs in `docs/` and `README.md`
- [ ] Trademark check of "Avertly" at TMview

**Done when** version 1.0.0 is released on GitHub and installable through the Marketplace.

## Open checks

Test in the prototype:

- [x] Does `priority: high` take effect for `command_broadcast_intent`? Yes: on the Samsung, alarms arrive immediately in forced deep Doze (`dev/dev.py doze on`).
- [x] Does `ttl: 0` take effect, i.e. does an alarm sent while the phone is offline stay undelivered instead of arriving later? No: it arrives once the phone is back online. The Companion docs promise only immediate delivery for `ttl: 0`, so the app's stale-alarm rules are the only protection against late alarms.
- [ ] Does starting the foreground service through the battery exemption work reliably? Samsung: yes, also in Doze. Xiaomi in phase 5.
- [ ] How does the sound behave during a phone call? Tested in phase 5.
- [ ] Can HA reach the integration's own client ID page (hairpin)?
- [x] Do Android builds and device connection work from WSL2 (wireless debugging)? Builds yes. Devices through Windows' `adb.exe` (`AVERTLY_ADB`): WSL's adb cannot reach the Windows emulator; phones pair over wireless debugging.

Clarify during setup:

- [x] Kotlin formatter: ktfmt with kotlinlang style, as a pre-commit hook that downloads a pinned, checksummed jar
- [ ] Confirm that release-please cannot work with Gitea PRs (otherwise keep git-cliff)
- [ ] Is there an official way to visibly link devices of different integrations?
