# Development

## Repository layout

```text
avertly/
├─ android/                     # Android app (Gradle)
├─ custom_components/avertly/   # HA integration
├─ spec/
│  ├─ openapi.yaml              # API + message schemas
│  └─ fixtures/                 # shared test vectors (crypto, messages)
├─ tests/                       # integration tests (pytest)
├─ docs/                        # user docs (planned, phase 6)
│  └─ technical/                # architecture, protocol, decisions
├─ dev/                         # local dev env (HA test instance, Scalar, Prism), generators
├─ .gitea/workflows/           # CI
├─ AGENTS.md, CONTRIBUTING.md, README.md, LICENSE
└─ pyproject.toml, uv.lock, .editorconfig hacs.json
```

Everything in the repository is written in English: code, comments, docs.

## Build

Setup and everyday commands are in [CONTRIBUTING.md](../../CONTRIBUTING.md).

- Python dependencies are managed with uv; test dependencies are in the `test` dependency group, locked in `uv.lock`.
- Android uses AGP 9 with built-in Kotlin; versions live in `android/gradle/libs.versions.toml`. Gradle wrapper files are generated and excluded from formatting.
- Updates are deliberate `chore(deps)` commits (the wrapper through `./gradlew wrapper` with Gradle's published checksum). Lint treats warnings as errors, so its checks for newer versions are off: a release upstream never breaks a build.
- Incremental KSP is off (`ksp.incremental=false`): it failed now and then with "Number of loaded files in snapshots differs", and Hilt is fast enough without.
- Builds run in WSL, not on Windows: the Windows SDK ships Windows binaries, and Gradle over `\\wsl.localhost` is slow. Android Studio on Windows is only used for the emulator, device connection and Compose previews.

## Licenses of bundled libraries

The app's licenses page is generated at build time by AboutLibraries from the Gradle dependencies, in offline mode: builds need no network and come out the same every time. License texts therefore come from the repository, not from the plugin's download:

- `android/app/config/licenses/` holds one JSON file per license, named after its SPDX ID in lower case, with `hash` (the SPDX ID), `name`, `url` and `content`. The content has one paragraph per line, so it flows on a phone.
- `android/app/config/libraries/` holds entries for what is bundled without a Gradle dependency (the Material Symbols icons).
- `LicenseTextsTest` fails when a library has no license or a license has no text, e.g. after a dependency with a new license came in.

To add a license, take its text verbatim from SPDX (`https://raw.githubusercontent.com/spdx/license-list-data/main/text/<SPDX-ID>.txt`, already one paragraph per line) and add it as `content` of a new file in `config/licenses/`, with the SPDX ID as `hash`. A license whose text carries the author's copyright (BSD, MIT) is taken from the library's own license file instead, with only its line breaks joined, because SPDX has a template there. Then rebuild and run the test.

## Formatting

pre-commit hooks plus format-on-save in VS Code (recommended extensions in `.vscode/extensions.json`). Kotlin is the exception: the Kotlin by JetBrains extension (language server, imports `android/` via `intellij.projects`) formats differently than ktfmt, so format-on-save is off for Kotlin.

| Files                | Tool                               | Key settings                                                                                                                          |
| -------------------- | ---------------------------------- | ------------------------------------------------------------------------------------------------------------------------------------- |
| Python               | Ruff (`ruff-check`, `ruff-format`) | line length 120; `target-version` = newest Python officially supported by HA (currently 3.14); rules E, W, F, I, UP, B, SIM, ISC, RUF |
| YAML, Markdown, JSON | Prettier                           | `printWidth: 120`, `proseWrap: preserve`                                                                                              |
| TOML                 | Tombi                              | only explicitly listed schemas, no Schemastore catalog                                                                                |
| Shell                | shfmt                              | reads `.editorconfig`                                                                                                                 |
| Kotlin               | ktfmt (`--kotlinlang-style`)       | fixed style, no configuration; pinned version and jar checksum in `.pre-commit-config.yaml`; needs Java                               |
| All                  | `.editorconfig`                    | UTF-8, LF (CRLF for `.bat`), indent 2; Python, Kotlin, Gradle and XML 4; Markdown keeps trailing whitespace                           |

`gradle/libs.versions.toml` has no schema; that is fine.

## Commits

Conventional Commits with a fixed list of scopes, enforced by `conventional-pre-commit` (`--scopes`, without `--force-scope`).

| Scope         | Covers                                 |
| ------------- | -------------------------------------- |
| `app`         | Android app                            |
| `integration` | HA integration                         |
| `protocol`    | `spec/`: API, messages, test vectors   |
| `ci`          | Workflows, releases                    |
| `deps`        | Dependencies (Renovate)                |
| `dev`         | Local environment, tooling, formatting |

- A commit that touches everything gets no scope.
- Several scopes are allowed, comma-separated: `fix(app,integration): …`.
- Docs are a type, not a scope: `docs(app): …` or `docs: …`.

## Code comments

Short and to the point. Never explain what the code already shows.

- A doc comment says what its function or class does, not who calls it or when ("Called when the app starts", "for the debug screen", "on sign-out"): callers change, and the code may be used elsewhere. Rules for callers ("call before requesting a new one") are fine.
- A doc comment sits directly on what it describes. New code goes above a doc comment or below its declaration, never in between; two doc comments in a row mean one has lost its place.

## UI texts

Field names and descriptions in the integration's translations (actions, triggers, conditions, config and subentry forms) and in the app follow the same rules, in English and German alike:

- **Say what happens, not what the field is.** "All phones of these people." rather than "The people to alarm." A description that needs knowledge of the code to understand is wrong.
- **Defaults are named.** HA's editor shows no default of an optional field, so its description ends with what applies when it is not set: "Not set: …" / "Ohne: …". A default that depends on the alarm type is spelled out ("Not set: the alarm type's, without alarm type emergency.").
- **Fixed choices pre-select one.** A select field declares a `default:` in `services.yaml`, `triggers.yaml` or `conditions.yaml`, so ticking it never shows an empty radio list. Booleans get none: HA's editor then drops the field's checkbox and shows the default as if set, without saving it. A boolean that only makes sense as "yes" (all people, all alarms) uses the `constant` selector with an empty label instead (without one the editor writes out "true"), so ticking it is the whole choice; one with two meaningful values (may anyone end it) stays a toggle without default. A filter whose "all" must include values added later (statuses, reasons) stays unset by default instead, so saving does not freeze today's list.
- **Combinations are explained where they meet.** When fields act together (all people, people, phones), the section's description says how, and combinations that would be ambiguous are refused with an error naming the choice, never silently resolved.
- **Same wording for the same thing** across forms, actions, triggers and the app; change one, change all.
- **Menu paths use `›`:** "Settings › Devices & services", "Avertly › Configure › Sounds", in texts and docs alike. `→` is for flow and mapping ("integration → app", "wait → call"), never for where to find something.

## Distribution and CI

- Development and all CI run on a private Gitea instance with its own runner (act_runner, `ubuntu-latest`). Three workflows in `.gitea/workflows/`, on pull requests only (merged by fast-forward, so `main` gets the commits already checked), each only when its part changed, and by hand on any branch regardless of paths; a new commit cancels the run of the one before: `lint.yaml` runs pre-commit on every pull request; `integration.yaml` the Python tests and hassfest (HA's own validation of manifest, translations, services and icons, through `dev/dev.py hassfest`, which needs Docker on the runner) when the integration, its tests, the spec or the Python setup changed; `android.yaml` is a check, not a build, to spare the runner: Android lint and unit tests when `android/` or `spec/` changed, with one worker and tight JVM limits (about 3.3 GB at most). APKs are built by the release pipeline, the release build with R8 included; `dev/dev.py check` builds both locally. JDK and SDK are installed per job. Android lint fails on warnings too; intentional ones are suppressed in place with the reason. Branch protection on `main` allows changes only through pull requests that are up to date with `main` and requires the jobs `lint`, `pytest`, `hassfest` and `android`; a workflow that did not run because of its paths reports them as skipped (Gitea 1.27+), which does not block the merge.
- GitHub is only a public push mirror plus the place for releases. No CI runs on GitHub.
- The Gitea CI will create GitHub releases through the API, with the APK and the integration ZIP (phase 6).
- **One shared version** for app and integration. The HA Marketplace (formerly HACS) uses the tag of the newest release as version and counts all releases of a repository.
- Marketplace accepts only public GitHub repositories. `hacs.json` in the repository root sets name and minimum HA version; with `zip_release` the Marketplace installs a ZIP asset of the release instead of downloading the whole repository.
- Play Store comes later; at first the app is distributed as APK in the releases.
- **Renovate** (`renovate.json`) keeps dependencies up to date without flooding the repo: on Monday mornings, minor and patch updates grouped into one PR per area (Android, integration, CI and tools, dev stack), plus the uv lock file; major updates only once ticked in its Dependency Dashboard issue; releases only once they are 3 days old. It also updates the actions' commit hashes with their version comments, the pre-commit hooks, pre-commit itself in CI and ktfmt. The self-hosted instance needs `allowedUnsafeExecutions: ["gradleWrapper"]`, Java 21 and the Android SDK, so it can update the Gradle wrapper and the dependency checksums itself, and a `GITHUB_COM_TOKEN` against GitHub's rate limits.
- **Dependency verification:** after adding or updating an Android dependency or plugin, the checksums are written anew for every task CI and `dev.py` run, then checked in the diff. `--refresh-dependencies` makes Gradle read all metadata from the repositories, as CI does with its empty cache; from the local cache it skips metadata files CI reads, which then lack checksums. The tasks catch what is only resolved while they run: `./gradlew --write-verification-metadata sha256 --refresh-dependencies assembleDebug assembleRelease -Pavertly.debugSigned testDebugUnitTest lintDebug assembleDebugAndroidTest deviceTestTools`.
- Outside contributions are not planned for now.

## Changelog

Generated by git-cliff from commit scopes, grouped by area (release-please works through GitHub PRs, while our PRs live on Gitea):

```markdown
## 1.4.0

### App

- feat: ascending alarm volume

### Integration

No changes.

### Protocol

- feat: optional "update" message (protocol v2, backward compatible)

### Other

- docs: setup guide for Samsung battery settings
```

## Documentation map

| Where               | Audience      | Content                                   |
| ------------------- | ------------- | ----------------------------------------- |
| Code comments       | Developers    | Only what the code does not show itself   |
| `README.md`         | Everyone      | What it is, installation, getting started |
| `AGENTS.md`         | AI assistants | Layout, rules, commands                   |
| `CONTRIBUTING.md`   | Developers    | Way of working, if needed                 |
| `docs/`             | Users         | Setup and usage                           |
| `docs/technical/`   | Developers    | Architecture, protocol, decisions         |
| `spec/openapi.yaml` | Developers    | API and message schemas, written first    |
