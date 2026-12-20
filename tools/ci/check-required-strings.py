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
"""

from pathlib import Path
import subprocess
import sys
import tempfile

# What a sentence is owed by when the declaration does not say.
PAGE_ARTIFACT = "01-page.txt"
REPORT_ARTIFACT = "02-report.txt"

ARTIFACT_HEADER = "# artifact:"
LANG_HEADER = "# lang:"

# What language a sentence is expected in, as the case declares it.
#
# A page-side sentence is either fetched from a string resource, which resolves to whatever language the page is
# showing, or it is an engine sentence the page prints untranslated - English on an Arabic run, with no resource
# to resolve. The case's own matcher also accepts a resource-backed English literal through its en->ar dictionary;
# this checker does not, so it compares the declared line literally. That difference is why the declaration has to
# say which of the two it is: a page that starts translating a sentence then fails here with the reason attached
# instead of a bare "does not print".
RESOURCE = "resource"
ENGINE_ENGLISH = "engine-english"
KNOWN_LANGS = {RESOURCE, ENGINE_ENGLISH}
# The report is English-only, so its sentences carry no language line and no reason.
REPORT_ENGLISH = "report-english"


def declarations(path: Path, default_artifact: str, is_report: bool, unknown: list):
    """(artifact, sentence, is_report, lang) for one declaration file, in order.

    A "# artifact: NAME" line retargets the sentences under it; a "# lang: NAME" line retargets the language the
    sentences under it are expected in. Any other "#" line is a comment, which is what the case writes as the
    file's first line and as the count of what the page declares.
    """
    if not path.is_file():
        return []
    out = []
    artifact = default_artifact
    report = is_report
    lang = REPORT_ENGLISH if is_report else RESOURCE
    for line in path.read_text(encoding="utf-8").splitlines():
        stripped = line.strip()
        if not stripped:
            continue
        if stripped.startswith("#"):
            low = stripped.lower()
            if low.startswith(ARTIFACT_HEADER):
                named = stripped.split(":", 1)[1].strip()
                if named:
                    artifact = named
                    # A PDF is a report whatever list declared it, so its text is compared the way a
                    # report's text is: wrapped lines are one sentence, and a page break is a boundary.
                    report = is_report or artifact.lower().endswith(".pdf")
            elif low.startswith(LANG_HEADER):
                named = stripped.split(":", 1)[1].strip()
                named = named.split()[0].lower() if named else ""
                if named in KNOWN_LANGS:
                    lang = named
                else:
                    # A language this checker cannot reason about is not a comment: it would silently fall back to
                    # the default and report a failure in the wrong language.
                    unknown.append(named or "(empty)")
            continue
        out.append((artifact, line, report, lang))
    return out


def language_reason(lang: str) -> str:
    """What the declaration said about language, carried into the failure.

    The case's matcher accepts an English literal through its resource-derived en->ar dictionary, so a page that
    starts translating a sentence can pass there and fail here. Without this the failure reads as a page that
    stopped printing something it still prints, which is what footing cost before its note became a resource.
    """
    if lang == ENGINE_ENGLISH:
        return (" [declared engine-english: the page prints this engine sentence untranslated, so an Arabic run "
                "prints it in English and no string resource holds it. If the page now translates it, declare the "
                "string resource in the case instead of the engine constant]")
    if lang == RESOURCE:
        return (" [declared resource: this should be the page's own language, resolved from a string resource. If "
                "the page prints an engine sentence here instead, mark the declaration engine-english]")
    return ""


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
    unknown = []
    declared = (
        declarations(folder / "07-required-strings.txt", PAGE_ARTIFACT, False, unknown)
        + declarations(folder / "07-required-report-strings.txt", REPORT_ARTIFACT, True, unknown)
    )
    if unknown:
        print(f"::error::page {folder.name} names a language this checker does not know: {', '.join(unknown)}")
        return 1
    for artifact, sentence, is_report, lang in declared:
        count += 1
        text, problem = text_of(folder, artifact)
        if problem is not None:
            missing.append(f"{problem}, so this string could not be read: {sentence}")
            continue
        needle = " ".join(sentence.split()) if is_report else sentence
        if not any(needle in part for part in haystacks(text, is_report)):
            missing.append(f"{artifact} does not print: {sentence}" + language_reason(lang))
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
    if count:
        # The count, so a page whose sentences are all resources and a page whose sentences are all engine text
        # do not read the same way in the log.
        resources = sum(1 for d in declared if d[3] == RESOURCE)
        engine = sum(1 for d in declared if d[3] == ENGINE_ENGLISH)
        print(f"required strings: every declared string is in the file it is owed by "
              f"({count} declared: {resources} resource, {engine} engine English)")
    else:
        print(f"page {folder.name} declares no required strings: {reason}")
    return 0


if __name__ == "__main__":
    sys.exit(check(Path(sys.argv[1])))
