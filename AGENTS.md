# AGENTS.md

Instructions for AI coding assistants working on Avertly.

## Project

Avertly shows Home Assistant alarms as real full-screen alarms on Android. The repository holds:

- `custom_components/avertly/`: Home Assistant integration (Python, domain `avertly`)
- `android/`: Android app (Kotlin, Jetpack Compose, package `de.rimuru.avertly`)
- `spec/`: OpenAPI spec, message schemas and shared test vectors
- `docs/technical/`: architecture and decisions; read [docs/technical/README.md](docs/technical/README.md) first

Current state and next steps: [docs/technical/roadmap.md](docs/technical/roadmap.md).

## Commands

```sh
uv sync && uv run pytest                                   # integration tests
cd android && ./gradlew assembleDebug testDebugUnitTest    # app build and unit tests
docker compose -f dev/compose.yaml up -d                   # HA test instance, Scalar, Prism
pre-commit run --all-files                                 # formatting (needs Java for ktfmt)
```

## Working rules

- **Discuss before building.** Propose the approach and agree on it with the maintainer before larger or hard-to-reverse changes. Do not decide open questions alone.
- **Look things up.** Check current docs for Home Assistant, Android and libraries instead of relying on memory; APIs and rules change (e.g. HA device/subentry rules).
- **English only** in the repository: code, comments, docs, commit messages.
- **Stay consistent.** Reuse constants, prefixes and helpers instead of writing values out again.
- **Spec first.** Change `spec/openapi.yaml` before changing API code on either side.
- **Docs are the source of truth.** Update `docs/technical/` in the same commit as the decision or code it describes. Tick off roadmap items when done.
- **Security.** Never log or expose keys or tokens; diagnostics redact them. Keys travel only over the authenticated API (prototype exception: manual paste).

## Code style

- Formatting is enforced by pre-commit (Ruff, Prettier, Tombi, shfmt) and `.editorconfig`. Run `pre-commit run --all-files` before committing.
- Comments are short and only say what the code does not show.
- Python targets the newest version officially supported by Home Assistant (`requires-python` in HA Core).

## Tests

- Cover critical parts (crypto, protocol, alarm delivery) completely; no fixed coverage percentage.
- Do not test the same behavior twice; tests must not slow development down.
- Crypto on both sides is tested against `spec/fixtures/`.

## Commits

Conventional Commits, checked by a commit-msg hook. Allowed scopes only:

| Scope         | Covers                                 |
| ------------- | -------------------------------------- |
| `app`         | Android app                            |
| `integration` | HA integration                         |
| `protocol`    | `spec/`                                |
| `ci`          | Workflows, releases                    |
| `deps`        | Dependencies                           |
| `dev`         | Local environment, tooling, formatting |

- Never invent other scopes. A commit touching everything has no scope; several scopes are comma-separated.
- Docs use the type: `docs(app): …` or `docs: …`.
