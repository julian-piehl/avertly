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
├─ dev/                         # local dev env (HA test instance, Scalar, Prism)
├─ .gitea/workflows/           # CI
├─ AGENTS.md, CONTRIBUTING.md, README.md, LICENSE
└─ pyproject.toml, uv.lock, .editorconfig (hacs.json with the release pipeline)
```

Everything in the repository is written in English: code, comments, docs.

Development happens in VS Code on WSL2.

## Local environment

| Part        | Setup                                                                                                                                                                                                         |
| ----------- | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| Python      | uv; test dependencies in the `test` dependency group, locked in `uv.lock`. `uv sync`, then `uv run pytest`                                                                                                    |
| Java        | JDK 21 (Temurin) in WSL; needed by Gradle and the ktfmt hook                                                                                                                                                  |
| Android SDK | Command-line tools in WSL under `~/Android/Sdk` (`ANDROID_HOME`); Gradle installs platforms and build tools on demand; `sdk.dir` in git-ignored `android/local.properties` for tools that miss `ANDROID_HOME` |
| Android app | `cd android && ./gradlew assembleDebug testDebugUnitTest`                                                                                                                                                     |
| Devices     | Android Studio on Windows only for emulator, device connection and previews; the Windows SDK is not shared with WSL                                                                                           |
| Dev stack   | `docker compose -f dev/compose.yaml up -d`: HA at `:8123` with the integration mounted, Scalar at `:8080`, Prism mock at `:4010`                                                                              |

Builds run in WSL because the Windows SDK ships Windows binaries and Gradle over `\\wsl.localhost` is slow.

Android: AGP 9 with built-in Kotlin, versions in `android/gradle/libs.versions.toml`. Gradle wrapper files are generated and excluded from formatting.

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

## Distribution and CI

- Development and all CI run on a private Gitea instance with its own runner (act_runner, `ubuntu-latest`). `.gitea/workflows/ci.yaml` runs pre-commit, the Python tests, hassfest (HA's own validation of manifest, translations, services and icons, through `dev/dev.py hassfest`, which needs Docker on the runner) and Android lint, unit tests, debug and release build; JDK and SDK are installed per job. `dev/dev.py check` runs the same locally. Android lint fails on warnings too; intentional ones are suppressed in place with the reason.
- GitHub is only a public push mirror plus the place for releases. No CI runs on GitHub.
- The Gitea CI will create GitHub releases through the API, with the APK and the integration ZIP (phase 6).
- **One shared version** for app and integration. The HA Marketplace (formerly HACS) uses the tag of the newest release as version and counts all releases of a repository.
- Marketplace accepts only public GitHub repositories. `hacs.json` must be included in the release; installing from a ZIP asset is possible.
- Play Store comes later; at first the app is distributed as APK in the releases.
- Renovate is to keep dependencies up to date, configured so it does not flood the repo with PRs (not set up yet).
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

## Spec tooling

Scalar renders `spec/openapi.yaml`; Prism serves it as a mock server. Both start from the local environment in `dev/`.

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
