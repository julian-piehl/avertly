"""The documentation site in site/."""

import argparse
import hashlib

from .common import SITE, add, run

# npm notes the installed lockfile here; older than site/package-lock.json means the dependencies changed
INSTALLED = SITE / "node_modules/.package-lock.json"
# Astro's stores of rendered pages, for the dev server and the build; they only notice changed pages and config
RENDERED = (SITE / ".astro/data-store.json", SITE / "node_modules/.astro/data-store.json")
# The fingerprint of the plugins those pages were rendered with
PLUGINS_RENDERED = SITE / ".astro/plugins.sha256"


def dependencies() -> None:
    """Installs the site's dependencies from its lockfile when they are missing or the lockfile changed."""
    lock = SITE / "package-lock.json"
    if not INSTALLED.exists() or INSTALLED.stat().st_mtime < lock.stat().st_mtime:
        run(["npm", "ci"], cwd=SITE)


def forget_stale_pages() -> None:
    """Deletes Astro's rendered pages when the plugins in site/src/plugins/ changed since they were rendered, which
    Astro misses. Goes by the plugins' contents, not times: a server still running with the old plugins keeps writing
    pages after they changed.
    """
    digest = hashlib.sha256()
    for path in sorted((SITE / "src/plugins").iterdir()):
        digest.update(path.name.encode() + b"\0" + path.read_bytes())
    if PLUGINS_RENDERED.exists() and PLUGINS_RENDERED.read_text() == digest.hexdigest():
        return
    for store in RENDERED:
        store.unlink(missing_ok=True)
    PLUGINS_RENDERED.parent.mkdir(exist_ok=True)
    PLUGINS_RENDERED.write_text(digest.hexdigest())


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
