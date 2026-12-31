#!/usr/bin/env python3
"""Does each guard's case test catch a defect injected into the guard it tests?

A case test is worth having only once something has been shown to fail it. This probe is how that is
shown: it picks one operator or boolean token in a guard's real code, flips it, runs that guard's case
test, and records whether the test failed. Tokens come from tokenize, so a docstring, a comment or a
string literal can never be the thing mutated - a probe that edits prose proves nothing about the code.

  ./mutation-probe.py [repo] [--guard NAME ...] [--max-mutants N]

What a survivor means: the case test passed while the guard's decision was changed. Either the test does
not cover that decision, or the change is equivalent - `>` to `>=` on a loop bound that never lands on the
boundary, a flag whose two values behave the same for every fixture. The probe cannot tell those apart,
and it does not try: a survivor is a question to read, not a verdict, and for some survivors the answer is
"equivalent". Chasing those would make the probe's output look better without making the guard stronger,
which is the opposite of what it is for. A guard whose case test survives
every mutant is the one that needs looking at first, because then nothing in the file has been shown to
fail the test at all.

It samples, it does not enumerate. One run picks a set of tokens and the next run may pick a different set, so a
survivor list is not reproducible: the same guard gave 117, 131 and 202 on one run and 131, 214 and 261 on the next,
and two mutants reported as survivors turned out to be caught when applied by hand. Read the list as a sample and
apply a survivor before calling it a gap - edit that one token, run the case test, and watch it pass. A survivor
that does not reproduce is a probe artefact; a survivor that does is a missing fixture. Nothing in this output is a
backlog until someone has done that, and the guard that matters is the one this tool found for real: an entry point
broken in a way the case test never noticed, because the test imports the module instead of running it.

What it does not do: it mutates one token at a time and only in operators and booleans, so it cannot find
a missing call, a wrong argument, or a decision expressed as a lookup table. Those need a reader. It also
runs the case test only, never the guard against the tree, so a guard can be correct here and still be
wrong about the repository.

A trap this tool fell into first, and now closes: a mutation that keeps the source's size and lands in the
same second as the previous import is served from __pycache__, so the case test runs against the unmutated
guard and every mutant reads as survived. The cache is cleared before each run and bytecode writing is off.

Why this exists rather than a revert: for most guards here the guard file did not exist before the commit
that added its case test, so "revert the guard's fix" means deleting the guard and the test dies on
import. A mutation is the only way to ask the question of a guard that was born with its test.

Exit status is 0 when every guard was probed, whatever the survivors: a survivor is information, not a
failure. It is 1 only when a guard could not be probed at all (no case test, no injectable token).
"""
import io
import os
import pathlib
import shutil
import subprocess
import sys
import tokenize

SWAP = {">=": ">", "<=": "<", "==": "!=", "!=": "==", ">": ">=", "<": "<=", "and": "or", "or": "and"}
DEFAULT_MAX = 6


def guards_with_tests(root):
    directory = root / "tools" / "guards"
    out = []
    for guard in sorted(directory.glob("*.py")):
        if guard.name.startswith(("test_", "clean_")) or guard.name == "run_gates.py":
            continue
        test = directory / ("test_%s_case.py" % guard.stem)
        if test.is_file():
            out.append((guard, test))
    return out


def tokens_of(src):
    found = []
    for tok in tokenize.generate_tokens(io.StringIO(src).readline):
        if tok.type == tokenize.OP and tok.string in (">=", "<=", "==", "!=", ">", "<"):
            found.append((tok.start[0], tok.start[1], tok.string))
        elif tok.type == tokenize.NAME and tok.string in ("and", "or"):
            found.append((tok.start[0], tok.start[1], tok.string))
    return found


def mutant_at(src, row, col, old):
    lines = src.splitlines(keepends=True)
    line = lines[row - 1]
    lines[row - 1] = line[:col] + SWAP[old] + line[col + len(old):]
    return "".join(lines)


def run(test):
    """Run a case test with bytecode caching off, and with the guards' cache cleared first.

    Python decides a cached .pyc is current from the source's mtime and size. A mutation that keeps the
    size - "and" to "or", ">=" to ">" - written in the same second as the previous import is served from
    the cache, so the test runs against the unmutated guard and every mutant looks survived. The first
    version of this probe did exactly that and reported twelve guards surviving everything; the fix is
    below, not in the reader.
    """
    shutil.rmtree(test.parent / "__pycache__", ignore_errors=True)
    env = dict(os.environ, PYTHONDONTWRITEBYTECODE="1")
    try:
        done = subprocess.run([sys.executable, str(test)], capture_output=True, text=True,
                              env=env, timeout=300)
        return done.returncode
    except subprocess.TimeoutExpired:
        return 124


def main(argv):
    root = pathlib.Path(argv[0]).resolve() if argv and not argv[0].startswith("-") else pathlib.Path.cwd()
    only, limit, rest = set(), DEFAULT_MAX, argv[1:] if argv and not argv[0].startswith("-") else argv
    i = 0
    while i < len(rest):
        if rest[i] == "--guard":
            only.add(rest[i + 1])
            i += 2
        elif rest[i] == "--max-mutants":
            limit = int(rest[i + 1])
            i += 2
        else:
            i += 1

    pairs = [p for p in guards_with_tests(root) if not only or p[0].stem in only]
    if not pairs:
        print("no guard with a case test found under %s/tools/guards" % root)
        return 1

    blocked = 0
    for guard, test in pairs:
        original = guard.read_text(encoding="utf-8")
        base = run(test)
        if base != 0:
            print("%-32s the case test fails before any mutation (exit %d) - nothing to learn here"
                  % (guard.stem, base))
            blocked += 1
            continue
        tokens = tokens_of(original)[:limit]
        if not tokens:
            print("%-32s no injectable operator or boolean in the guard" % guard.stem)
            blocked += 1
            continue
        caught, survivors = 0, []
        try:
            for row, col, old in tokens:
                guard.write_text(mutant_at(original, row, col, old), encoding="utf-8")
                if run(test) != 0:
                    caught += 1
                else:
                    survivors.append("line %d col %d: %r -> %r" % (row, col, old, SWAP[old]))
        finally:
            guard.write_text(original, encoding="utf-8")
        verdict = "SURVIVED EVERY MUTANT" if caught == 0 else ""
        print("%-32s mutants=%-2d caught=%-2d survived=%-2d %s"
              % (guard.stem, len(tokens), caught, len(survivors), verdict))
        for survivor in survivors:
            print("    survived  " + survivor)

    return 1 if blocked else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
