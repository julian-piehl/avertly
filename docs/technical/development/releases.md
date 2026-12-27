# Releases and versions

How app and integration stay compatible across versions, how a version is released and distributed, and how the changelog works. CI and dependency updates are in [CI and dependencies](ci.md), the site's deployment in [Documentation site](site.md#deployment).

## One version

- **Shared:** app and integration have one version number and are released together. The HA Marketplace uses the tag of the newest release as the version.
- **Updated separately:** the integration through the Marketplace, the app by installing the APK of the release. So for a while every combination happens: a new integration with an old app, and a new app with an old integration.

## Compatible in both directions

An app works with an older and with a newer integration, and an integration with an older and with a newer app. That is binding ([principles](../principles.md)); breaking it is the exception [below](#when-it-breaks-anyway), never a shortcut.

- **The protocol only grows.** New fields are optional; nothing is renamed, removed or given a new meaning. A field no longer needed keeps being sent while supported versions still read it.
- **Unknown fields and message types are ignored** on both sides ([messages](../system/protocol.md#messages)).
- **Unknown values are tolerated too.** A value from a newer version, e.g. a new level, must not fail the whole message, or an alarm could get lost. Every field with a fixed set of values says in [openapi.yaml](../../../spec/openapi.yaml) how a reader treats one it doesn't know; a new field of this kind needs that too.
- **New behavior works without the other side.** The integration knows each device's app version (registration and self-test) and sends something new only to apps that understand it; the app treats whatever the integration doesn't send as not available.
- **Tests:** each tolerated value has a test on the reading side. From 1.0 on, the protocol examples are kept in `spec/fixtures/compat/<version>/` whenever a release changed them, and both sides must still read them (`tests/test_compat.py`, `ProtocolExamplesTest`); that proves a new side reads an old one. The other direction, an old app reading new messages, can't be tested without the old code and rests on the rules above.

## How the app learns of versions

The app is rarely opened, so it learns of versions in the background. HA answers the [daily self-test report](../system/reliability.md#self-test) with its integration version, the oldest app version it works with (`min_app_version`) and HA's own version (`ha_version`, only for the [bug report](../system/bug-reports.md#in-the-app)); the installation answer the app fetches when opened carries the same. The app compares them with its own version and its oldest supported integration version (`MIN_INTEGRATION_VERSION`) and remembers the result:

| Result              | When                                          | On the device                                                                                                                                                                        | In HA                                               |
| ------------------- | --------------------------------------------- | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------ | --------------------------------------------------- |
| Compatible          | Same version, or HA older but still supported | nothing                                                                                                                                                                              | nothing                                             |
| Update available    | HA runs a newer version                       | a notification once per version ("App updates" channel) and a card that can be closed per version; both open the release page                                                        | nothing: the Marketplace announces HA's own updates |
| App too old         | The app is older than `min_app_version`       | a notification every day while it lasts ("App and Home Assistant out of step" channel, high importance) and a problem on the status card, both with the release page of HA's version | a repair issue for that device                      |
| Integration too old | HA is older than `MIN_INTEGRATION_VERSION`    | the same, telling to update the integration in HA's Marketplace                                                                                                                      | a repair issue for that device                      |

- **HA hears of it** through the self-test check `compatible`, which becomes a repair issue like any failed check. That works with an older integration too, which shows checks it doesn't know with a generic text. When HA's answer changes the result, the app reports again at once instead of the next day.
- **Until HA answered,** the app counts as compatible.
- **The release page** is `…/releases/tag/v<version>` on GitHub, the public copy. There is no automatic update.

## When it breaks anyway

If a change can't be made compatible, both sides must notice and say so instead of failing silently:

- **Minimum versions:** the integration names the oldest app version it works with (`MIN_APP_VERSION` in `const.py`), the app the oldest integration version (`MIN_INTEGRATION_VERSION`). A change that can't stay compatible raises them in the same commit.
- **Shown clearly:** a side too old for the other is shown as above, regularly, since alarms may not arrive.
- **Alarms still ring:** they are sent and received as far as possible. A version check never blocks or delays ringing ([principles](../principles.md)).

## Releases

A release is a pull request like any other change: one command prepares it, merging it publishes it. Nothing is public before: GitHub only receives `main`, with a release or pushed by hand, so work in progress and history rewrites on other branches stay on Gitea.

```mermaid
flowchart LR
  P["dev/release.py"] --> R["Release pull request"]
  R --> C["CI checks"]
  C --> M["Merge into main"]
  M --> W["release.yaml"]
  W --> G["Gitea and GitHub releases"]
  W --> S["Documentation site"]
```

1. **Prepare:** `dev/release.py <version>`, e.g. `1.1.0` or `1.1.0-beta.1`. It refuses unless `main` is clean and up to date with Gitea and the version is higher than the last one, then runs `dev/dev.py check --device emulator`. It commits `chore: release <version>` on the branch `release/<version>`, signed like every commit, with:
   - the version in `manifest.json` and `build.gradle.kts`, and the next `versionCode` (`pyproject.toml` stays at 0.0.0: the Python project is not a package, and a new version would change `uv.lock`);
   - the new section in `CHANGELOG.md`, written by git-cliff;
   - for final versions from 1.0.0 on, the protocol examples in `spec/fixtures/compat/<version>/` when they changed since the last copy. A copy stands for the versions up to the next one and goes once that next one is no newer than the oldest version either side still supports.

   It pushes the branch and opens the pull request with Gitea's CLI `gt`, the changelog section as its description; without `gt` it prints the link to open it.

2. **Review:** CI runs as on every pull request. Wording in `CHANGELOG.md` can still be changed on the branch, in new commits: the release is built from the merged state, and its text is the section as it is then.
3. **Publish:** after the merge, `release.yaml` sees a version in `manifest.json` without a GitHub release yet and releases the state it was pushed with: merged by rebase, the pull request's last commit. Run by hand, it takes the current `main`; a tag left by a run that failed halfway wins, so tag, releases and GitHub's `main` stay on one commit. Without a section for the version in `CHANGELOG.md` (a version raised without `dev/release.py`) it stops before publishing. It builds the APK signed with the release key and the integration ZIP, tags `v<version>`, creates the Gitea release, pushes `main` and the tag to GitHub and creates the GitHub release. Versions with a suffix are marked as pre-releases. For final versions it then publishes the [documentation site](site.md#deployment).

### Release details

- **Version code:** a counter, one up for every release including betas. Android only needs it to grow; the About page shows it next to the version ("1.1.0 (14)"), the changelog doesn't.
- **Assets:** `avertly-<version>.apk`, and `avertly.zip` with the integration's files at its top level, which the Marketplace installs through `zip_release` in `hacs.json`. The R8 mapping (`avertly-<version>-mapping.txt.gz`) goes to the Gitea release only ([stack traces](../system/bug-reports.md#stack-traces)).
- **Dev versions:** every build but a release signed with the release key names its commit: `1.1.0+dev.a1b2c3d`, with `.dirty` for uncommitted changes where the version stays within the protocol's 32 characters. The app's Gradle build appends it; the dev HA runs a copy of the integration whose manifest carries it. Comparisons ignore everything after `+`.
- **Signing key:** a keystore kept outside the repository and backed up; CI gets it as a secret only in the release job. Losing it means users must uninstall to update.
  - The SHA-256 of its certificate is in the README, to check an APK, and in `release.yaml`, which refuses to publish an APK signed otherwise.
  - Signed with scheme v2 (v1 is only needed below Android 7, the app needs 8); a later key change, e.g. to post-quantum, uses v3 key rotation, signed by this key.
  - The certificate: RSA 4096, valid 50 years (Play wants a validity past 2033), `CN=Avertly, OU=Android app, O=rimuru.de, C=DE`.

## Distribution

- **GitHub** is the public copy and the place for releases. It changes with a release: the release workflow pushes `main` up to the release and its tag; there is no push mirror, so other branches stay on Gitea. The maintainer may push `main` by hand when GitHub needs a change before the next release.
- **The HA Marketplace** (formerly HACS) accepts only public GitHub repositories and counts all releases of one. `hacs.json` in the repository root sets the name and the minimum HA version.
- **The app** is distributed as the APK in the releases.

## Changelog

`CHANGELOG.md`, written by git-cliff (`cliff.toml`) when a release is prepared; release-please only works with GitHub pull requests, and ours live on Gitea. Users read it, so it lists what they notice.

- **Structure:** the types of [Keep a Changelog](https://keepachangelog.com/) with the area as the level above. Other HA projects differ (HA Core lists every pull request and puts backward-incompatible changes first, HACS and the Frigate integration group by type, WebRTC by component, Bubble Card writes its notes by hand).
- **Per version,** apart by a rule: its breaking changes first in a warning box, then per area (📱 App, 🏠 Integration, 🔌 Protocol, 📦 Other) the types ✨ New, 🔧 Changed, ⏳ Deprecated, 🗑️ Removed, 🐛 Fixed and 🔒 Security. Empty headings are left out.
- **Listed:** `feat` (New), `fix` (Fixed) and `perf` (Changed), and any commit with a `Changelog:` trailer, whose value sets the type with Keep a Changelog's names (`security`, `changed`, `removed`, `deprecated`, `added`, `fixed`). Breaking changes (`!` or `BREAKING CHANGE:`) are always listed. Scopes: [commits](conventions.md#commits).
- **Areas:** a commit with several area scopes is listed under each; one without an area scope under Other if it has no scope or a trailer (e.g. a dependency update marked `Changelog: security`). `ci`, `deps` and `dev` commits without a trailer are left out.
- **Betas** get their own section; the final version replaces its betas' sections with one that covers everything since the last final version. The release text is the version's section.
- **Any section** can be reworded in the release pull request, in the maintainer's own informal voice, with an intro and highlights for releases with something new (AI assistants: the `release-notes` skill).

```markdown
## 1.4.0 · 2027-01-10

> [!WARNING]
> Breaking changes:
>
> - The integration needs Home Assistant 2027.1 or later

### 📱 App

#### ✨ New

- Ascending alarm volume

#### 🐛 Fixed

- The test button stays below the status card

---

## 1.3.0 · 2026-12-20
```
