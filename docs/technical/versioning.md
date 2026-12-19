# Versions and compatibility

How app and integration stay compatible across versions, and how a version is released.

## One version

App and integration share one version number and are released together ([development.md](development.md#distribution-and-ci)). Users still update them separately: the integration through the HA Marketplace, the app by installing the APK of the release. So for a while every combination happens: a new integration with an old app, and a new app with an old integration.

## Compatible in both directions

An app works with an older and with a newer integration, and an integration with an older and with a newer app. That is binding ([principles.md](principles.md)); breaking it is the exception below, never a shortcut.

- **The protocol only grows.** New fields are optional; nothing is renamed, removed or given a new meaning. A field that is no longer needed keeps being sent while supported versions still read it.
- **Unknown fields and message types are ignored** on both sides ([protocol.md](protocol.md#messages)).
- **Unknown values are tolerated, not only unknown fields.** A value from a newer version, e.g. a new level, must not fail the whole message, or an alarm could get lost. Every field with a fixed set of values says in [openapi.yaml](../../spec/openapi.yaml) how a reader treats one it does not know; a new field of this kind needs that too.
- **New behavior works without the other side.** The integration knows each device's app version (registration and self-test) and sends something new only to apps that understand it; the app treats whatever the integration does not send as not available.
- **Tests:** each tolerated value has a test on the reading side. From version 1.0 on, the protocol examples are kept in `spec/fixtures/compat/<version>/` whenever a release changed them ([Releases](#releases)), and both sides must still read them (`tests/test_compat.py`, `ProtocolExamplesTest`); that proves a new side reads an old one. The other direction, an old app reading new messages, cannot be tested without the old code: it rests on the rules above.

## How the app learns of versions

The app is rarely opened, so it learns of versions in the background: HA answers the [daily self-test report](android-app.md#self-test) with its integration version and the oldest app version it works with (`min_app_version`), plus HA's own version (`ha_version`, only for the [bug report](android-app.md#bug-reports)); the installation answer the app fetches when opened carries the same. The app compares them with its own version and its oldest supported integration version (`MIN_INTEGRATION_VERSION`) and remembers the result:

| Result              | When                                          | On the device                                                                                                                                                   | In HA                                               |
| ------------------- | --------------------------------------------- | --------------------------------------------------------------------------------------------------------------------------------------------------------------- | --------------------------------------------------- |
| Compatible          | Same version, or HA older but still supported | nothing                                                                                                                                                         | nothing                                             |
| Update available    | HA runs a newer version                       | a notification once per version ("Updates" channel) and a card that can be closed per version; both open the release page                                       | nothing: the Marketplace announces HA's own updates |
| App too old         | The app is older than `min_app_version`       | a notification every day while it lasts ("Compatibility" channel, high importance) and a problem on the status card, both with the release page of HA's version | a repair issue for that device                      |
| Integration too old | HA is older than `MIN_INTEGRATION_VERSION`    | the same, telling to update the integration in HA's Marketplace                                                                                                 | a repair issue for that device                      |

- HA hears of it through the self-test check `compatible`, which becomes a repair issue like any failed check. That works with an older integration too, which shows checks it does not know with a generic text. When HA's answer changes the result, the app reports again at once instead of the next day.
- Until HA answered, the app counts as compatible.
- Releases are tagged `v` and the version; the release page is `…/releases/tag/v<version>` on the public GitHub mirror. There is no automatic update.

## When it breaks anyway

If a change cannot be made compatible, both sides must notice and say so, instead of failing silently:

- The integration names the oldest app version it works with (`MIN_APP_VERSION` in `const.py`), the app the oldest integration version (`MIN_INTEGRATION_VERSION`); a change that cannot stay compatible raises them in the same commit.
- A side that is too old for the other is shown as above, regularly and clearly, since alarms may not arrive.
- Alarms are still sent and received as far as possible. A version check never blocks or delays ringing ([principles.md](principles.md): never wait before ringing).

## Releases

A release is a pull request like any other change: one command prepares it, merging it publishes it. Nothing is public before: GitHub only receives `main` up to a release, so work in progress and history rewrites before it stay on Gitea.

1. **Prepare:** `dev/release.py <version>`, e.g. `1.1.0` or `1.1.0-beta.1`. It refuses unless `main` is clean, up to date with Gitea and the version is higher than the last one; runs `dev/dev.py check --device emulator`; then commits `chore: release <version>` on the branch `release/<version>`, signed like every commit:
   - the version in `manifest.json` and `build.gradle.kts` (`pyproject.toml` stays at 0.0.0: the Python project is not a package, and a new version would change `uv.lock`), and the next `versionCode`;
   - the new section in `CHANGELOG.md`, written by git-cliff;
   - for final versions from 1.0.0 on, the protocol examples in `spec/fixtures/compat/<version>/` when they changed since the last copy; a copy stands for the versions up to the next one and goes once that next one is no newer than the oldest version either side still supports (`MIN_APP_VERSION`, `MIN_INTEGRATION_VERSION`).

   It pushes the branch and opens the pull request with Gitea's CLI `gt`, the changelog section as its description; without `gt` it prints the link to open it.

2. **Review:** CI runs as on every pull request. Wording in `CHANGELOG.md` can still be changed on the branch.
3. **Publish:** after the merge, `release.yaml` sees a version in `manifest.json` without a GitHub release yet and finds its release commit. It builds the APK signed with the release key, and the integration ZIP, tags `v<version>`, creates the Gitea release, pushes `main` and the tag to GitHub and creates the GitHub release. Versions with a suffix are marked as pre-releases.

- **Version code:** a counter, one up for every release including betas. Android only needs it to grow; the app shows it next to the version on the About page ("1.1.0 (14)"), the changelog does not.
- **Changelog:** breaking changes first, then per area the types of Keep a Changelog ([development.md](development.md#changelog)). A beta gets its own section; the final version replaces its betas' sections with one that covers everything since the last final version. The release text is the version's section.
- **Assets:** `avertly-<version>.apk`, `avertly.zip` with the integration's files at its top level (the Marketplace installs it through `zip_release` in `hacs.json`).
- **Dev versions:** every build but a release signed with the release key names its commit: `1.1.0+dev.a1b2c3d`, with `.dirty` for uncommitted changes where the version stays within the protocol's 32 characters. The app's Gradle build appends it; the dev HA runs a copy of the integration whose manifest carries it (`dev/dev.py up`, `restart`). Comparisons ignore everything after `+`.
- **Signing key:** a keystore kept outside the repository and backed up; CI gets it as a secret only in the release job. Losing it means users must uninstall to update. The SHA-256 of its certificate is in the README, to check an APK, and in `release.yaml`, which refuses to publish an APK signed otherwise. Signed with scheme v2 (v1 is only needed below Android 7, the app needs 8); a later key change, e.g. to post-quantum, uses v3 key rotation, signed by this key. The certificate: RSA 4096, valid 50 years (Play wants a validity past 2033), `CN=Avertly, OU=Android app, O=rimuru.de, C=DE`.
