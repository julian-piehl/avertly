# AGENTS.md

Instructions for AI coding assistants working on Avertly.

## Project

Avertly shows Home Assistant alarms as real full-screen alarms on Android. The repository holds:

- `custom_components/avertly/`: Home Assistant integration (Python, domain `avertly`)
- `android/`: Android app (Kotlin, Jetpack Compose, package `de.rimuru.avertly`)
- `spec/`: OpenAPI spec, message schemas and shared test vectors
- `docs/technical/`: architecture and decisions; read [docs/technical/README.md](docs/technical/README.md) first

**Read [docs/technical/principles.md](docs/technical/principles.md) first: the core principles are binding.** Current state and next steps: [docs/technical/roadmap.md](docs/technical/roadmap.md).

## Commands

`dev/dev.py --help` lists all helpers (see [CONTRIBUTING.md](CONTRIBUTING.md)). Most used:

```sh
dev/dev.py check                 # everything CI runs: pre-commit, pytest, hassfest, Android lint, tests and builds
dev/dev.py up                    # HA test instance, Scalar, Prism
dev/dev.py install               # build, install and start the app
dev/dev.py push alarm            # encrypted test push straight to the app, without HA
```

Shells that skip `~/.bashrc` lack Java: prefix `PATH=~/.local/jdks/jdk-21*/bin:$PATH` for pre-commit (ktfmt). `pre-commit` skips untracked files; run `git add -N .` first.

## Working rules

- **Discuss before building.** Propose the approach and agree on it with the maintainer before larger or hard-to-reverse changes. Do not decide open questions alone.
- **Look things up.** Check current docs for Home Assistant, Android and libraries instead of relying on memory; APIs and rules change (e.g. HA device/subentry rules).
- **English only** in the repository: code, comments, docs, commit messages.
- **Stay consistent.** Reuse constants, prefixes and helpers instead of writing values out again.
- **Spec first.** Change `spec/openapi.yaml` before changing API code on either side.
- **Docs are the source of truth.** Update `docs/technical/` in the same commit as the decision or code it describes. Tick off roadmap items when done.
- **Security.** Follow [docs/technical/security.md](docs/technical/security.md) for every change; it is binding. Never log or expose keys or tokens.

## Code style

- Formatting is enforced by pre-commit (Ruff, Prettier, Tombi, shfmt) and `.editorconfig`. Run `pre-commit run --all-files` before committing.
- Comments are short and only say what the code does not show.
- Python targets the newest version officially supported by Home Assistant (`requires-python` in HA Core).

## Tests

- Follow [principles.md](docs/technical/principles.md#tests): critical parts completely, one behavior per test through the public interface, fakes over mocks, the lowest level that can prove it.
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
