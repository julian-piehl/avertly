---
name: docs-check
description: Checks that all Avertly documentation matches a change before it is finished, by searching every name the change touches and checking reference pages, translations, screenshots, the docs tests and the site build. Use before finishing or committing any change to code, UI texts, actions, entities, settings or docs.
---

# Check the docs for a change

The rules are in [documentation.md](../../../docs/technical/development/documentation.md#keeping-docs-true); these steps make sure a change follows them.

1. **Collect the names** the change touches, from `git diff HEAD` and new files: YAML keys, actions, fields, triggers, conditions, events, entities, repair issues, error messages, UI labels, translation keys, settings, files, commands. For a renamed or removed name, keep the old one too.
2. **Search each name** with `git grep -n -i "<name>"` across the whole repository, and check every hit. If unsure whether a page is affected, open it.
3. **Reference pages:** every new, renamed or removed action, field, trigger, condition, event, entity, repair issue, error message or setting appears in `docs/user/reference/` under its UI name and key, and every other page that mentions it is updated.
4. **Translations:** the app's `strings.xml` in `values/`, `values-de/` and `values-pl/`; the integration's `translations/en.json`, `de.json`, `pl.json` (custom integrations have no `strings.json`). Same wording for the same thing ([UI texts](../../../docs/technical/development/conventions.md#ui-texts)).
5. **Names and examples against the real thing:** UI names from the strings and translations, Home Assistant's UI from a throwaway instance ([how](../../../docs/technical/development/documentation.md#home-assistant-screenshots)); YAML examples validated in that instance.
6. **Screenshots:** if a screen shown in the docs changed, re-record it with `dev/dev.py screenshots` (`app` or `ha`).
7. **Technical pages:** the pages [docs/technical/README.md](../../../docs/technical/README.md) lists for the area describe the new state, with no history; a finished roadmap item is removed.
8. **Structure:** read each changed page as a whole. If new content made it cover more than one topic, repeat another page, or read as pieces added over time, split, merge or rewrite it ([the rule](../../../docs/technical/development/documentation.md#keeping-docs-true)). Propose moving, renaming, merging or deleting pages or folders to the maintainer before doing it.
9. **Run:** `uv run pytest tests/test_docs.py`, `dev/dev.py docs build`, and `uv run pytest tests/test_blueprints.py` if a blueprint or what it uses changed.
10. **Report:** the docs updated, the docs searched and found still true, and anything not checked, with the reason.
