#!/usr/bin/env python3
"""no_arabic_indic_digits must fail on a second converter and pass on Arabic prose.

The guard exists because the app had six private converters and they disagreed about the
thousands separator. A test that only ever saw it pass would repeat the defect one level up, so
this plants the conversion, the prose that must not be reported, and the block-range check that
asks a different question.

Run: python3 tools/guards/test_no_arabic_indic_digits_case.py
"""
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

GUARD = Path(__file__).with_name("no_arabic_indic_digits.py")

CONVERTER = """package com.civileg.app.utils

fun toLatin(character: Char): Char = when (character) {
    in '\\u0660'..'\\u0669' -> ('0' + (character - '\\u0660'))
    else -> character
}
"""

HEX_CONVERTER = """package com.civileg.app.utils

fun toLatin(code: Int): Int = if (code in 0x0660..0x0669) code - 0x0660 + '0'.code else code
"""

ARABIC_PROSE = """package com.civileg.app.domain

object Notes {
    // البند ٤-٢-٢-١-٦ and ٠٫١٥٪ are correct Arabic; the guard is about arithmetic on the digit
    val note = "أدنى نسبة ٠٫١٥٪ من مقطع الويب، والبند ٤-٢-٢-١-٦"
}
"""

BLOCK_RANGE = """package com.civileg.app.utils

fun hasArabic(text: String) = text.any { it.code in 0x0600..0x06FF }
"""

NUMERIC_TEXT = """package com.civileg.app.utils

object NumericText {
    fun digitsToLatin(text: String) = text.map { if (it in '\\u0660'..'\\u0669') ('0' + (it - '\\u0660')) else it }.joinToString("")
}
"""


def run_guard(files, ceiling=3):
    tree = Path(tempfile.mkdtemp(prefix="no-arabic-digits-"))
    try:
        for rel, text in files.items():
            path = tree / rel
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(text, encoding="utf-8")
        for root in ("app/src/main", "core"):
            (tree / root).mkdir(parents=True, exist_ok=True)
        dest = tree / "tools" / "guards" / "no_arabic_indic_digits.py"
        dest.parent.mkdir(parents=True, exist_ok=True)
        shutil.copy(GUARD, dest)
        (tree / "tools" / "guards" / "arabic_indic_digits_baseline.json").write_text(
            '{"excused_ceiling": %d}\n' % ceiling, encoding="utf-8")
        return subprocess.run([sys.executable, str(dest)], capture_output=True, text=True, cwd=str(tree))
    finally:
        shutil.rmtree(tree, ignore_errors=True)


def main():
    failures = []
    checks = []

    def check(name, condition, detail=""):
        checks.append(name)
        print(("ok   " if condition else "FAIL ") + name + (("  [" + detail + "]") if not condition and detail else ""))
        if not condition:
            failures.append(name)

    plain = "app/src/main/java/com/civileg/app/utils/ProbePlain.kt"

    # 1. The conversion fails, and the output names the file and the line.
    result = run_guard({plain: CONVERTER})
    check("a second converter exits non-zero", result.returncode != 0, "exit %d" % result.returncode)
    check("the failure names the file", "ProbePlain.kt" in result.stdout, result.stdout[-300:])
    check("the failure names the line", "ProbePlain.kt:4" in result.stdout, result.stdout[-300:])

    # 2. The same conversion written with hex code points fails too.
    result = run_guard({plain: HEX_CONVERTER})
    check("a hex-code-point converter exits non-zero", result.returncode != 0, "exit %d" % result.returncode)

    # 3. Arabic prose carrying Arabic-Indic digits passes: the character is not the defect.
    result = run_guard({plain: ARABIC_PROSE})
    check("Arabic prose exits zero", result.returncode == 0, "exit %d  %s" % (result.returncode, result.stdout[-300:]))

    # 4. A block-range test is not a conversion.
    result = run_guard({plain: BLOCK_RANGE})
    check("a block-range check exits zero", result.returncode == 0, "exit %d  %s" % (result.returncode, result.stdout[-300:]))

    # 5. The one implementation is allowed.
    numeric = "app/src/main/java/com/civileg/app/utils/NumericText.kt"
    result = run_guard({numeric: NUMERIC_TEXT, plain: ARABIC_PROSE})
    check("NumericText itself exits zero", result.returncode == 0, "exit %d  %s" % (result.returncode, result.stdout[-300:]))

    # 6. A tree with no Kotlin at all is a silence, and it fails.
    result = run_guard({})
    check("an empty tree exits non-zero", result.returncode != 0, "exit %d" % result.returncode)

    # 7. A comment is not code.
    commented = plain.replace("fun toLatin", "// in '\\u0660'..'\\u0669' -> x\nfun toLatin").replace(
        "    in '\\u0660'..'\\u0669' -> ('0' + (character - '\\u0660'))\n", "")
    result = run_guard({plain: commented})
    check("the conversion in a comment exits zero", result.returncode == 0, "exit %d  %s" % (result.returncode, result.stdout[-300:]))

    # 8. The excused entries are a ceiling, not an equality: a tree whose baseline allows fewer
    #    than the guard excuses must fail, so adding a second converter cannot ride on a green gate.
    result = run_guard({plain: ARABIC_PROSE}, ceiling=2)
    check("an excused count above the ceiling exits non-zero", result.returncode != 0, "exit %d" % result.returncode)

    # 9. A stale entry - excused but no longer converting - is a failure too, so the list burns down
    #    rather than sitting there after the defect is fixed.
    sheet = "app/src/main/java/com/civileg/app/utils/SheetGlyphs.kt"
    result = run_guard({sheet: ARABIC_PROSE, plain: ARABIC_PROSE}, ceiling=3)
    check("an excused file with no conversion exits non-zero", result.returncode != 0, "exit %d  %s" % (result.returncode, result.stdout[-300:]))

    # 10. And when the entries are real, the run says how many it is excusing and against what.
    result = run_guard({plain: ARABIC_PROSE}, ceiling=3)
    check("the run prints the excused count and its ceiling",
          "excused of a ceiling 3" in result.stdout, result.stdout[-300:])

    if failures:
        print("\nFAILED: %d case(s): %s" % (len(failures), ", ".join(failures)))
        return 1
    print("\nAll %d checks pass." % len(checks))
    return 0


if __name__ == "__main__":
    sys.exit(main())
