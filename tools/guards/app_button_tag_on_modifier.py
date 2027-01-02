#!/usr/bin/env python3
"""A tag passed through a wrapper's modifier lands on the wrapper, not on its control.

AppButton takes a `testTag` parameter because its `modifier` goes on the BoxWithConstraints around the
Button (AppButton.kt:100), and a tag there matches a node that carries no click action. A case that matched
it would find the control and still be unable to press it - which is exactly how the stair refusal record
read as "not a control on this page" while the page was drawing it.

This reports every call site that passes a tag through the modifier to a composable which already has a
`testTag` parameter, so the tag belongs on the parameter. It reads the tree, names file and line, and exits
non-zero when it finds one.

Run: python3 tools/guards/app_button_tag_on_modifier.py [repo-root]
"""

import re
import sys
from pathlib import Path

ROOT = Path(sys.argv[1] if len(sys.argv) > 1 else ".").resolve()


def balanced(text, start):
    """The argument list of the call whose '(' is at `start`, and where it ends."""
    depth, i = 1, start + 1
    while i < len(text) and depth:
        if text[i] == "(":
            depth += 1
        elif text[i] == ")":
            depth -= 1
        i += 1
    return text[start + 1:i - 1], i


def wrappers(files):
    """Composables that declare a `testTag: String?` parameter: the ones whose tag belongs on the parameter."""
    found = {}
    for path in files:
        text = path.read_text(encoding="utf-8", errors="replace")
        for m in re.finditer(r"\bfun\s+(?:[A-Za-z0-9_.]+\.)?([A-Za-z0-9_]+)\s*\(", text):
            args, _ = balanced(text, m.end() - 1)
            if re.search(r"\btestTag\s*:\s*String\?", args):
                found[m.group(1)] = path
    return found


def main() -> int:
    files = [p for p in (ROOT / "app" / "src" / "main").rglob("*.kt")]
    known = wrappers(files)
    hits = []
    for path in files:
        text = path.read_text(encoding="utf-8", errors="replace")
        for name in known:
            for m in re.finditer(r"\b" + re.escape(name) + r"\s*\(", text):
                args, _ = balanced(text, m.end() - 1)
                if "testTag(" not in args:
                    continue
                line = text[:m.start()].count("\n") + 1
                tag = re.search(r'testTag\("([^"]*)"', args)
                hits.append((path.relative_to(ROOT), line, name, tag.group(1) if tag else "?"))
    for path, line, name, tag in sorted(hits):
        print(f"{path}:{line}: {name} takes testTag as a parameter and this call passes it through the modifier "
              f"({tag}) - the tag lands on the wrapper, where no case can press it")
    print(f"tag through the modifier on a wrapper with a testTag parameter: {len(hits)} call site(s)")
    return 1 if hits else 0


if __name__ == "__main__":
    sys.exit(main())
