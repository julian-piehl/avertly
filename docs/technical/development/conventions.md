# Conventions

The rules all code and texts follow: language, formatting, commits, code comments, UI texts and the logo. How docs are written is in [Documentation](documentation.md).

## Language

Everything in the repository is written in English: code, comments, docs and commit messages. The app and the integration are translated into German and Polish; the dev tools are not.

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

- Several scopes are allowed, comma-separated: `fix(app,integration): …`.
- `feat`, `fix`, `perf` and commits with a `Changelog:` trailer go into the [changelog](releases.md#changelog) by scope, so they must name every area they change: `android/` needs `app`, `custom_components/` `integration`, `spec/` `protocol`. A commit-msg hook (`dev/commit_changelog.py`) checks the staged files and the trailer's value; other types may leave the scope out. CI runs the commit-msg hooks again for every commit of a pull request (job `commits`), so a commit made without them can't reach the changelog.
- The trailer sets the changelog type where the commit type does not tell it: a last paragraph `Changelog: security` (or `changed`, `removed`, `deprecated`).
- Docs are a type, not a scope: `docs(app): …` or `docs: …`.

## Code comments

Short and to the point. Never explain what the code already shows.

- A doc comment says what its function or class does, not who calls it or when ("Called when the app starts", "for the debug screen", "on sign-out"): callers change, and the code may be used elsewhere. Rules for callers ("call before requesting a new one") are fine.
- A doc comment sits directly on what it describes. New code goes above a doc comment or below its declaration, never in between; two doc comments in a row mean one has lost its place.

## UI texts

Field names and descriptions in the integration's translations (actions, triggers, conditions, config and subentry forms) and in the app follow the same rules, in every language alike:

- **Say what happens, not what the field is.** "All devices of these people." rather than "The people to alarm." A description that needs knowledge of the code to understand is wrong.
- **Defaults are named.** HA's editor shows no default of an optional field, so its description ends with what applies when it is not set: "Not set: …" / "Ohne: …". A default that depends on the alarm type is spelled out ("Not set: the alarm type's, without alarm type emergency.").
- **Fixed choices pre-select one.** A select field declares a `default:` in `triggers.yaml` or `conditions.yaml`, so ticking it never shows an empty radio list; `services.yaml` has none, as a default there would override the alarm type ([why](../integration/automations.md)). Booleans get none: HA's editor then drops the field's checkbox and shows the default as if set, without saving it. A boolean that only makes sense as "yes" (all people, all alarms) uses the `constant` selector with an empty label instead (without one the editor writes out "true"), so ticking it is the whole choice; one with two meaningful values (may anyone end it) stays a toggle without default. A filter whose "all" must include values added later (statuses, reasons) stays unset by default instead, so saving does not freeze today's list.
- **Combinations are explained where they meet.** When fields act together (all people, people, devices), the section's description says how, and combinations that would be ambiguous are refused with an error naming the choice, never silently resolved.
- **Same wording for the same thing** across forms, actions, triggers and the app; change one, change all.
- **Address the user informally** (German "du", Polish "ty"), as HA's own translations do, and keep sentences free of the reader's gender (Polish: "if they were changed" rather than "if you changed them").
- **Menu paths use `›`:** "Settings › Devices & services", "Avertly › Configure › Sounds", in texts and docs alike. `→` is for flow and mapping ("integration → app", "wait → call"), never for where to find something.

## Logo

A siren in a house, in the emergency red and white `#C62828`: an alarm at home, recognizable in the app drawer, in the status bar and in HA. `dev/logo.py` builds every variant from one geometry on a 48×48 grid, so they never drift apart; change the logo there and run it again, never edit its outputs. In two colors the siren is white, not cut out, so it looks the same on light and dark backgrounds, as HA's own logo keeps its white symbol; one-color uses (status bar, themed icons, favicon) keep it cut out. It has two cuts: `full` with a highlight on the dome, and `small` for 16 to 24 px, without the highlight, which would blur there, and with thicker rays.

| File                                                      | Use                                                                             |
| --------------------------------------------------------- | ------------------------------------------------------------------------------- |
| `docs/logo/logo.svg`                                      | red house with white siren on transparent, trimmed: docs, website               |
| `docs/logo/logo-small.svg`                                | the small cut in one color, siren cut out, e.g. for a favicon                   |
| `docs/logo/icon.svg`                                      | the app icon: white logo on a red rounded tile                                  |
| `site/public/favicon.svg`                                 | the documentation site's favicon, the app icon                                  |
| `android/…/drawable/ic_launcher_foreground.xml`           | adaptive icon foreground on the red background, and its themed layer            |
| `android/…/drawable/ic_notification.xml`                  | status bar icon of the app's own notifications (the small cut)                  |
| `custom_components/avertly/brand/icon.png`, `icon@2x.png` | HA's brand icon, see [../integration/README.md](../integration/README.md#brand) |

**Themed icons** (Android 13+): when the user turns them on, the launcher ignores the red background and draws only the icon's monochrome layer, tinted in colors taken from the wallpaper, like every other themed icon. Avertly's monochrome layer is the same foreground, so the house with the cut-out siren stays.

Alarm notifications keep the alarm's own icon ([notifications](../app/alarming.md#notifications)), so the status bar shows what happened; the logo marks the app's other notifications.
