#!/usr/bin/env python3
"""Check the text owed by a page artifact case without treating PDF wrapping as missing text."""

from pathlib import Path
import sys


def check(folder: Path) -> int:
    missing = []
    count = 0
    for list_name, artifact_name, is_report in (
        ("07-required-strings.txt", "01-page.txt", False),
        ("07-required-report-strings.txt", "02-report.txt", True),
    ):
        declaration = folder / list_name
        if not declaration.is_file():
            continue
        required = [s for s in declaration.read_text(encoding="utf-8").splitlines()
                    if s.strip() and not s.startswith("#")]
        if not required:
            continue
        count += len(required)
        path = folder / artifact_name
        text = path.read_text(encoding="utf-8") if path.is_file() else ""
        # pdftotext separates pages with form feeds. Do not match a sentence made from two pages.
        haystacks = [" ".join(page.split()) for page in text.split("\f")] if is_report else [text]
        for sentence in required:
            needle = " ".join(sentence.split()) if is_report else sentence
            if not text.strip():
                missing.append(f"{artifact_name} is missing or empty, so this string could not be read: {sentence}")
            elif not any(needle in part for part in haystacks):
                missing.append(f"{artifact_name} does not print: {sentence}")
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
    return 0


if __name__ == "__main__":
    sys.exit(check(Path(sys.argv[1])))
