# Documentation

How Avertly's docs are organized, written and kept true; how the site at avertly.rimuru.de shows them is in [Documentation site](site.md). The rules for keeping docs true bind people as much as AI assistants.

## Where docs live

All docs are plain Markdown in `docs/` that also reads on GitHub. `site/` holds only the site that shows them (Starlight): configuration, design, the home page and plugins. It reads the docs where they are, nothing is copied: `site/src/plugins/pages.mjs` maps `docs/user/` to `/docs/` and `docs/technical/` to `/technical/`, and `CONTRIBUTING.md`, which stays in the root where GitHub looks for it, to `/technical/contributing/` (`FILES`).

| Where               | Audience      | Content                                                                                                              |
| ------------------- | ------------- | -------------------------------------------------------------------------------------------------------------------- |
| `README.md`         | Everyone      | What Avertly is, installation, getting started                                                                       |
| `docs/user/`        | Users         | Setup, usage, automations, reference, help; English only                                                             |
| `docs/technical/`   | Developers    | How Avertly is built and why; its README is a page map                                                               |
| `CONTRIBUTING.md`   | Developers    | Getting started: setup, the everyday commands, testing on a device                                                   |
| `AGENTS.md`         | AI assistants | What to know before opening anything, with links here                                                                |
| `.agents/skills/`   | AI assistants | Step-by-step workflows: planning and building a feature, the docs check, release notes; `.claude/skills` links to it |
| `spec/openapi.yaml` | Developers    | API and message schemas, written first                                                                               |
| Code comments       | Developers    | Only what the code doesn't show itself                                                                               |

## Keeping docs true

Users act on what the docs say: a stale page silently sends them the wrong way, and with this many pages a mismatch can go unnoticed for a long time. Keeping all docs true is part of every change, never a follow-up.

- **Scope:** everything that describes the project: `docs/user/` (Reference, Help and the blueprint pages included), `docs/technical/`, `README.md`, `CONTRIBUTING.md`, `AGENTS.md`, the skills in `.agents/skills/`, the blueprints' own descriptions in `blueprints/`, UI texts and translations (the app's `strings.xml`, the integration's `translations/`), code comments, examples and screenshots.
- **Same commit:** docs change together with the code, decision or UI text they describe, never later. A renamed or removed name changes every page that mentions it.
- **Reference pages are complete lists:** a new, renamed or removed field, trigger, condition, event, entity, repair issue, error message or setting changes `docs/user/reference/` too, and every page that mentions it.
- **Names match the UI exactly:** checked against the app's strings, the integration's translations and Home Assistant's real UI in a throwaway instance (the `ha-screenshots` service in `dev/compose.yaml`), never from memory.
- **Examples work:** YAML is validated against a running Home Assistant (that throwaway instance) before it goes into a page; blueprints are covered by `tests/test_blueprints.py`.
- **Screenshots follow the UI:** when a shown screen changes, they are re-recorded with `dev/dev.py screenshots` ([Screenshots](#screenshots)).
- **The current state only:** removed behavior disappears from the docs completely; what changed between versions belongs in the changelog. A finished roadmap item is removed; what it built is described on the pages it changed.
- **Mismatches found on the way** are fixed in the same change, or reported to the maintainer at once, never left alone.
- **The structure follows the content, not the history:** new content goes where a reader looks for it, not appended where it is quickest. When a change leaves a page covering more than one topic, two pages covering the same one, or a section that no longer reads as a whole, it is split, merged or rewritten in the same change; when the folders or the [page map](../README.md) no longer match how the docs are used, they are reorganized.
- **Only when the change makes it necessary:** no restructuring for its own sake or by taste. Moving, renaming, merging or deleting pages or folders is proposed to the maintainer first, since links, the site's navigation and readers' bookmarks change; afterwards every link points to the new place (the site's build checks it) and the page map is updated.

Two checks catch what can be caught automatically:

- **`tests/test_docs.py`** fails when a reference page misses an action, field, trigger, condition, event, entity, repair issue or error message under its UI name and key, names one that no longer exists, or a link from code into the docs points to a missing page or heading. It can't tell whether a description is still right.
- **The site's build** fails on a link to a missing page or heading (starlight-links-validator).

## Writing any page

- **Title:** a page starts with its `# ` title, as on GitHub.
- **First sentence** says what the page covers. It becomes the page's description in search results, shared links and `llms.txt`. Where it only makes sense on the page, as in the reference pages, the page sets a `description` in its frontmatter instead; GitHub shows it as a small table above the page.
- **Links** are relative (`../start/installation.md`); the site turns them into its URLs, or links to the repository for files outside `docs/`.
- **Notes** use GitHub's alerts (`> [!NOTE]`, `[!TIP]`, `[!IMPORTANT]`, `[!WARNING]`, `[!CAUTION]`), which the site shows as its boxes. No Starlight-only syntax, which GitHub would show as text.
- **Menu paths** use `›` ([UI texts](conventions.md#ui-texts)).
- **Diagrams** are Mermaid blocks ([the site](site.md#look)).

## User docs

- **[Diátaxis](https://diataxis.fr/):** a page is one of a tutorial (Getting started), a how-to (Automations, Blueprints, Help), an explanation (How Avertly works) or reference, and doesn't mix them; how-tos link the explanation instead of repeating it.
- **Home Assistant's [style guide](https://contributors.home-assistant.io/writing/reference/style/),** since readers know it:
  - UI names in bold, exactly as shown, with paths (**Settings › Devices & services**); "select", not "click"; bold for UI names, and as a list lead when it names what the bullet is about (a safeguard, a step, a question to check), never for emphasis or for a sentence's first words.
  - A button that shows its name only on hover is named by its icon (the cog icon, the three-dot menu), with the hover text after it.
  - A path into Home Assistant starts with a [My link](https://my.home-assistant.io/) where one exists, so readers land on the page without searching.
  - Steps in order are a numbered list, the UI way first, YAML after it; two columns are a table whenever readers look something up by the first column, and a list only when an entry needs more than one paragraph, steps or points of its own.
- **YAML** where it helps: what only YAML can do stays open; YAML for what the UI already showed goes in a collapsed `<details>` with the summary "In YAML".
- **Facts** come from the code and its texts, not from memory.
- **Actions, not the siren:** alarms are triggered and ended with Avertly's actions, from automations, scripts and buttons, or in the app. The alarm type's siren is for compatibility with what works with sirens and is mentioned only in passing.

## Technical docs

- **One topic per page,** in folders by part: `system/` for behavior across app and integration, `integration/` and `app/` for each part, `development/` for tooling, `planning/` for what is not built yet. [The page map](../README.md) says which pages to read for a task.
- **Sections answer one question each,** in bullets with a bold lead and one fact each; a short **Why** line where a choice needs its reason. Flows get a diagram.
- **Each fact lives once:** other pages link to it. Integration pages link the user Reference instead of repeating its lists.
- **Checked against the code,** naming the class, constant or file a fact comes from where that helps finding it.
- **Current state only:** what changed between versions belongs in the changelog; plans belong in `planning/`.
- **Planned features** get a page of their own in `planning/features/<feature>.md` (or a folder with its images, `<feature>/README.md`) while designed: goal, the user's view, the design on both sides, rejected options, open questions and steps. It is deleted once built, when its content has moved into the pages above. Short ideas stay in `planning/ideas.md`.
- **Planning is unlisted on the site:** its pages are built but reachable only by link from the technical README ([Navigation](site.md#navigation)).

## Screenshots

- **Only where text alone is not enough,** as style guides agree ([Home Assistant](https://contributors.home-assistant.io/writing/reference/images/), [Cloudflare](https://developers.cloudflare.com/style-guide/documentation-content-strategy/component-attributes/screenshots), [Splunk](https://help.splunk.com/en/splunk-style-guide/images/best-practices-for-including-images)): to show what a result looks like (the alarm screen), a screen with many parts the text explains, or something hard to find. Not for routine steps a reader has open in front of them, not one per step, not as decoration; a page rarely needs more than one or two.
- **The text works without the image;** alt text starts with "Screenshot of" and says what matters on it.
- **Cropped** to the part that matters, default theme, no personal data, generated by script, never by hand.
- **Light and dark as a pair** where the screen differs, marked as on GitHub (`#gh-light-mode-only`, `#gh-dark-mode-only`), so each theme shows one (`remarkImages` in `site/src/plugins/markdown.mjs`). The alarm screen looks the same in both, so it is one image; the colors overview leaves the background around its devices transparent, so the page's own shows in either theme.
- **Framing:** a screenshot of one device screen (an image in portrait) gets the home page's device frame at a phone's size; one cut out of a larger page (`docs/user/screenshots/ha/`) gets a thin outline, so its background doesn't blend into the site's; composites keep the column's width.
- **Zoom:** every image opens full screen on a tap or click ([starlight-image-zoom](https://github.com/HiDeoo/starlight-image-zoom)), without captions, since the alt text is for screen readers. The plugin only adds it when nothing else replaces Starlight's `MarkdownContent`; ours does, for the search weights, so it renders the plugin's `ImageZoom` itself.
- **Recording:** `dev/dev.py screenshots` ([Dev commands](dev-commands.md#documentation)); check the diff before committing.

### App screenshots

- **Roborazzi:** `DocsScreenshots` renders screens in a JVM test, English, light and dark (the alarm screen once), without the development build's band, at a fixed time and with the alarm screen's motion frozen at one moment, so a new recording only differs where the screen did.
- **WebP:** `dev/dev.py screenshots app` turns Roborazzi's PNGs into WebP at quality 90: the alarm screen's gradients take about 750 KB as PNG and 65 KB as WebP, with no visible difference.
- **Committed** into `docs/user/screenshots/app/`, so building the site needs no Android; a normal test run renders them without saving.

### Home Assistant screenshots

- **Playwright** (`dev/ha_screenshots.py`), on the dev PC only ([CONTRIBUTING.md](../../../CONTRIBUTING.md#setup)).
- **A throwaway HA of its own** (compose service `ha-screenshots`, port 8124, config in `dev/ha-screenshots/`), so the dev instance stays as it is. It gets the demo setup of `ha-reset --demo` and the working copy of the integration, so the page shows the manifest's version and no commit. The container is removed afterwards.
- **How:** Playwright signs in, opens each page 800 pixels wide (HA folds its sidebar away), sets it up as the text describes (a menu opened, a field filled in) and crops it from one element to another, at twice the size for sharp text.
- **Committed** into `docs/user/screenshots/ha/`.
- **A new screen** is a function in `SCREENS`, under a file name that says what it shows (`alarm-type-menu`, not `integration`); locators go by role and visible name, as users see the page.
