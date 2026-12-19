"""The documentation site in site/."""

import argparse

from .common import ANDROID, ROOT, SITE, add, run

SCREENSHOTS = ROOT / "docs/user/screenshots/app"
# npm notes the installed lockfile here; older than site/package-lock.json means the dependencies changed
INSTALLED = SITE / "node_modules/.package-lock.json"
# Astro's stores of rendered pages, for the dev server and the build; they only notice changed pages and config
RENDERED = (SITE / ".astro/data-store.json", SITE / "node_modules/.astro/data-store.json")


def dependencies() -> None:
    """Installs the site's dependencies from its lockfile when they are missing or the lockfile changed."""
    lock = SITE / "package-lock.json"
    if not INSTALLED.exists() or INSTALLED.stat().st_mtime < lock.stat().st_mtime:
        run(["npm", "ci"], cwd=SITE)


def forget_stale_pages() -> None:
    """Deletes Astro's rendered pages when a plugin in site/src/plugins/ changed since, which Astro misses."""
    changed = max(path.stat().st_mtime for path in (SITE / "src/plugins").iterdir())
    for store in RENDERED:
        if store.exists() and store.stat().st_mtime < changed:
            store.unlink()


def build() -> None:
    """Builds the site into site/dist; fails on broken links and on diagrams that lost a text."""
    dependencies()
    forget_stale_pages()
    run(["npx", "astro", "build"], cwd=SITE)


def cmd_docs(args: argparse.Namespace) -> None:
    """Serves the site with live reload, builds it, or serves the last build."""
    if args.action == "build":
        build()
        return
    dependencies()
    forget_stale_pages()
    host = ["--host"] if args.host else []
    run(["npx", "astro", "dev" if args.action == "serve" else "preview", *host], cwd=SITE)


def cmd_screenshots(_: argparse.Namespace) -> None:
    """Records the app's screens for the docs; Roborazzi writes them straight into docs/user/screenshots/app."""
    run(["./gradlew", ":app:recordRoborazziDebug", "--tests", "*DocsScreenshots*", "--rerun"], cwd=ANDROID)
    print(f"Screenshots in {SCREENSHOTS.relative_to(ROOT)}; check the diff before committing")


def register(commands: argparse._SubParsersAction) -> None:
    docs = add(
        commands, "docs", cmd_docs, "serve the documentation site with live reload, build it or preview the build"
    )
    docs.add_argument(
        "action",
        nargs="?",
        choices=["serve", "build", "preview"],
        default="serve",
        help="serve (default): live reload while editing; build: into site/dist, checking links and diagrams;"
        " preview: serve that build",
    )
    docs.add_argument(
        "--host",
        action="store_true",
        help="also listen on the network, e.g. for a phone or tablet (default: only this machine)",
    )
    add(commands, "screenshots", cmd_screenshots, "record the app's screens for the documentation site")
