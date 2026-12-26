# Documentation

How Avertly's docs are organized, written and kept true, and how the site at avertly.rimuru.de shows them. The rules for keeping docs true bind people as much as AI assistants.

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

- **Scope:** everything that describes the project: `docs/user/` (Reference, Help and the blueprint pages included), `docs/technical/`, `README.md`, `CONTRIBUTING.md`, `AGENTS.md`, the skills in `.agents/skills/`, the blueprints' own descriptions in `blueprints/`, UI texts and translations (the app's `strings.xml`, the integration's `strings.json` and `translations/`), code comments, examples and screenshots.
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
- **Diagrams** are Mermaid blocks ([the site](#the-site)).

## User docs

- **[Diátaxis](https://diataxis.fr/):** a page is one of a tutorial (Getting started), a how-to (Automations, Blueprints, Help), an explanation (How Avertly works) or reference, and doesn't mix them; how-tos link the explanation instead of repeating it.
- **Home Assistant's [style guide](https://contributors.home-assistant.io/writing/reference/style/),** since readers know it:
  - UI names in bold, exactly as shown, with paths (**Settings › Devices & services**); "select", not "click"; bold only for UI names, never for emphasis.
  - A button that shows its name only on hover is named by its icon (the cog icon, the three-dot menu), with the hover text after it.
  - A path into Home Assistant starts with a [My link](https://my.home-assistant.io/) where one exists, so readers land on the page without searching.
  - Steps in order are a numbered list, the UI way first, YAML after it; two-column tables become lists.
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
- **Planning is unlisted on the site:** its pages are built but reachable only by link from the technical README ([Navigation](#navigation)).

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

## The site

### Navigation

- **Docs sidebar** (`site/src/sidebar.mjs`): its groups collapsed except Getting started, since Starlight opens the group of the current page by itself; `docs/user/README.md` is the Docs start page.
- **Technical sidebar** (`TECHNICAL_SIDEBAR`): the pages at the top of `docs/technical/`, then a group per folder, except `planning/`.
- **Unlisted pages** (`unlisted` in `site/src/sidebar.mjs`, today `planning/`) are built but reachable only by link: left out of the search, `llms.txt` and the sitemap, and marked `noindex`.

### Search and indexing

- **Search** (Pagefind) ranks the technical docs below the user docs: `PageTitle.astro` and `MarkdownContent.astro` give their title and content a search weight of 0.2 (`searchWeight.ts`), as most readers are not contributors.
- **`/robots.txt`** (`site/src/pages/robots.txt.ts`) lets every crawler read every page and names the sitemap, `/sitemap-index.xml` (`@astrojs/sitemap`, built with the site). **Why** it blocks nothing: a page kept out of search engines says so itself with `noindex`, which a crawler blocked by robots.txt couldn't read, and would list the page anyway from links to it.

### Previews and AI tools

- **Preview images:** every page gets one for shared links, in the alarm screen's style: its red, darkened as when acknowledged, so a preview reads as Avertly without looking like an emergency in a chat. Docs pages are built with the site by astro-og-canvas (`site/src/pages/og/[...route].ts`): the logo in its red circle with the name, the title and the page's first sentence, in the site's fonts, about 50 KB each. The home page's puts the logo and name in front, large and centered, with one line below. `dev/og_images.py` writes the background, the logo with the name and the home page's whole image (`site/public/og/index.png`), from the alarm colors and the logo's geometry. The route middleware `site/src/routeData.ts` adds it to each page's head, together with the description.
- **Markdown per page:** every page is also served as Markdown at its URL plus `.md` (`site/src/pages/[...slug].md.ts`), with links pointing to the other pages' Markdown and screenshots as their alt text. Each page's head links its Markdown version.
- **`/llms.txt`** ([llmstxt.org](https://llmstxt.org/)) lists the pages in the sidebar's sections with their description (`site/src/pages/llms.txt.ts`, `site/src/plugins/agents.mjs`).

### Look

- **Colors** come from the app's palette (`site/src/styles/palette.css`, generated with the app's, [colors](../app/README.md#colors)); Starlight's color variables point to it.
- **Fonts** are served by the site itself (Fontsource packages, no font service): Inter for text, JetBrains Mono for code and for times, entity IDs and YAML on the home page, Schibsted Grotesk only for the home page's headings.
- **Diagrams** are Mermaid blocks drawn into SVG at build time (beautiful-mermaid, `site/src/plugins/diagrams.mjs`), so pages need no script and show no code first. The renderer drops what it doesn't understand without an error, so the build reads each diagram's texts from its source and fails when one is missing from the SVG; a diagram type without such a check fails too.
- **404 page** (`site/src/content/home/404.mdx`): Starlight's hero with the search hint and a way to the docs, beside it the app's alarm screen as an alert, "Page not found", since 4:04 AM. `Hero.astro` shows that screenshot itself, since Starlight's hero crops its image square.
- **Console:** every page greets whoever opens the browser's developer tools with an ASCII cat that asks whether it walked across the keyboard again (F12 and Ctrl+Shift+I open them), and points to the issues (`head` in `site/astro.config.mjs`).
- **Footer** (`site/src/components/Footer.astro`, after Starlight's): the name with the docs' version as a small label ([where it comes from](releases.md#documentation-site)) and what Avertly is, links to report a problem (GitHub's form for a new issue) and to GitHub, and a quiet bottom line with the license and that Avertly is not affiliated with Home Assistant; at most as wide as the home page's content, and on the home page right below its last section, without a line.

### Home page

`site/src/components/Home.astro`, shown in place of Starlight's hero by `Hero.astro`, which keeps Starlight's hero for every other splash page. It tells one night as a timeline, with real screenshots and real texts of the app and Home Assistant instead of claims. Among the alarm types, a cat needs attention as an emergency.

- **Spacing** on an 8 px grid (4 px for fine steps, the `--s1` to `--s9` variables), line heights on a 4 px baseline; sections vary their spacing.
- **No generated look:** no gradients, glows, cards in a row or icons above headings; boxes only where something really is one, never inside each other; red only for alarms and problems.
- **Monospace** only for what is data: times, entity IDs, YAML.
- **No emoji** or characters standing in for icons (such as ↗): real icons from Starlight's `Icon` component, or none.
- **Copy** says what only Avertly could say; one twist line ("Except when you shouldn't.") is voice, more are a template.
- **Motion tells the story and nothing else** (scrollytelling: one stage, its state bound to the scroll position):
  - The night is a pinned scene: it holds still for one short slice of scrolling per step, one step's text at a time (the last leaves upwards, the next comes in from below), and the device beside it shows the same moment (lock screen, alarm, acknowledged, then the device that was off and the escalation).
  - Bars above the text, as in a story, show how far it is, since a scene that holds the page must say how long ([NN/g](https://www.nngroup.com/articles/scrolljacking-101/)).
  - A new screen fades in over the last one, never over the lock screen. Acknowledging is shown as on the device: the app's slider is drawn over the screenshot's own, to its measures (`SlideToConfirm`), its thumb slides to the end while the label fades, and the screen switches to acknowledged at once. The device frame's screen has the screenshots' exact shape, so they are shown unscaled.
  - A script turns the scroll position into the step, CSS shows it, so it works in every browser.
  - On narrow screens the device stands above the text and the hero shows no device of its own; where the longest step doesn't fit beside or below the device, the scene is a plain list instead.
  - While the alarm rings, the device buzzes and the section turns the alarm's red, as a dark bedroom lit by a device. The week's log writes itself fast once its top is a third into the window, the problem in red before its fix.
  - The last section turns from night to morning as it scrolls in (a scroll-driven animation, whose `animation-timeline` stays in a rule of its own, since the minifier would merge it into the `animation` shorthand, which older Chrome drops).
  - With the system's wish for less motion, states switch without moving; without the script, everything stays readable and still.
