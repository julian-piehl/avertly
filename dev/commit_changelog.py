#!/usr/bin/env python3
"""commit-msg hook: what the changelog lists names its areas, and its `Changelog:` trailer is valid.

The changelog lists `feat`, `fix` and `perf` commits and any commit with a `Changelog:` trailer, sorted by the
areas in their scope and by type (docs/technical/development/releases.md#changelog). A missing scope would hide a change
from its area, a misspelled trailer would drop it. Reads the staged files, or with `COMMIT_CHANGELOG_REV` set those
of that commit, as CI checks the commits of a pull request.
"""

import os
import re
import subprocess
import sys
from pathlib import Path

AREAS = {"android/": "app", "custom_components/": "integration", "spec/": "protocol"}
LISTED_TYPES = {"feat", "fix", "perf"}
KINDS = {"added", "changed", "deprecated", "removed", "fixed", "security"}
HEADER = re.compile(r"(?P<type>\w+)(?:\((?P<scopes>[^)]*)\))?!?: ")


def trailers(path: str) -> list[str]:
    result = subprocess.run(["git", "interpret-trailers", "--parse", path], capture_output=True, text=True, check=True)
    lines = (line.partition(":") for line in result.stdout.splitlines())
    return [value.strip() for key, _, value in lines if key == "Changelog"]


def main() -> int:
    path = sys.argv[1]
    header = HEADER.match(Path(path).read_text())
    if not header:
        return 0
    kinds = trailers(path)
    if wrong := [kind for kind in kinds if kind.lower() not in KINDS]:
        print(f"Unknown `Changelog:` value {', '.join(wrong)}; use one of {', '.join(sorted(KINDS))}.")
        return 1
    if header["type"] not in LISTED_TYPES and not kinds:
        return 0
    scopes = {scope.strip() for scope in (header["scopes"] or "").split(",")}
    rev = os.environ.get("COMMIT_CHANGELOG_REV")
    files = (
        ["git", "diff-tree", "--no-commit-id", "--name-only", "-r", rev]
        if rev
        else ["git", "diff", "--cached", "--name-only"]
    )
    staged = subprocess.run(files, capture_output=True, text=True, check=True).stdout.split()
    needed = {scope for path in staged for prefix, scope in AREAS.items() if path.startswith(prefix)}
    if missing := sorted(needed - scopes):
        all_scopes = ",".join(sorted((scopes - {""}) | needed))
        print(f"The commit changes areas its scope does not name: {', '.join(missing)}.")
        print(f"Use e.g. `{header['type']}({all_scopes}): …`; the changelog lists the commit by scope.")
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
