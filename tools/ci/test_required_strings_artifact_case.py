#!/usr/bin/env python3
"""Case test for check-required-strings.py: a declaration names the artifact it is owed by.

The failure this covers is a page that is right and reads red. The stairs case drives the page into a state
it refuses - continuous over landing - and the refusal sentence is the page's answer there. It is in the
08-continuous dump and in the refusal record, and it is absent from 01-page.txt and 02-report.txt because a
refused run produces neither. A declaration that could only point at the defaults would compare the design's
files and fail the page for printing the right sentence in the right place.

Every case below writes the folder a run would leave behind and reads it back through the same checker the
workflow calls. The PDF case builds a real one-page PDF so the pdftotext path is exercised rather than
assumed, including a sentence the PDF wraps across two lines.

Run: python3 tools/ci/test_required_strings_artifact_case.py
"""

from pathlib import Path
import shutil
import textwrap
import subprocess
import sys
import tempfile

HERE = Path(__file__).resolve().parent
CHECKER = HERE / "check-required-strings.py"

NOTE = "The design holds no longitudinal top row: no top bars are drawn or priced."

REFUSAL = ("The support is declared continuous over the landing, and no continuous-flight analysis model "
           "is implemented: the hogging moment at the landing is not computed, so the top steel over the "
           "landing is not designed.")


def one_page_pdf(path: Path, lines):
    """A real one-page PDF whose text is [lines], wrapped by the caller where it wants a wrap."""
    text = "BT /F1 11 Tf 40 750 Td 14 TL " + " ".join(
        "(" + line.replace("\\", "\\\\").replace("(", "\\(").replace(")", "\\)") + ") Tj T*" for line in lines
    ) + " ET"
    stream = text.encode("latin-1")
    objects = [
        b"<</Type/Catalog/Pages 2 0 R>>",
        b"<</Type/Pages/Kids[3 0 R]/Count 1>>",
        b"<</Type/Page/Parent 2 0 R/MediaBox[0 0 612 792]/Resources<</Font<</F1 4 0 R>>>>/Contents 5 0 R>>",
        b"<</Type/Font/Subtype/Type1/BaseFont/Helvetica>>",
        b"<</Length " + str(len(stream) + 1).encode() + b">>stream\n" + stream + b"\nendstream",
    ]
    out = bytearray(b"%PDF-1.4\n")
    offsets = []
    for i, body in enumerate(objects, start=1):
        offsets.append(len(out))
        out += str(i).encode() + b" 0 obj" + body + b"endobj\n"
    xref = len(out)
    out += b"xref\n0 " + str(len(objects) + 1).encode() + b"\n0000000000 65535 f \n"
    for off in offsets:
        out += ("%010d 00000 n \n" % off).encode()
    out += (b"trailer<</Size " + str(len(objects) + 1).encode() + b"/Root 1 0 R>>\nstartxref\n"
            + str(xref).encode() + b"\n%%EOF\n")
    path.write_bytes(bytes(out))


def folder(root: Path, name: str) -> Path:
    d = root / name
    d.mkdir(parents=True)
    return d


def run(d: Path):
    done = subprocess.run([sys.executable, str(CHECKER), str(d)], capture_output=True, text=True)
    return done.returncode, (done.stdout + done.stderr).strip()


def main() -> int:
    if shutil.which("pdftotext") is None:
        print("skip: pdftotext is not on this machine, so the PDF case cannot be run")
        return 2
    root = Path(tempfile.mkdtemp(prefix="required-strings-"))
    failures = []
    try:
        # 1. No header: the default still applies, and a sentence in 01-page.txt passes.
        d = folder(root, "default")
        (d / "01-page.txt").write_text("a design dump\n" + REFUSAL + "\n", encoding="utf-8")
        (d / "07-required-strings.txt").write_text("# strings p must print\n" + REFUSAL + "\n", encoding="utf-8")
        code, out = run(d)
        if code != 0:
            failures.append("the default artifact is not read: " + out)

        # 2. The sentence is owed by the refusal dump, and the design dump does not print it.
        d = folder(root, "named-dump")
        (d / "01-page.txt").write_text("a design dump, no refusal in it\n", encoding="utf-8")
        (d / "08-continuous.txt").write_text("top=5750 left=80 " + REFUSAL + "\n", encoding="utf-8")
        (d / "07-required-strings.txt").write_text(
            "# strings p must print\n# artifact: 08-continuous.txt\n" + REFUSAL + "\n", encoding="utf-8")
        code, out = run(d)
        if code != 0:
            failures.append("a sentence owed by a named dump is not found in it: " + out)

        # 3. The same declaration without the header fails, which is the bug this closes.
        d = folder(root, "named-dump-no-header")
        (d / "01-page.txt").write_text("a design dump, no refusal in it\n", encoding="utf-8")
        (d / "08-continuous.txt").write_text("top=5750 left=80 " + REFUSAL + "\n", encoding="utf-8")
        (d / "07-required-strings.txt").write_text("# strings p must print\n" + REFUSAL + "\n", encoding="utf-8")
        code, out = run(d)
        if code == 0:
            failures.append("a sentence absent from the default artifact passed, so nothing is compared")
        elif "01-page.txt does not print" not in out:
            failures.append("the failure does not name the file it read: " + out)

        # 4. A PDF report, with the sentence wrapped across two lines the way pdftotext sees it.
        d = folder(root, "named-pdf")
        (d / "02-report.txt").write_text("the design report, no refusal\n", encoding="utf-8")
        one_page_pdf(d / "08-continuity-report.pdf", ["NO DESIGN"] + textwrap.wrap(REFUSAL, width=62))
        (d / "07-required-report-strings.txt").write_text(
            "# strings p must print in the report\n# artifact: 08-continuity-report.pdf\n" + REFUSAL + "\n",
            encoding="utf-8")
        code, out = run(d)
        if code != 0:
            failures.append("a wrapped sentence in a named PDF is not read: " + out)

        # 5. Negative control: a sentence that is not in the named artifact still fails, and names it.
        d = folder(root, "wrong-sentence")
        (d / "08-continuous.txt").write_text("the page printed something else entirely\n", encoding="utf-8")
        (d / "07-required-strings.txt").write_text(
            "# strings p must print\n# artifact: 08-continuous.txt\n" + REFUSAL + "\n", encoding="utf-8")
        code, out = run(d)
        if code == 0:
            failures.append("a sentence absent from the named artifact passed")
        elif "08-continuous.txt does not print" not in out:
            failures.append("the failure does not name the named artifact: " + out)

        # 6. Negative control: a named artifact that is not there is a failure, not a silent pass.
        d = folder(root, "missing-artifact")
        (d / "07-required-strings.txt").write_text(
            "# strings p must print\n# artifact: 09-absent.txt\n" + REFUSAL + "\n", encoding="utf-8")
        code, out = run(d)
        if code == 0:
            failures.append("a missing named artifact passed")
        elif "09-absent.txt is missing" not in out:
            failures.append("a missing artifact is not named: " + out)

        # 7. Negative control: a reason and a declaration together is still a contradiction.
        d = folder(root, "both")
        (d / "08-continuous.txt").write_text(REFUSAL + "\n", encoding="utf-8")
        (d / "07-required-strings.txt").write_text(
            "# strings p must print\n# artifact: 08-continuous.txt\n" + REFUSAL + "\n", encoding="utf-8")
        (d / "07-required-strings-none.txt").write_text("this case specifies no sentence\n", encoding="utf-8")
        code, out = run(d)
        if code == 0 or "declares both" not in out:
            failures.append("a page that declares a sentence and a reason is not refused: " + out)

        # 9. Two groups in one page declaration: the default artifact, then a named one. This is the shape the
        # footing case writes - the punching scope on 01-page.txt and the row notes on 09-combined-page.txt - and a
        # checker that read only the first group, or applied the header backwards, would pass the first and miss the
        # second.
        d = folder(root, "two-groups")
        (d / "01-page.txt").write_text("a design dump\n" + REFUSAL + "\n", encoding="utf-8")
        (d / "09-combined-page.txt").write_text("top=1 left=1 " + NOTE + "\n", encoding="utf-8")
        (d / "07-required-strings.txt").write_text(
            "# strings p must print\n" + REFUSAL + "\n# artifact: 09-combined-page.txt\n" + NOTE + "\n",
            encoding="utf-8")
        code, out = run(d)
        if code != 0:
            failures.append("two groups in one declaration are not both read: " + out)

        # 10. The same two groups with the named artifact's sentence gone: the failure must name that artifact and
        # not the default, or the reader is sent to the file that is right.
        d = folder(root, "two-groups-negative")
        (d / "01-page.txt").write_text("a design dump\n" + REFUSAL + "\n", encoding="utf-8")
        (d / "09-combined-page.txt").write_text("top=1 left=1 a different sentence entirely\n", encoding="utf-8")
        (d / "07-required-strings.txt").write_text(
            "# strings p must print\n" + REFUSAL + "\n# artifact: 09-combined-page.txt\n" + NOTE + "\n",
            encoding="utf-8")
        code, out = run(d)
        if code == 0:
            failures.append("a sentence missing from the named group passed")
        elif "09-combined-page.txt does not print" not in out:
            failures.append("the second group's failure does not name its artifact: " + out)

        # 8. A refused run: the sentence is owed by the refusal document, and a declaration pointed back at the
        # design report is refused rather than read - the page must not be made to print a report for a design it
        # refused, which is the fix this rule exists to stop.
        d = folder(root, "refused-against-report")
        (d / "02-report.txt").write_text("a design report that should not exist\n" + REFUSAL + "\n", encoding="utf-8")
        (d / "refused.txt").write_text("status=UNSUPPORTED_CASE\ndocument=08-continuity-report.pdf\n", encoding="utf-8")
        (d / "07-required-report-strings.txt").write_text(
            "# strings p must print in the exported report\n" + REFUSAL + "\n", encoding="utf-8")
        code, out = run(d)
        if code == 0:
            failures.append("a refused run accepted a design report as its evidence")
        elif "refused the design" not in out:
            failures.append("the refusal rule is not named in the failure: " + out)

        # 9. The same refused run, declaring against the refusal document, passes: the rule is about which file is
        # owed, not about refusing the sentence.
        d = folder(root, "refused-against-record")
        (d / "refused.txt").write_text("status=UNSUPPORTED_CASE\ndocument=08-continuity-report.pdf\n", encoding="utf-8")
        one_page_pdf(d / "08-continuity-report.pdf", textwrap.wrap(REFUSAL, 78))
        (d / "07-required-report-strings.txt").write_text(
            "# strings p must print in the exported report\n# artifact: 08-continuity-report.pdf\n" + REFUSAL + "\n",
            encoding="utf-8")
        code, out = run(d)
        if code != 0:
            failures.append("a refused run declaring its sentence against the refusal document failed: " + out)

        # 10. Negative control: neither a sentence nor a reason is still a failure.
        d = folder(root, "neither")
        (d / "01-page.txt").write_text("a dump\n", encoding="utf-8")
        code, out = run(d)
        if code == 0 or "neither required strings nor why" not in out:
            failures.append("a page that declares nothing is not refused: " + out)
    finally:
        shutil.rmtree(root, ignore_errors=True)

    for f in failures:
        print("FAIL " + f)
    print("required-strings artifact case test: " + ("OK" if not failures else "%d failed" % len(failures)))
    return 1 if failures else 0


if __name__ == "__main__":
    sys.exit(main())
