"""ADR-001: follow literal project dependencies in module build scripts."""

import re
from functools import lru_cache
from pathlib import Path


# Keep unclassified literal references visible, including local project aliases.
DEPENDENCY = re.compile(
    r'(?:(?:\badd\s*\(\s*"(\w+)"\s*,|"?(\w+)"?\s*\()\s*)?'
    r'\bproject\s*\(\s*(?:path\s*=\s*)?"(:[\w:-]+)"'
)


@lru_cache(None)
def dependencies(module):
    build = Path(*module.split(":")[1:], "build.gradle.kts")
    if not build.is_file():
        return []
    source = re.sub(r"//[^\n]*|/\*.*?\*/", " ", build.read_text(), flags=re.S)
    return [(added or called, target) for added, called, target in DEPENDENCY.findall(source)]


def check_paths(root):
    pending = [[root]]
    visited = set()
    while pending:
        path = pending.pop()
        module = path[-1]
        if module in visited:
            continue
        visited.add(module)
        for config, target in dependencies(module):
            route = path + [target]
            if root == ":app-tv":
                if re.search(r"(?:^test|Test|[Cc]ompileOnly$)", config):
                    continue
                if target == ":core:offline":
                    raise SystemExit("ERROR: offline is mobile-only: " + " -> ".join(route))
            elif target.startswith(":app-"):
                raise SystemExit("ERROR: core cannot depend on shells: " + " -> ".join(route))
            pending.append(route)


for shell in (":app-mobile", ":app-tv"):
    required = ["api", "design", "playback", "session"]
    if shell == ":app-mobile":
        required.append("offline")
    for name in required:
        if ("implementation", f":core:{name}") not in dependencies(shell):
            raise SystemExit(f"ERROR: {shell} must depend on :core:{name}")

for script in Path("core").rglob("build.gradle.kts"):
    check_paths(":" + ":".join(script.parent.parts))
check_paths(":app-tv")
