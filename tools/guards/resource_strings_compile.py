#!/usr/bin/env python3
"""Compile every values strings.xml with the exact aapt2 the Android Gradle Plugin uses.

Why this exists: a string resource that does not compile fails `mergeFreeDebugResources`,
which fails the build before a single test runs, so a typo in a values file costs a full CI
dispatch and reports nothing about the code behind it. The case that produced this guard
was one unescaped apostrophe in a PT warning: the Kotlin compiled perfectly on the machine
that wrote it, because nobody ran a resource compiler there. A resource file needs no
emulator and no Android device: aapt2 is a single binary and it names the line.

The version is pinned on purpose: the pinned artifact is the one AGP 9.5.2 resolves, and
`--legacy` is the flag AGP passes. The checksum is pinned so a substituted artifact cannot
run as this guard.

`--legacy` does not silence the "multiple substitutions specified in non-positional format"
check - it prints it as a warning and exits 0, so a guard that only looked at the exit code
was green on a repository carrying three such strings. They are landmines: aapt2 without
`--legacy` refuses them outright, and mergeFreeDebugResources reports every one of them, so
they go off the moment the resource merge is not cached - which is what happened twice on
2026-12-27, in two different PRs, on strings neither PR had written. This guard therefore
fails on that warning as well as on a non-zero exit. The three strings master carried were
made positional in #2336; the guard was green on master throughout, which is the hole this
closes.
"""

from __future__ import annotations

import glob
import hashlib
import os
import shutil
import subprocess
import sys
import tempfile
import urllib.request
import zipfile

AAPT2_VERSION = "9.5.2-16666295"
AAPT2_SHA256 = "fa1014cb1431622d292ef55ba870e75882ea19987bec541698b912f446a2d08f"
AAPT2_URL = (
    "https://dl.google.com/dl/android/maven2/com/android/tools/build/aapt2/"
    f"{AAPT2_VERSION}/aapt2-{AAPT2_VERSION}-linux.jar"
)
RES_DIR = os.path.join("app", "src", "main", "res")


def find_cached_jar() -> str | None:
    """The jar AGP already downloaded, if this machine has built the app."""
    home = os.path.expanduser("~")
    pattern = os.path.join(
        home,
        ".gradle", "caches", "modules-2", "files-2.1",
        "com.android.tools.build", "aapt2", AAPT2_VERSION, "*",
        f"aapt2-{AAPT2_VERSION}-linux.jar",
    )
    hits = sorted(glob.glob(pattern))
    return hits[0] if hits else None


def verify(path: str) -> str:
    with open(path, "rb") as fh:
        digest = hashlib.sha256(fh.read()).hexdigest()
    return digest


def download(dest: str) -> None:
    with urllib.request.urlopen(AAPT2_URL, timeout=60) as response, open(dest, "wb") as out:
        shutil.copyfileobj(response, out)


def obtain_aapt2(workdir: str) -> str:
    jar = find_cached_jar()
    if jar is None:
        jar = os.path.join(workdir, "aapt2.jar")
        print(f"guard: no cached aapt2 for {AAPT2_VERSION}; fetching {AAPT2_URL}")
        download(jar)
    digest = verify(jar)
    if digest != AAPT2_SHA256:
        print(
            f"guard: aapt2 jar checksum mismatch\n  expected {AAPT2_SHA256}\n  got      {digest}\n"
            "  refusing to run an unverified resource compiler",
            file=sys.stderr,
        )
        sys.exit(2)
    binary = os.path.join(workdir, "aapt2")
    with zipfile.ZipFile(jar) as archive:
        archive.extract("aapt2", workdir)
    shutil.move(os.path.join(workdir, "aapt2"), binary)
    os.chmod(binary, 0o755)
    return binary


def main() -> int:
    if not os.path.isdir(RES_DIR):
        print(f"guard: no {RES_DIR} here; run this from the repository root", file=sys.stderr)
        return 2

    files = sorted(glob.glob(os.path.join(RES_DIR, "values*", "strings.xml")))
    if not files:
        print(f"guard: no values*/strings.xml under {RES_DIR}", file=sys.stderr)
        return 2

    workdir = tempfile.mkdtemp(prefix="aapt2-guard-")
    try:
        aapt2 = obtain_aapt2(workdir)
        failures = 0
        for path in files:
            out = os.path.join(workdir, path.replace(os.sep, "_") + ".zip")
            result = subprocess.run(
                [aapt2, "compile", "--legacy", path, "-o", out],
                capture_output=True,
                text=True,
            )
            output = result.stdout + result.stderr
            non_positional = "non-positional format" in output
            if result.returncode != 0 or non_positional:
                failures += 1
                sys.stdout.write(result.stdout)
                sys.stderr.write(result.stderr)
        if failures:
            print(
                f"guard: {failures} values file(s) did not compile with aapt2 {AAPT2_VERSION}, or carry a "
                "string aapt2 parses as more than one substitution without positional indices. "
                "The build fails at mergeFreeDebugResources before any test runs.",
                file=sys.stderr,
            )
            return 1
        print(
            f"guard: every values file compiles with aapt2 {AAPT2_VERSION} "
            f"({len(files)} file(s) checked)"
        )
        return 0
    finally:
        shutil.rmtree(workdir, ignore_errors=True)


if __name__ == "__main__":
    sys.exit(main())
