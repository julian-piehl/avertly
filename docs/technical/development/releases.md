# Releases and versions

How app and integration stay compatible across versions, and how a version is released.

## One version

App and integration share one version number and are released together ([development.md](#distribution-and-ci)). Users still update them separately: the integration through the HA Marketplace, the app by installing the APK of the release. So for a while every combination happens: a new integration with an old app, and a new app with an old integration.

## Compatible in both directions

An app works with an older and with a newer integration, and an integration with an older and with a newer app. That is binding ([../principles.md](../principles.md)); breaking it is the exception below, never a shortcut.

- **The protocol only grows.** New fields are optional; nothing is renamed, removed or given a new meaning. A field that is no longer needed keeps being sent while supported versions still read it.
- **Unknown fields and message types are ignored** on both sides ([../system/protocol.md](../system/protocol.md#messages)).
- **Unknown values are tolerated, not only unknown fields.** A value from a newer version, e.g. a new level, must not fail the whole message, or an alarm could get lost. Every field with a fixed set of values says in [openapi.yaml](../../../spec/openapi.yaml) how a reader treats one it does not know; a new field of this kind needs that too.
- **New behavior works without the other side.** The integration knows each device's app version (registration and self-test) and sends something new only to apps that understand it; the app treats whatever the integration does not send as not available.
- **Tests:** each tolerated value has a test on the reading side. From version 1.0 on, the protocol examples are kept in `spec/fixtures/compat/<version>/` whenever a release changed them ([Releases](#releases)), and both sides must still read them (`tests/test_compat.py`, `ProtocolExamplesTest`); that proves a new side reads an old one. The other direction, an old app reading new messages, cannot be tested without the old code: it rests on the rules above.

## How the app learns of versions

The app is rarely opened, so it learns of versions in the background: HA answers the [daily self-test report](../system/reliability.md#self-test) with its integration version and the oldest app version it works with (`min_app_version`), plus HA's own version (`ha_version`, only for the [bug report](../system/bug-reports.md#in-the-app)); the installation answer the app fetches when opened carries the same. The app compares them with its own version and its oldest supported integration version (`MIN_INTEGRATION_VERSION`) and remembers the result:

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
- Alarms are still sent and received as far as possible. A version check never blocks or delays ringing ([../principles.md](../principles.md): never wait before ringing).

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
- **Changelog:** breaking changes first, then per area the types of Keep a Changelog ([development.md](#changelog)). A beta gets its own section; the final version replaces its betas' sections with one that covers everything since the last final version. The release text is the version's section.
- **Assets:** `avertly-<version>.apk`, `avertly.zip` with the integration's files at its top level (the Marketplace installs it through `zip_release` in `hacs.json`).
- **Dev versions:** every build but a release signed with the release key names its commit: `1.1.0+dev.a1b2c3d`, with `.dirty` for uncommitted changes where the version stays within the protocol's 32 characters. The app's Gradle build appends it; the dev HA runs a copy of the integration whose manifest carries it (`dev/dev.py up`, `restart`). Comparisons ignore everything after `+`.
- **Signing key:** a keystore kept outside the repository and backed up; CI gets it as a secret only in the release job. Losing it means users must uninstall to update. The SHA-256 of its certificate is in the README, to check an APK, and in `release.yaml`, which refuses to publish an APK signed otherwise. Signed with scheme v2 (v1 is only needed below Android 7, the app needs 8); a later key change, e.g. to post-quantum, uses v3 key rotation, signed by this key. The certificate: RSA 4096, valid 50 years (Play wants a validity past 2033), `CN=Avertly, OU=Android app, O=rimuru.de, C=DE`.

## Distribution and CI

- Development and all CI run on a private Gitea instance with its own runner (act_runner, `ubuntu-latest`). Three check workflows in `.gitea/workflows/`, on pull requests only (merged by fast-forward, so `main` gets the commits already checked), each only when its part changed, and by hand on any branch regardless of paths; a new commit cancels the run of the one before: `lint.yaml` runs pre-commit on every pull request; `integration.yaml` the Python tests and hassfest (HA's own validation of manifest, translations, services and icons, through `dev/dev.py hassfest`, which needs Docker on the runner) when the integration, its tests, the spec or the Python setup changed; `site.yaml` builds the documentation site when `site/` or `docs/` changed (the build fails on broken links and diagrams that lost a text; Node from `site/.nvmrc`); `android.yaml` is a check, not a build, to spare the runner: Android lint and unit tests when `android/` or `spec/` changed, with one worker and tight JVM limits (about 3.3 GB at most). APKs are built by the release pipeline, the release build with R8 included; `dev/dev.py check` builds both locally. JDK and SDK are installed per job. Android lint fails on warnings too; intentional ones are suppressed in place with the reason. Branch protection on `main` allows changes only through pull requests that are up to date with `main` and requires the jobs `lint`, `pytest`, `hassfest`, `android` and `site`; a workflow that did not run because of its paths reports them as skipped (Gitea 1.27+), which does not block the merge.
- GitHub is the public copy plus the place for releases. It only changes with a release: the release workflow pushes `main` up to the release and its tag there ([versioning.md](#releases)); there is no push mirror, so other branches and work in progress stay on Gitea. No CI runs on GitHub.
- `release.yaml` runs on pushes to `main` and only continues for a version without a GitHub release (asked with `GH_RELEASE_TOKEN`, so a private test repository works too; any answer but found or not found stops it); it is safe to run again by hand, done steps are skipped. It needs the repository variable `PUBLIC_REPO` (`julian-piehl/avertly`; Gitea refuses names starting with `GITHUB_` or `GITEA_`) and the secrets `ANDROID_KEYSTORE` (base64), `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD` and `GH_RELEASE_TOKEN` (fine-grained, "Contents: read and write" on the GitHub repository only). It uses `gt` from the runner image and installs `gh` in a pinned version, checked against the release's checksums.
- `upstream.yaml` runs weekly and checks what may change without a change here: hassfest against HA's newest development state, and `dev/upstream.py` with one function per check. A failed run opens a Gitea issue assigned to `peace`, or comments on the open one, so every failure notifies.
- **One shared version** for app and integration. The HA Marketplace (formerly HACS) uses the tag of the newest release as version and counts all releases of a repository.
- Marketplace accepts only public GitHub repositories. `hacs.json` in the repository root sets name and minimum HA version; with `zip_release` the Marketplace installs a ZIP asset of the release instead of downloading the whole repository.
- Play Store comes later; at first the app is distributed as APK in the releases.
- **Renovate** (`renovate.json`) keeps dependencies up to date without flooding the repo: on Monday mornings, minor and patch updates grouped into one PR per area (Android, integration, CI and tools, dev stack, site: its npm packages and the Node version in `site/.nvmrc`), plus the lock files (uv, npm); major updates only once ticked in its Dependency Dashboard issue; releases only once they are 3 days old. It also updates the actions' commit hashes with their version comments, the pre-commit hooks, pre-commit itself in CI and ktfmt. The self-hosted instance needs `allowedUnsafeExecutions: ["gradleWrapper"]`, Java 21 and the Android SDK, so it can update the Gradle wrapper and the dependency checksums itself, and a `GITHUB_COM_TOKEN` against GitHub's rate limits.
- **Dependency verification:** after adding or updating an Android dependency or plugin, the checksums are written anew for every task CI and `dev.py` run, then checked in the diff. `--refresh-dependencies` makes Gradle read all metadata from the repositories, as CI does with its empty cache; from the local cache it skips metadata files CI reads, which then lack checksums. The tasks catch what is only resolved while they run: `./gradlew --write-verification-metadata sha256 --refresh-dependencies assembleDebug assembleRelease -Pavertly.debugSigned testDebugUnitTest lintDebug assembleDebugAndroidTest deviceTestTools`.
- Outside contributions are not planned for now.

## Changelog

`CHANGELOG.md`, written by git-cliff (`cliff.toml`) when a release is prepared ([versioning.md](#releases)); release-please only works with GitHub pull requests, ours live on Gitea. Users read it, so it lists what they notice. Other HA projects differ (HA Core lists every pull request and puts backward-incompatible changes first, HACS and the Frigate integration group by type, WebRTC by component, Bubble Card writes its notes by hand); ours follows the types of [Keep a Changelog](https://keepachangelog.com/) with the area as the level above:

- Per version, apart by a rule: its breaking changes first in a warning box, then per area (📱 App, 🏠 Integration, 🔌 Protocol, 📦 Other) the types ✨ New, 🔧 Changed, ⏳ Deprecated, 🗑️ Removed, 🐛 Fixed and 🔒 Security. Empty headings are left out.
- Listed are `feat` (New), `fix` (Fixed) and `perf` (Changed), and any commit with a `Changelog:` trailer, whose value sets the type with Keep a Changelog's names: `Changelog: security`, `changed`, `removed`, `deprecated`, `added` or `fixed`. Breaking changes (`!` or `BREAKING CHANGE:`) are always listed.
- A commit with several area scopes is listed under each; one without an area scope under Other if it has no scope or a trailer (e.g. a dependency update marked `Changelog: security`). `ci`, `deps` and `dev` commits without a trailer are left out.
- The first release gets a short summary instead of the development history; any section can be reworded in the release pull request.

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

### 🏠 Integration

#### 🔒 Security

- Pairing codes are compared in constant time

---

## 1.3.0 · 2026-12-20
```
