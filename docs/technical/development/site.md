# Documentation site

How the site at avertly.rimuru.de (`site/`, Starlight) shows the docs, how it looks, and how it is deployed. How the docs themselves are written and kept true is in [Documentation](documentation.md).

## Navigation

- **Docs sidebar** (`site/src/sidebar.mjs`): its groups collapsed except Getting started, since Starlight opens the group of the current page by itself; `docs/user/README.md` is the Docs start page.
- **Technical sidebar** (`TECHNICAL_SIDEBAR`): the pages at the top of `docs/technical/`, then a group per folder, except `planning/`.
- **Unlisted pages** (`unlisted` in `site/src/sidebar.mjs`, today `planning/`) are built but reachable only by link: left out of the search, `llms.txt` and the sitemap, and marked `noindex`.

## Search and indexing

- **Search** (Pagefind) ranks the technical docs below the user docs: `PageTitle.astro` and `MarkdownContent.astro` give their title and content a search weight of 0.2 (`searchWeight.ts`), as most readers are not contributors.
- **`/robots.txt`** (`site/src/pages/robots.txt.ts`) lets every crawler read every page and names the sitemap, `/sitemap-index.xml` (`@astrojs/sitemap`, built with the site). **Why** it blocks nothing: a page kept out of search engines says so itself with `noindex`, which a crawler blocked by robots.txt couldn't read, and would list the page anyway from links to it.

## Previews and AI tools

- **Preview images:** every page gets one for shared links, in the alarm screen's style: its red, darkened as when acknowledged, so a preview reads as Avertly without looking like an emergency in a chat. Docs pages are built with the site by astro-og-canvas (`site/src/pages/og/[...route].ts`): the logo in its red circle with the name, the title and the page's first sentence, in the site's fonts, about 50 KB each. The home page's puts the logo and name in front, large and centered, with one line below. `dev/og_images.py` writes the background, the logo with the name and the home page's whole image (`site/public/og/index.png`), from the alarm colors and the logo's geometry. The route middleware `site/src/routeData.ts` adds it to each page's head, together with the description.
- **Markdown per page:** every page is also served as Markdown at its URL plus `.md` (`site/src/pages/[...slug].md.ts`), with links pointing to the other pages' Markdown and screenshots as their alt text. Each page's head links its Markdown version.
- **`/llms.txt`** ([llmstxt.org](https://llmstxt.org/)) lists the pages in the sidebar's sections with their description (`site/src/pages/llms.txt.ts`, `site/src/plugins/agents.mjs`).

## Look

- **Colors** come from the app's palette (`site/src/styles/palette.css`, generated with the app's, [colors](../app/README.md#colors)); Starlight's color variables point to it.
- **Fonts** are served by the site itself (Fontsource packages, no font service): Inter for text, JetBrains Mono for code and for times, entity IDs and YAML on the home page, Schibsted Grotesk only for the home page's headings.
- **Diagrams** are Mermaid blocks drawn into SVG at build time (beautiful-mermaid, `site/src/plugins/diagrams.mjs`), so pages need no script and show no code first. The renderer drops what it doesn't understand without an error, so the build reads each diagram's texts from its source and fails when one is missing from the SVG; a diagram type without such a check fails too.
- **404 page** (`site/src/content/home/404.mdx`): Starlight's hero with the search hint and a way to the docs, beside it the app's alarm screen as an alert, "Page not found", since 4:04 AM. `Hero.astro` shows that screenshot itself, since Starlight's hero crops its image square.
- **Console:** every page greets whoever opens the browser's developer tools with an ASCII cat that asks whether it walked across the keyboard again (F12 and Ctrl+Shift+I open them), and points to the issues (`head` in `site/astro.config.mjs`).
- **Footer** (`site/src/components/Footer.astro`, after Starlight's): the name with the docs' version as a small label ([where it comes from](#deployment)) and what Avertly is, links to report a problem (GitHub's form for a new issue) and to GitHub, and a quiet bottom line with the license and that Avertly is not affiliated with Home Assistant; at most as wide as the home page's content, and on the home page right below its last section, without a line.

## Home page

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

## Deployment

The site is at avertly.rimuru.de, served by Cloudflare as a Worker with static files only.

- **`site-deploy.yaml`** ("Site deploy") only builds the site and publishes it, with Wrangler (`site/wrangler.jsonc`). Two ways start it:
  - **After a final release:** `release.yaml` starts it for the new tag. Betas don't: their docs would describe features most users don't have.
  - **By hand:** **Run workflow** publishes the newest final release. For edge cases, its field takes a tag, branch or commit instead.
- **Shows a release:** the docs change in the same commit as the feature, so `main` describes the next version; the site shows the one users can install. A docs fix after a release waits for the next one, or is published by hand.
- **The version in the footer** links to its release, so app, integration and docs show they belong together. The workflow sets it (`AVERTLY_VERSION`) only when it publishes a release tag; any other build, including the local server, shows "Development version".
- **Static files only, no Worker code:** Cloudflare doesn't count requests for static files against the free plan's daily limit, so visits are free and unlimited. Code in the Worker, or `run_worker_first`, would end that, as would Workers Caching.
- **Configuration** in `site/wrangler.jsonc`:
  - unknown addresses get the site's own 404 page with status 404 (`not_found_handling`);
  - the custom domain `avertly.rimuru.de`, whose DNS record and certificate Cloudflare creates; no copy at `workers.dev` and no preview addresses;
  - `site/public/_headers` lets browsers keep the built files in `/assets/` (Astro's `build.assets`), whose names change with their content, for a year.
- **Limits** of the free plan: 20,000 files per deployment (the site has about 500), 25 MiB per file, 100 Workers per account.
- **Access:** the secret `CLOUDFLARE_API_TOKEN`, an account API token from the template "Edit Cloudflare Workers", limited to the account and the `rimuru.de` zone, and `CLOUDFLARE_ACCOUNT_ID`. Wrangler is pinned in `site/package.json`, updated by Renovate.
