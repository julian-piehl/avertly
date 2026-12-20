# AGENTS.md

Instructions for AI coding assistants working on Avertly.

## Project

Avertly shows Home Assistant alarms as real full-screen alarms on Android. The repository holds:

- `custom_components/avertly/`: Home Assistant integration (Python, domain `avertly`)
- `android/`: Android app (Kotlin, Jetpack Compose, package `de.rimuru.avertly`; every build but the release is "Avertly Dev", `de.rimuru.avertly.dev`)
- `spec/`: OpenAPI spec, message schemas and shared test vectors
- `docs/technical/`: architecture and decisions, one topic per page in folders (`system/`, `integration/`, `app/`, `development/`, `planning/`); [docs/technical/README.md](docs/technical/README.md) says which pages to read for a task
- `docs/user/`: user docs; `site/`: the documentation site that shows `docs/` ([development/documentation.md](docs/technical/development/documentation.md))

**Read [docs/technical/principles.md](docs/technical/principles.md) first: the core principles are binding.** Current state and next steps: [docs/technical/planning/README.md](docs/technical/planning/README.md).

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
- **Docs are the source of truth** and must never fall behind: see [Documentation](#documentation) below. A finished roadmap item is removed; what it built is described on the pages it changed.
- **Dev-only code** goes in `android/app/src/dev`, never in the app: see [development/dev-app.md](docs/technical/development/dev-app.md#dev-tools) for how a dev tool is added.
- **Security.** Follow [docs/technical/security.md](docs/technical/security.md) for every change; it is binding. Never log or expose keys or tokens.

## Documentation

Users act on what the docs say: a stale page silently sends them the wrong way, and with this many pages a mismatch can go unnoticed for a long time. Keeping **all** documentation true is part of every change, never a follow-up:

- **Scope:** everything that describes the project: `docs/user/` (including Reference, Help and the blueprint pages), `docs/technical/`, `README.md`, `CONTRIBUTING.md`, this file, the blueprints' own descriptions in `blueprints/`, UI texts and translations (app `strings.xml`, integration `strings.json`/`translations/`), code comments, examples and screenshots.
- **Search, don't remember.** Before finishing a change, search the whole repository for every name it touches: YAML key, UI label, entity, translation key, setting, file, command (`git grep -n -i "<name>"`). Check every hit. If unsure whether a page is affected, open it and read it.
- **Same commit.** Docs change together with the code, decision or UI text they describe, never "later".
- **Reference pages are complete lists:** a new, renamed or removed field, trigger, condition, event, entity, repair issue, error message or setting changes `docs/user/reference/` too, and every page that mentions it. `tests/test_docs.py` fails when an action, field, trigger, condition, event, entity, repair issue or error message is missing there under its UI name and key, or a page names an action, trigger or event that no longer exists; it cannot tell whether a description is still right.
- **Names match the UI exactly:** check against the app's strings, the integration's translations and Home Assistant's real UI in a throwaway instance (the `ha-screenshots` service in `dev/compose.yaml`, see [development/documentation.md](docs/technical/development/documentation.md)), never from memory.
- **Examples work:** YAML is validated against a running Home Assistant (that throwaway instance) before it goes into a page; blueprints are covered by `tests/test_blueprints.py`.
- **Screenshots follow the UI:** when a shown screen changes, re-record them with `dev/dev.py screenshots`.
- **Docs describe the current state:** removed behavior disappears from them completely; what changed between versions belongs in the changelog, not in the docs.
- **Mismatches found on the way** are fixed in the same change, or reported to the maintainer at once, never left alone.
- **Say what was checked:** the summary of a change names the docs that were updated and those searched and found still true.

## Code style

- Formatting is enforced by pre-commit (Ruff, Prettier, Tombi, shfmt) and `.editorconfig`. Run `pre-commit run --all-files` before committing.
- UI texts say what happens, name the default of every optional field and explain how fields combine ([development/conventions.md](docs/technical/development/conventions.md#ui-texts)).
- Buttons that leave the app for another app or a web page show the arrow icon (`OpensElsewhere`); Android's permission and settings screens a fix opens do not ([app/screens.md](docs/technical/app/screens.md#buttons-and-confirmations)).
- Comments are short and only say what the code does not show. Doc comments say what the code does, not who calls it, and sit directly on what they describe ([development/conventions.md](docs/technical/development/conventions.md#code-comments)).
- Python targets the newest version officially supported by Home Assistant (`requires-python` in HA Core).

## Tests

- Follow [principles.md](docs/technical/principles.md#tests): critical parts completely, one behavior per test through the public interface, fakes over mocks, the lowest level that can prove it.
- Crypto on both sides is tested against `spec/fixtures/`.

## Commits

Conventional Commits with the fixed scopes in [development/conventions.md](docs/technical/development/conventions.md#commits), checked by a commit-msg hook. Never invent other scopes; docs use the type (`docs(app): …`).
