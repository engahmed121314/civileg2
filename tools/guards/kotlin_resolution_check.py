#!/usr/bin/env python3
"""Guard: the changed Kotlin files must resolve, checked by running the compiler.

Why this exists. Three branches went red on Kotlin resolution errors in one day while every guard in
this directory was green, because no guard here runs a compiler. The three shapes were a parameter
added to a private function and passed from four call sites but never declared on the public composable
they call, an emptyMap() whose expected type moved under it, and a name that does not exist. Each one
is a resolution error: the compiler sees it in the first second of a build, and a reviewer sees it only
after a round trip through CI.

What it does. Takes the Kotlin files a pull request changed, builds the smallest slice that lets them
resolve - the files themselves, their package siblings, the shared core module, and the test files that
name their declarations - and runs kotlinc on that slice. Any error located in a changed file fails the
guard. Errors located anywhere else in the slice are printed as blind spots and do not fail it, because
the slice dragged those files in and the pull request did not touch them.

The blind spot this guard carries, stated so it can never be silent. Resolution needs the symbols a file
refers to, and three kinds of dependency cannot be compiled without the Android build: anything needing
the SDK (android.content.Context, Compose, Room, Hilt), the iText PDF reporters, and any file carrying
@Parcelize, whose plugin does not run here. A changed file that imports one of those keeps an unresolved
name. The guard does not skip such a file and does not call it clean: it prints each such error as a
blind spot with file and line. It classifies an unresolved name as a blind spot only when the name is a
top-level declaration somewhere in the tree or a package directory that exists. A name declared nowhere,
or a local the changed file never declared, is a failure - that is the shape of two of the three red
branches, and the shape of a real bug found in this lane's own work the same day (a val used inside a
when expression before it was declared).

Refusing to pass on nothing. An empty changed-file list exits 2 with a message. That is the lesson from
the DXF guard that walked an empty directory and reported success.

Do not promote this to a CI gate. The classification above - an unresolved name that is declared
somewhere in the tree is a blind spot, not a failure - is the right trade for a ten-second pre-push
check and the wrong trade for a gate: it can pass a changed file that refers to a real class from a
package the slice did not include. It also never examines app/src/androidTest, which is where the
instrumented tests live. A real Android compile on a runner with the SDK present has neither gap. This
is the tool a lane runs on its own branch before pushing, on the slice it actually changed; the CI gate
is `assembleFreeDebug assembleFreeDebugAndroidTest`. Its four false-pass modes and its coverage are
printed by --help, so nobody has to read this docstring to learn them.

Usage:
  python3 tools/guards/kotlin_resolution_check.py --base origin/master
  python3 tools/guards/kotlin_resolution_check.py --files app/src/main/java/.../A.kt
  KOTLINC=/tmp/kc/kotlinc/bin/kotlinc python3 tools/guards/kotlin_resolution_check.py --base HEAD~1

Exit codes: 0 pass, 1 failure in a changed file, 2 nothing examined, 3 no compiler.
"""
import argparse
import os
import re
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

ROOTS = ["app/src/main/java", "app/src/test/java",
         "core/calculations/src/main/kotlin", "core/calculations/src/test/kotlin"]

ERROR = re.compile(r"^(?P<file>[^\s:][^:]*\.kt):(?P<line>\d+):(?P<col>\d+): error: (?P<msg>.*)$")
UNRESOLVED = re.compile(r"unresolved reference:?\s*'?(\w+)'?", re.I)
DECL = re.compile(
    r"^(?:@[\w.()\"', =]+\s*)*(?:public\s+|internal\s+|private\s+|abstract\s+|open\s+|sealed\s+|"
    r"data\s+|enum\s+|annotation\s+|inline\s+|suspend\s+)*"
    r"(?:class|object|interface|typealias|fun|val|var)\s+(\w+)")

# Dependencies the slice cannot compile without the Android build. An unresolved name that a file imports
# from one of these is a blind spot, not a failure: the guard cannot see the symbol, and saying so is the
# honest answer. Anything else that does not resolve is a failure.
EXTERNAL = ("android.", "androidx.", "com.google.", "com.itextpdf.", "dagger.", "javax.",
            "kotlinx.coroutines.", "org.jetbrains.", "org.json.")

STUBS = {
    "android/os/Parcelable.kt": """package android.os
interface Parcelable {
    fun describeContents(): Int = 0
    fun writeToParcel(dest: Parcel, flags: Int) {}
    interface Creator<T> {
        fun createFromParcel(source: Parcel): T
        fun newArray(size: Int): Array<T?>
    }
}
class Parcel
""",
    "kotlinx/parcelize/Parcelize.kt": """package kotlinx.parcelize
@Target(AnnotationTarget.CLASS)
@Retention(AnnotationRetention.BINARY)
annotation class Parcelize
""",
    "kotlinx/parcelize/RawValue.kt": """package kotlinx.parcelize
@Target(AnnotationTarget.TYPE, AnnotationTarget.FIELD, AnnotationTarget.VALUE_PARAMETER, AnnotationTarget.PROPERTY)
@Retention(AnnotationRetention.BINARY)
annotation class RawValue
""",
}


def changed_files(repo, base, explicit):
    if explicit:
        return [f for f in explicit if f.endswith(".kt")]
    if not base:
        return []
    try:
        out = subprocess.run(["git", "diff", "--name-only", "--diff-filter=d", base + "...HEAD"],
                             cwd=repo, capture_output=True, text=True, check=True).stdout
    except subprocess.CalledProcessError as e:
        print("kotlin resolution: cannot read the diff against %s: %s" % (base, e.stderr.strip()))
        return []
    return [f for f in out.splitlines() if f.endswith(".kt")]


def index_tree(repo):
    """Top-level declarations and package directory names, to classify an unresolved name."""
    declared, packages = {}, set()
    for root in ROOTS:
        base = Path(repo, root)
        if not base.is_dir():
            continue
        for dirpath, dirnames, filenames in os.walk(base):
            for d in dirnames:
                packages.add(d)
            for name in filenames:
                if not name.endswith(".kt"):
                    continue
                path = Path(dirpath, name)
                try:
                    for line in path.read_text(encoding="utf-8", errors="replace").splitlines():
                        m = DECL.match(line)
                        if m:
                            declared.setdefault(m.group(1), str(path.relative_to(repo)))
                except OSError:
                    continue
    return declared, packages


def package_siblings(repo, changed):
    files = set()
    for f in changed:
        d = os.path.dirname(f)
        if os.path.isdir(os.path.join(repo, d)):
            for name in os.listdir(os.path.join(repo, d)):
                if name.endswith(".kt"):
                    files.add(os.path.join(d, name))
    return files


def slice_for(repo, changed):
    files = set(changed) | package_siblings(repo, changed)
    core = Path(repo, "core/calculations/src/main/kotlin")
    if core.is_dir():
        for dirpath, _, filenames in os.walk(core):
            for name in filenames:
                if name.endswith(".kt"):
                    files.add(str(Path(dirpath, name).relative_to(repo)))
    # Test files that name a declaration from a changed file, so a changed engine is compiled with the
    # tests that pin it: a signature change the tests still call the old way is a resolution error.
    names = set()
    for f in changed:
        try:
            for line in Path(repo, f).read_text(encoding="utf-8", errors="replace").splitlines():
                m = DECL.match(line)
                if m:
                    names.add(m.group(1))
        except OSError:
            pass
    if names:
        pat = re.compile(r"\b(" + "|".join(re.escape(n) for n in sorted(names)) + r")\b")
        for root in ("app/src/test/java", "core/calculations/src/test/kotlin"):
            base = Path(repo, root)
            if not base.is_dir():
                continue
            for dirpath, _, filenames in os.walk(base):
                for name in filenames:
                    if not name.endswith(".kt"):
                        continue
                    p = Path(dirpath, name)
                    try:
                        if pat.search(p.read_text(encoding="utf-8", errors="replace")):
                            files.add(str(p.relative_to(repo)))
                    except OSError:
                        continue
    return sorted(files)


def imports_of(repo, rel):
    """Map every dot segment of an external import -> its dependency prefix.

    Every segment, not just the last one: an unresolved import of com.itextpdf.kernel.pdf.PdfDocument
    reports the first segment that does not resolve, which is the package root, not the class name.
    """
    out = {}
    try:
        text = Path(repo, rel).read_text(encoding="utf-8", errors="replace")
    except OSError:
        return out
    for line in text.splitlines():
        line = line.strip()
        if not line.startswith("import "):
            continue
        pkg = line[len("import "):].split(" as ")[0].strip()
        for prefix in EXTERNAL:
            if pkg.startswith(prefix):
                for segment in pkg.split("."):
                    out.setdefault(segment, prefix)
                break
    return out


def classpath():
    jars = [p for p in ("/tmp/kc/junit-4.13.2.jar", "/tmp/kc/hamcrest-core-1.3.jar",
                        "/tmp/kc/gson-2.10.1.jar") if os.path.isfile(p)]
    return ":".join(jars)


def coverage_text(repo="."):
    """What the covered roots actually hold, counted rather than claimed."""
    inside, outside, tops = 0, 0, {}
    if os.path.isdir(repo):
        for dirpath, dirnames, filenames in os.walk(repo):
            dirnames[:] = [d for d in dirnames if d not in (".git", "build", ".gradle")]
            for name in filenames:
                if not name.endswith(".kt"):
                    continue
                rel = os.path.relpath(os.path.join(dirpath, name), repo)
                if any(rel.replace(os.sep, "/").startswith(r + "/") for r in ROOTS):
                    inside += 1
                else:
                    outside += 1
                    key = "/".join(rel.split(os.sep)[:3])
                    tops[key] = tops.get(key, 0) + 1
    if not inside and not outside:
        return "%s. Any .kt outside those roots is not examined." % ", ".join(ROOTS)
    where = ", ".join("%s (%d)" % (k, v) for k, v in sorted(tops.items(), key=lambda kv: -kv[1]))
    return ("%d of %d Kotlin files under this tree are examined: %s. The %d outside them are not examined "
            "at all: %s." % (inside, inside + outside, ", ".join(ROOTS), outside, where or "none"))


FALSE_PASS = """
FALSE PASSES - the four ways this tool can say PASS on something broken. They are why it is a lane-side
pre-push check and not a CI gate:
  1. An unresolved name that is declared anywhere in the tree, or matches a package directory, is a
     blind spot rather than a failure. A changed file referring to a real class from a package the
     slice did not include passes. Right trade for a ten-second pre-push check, wrong trade for a gate.
  2. Any unresolved name in a file that imports an external dependency (android., androidx.,
     com.google., com.itextpdf., dagger., javax., kotlinx.coroutines., org.jetbrains., org.json.) is
     attributed to that dependency, so a genuine typo in such a file prints as a blind spot.
  3. --max-files drops an oversized slice to the changed files plus their siblings and proves less. It
     prints a warning when it does.
  4. It proves resolution only, on the files it can see: a call that resolves but is wrong by type is
     caught only when both sides are project code the slice compiled.
"""

EXIT_CODES = """
EXIT CODES - the states that would otherwise pass silently:
  0  pass: no resolution error in a changed file
  1  failure in a changed file, or a timeout (a slice this tool could not compile is not evidence)
  2  nothing examined: no changed .kt file under the covered roots
  3  no compiler
"""


def main():
    ap = argparse.ArgumentParser(
        description="Compile the changed Kotlin files and fail on a resolution error in any of them. "
                    "A lane-side pre-push check, not a CI gate.",
        epilog="COVERAGE - " + coverage_text() + FALSE_PASS + EXIT_CODES,
        formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--repo", default=".")
    ap.add_argument("--base", default="")
    ap.add_argument("--files", nargs="*", default=[])
    ap.add_argument("--kotlinc", default=os.environ.get("KOTLINC", "kotlinc"))
    ap.add_argument("--timeout", type=int, default=110)
    ap.add_argument("--max-files", type=int, default=320)
    args = ap.parse_args()

    repo = os.path.abspath(args.repo)
    kotlinc = shutil.which(args.kotlinc) or (args.kotlinc if os.path.isfile(args.kotlinc) else None)
    if not kotlinc:
        print("kotlin resolution: NO COMPILER at %r. This guard does not pass without one." % args.kotlinc)
        return 3

    changed = [f for f in changed_files(repo, args.base, args.files)
               if any(f.startswith(r + "/") for r in ROOTS) and os.path.isfile(os.path.join(repo, f))]
    if not changed:
        print("kotlin resolution: NOTHING EXAMINED - no changed .kt file under %s. A guard that examines "
              "nothing is not a pass." % ", ".join(ROOTS))
        return 2

    files = slice_for(repo, changed)
    if len(files) > args.max_files:
        print("kotlin resolution: slice of %d files exceeds --max-files %d; compiling the changed files and "
              "their package siblings only. Expect more blind spots than usual." % (len(files), args.max_files))
        files = sorted(set(changed) | package_siblings(repo, changed))

    work = tempfile.mkdtemp(prefix="kotlin-resolution-")
    stubs = []
    for rel, body in STUBS.items():
        p = Path(work, "stubs", rel)
        p.parent.mkdir(parents=True, exist_ok=True)
        p.write_text(body, encoding="utf-8")
        stubs.append(str(p))
    out = str(Path(work, "out"))
    cmd = [kotlinc, "-J-Xmx1400m", "-nowarn", "-cp", classpath(), "-d", out] + \
          [os.path.join(repo, f) for f in files] + stubs
    try:
        proc = subprocess.run(cmd, capture_output=True, text=True, cwd=repo, timeout=args.timeout)
        log = proc.stderr
    except subprocess.TimeoutExpired:
        shutil.rmtree(work, ignore_errors=True)
        print("kotlin resolution: FAIL - the compiler did not finish in %ds on a slice of %d files. A slice "
              "this guard cannot compile is not evidence of anything; split the change or raise --timeout."
              % (args.timeout, len(files)))
        return 1

    declared, packages = index_tree(repo)
    changed_set = set(changed)
    imports = {}
    failures, blind = [], []
    for line in log.splitlines():
        m = ERROR.match(line.strip())
        if not m:
            continue
        path, lineno, msg = m.group("file"), int(m.group("line")), m.group("msg")
        try:
            rel = str(Path(path).resolve().relative_to(Path(repo).resolve()))
        except ValueError:
            rel = path
        if rel not in changed_set:
            blind.append((rel, lineno, msg, "outside the changed files"))
            continue
        name = UNRESOLVED.search(msg)
        if not name:
            failures.append((rel, lineno, msg))
            continue
        symbol = name.group(1)
        if rel not in imports:
            imports[rel] = imports_of(repo, rel)
        if symbol in declared:
            blind.append((rel, lineno, msg, "declared at " + declared[symbol]))
        elif symbol in imports[rel]:
            blind.append((rel, lineno, msg,
                          "needs the %s dependency, which this guard cannot compile" % imports[rel][symbol]))
        elif symbol in packages:
            blind.append((rel, lineno, msg, "a package directory named %s" % symbol))
        else:
            failures.append((rel, lineno, msg))

    shutil.rmtree(work, ignore_errors=True)

    print("kotlin resolution: %d changed file(s), %d file(s) in slice, compiler %s"
          % (len(changed), len(files), os.path.basename(kotlinc)))
    for f in changed:
        print("  changed  %s" % f)
    for rel, lineno, msg, why in blind:
        print("  BLIND SPOT  %s:%d: %s  [%s]" % (rel, lineno, msg, why))
    for rel, lineno, msg in failures:
        print("  FAIL  %s:%d: %s" % (rel, lineno, msg))
    if failures:
        print("kotlin resolution: FAIL - %d error(s) in the changed files, %d blind spot(s)."
              % (len(failures), len(blind)))
        return 1
    print("kotlin resolution: PASS - no resolution error in the changed files, %d blind spot(s) printed above."
          % len(blind))
    return 0


if __name__ == "__main__":
    sys.exit(main())
