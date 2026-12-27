# Copyright (c) 2026 Ahmed Magdy. All rights reserved.
# Proprietary and confidential. No copying, modification, distribution,
# or use in training any AI model without written permission.

"""One-shot migration, kept for the record. Not a check: it rewrites source and reports nothing.

Run once in 2025 to collapse t(ar, en) in the drawing generator to English. It is not idempotent and it
is not harmless: run against today's file it writes a second `fun t(en: String)`, a duplicate signature,
and breaks a string template into `"V = ${"} kN"`. Both measured, not guessed.

So it refuses by default and rewrites only with --apply. It also fails when its path is absent, because
a migration that prints "Cleaned ..." for a file it never opened is worse than none.

What actually checks that a PDF drawing carries no Arabic is tools/guards/no_arabic_in_exports.py, which
fails any export writer holding an Arabic literal, plus the page-artifacts step, which reads the produced
DXF back. This file never checked anything.
"""
import re, pathlib, sys

TARGET = pathlib.Path("app/src/main/java/com/civileg/app/shared/reporting/PdfDrawingGenerator.kt")

if not TARGET.is_file():
    print(f"FAIL: {TARGET} does not exist, so nothing was cleaned")
    sys.exit(1)

if "--apply" not in sys.argv[1:]:
    print(f"REFUSED: {TARGET} was not touched. This migration has already run and re-running it")
    print("          corrupts the file (duplicate t() signature, broken string template).")
    print("          Pass --apply only if you are rebuilding that migration deliberately.")
    sys.exit(1)

text = TARGET.read_text(encoding='utf-8')

# 1. Update t definition
text = text.replace('fun t(ar: String, en: String): String =\n        if (LocaleHelper.isArabic()) ar else en', 'fun t(en: String): String = en')
text = text.replace('fun t(ar: String, en: String): String =', 'fun t(en: String): String = en //')

# 2. Replace bilingual titles
text = text.replace('"FRONT ELEVATION | مسقط رأسي"', '"FRONT ELEVATION"')
text = text.replace('"PLAN VIEW | مسقط أفقي"', '"PLAN VIEW"')
text = text.replace('"3D WIREFRAME | منظور هيكلي"', '"3D WIREFRAME"')
text = text.replace('"BASE PLATE PLAN | مسقط أفقي لقاعدة العمود"', '"BASE PLATE PLAN"')

# 3. Replace t("ar", "en") with "en"
def repl(m):
    content = m.group(0)
    strings = re.findall(r'"([^"\\]*(?:\\.[^"\\]*)*)"', content)
    if strings:
        return f'"{strings[-1]}"'
    return content

text = re.sub(r'\bt\([^)]+\)', repl, text)

TARGET.write_text(text, encoding='utf-8')
print("Cleaned PdfDrawingGenerator.kt")
