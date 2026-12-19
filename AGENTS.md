# AGENTS.md

Instructions for AI coding assistants working on Avertly.

## Project

Avertly shows Home Assistant alarms as real full-screen alarms on Android. The repository holds:

- `custom_components/avertly/`: Home Assistant integration (Python, domain `avertly`)
- `android/`: Android app (Kotlin, Jetpack Compose, package `de.rimuru.avertly`; every build but the release is "Avertly Dev", `de.rimuru.avertly.dev`)
- `spec/`: OpenAPI spec, message schemas and shared test vectors
- `docs/technical/`: architecture and decisions; read [docs/technical/README.md](docs/technical/README.md) first
- `docs/user/`: user docs; `site/`: the documentation site that shows `docs/` ([development.md](docs/technical/development.md#documentation-site))

**Read [docs/technical/principles.md](docs/technical/principles.md) first: the core principles are binding.** Current state and next steps: [docs/technical/roadmap.md](docs/technical/roadmap.md).

## Commands

`dev/dev.py --help` lists all helpers (see [CONTRIBUTING.md](CONTRIBUTING.md)). Most used:

```sh
dev/dev.py check                 # everything CI runs: pre-commit, pytest, hassfest, the site's build, Android lint, tests and builds
dev/dev.py docs                  # documentation site with live reload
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
- **Dev-only code** goes in `android/app/src/dev`, never in the app: see [development.md](docs/technical/development.md#dev-tools) for how a dev tool is added.
- **Security.** Follow [docs/technical/security.md](docs/technical/security.md) for every change; it is binding. Never log or expose keys or tokens.

## Code style

- Formatting is enforced by pre-commit (Ruff, Prettier, Tombi, shfmt) and `.editorconfig`. Run `pre-commit run --all-files` before committing.
- UI texts say what happens, name the default of every optional field and explain how fields combine ([development.md](docs/technical/development.md#ui-texts)).
- Buttons that leave the app for another app or a web page show the arrow icon (`OpensElsewhere`); Android's permission and settings screens a fix opens do not ([android-app.md](docs/technical/android-app.md)).
- Comments are short and only say what the code does not show. Doc comments say what the code does, not who calls it, and sit directly on what they describe ([development.md](docs/technical/development.md#code-comments)).
- Python targets the newest version officially supported by Home Assistant (`requires-python` in HA Core).

## Tests

- Follow [principles.md](docs/technical/principles.md#tests): critical parts completely, one behavior per test through the public interface, fakes over mocks, the lowest level that can prove it.
- Crypto on both sides is tested against `spec/fixtures/`.

## Commits

Conventional Commits with the fixed scopes in [development.md](docs/technical/development.md#commits), checked by a commit-msg hook. Never invent other scopes; docs use the type (`docs(app): …`).
