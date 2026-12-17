#!/usr/bin/env python3
"""commit-msg hook: `feat`, `fix` and `perf` commits name every area they change in their scope.

The changelog sorts these commits into sections by scope (docs/technical/development.md#commits), so a missing
scope would hide a change from the section of its area. Reads the staged files; other types pass.
"""

import re
import subprocess
import sys
from pathlib import Path

AREAS = {"android/": "app", "custom_components/": "integration", "spec/": "protocol"}
LISTED_TYPES = {"feat", "fix", "perf"}
HEADER = re.compile(r"(?P<type>\w+)(?:\((?P<scopes>[^)]*)\))?!?: ")


def main() -> int:
    message = Path(sys.argv[1]).read_text()
    header = HEADER.match(message)
    if not header or header["type"] not in LISTED_TYPES:
        return 0
    scopes = {scope.strip() for scope in (header["scopes"] or "").split(",")}
    staged = subprocess.run(
        ["git", "diff", "--cached", "--name-only"], capture_output=True, text=True, check=True
    ).stdout.split()
    needed = {scope for path in staged for prefix, scope in AREAS.items() if path.startswith(prefix)}
    if missing := sorted(needed - scopes):
        all_scopes = ",".join(sorted((scopes - {""}) | needed))
        print(f"The commit changes areas its scope does not name: {', '.join(missing)}.")
        print(f"Use e.g. `{header['type']}({all_scopes}): …`; the changelog lists the commit by scope.")
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
