#!/usr/bin/env python3
"""Compile the Kotlin, because nothing else in this manifest does.

Every other gate here reads text: resources, notes, citations, colours, arguments. None of them compiles a Kotlin
file, so a change that did not compile passed all thirteen gates and went to CI to be caught. That is how a
`@Composable` annotation separated from its function reached a pull request: the guards were green, the branch was
not buildable.

This gate refuses rather than passes when it cannot compile. A missing wrapper, or a toolchain the build cannot
find, is "cannot prove the Kotlin compiles" and not "nothing to prove" - the same rule the empty-tree refusal case
holds the other guards to. Silence here is what cost the red.

usage: python3 tools/guards/kotlin_compile.py [--root DIR] [--offline] [--tasks TASK ...]
"""
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
# One task: it compiles the app's Kotlin, which is where every guard-visible source lives. The unit-test and
# androidTest source sets are compiled by the pipeline's own compile job, which names all four tasks; a gate that
# ran them here would add minutes to every guards run to catch the same class of error.
DEFAULT_TASKS = [":app:compileFreeDebugKotlin"]
TOOLCHAIN_MISSING = ("Unable to download toolchain", "No matching toolchains", "No defined toolchain download url")


def main(argv):
    args = argv[1:]
    root = ROOT
    if "--root" in args:
        root = Path(args[args.index("--root") + 1]).resolve()
    offline = "--offline" in args
    tasks = DEFAULT_TASKS
    if "--tasks" in args:
        tasks = args[args.index("--tasks") + 1:]
        if not tasks:
            print("--tasks needs at least one task")
            return 1

    wrapper = root / "gradlew"
    if not wrapper.is_file():
        print(f"cannot prove the Kotlin compiles: no gradlew in {root}")
        return 1

    command = [str(wrapper), "--console=plain", "--no-daemon", "-q"]
    if offline:
        command.append("--offline")
    command += tasks
    result = subprocess.run(command, cwd=root, capture_output=True, text=True)
    output = (result.stdout or "") + (result.stderr or "")
    if result.returncode != 0:
        if any(marker in output for marker in TOOLCHAIN_MISSING):
            print("cannot prove the Kotlin compiles: the build's JDK toolchain is not installed here")
        else:
            print("the Kotlin does not compile:")
        errors = [line for line in output.splitlines()
                  if line.startswith("e: ") or "error:" in line or "What went wrong" in line]
        print("\n".join(errors) if errors else output[-4000:])
        return 1
    print(f"kotlin compiles: {' '.join(tasks)}")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
