#!/usr/bin/env python3
"""Check the text owed by a page artifact case without treating PDF wrapping as missing text.

A declaration names the artifact it is owed by. The default is the one the step has always read - the
design dump 01-page.txt and the design report 02-report.txt - and a "# artifact: NAME" line retargets the
sentences that follow it. That is what lets a sentence owed by a state the page refuses, rather than by a
design, be declared against the dump and the report of that state: the stairs continuity refusal lives in
08-continuous.txt and 08-continuity-report.pdf and is absent from 01-page.txt by design, so declaring it
against the defaults would compare the wrong files and redden the page for being right.

A .pdf is read with pdftotext here rather than in the workflow, so a page can owe a second report without a
second extraction step in the runner.

07-absent-strings.txt is the other half of the same claim: a sentence an artifact must NOT print. A card that
moved its code citation behind a source button proves, on the device, that the sentence is reachable; it does
not prove the sentence left the page. A copy still composed where the page dump walks - a hidden node, a
semantics property, a card nobody wired - passes every on-device assertion and still sits in 01-page.txt, and
then the button is decoration. The case declares the sentence and the file here, and this check reads the file
after the run, so the claim is about the artifact and not about what the test believed it saw.
"""

from pathlib import Path
import subprocess
import sys
import tempfile

# What a sentence is owed by when the declaration does not say.
PAGE_ARTIFACT = "01-page.txt"
REPORT_ARTIFACT = "02-report.txt"

ARTIFACT_HEADER = "# artifact:"


def declarations(path: Path, default_artifact: str, is_report: bool):
    """(artifact, sentence, is_report) for one declaration file, in order.

    A "# artifact: NAME" line retargets the sentences under it; any other "#" line is a comment, which is
    what the case writes as the file's first line.
    """
    if not path.is_file():
        return []
    out = []
    artifact = default_artifact
    report = is_report
    for line in path.read_text(encoding="utf-8").splitlines():
        stripped = line.strip()
        if not stripped:
            continue
        if stripped.startswith("#"):
            if stripped.lower().startswith(ARTIFACT_HEADER):
                named = stripped.split(":", 1)[1].strip()
                if named:
                    artifact = named
                    # A PDF is a report whatever list declared it, so its text is compared the way a
                    # report's text is: wrapped lines are one sentence, and a page break is a boundary.
                    report = is_report or artifact.lower().endswith(".pdf")
            continue
        out.append((artifact, line, report))
    return out


def text_of(folder: Path, artifact: str):
    """(text, problem). One of them is None.

    A PDF that is there and cannot be read is a different failure from a file that is not there, and a check
    that calls both "missing" sends the next reader to look for a file that is sitting in the artifact.
    """
    path = folder / artifact
    if not path.is_file():
        return None, f"{artifact} is missing"
    if path.suffix.lower() == ".pdf":
        with tempfile.NamedTemporaryFile(suffix=".txt") as out:
            try:
                done = subprocess.run(["pdftotext", "-layout", str(path), out.name],
                                      capture_output=True, text=True)
            except FileNotFoundError:
                return None, f"{artifact} is a PDF and pdftotext is not installed here"
            if done.returncode != 0:
                return None, f"{artifact} could not be read by pdftotext"
            text = Path(out.name).read_text(encoding="utf-8", errors="replace")
    else:
        text = path.read_text(encoding="utf-8", errors="replace")
    if not text.strip():
        return None, f"{artifact} is empty"
    return text, None


def haystacks(text: str, is_report: bool):
    """Where a sentence may be found. pdftotext separates pages with form feeds, so a sentence made from
    two pages must not match; and a report's line wrap is not missing text."""
    return [" ".join(page.split()) for page in text.split("\f")] if is_report else [text]


def check(folder: Path) -> int:
    missing = []
    count = 0
    declared = (
        declarations(folder / "07-required-strings.txt", PAGE_ARTIFACT, False)
        + declarations(folder / "07-required-report-strings.txt", REPORT_ARTIFACT, True)
    )
    for artifact, sentence, is_report in declared:
        count += 1
        text, problem = text_of(folder, artifact)
        if problem is not None:
            missing.append(f"{problem}, so this string could not be read: {sentence}")
            continue
        needle = " ".join(sentence.split()) if is_report else sentence
        if not any(needle in part for part in haystacks(text, is_report)):
            missing.append(f"{artifact} does not print: {sentence}")
    printed = []
    absent = declarations(folder / "07-absent-strings.txt", PAGE_ARTIFACT, False)
    for artifact, sentence, is_report in absent:
        text, problem = text_of(folder, artifact)
        if problem is not None:
            printed.append(f"{problem}, so this absence could not be checked: {sentence}")
            continue
        needle = " ".join(sentence.split()) if is_report else sentence
        if any(needle in part for part in haystacks(text, is_report)):
            printed.append(f"{artifact} still prints a sentence the case declares absent: {sentence}")
    if printed:
        print(f"::error::page {folder.name} prints a sentence that must have moved behind the source button:")
        print("\n".join(printed))
        return 1
    none = folder / "07-required-strings-none.txt"
    reason = " ".join(line.strip() for line in none.read_text(encoding="utf-8").splitlines()
                      if line.strip() and not line.lstrip().startswith("#")) if none.is_file() else ""
    if not count and not reason:
        print(f"::error::page {folder.name} declares neither required strings nor why it has none")
        return 1
    if count and reason:
        print(f"::error::page {folder.name} declares both required strings and why it has none")
        return 1
    if missing:
        print(f"::error::page {folder.name} does not print a string its case requires:")
        print("\n".join(missing))
        return 1
    print("required strings: every declared string is in the file it is owed by" if count
          else f"page {folder.name} declares no required strings: {reason}")
    if absent:
        print(f"absent strings: {len(absent)} sentence(s) are gone from the artifact(s) that must not print them")
    return 0


if __name__ == "__main__":
    sys.exit(check(Path(sys.argv[1])))
