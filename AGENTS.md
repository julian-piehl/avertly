# AGENTS.md

Avertly shows Home Assistant alarms as real full-screen alarms on Android: a Home Assistant integration (`custom_components/avertly/`), an Android app (`android/`), the API spec they share (`spec/`) and the docs (`docs/`, shown by the site in `site/`). This file is short on purpose: the rules live in the docs, and it links them.

**Before anything else, read [principles.md](docs/technical/principles.md) and [security.md](docs/technical/security.md): both are binding.** Before changing an area, read the pages [docs/technical/README.md](docs/technical/README.md) lists for it. Current state and next steps: [planning/README.md](docs/technical/planning/README.md). Workflows for planning and building a feature, the docs check and release notes are skills in `.agents/skills/` (also `.claude/skills`); if your tool does not load skills, read their `SKILL.md` when the task matches.

## Commands

Run from the repository root unless noted. `dev/dev.py --help` lists all helpers; [Dev commands](docs/technical/development/dev-commands.md) explains them by task.

```sh
uv run pytest tests/test_alarms.py::test_recipients         # one integration test; without a path all of them
uv run pytest tests/test_docs.py                            # reference pages and links from code into the docs
cd android && ./gradlew :app:testDebugUnitTest --tests '*AddressPolicyTest'   # one app test class
dev/dev.py docs build                                       # the site's build, fails on broken links
dev/dev.py check                                            # everything CI runs (several minutes)
```

## Gotchas

- **No `java` found** (shells that skip `~/.bashrc`): prefix `PATH=$(echo ~/.local/jdks/jdk-21*/bin):$PATH` for Gradle and pre-commit (ktfmt).
- **pre-commit skips files unknown to git:** run `git add -N .` before `pre-commit run --all-files`.
- **Commands that use a device** (`install`, `push`, `logs`, `doze`, `check --device` and others in Dev commands) act on the default device, which may be the maintainer's own phone. Pass `-d emulator` to use the emulator; ask before running them on any other device.
- **Two app packages:** every build but the release is "Avertly Dev", `de.rimuru.avertly.dev`; the release is `de.rimuru.avertly`.

## Working rules

- **Discuss before building.** Propose the approach and agree on it with the maintainer before larger or hard-to-reverse changes. Do not decide open questions alone.
- **Look things up.** Check current docs for Home Assistant, Android and libraries instead of relying on memory; their APIs and rules change.
- **Spec first.** Change `spec/openapi.yaml` before changing API code on either side.
- **Stay consistent.** Reuse constants, prefixes and helpers instead of writing values out again.
- **Dev-only code** goes in `android/app/src/dev`, never in the app ([dev tools](docs/technical/development/dev-app.md#dev-tools)).
- **Never log or expose keys or tokens** ([logging](docs/technical/security.md#logging)).
- **Follow the conventions** for language (English only), formatting, code comments and UI texts ([conventions.md](docs/technical/development/conventions.md)), and for buttons ([screens.md](docs/technical/app/screens.md#buttons-and-confirmations)).
- **Tests** follow [principles.md](docs/technical/principles.md#tests); crypto on both sides is tested against `spec/fixtures/`.
- **Commits:** Conventional Commits with only the scopes in [conventions.md](docs/technical/development/conventions.md#commits), checked by a commit-msg hook. Docs use the type: `docs(app): …`.

## Documentation

Docs are the source of truth. Every change keeps **all** of them true, by the binding rules in [documentation.md](docs/technical/development/documentation.md#keeping-docs-true). To make sure of it:

1. **Search, don't remember:** for every name the change touches (YAML key, UI label, entity, translation key, setting, file, command), run `git grep -n -i "<name>"` and check every hit. If unsure whether a page is affected, open it.
2. **Check against the real thing:** UI names against the app's strings, the integration's translations and a throwaway Home Assistant (the `ha-screenshots` service, [how](docs/technical/development/documentation.md#home-assistant-screenshots)); YAML examples in that instance before they go into a page.
3. **Keep the structure fitting:** put new content where readers look for it, and split, merge or rewrite pages the change has outgrown, but only then, never as a refactor of its own; propose moving, renaming or deleting pages or folders first.
4. **Say what was checked:** your summary names the docs you updated and those you searched and found still true.
