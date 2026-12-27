#!/usr/bin/env python3
# Copyright (c) 2026 Ahmed Magdy. All rights reserved.
# Proprietary and confidential. No copying, modification, distribution,
# or use in training any AI model without written permission.

"""Ensure normal-run drawing sample producers and the evidence manifest agree."""
from __future__ import annotations

import re
import sys
from pathlib import Path


# This deliberately derives page folder names with text matches over test sources,
# not Kotlin parsing; keep these patterns visible and fail closed if they drift.
# These folders are emitted by normal-run instrumentation, but are not design
# page evidence: auxiliary tool, typography, reachability, and NA-card checks.
# harness-missing-target is the harness's own failure test: it drives the five
# entry points against a tag no page carries and writes no page evidence, so it
# belongs here rather than in the manifest, where an entry would claim captures
# it never makes and oblige the run to produce files that do not exist.
# New output folders are errors until explicitly classified here or in the page
# manifest, so adding a design-page sample cannot silently evade the ratchet.
NON_PAGE_OUTPUT_FOLDERS = {
    "flatslab-na",
    "harness-missing-target",
    "hordi",
    "quicktools",
    "reachability",
    "typography",
}
# These classes are deliberately not run in the normal suite: the sweep classes
# are selected individually, TankSampleUiTest is excluded by the runner script,
# and PageArtifactTest is gated by a pageArtifact argument.
EXCLUDED_TESTS = {
    "PageArtifactTest.kt",
    "TankSampleUiTest.kt",
    "SweepDesignShardTest.kt",
    "SweepToolsShardTest.kt",
    "SweepHubsShardTest.kt",
    "SweepUnreachableShardTest.kt",
    "SweepSupport.kt",
}

SAMPLE_KIT = re.compile(r'SampleKit\s*\(\s*rule\s*,\s*"([^"/]+)"')
DIRECT_FOLDER = re.compile(r'File\s*\([^\n]*?"drawing-samples/([^"/]+)')


def fail(message: str) -> None:
    print(f"FAIL: {message}", file=sys.stderr)
    raise SystemExit(1)


def main() -> int:
    root = Path(__file__).resolve().parents[2]
    source_dir = Path(sys.argv[1]) if len(sys.argv) > 1 else root / "app/src/androidTest/java"
    manifest = Path(sys.argv[2]) if len(sys.argv) > 2 else root / "tools/ci/drawing-samples-manifest.txt"
    if not source_dir.is_dir():
        fail(f"instrumentation test sources are missing: {source_dir}")
    if not manifest.is_file():
        fail(f"drawing samples manifest is missing: {manifest}")

    produced: set[str] = set()
    for source in sorted(source_dir.rglob("*.kt")):
        if source.name in EXCLUDED_TESTS or source.name == "SampleKit.kt":
            continue
        text = source.read_text(encoding="utf-8")
        produced.update(SAMPLE_KIT.findall(text))
        produced.update(DIRECT_FOLDER.findall(text))

    page_folders = produced - NON_PAGE_OUTPUT_FOLDERS
    manifest_folders: set[str] = set()
    for line_number, raw in enumerate(manifest.read_text(encoding="utf-8").splitlines(), 1):
        line = raw.strip()
        if not line or line.startswith("#"):
            continue
        fields = line.split()
        if len(fields) != 3:
            fail(f"malformed manifest line {line_number}; expected page-id folder extensions")
        page_id, folder, extensions = fields
        if folder in manifest_folders:
            fail(f"duplicate manifest folder '{folder}' on line {line_number}")
        if folder in NON_PAGE_OUTPUT_FOLDERS:
            fail(f"manifest page '{page_id}' uses a folder classified as non-page: {folder}")
        manifest_folders.add(folder)

    if not manifest_folders:
        fail(f"manifest has no page obligations: {manifest}")
    if not page_folders:
        fail(
            "could not derive any normal-run page sample folders from test sources; "
            "the source-text match may have drifted or the page list moved"
        )
    if len(page_folders) < len(manifest_folders):
        fail(
            f"derived only {len(page_folders)} normal-run page sample folders, fewer than "
            f"the {len(manifest_folders)} manifest entries; could not reliably derive the page list"
        )

    missing = sorted(page_folders - manifest_folders)
    stale = sorted(manifest_folders - page_folders)
    if missing or stale:
        details = []
        if missing:
            details.append("sample-producing page folders absent from manifest: " + ", ".join(missing))
        if stale:
            details.append("manifest folders with no normal-run sample producer: " + ", ".join(stale))
        details.append("update the manifest when adding/removing normal-suite page sample producers")
        fail("; ".join(details))

    print(
        f"OK: manifest page folders agree with {len(page_folders)} normal-run "
        f"sample-producing page folders; {len(produced - page_folders)} auxiliary folders explicitly excluded"
    )
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
