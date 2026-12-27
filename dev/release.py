#!/usr/bin/env -S uv run python
"""Prepare a release as a pull request; merging it publishes the release.

How releases work: docs/technical/development/releases.md#releases.

Run `dev/release.py 1.1.0` or `dev/release.py 1.1.0-beta.1` on an up-to-date `main`. It runs the checks including the
device tests, writes the version, the next version code and the changelog section, commits them signed on
`release/<version>`, pushes the branch and opens the pull request with Gitea's CLI `gt`, or prints its link.
"""

import argparse
import itertools
import re
import shutil
import subprocess
import sys
from datetime import date
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
MANIFEST = ROOT / "custom_components/avertly/manifest.json"
GRADLE = ROOT / "android/app/build.gradle.kts"
CHANGELOG = ROOT / "CHANGELOG.md"
EXAMPLES = ROOT / "spec/fixtures/examples.json"
COMPAT = ROOT / "spec/fixtures/compat"
COMPATIBILITY = ROOT / "android/app/src/main/kotlin/de/rimuru/avertly/domain/versions/Compatibility.kt"
# Protocol examples are kept per final version from this one on
COMPAT_SINCE = (1, 0, 0)
STEPS = 7

VERSION = re.compile(r"(\d+)\.(\d+)\.(\d+)(?:-beta\.([1-9]\d*))?")
CHANGELOG_HEADER = """# Changelog

What changed for users in each version of the Avertly app and integration. Each version lists its
breaking changes first, then per part (app, integration, protocol) what is new, changed, deprecated,
removed, fixed and more secure. Versions with a suffix such as `-beta.1` are test versions; the final
version's section covers its betas too.
"""


def fail(message: str) -> None:
    sys.exit(f"error: {message}")


def git(*args: str) -> str:
    return subprocess.run(["git", *args], cwd=ROOT, capture_output=True, text=True, check=True).stdout.strip()


def run(command: list[str]) -> None:
    subprocess.run(command, cwd=ROOT, check=True)


def parse(version: str) -> tuple[int, int, int, float] | None:
    """Sortable form; a final version sorts after its betas."""
    match = VERSION.fullmatch(version)
    if not match:
        return None
    major, minor, patch, beta = match.groups()
    return int(major), int(minor), int(patch), int(beta) if beta else float("inf")


def is_final(version: str) -> bool:
    return VERSION.fullmatch(version).group(4) is None


def released() -> list[str]:
    """Released versions, oldest first."""
    versions = [tag.removeprefix("v") for tag in git("tag", "--list", "v*").split()]
    return sorted((v for v in versions if parse(v)), key=parse)


def check_repository(version: str) -> list[str]:
    """The released versions, read after fetching, so a tag set elsewhere counts."""
    if git("branch", "--show-current") != "main":
        fail("run it on main")
    if git("status", "--porcelain"):
        fail("main has uncommitted changes")
    git("fetch", "--quiet", "--tags", "origin")
    versions = released()
    if git("rev-parse", "HEAD") != git("rev-parse", "origin/main"):
        fail("main differs from origin/main; pull or push first")
    if versions and parse(version) <= parse(versions[-1]):
        fail(f"{version} is not higher than the last release {versions[-1]}")
    return versions


def replace(path: Path, pattern: str, value: str) -> None:
    text, count = re.subn(pattern, lambda m: m.group(1) + value + m.group(2), path.read_text(), count=1)
    if count != 1:
        fail(f"no version found in {path.relative_to(ROOT)}")
    path.write_text(text)


def write_version(version: str, first: bool) -> int:
    """Writes the version everywhere and returns the new version code: one up per release."""
    code = int(re.search(r"versionCode = (\d+)", GRADLE.read_text()).group(1))
    code = code if first else code + 1
    replace(MANIFEST, r'("version": ")[^"]*(")', version)
    replace(GRADLE, r'(versionName = ")[^"]*(")', version)
    replace(GRADLE, r"(versionCode = )\d+(\n)", str(code))
    return code


def changelog_section(version: str, versions: list[str]) -> str:
    """Since the last release for a beta; since the last final version for a final one, its betas included.

    The first release gets a short summary instead of the whole development history, to be worded in its pull
    request.
    """
    candidates = [v for v in versions if is_final(v)] if is_final(version) else versions
    if not candidates:
        return f"## {version} · {date.today().isoformat()}\n\nFirst release of the Avertly app and integration."
    command = ["uv", "run", "--quiet", "--group", "release", "git-cliff", "--tag", f"v{version}", "--strip", "all"]
    # Commits of ignored tags go into the next tag's section, so the betas' commits into the final one
    command += [r"--ignore-tags=-beta\.", f"v{candidates[-1]}..HEAD"]
    section = subprocess.run(command, cwd=ROOT, capture_output=True, text=True, check=True).stdout.strip()
    if section.count("\n") < 2:
        section += "\n\nMaintenance release: dependency updates and internal improvements."
    return section


def write_changelog(version: str, section: str) -> None:
    """Puts the section on top, versions apart by a rule; a final version replaces the sections of its betas."""
    text = CHANGELOG.read_text() if CHANGELOG.exists() else CHANGELOG_HEADER
    header, *releases = re.split(r"^(?=## )", text, flags=re.MULTILINE)
    releases = [release.strip().removesuffix("---").strip() for release in releases]
    if is_final(version):
        releases = [release for release in releases if not re.match(rf"## {re.escape(version)}-beta\.\d+ ", release)]
    CHANGELOG.write_text(header.strip() + "\n\n" + "\n\n---\n\n".join([section, *releases]) + "\n")


def supported_minimum() -> str:
    """The oldest version either side still works with; older protocol states need no copy."""
    app = re.search(r'MIN_APP_VERSION = "([^"]+)"', (ROOT / "custom_components/avertly/const.py").read_text())
    integration = re.search(r'MIN_INTEGRATION_VERSION = "([^"]+)"', COMPATIBILITY.read_text())
    return min(app.group(1), integration.group(1), key=parse)


def keep_examples(version: str) -> None:
    """Keeps the protocol examples of a final version when they changed, which later versions must still read.

    A copy stands for the versions from its own up to the next copy; it goes once the next copy is no newer
    than the oldest supported version.
    """
    if not is_final(version) or parse(version)[:3] < COMPAT_SINCE:
        return
    saved = sorted((path.name for path in COMPAT.glob("*") if parse(path.name)), key=parse)
    if not saved or (COMPAT / saved[-1] / EXAMPLES.name).read_bytes() != EXAMPLES.read_bytes():
        (COMPAT / version).mkdir(parents=True)
        shutil.copyfile(EXAMPLES, COMPAT / version / EXAMPLES.name)
        saved.append(version)
    minimum = parse(supported_minimum())
    for old, following in itertools.pairwise(saved):
        if parse(following) <= minimum:
            shutil.rmtree(COMPAT / old)


def gitea_cli() -> str | None:
    """Gitea's `gt`; Graphite's CLI has the same name."""
    gt = shutil.which("gt")
    if not gt:
        return None
    result = subprocess.run([gt, "--version"], capture_output=True, text=True, check=False)
    return gt if result.stdout.startswith("gt version ") else None


def open_pull_request(branch: str) -> None:
    gt = gitea_cli()
    if not gt:
        print("      Gitea's CLI gt is not installed")
    if gt and subprocess.run([gt, "pr", "create", "--fill", "--base", "main"], cwd=ROOT, check=False).returncode == 0:
        return
    url = git("remote", "get-url", "origin").removesuffix(".git")
    print(f"Open the pull request: {url}/compare/main...{branch}")


def step(number: int, text: str) -> None:
    print(f"[{number}/{STEPS}] {text}", flush=True)


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("version", help="e.g. 1.1.0 or 1.1.0-beta.1")
    parser.add_argument("--skip-check", action="store_true", help="skip `dev/dev.py check --device emulator`")
    args = parser.parse_args()
    version = args.version.removeprefix("v")
    if not parse(version):
        fail("the version looks like 1.1.0 or 1.1.0-beta.1")

    step(1, "Checking main and the version ...")
    versions = check_repository(version)
    if args.skip_check:
        step(2, "Skipping the checks and device tests (--skip-check)")
    else:
        step(2, "Running the checks and device tests on the emulator (dev/dev.py check --device emulator) ...")
        run([sys.executable, str(ROOT / "dev/dev.py"), "check", "--device", "emulator"])

    branch = f"release/{version}"
    git("switch", "--create", branch)
    try:
        commit_release(version, versions, branch)
    except subprocess.CalledProcessError as error:
        undo(branch)
        details = f": {error.stderr.strip()}" if error.stderr else ""
        fail(f"`{' '.join(error.cmd[:2])}` failed{details}")
    except BaseException:
        undo(branch)
        raise
    step(6, f"Pushing {branch} ...")
    run(["git", "push", "--quiet", "--set-upstream", "origin", branch])
    step(7, "Opening the pull request ...")
    open_pull_request(branch)


def commit_release(version: str, versions: list[str], branch: str) -> None:
    code = write_version(version, first=not versions)
    step(3, f"Branch {branch}: version {version}, version code {code}")
    step(4, "Writing the changelog section (git-cliff) and the protocol examples ...")
    section = changelog_section(version, versions)
    write_changelog(version, section)
    keep_examples(version)
    entries = section.count("\n- ")
    print(f"      {entries} entries" if entries else "      " + section.splitlines()[-1])
    paths = [str(path.relative_to(ROOT)) for path in (MANIFEST, GRADLE, CHANGELOG)]
    if COMPAT.exists():
        paths.append(str(COMPAT.relative_to(ROOT)))
    git("add", "--all", *paths)
    # Formats the changelog before committing, as the hooks would refuse the commit otherwise
    subprocess.run(["pre-commit", "run", "--files", *paths], cwd=ROOT, capture_output=True, check=False)
    git("add", "--all", *paths)
    step(5, "Committing, signed: confirm in Bitwarden if it asks ...")
    run(["git", "commit", "--quiet", "--cleanup=verbatim", "-m", f"chore: release {version}", "-m", section])


def undo(branch: str) -> None:
    """Back to main as before: the release branch and everything written for it are gone."""
    print(f"Failed; back to main without {branch}", file=sys.stderr)
    subprocess.run(["git", "reset", "--quiet", "--hard"], cwd=ROOT, check=False)
    subprocess.run(["git", "clean", "--quiet", "--force", "--", "CHANGELOG.md", str(COMPAT)], cwd=ROOT, check=False)
    subprocess.run(["git", "switch", "--quiet", "main"], cwd=ROOT, check=False)
    subprocess.run(["git", "branch", "--quiet", "--delete", "--force", branch], cwd=ROOT, check=False)


if __name__ == "__main__":
    main()
