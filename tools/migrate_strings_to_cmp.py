#!/usr/bin/env python3
"""Android strings.xml -> Compose Multiplatform composeResources (values, values-ar).

Usage: python3 tools/migrate_strings_to_cmp.py [app_res_dir] [out_dir]
Defaults: app/src/main/res -> shared/ui/src/commonMain/composeResources

What it does
  * copies <string> entries unchanged (CMP reads the same XML; \\' and \\n escapes are supported)
  * rewrites non-positional specs (%s, %d) to positional (%1$s, %2$d) so argument order is explicit
  * rewrites float specs (%.1f, %2$.2f) to %N$s, because CMP string resources only substitute text.
    The call site must pass a pre-formatted string. Every such key is listed in docs/ios_string_float_keys.txt.
  * fails (exit 1) if en and ar differ in key set or in placeholder count per key
  * fails on constructs CMP does not support: plurals, string-array, xliff, CDATA
"""
import re, sys, os
import xml.etree.ElementTree as ET

res = sys.argv[1] if len(sys.argv) > 1 else "app/src/main/res"
out = sys.argv[2] if len(sys.argv) > 2 else "shared/ui/src/commonMain/composeResources"
LOCALES = {"values": "en", "values-ar": "ar"}
SPEC = re.compile(r"%(?:(\d+)\$)?(\.\d+)?([sdf])")
problems, float_keys, data = [], {}, {}

def convert(key, text, loc):
    n = [0]
    def sub(m):
        pos, prec, conv = m.groups()
        if pos is None:
            n[0] += 1
            pos = str(n[0])
        if conv == "f":
            float_keys.setdefault(key, set()).add(f"{loc}:{prec or '.6'}")
            return f"%{pos}$s"
        return f"%{pos}${conv}"
    return SPEC.sub(sub, text)

for d, loc in LOCALES.items():
    p = os.path.join(res, d, "strings.xml")
    raw = open(p, encoding="utf-8").read()
    for bad in ("<plurals", "<string-array", "xliff", "CDATA"):
        if bad in raw:
            problems.append(f"{d}: unsupported construct {bad}")
    root = ET.fromstring(raw)
    data[loc] = {}
    for e in root.findall("string"):
        if e.get("translatable") == "false" and loc == "ar":
            continue
        data[loc][e.get("name")] = e.text or ""

en, ar = data["en"], data["ar"]
for k in sorted(set(en) ^ set(ar)):
    problems.append(f"key only in {'en' if k in en else 'ar'}: {k}")
for k in sorted(set(en) & set(ar)):
    a = len(SPEC.findall(en[k])); b = len(SPEC.findall(ar[k]))
    if a != b:
        problems.append(f"placeholder count differs for {k}: en={a} ar={b}")

def esc(s):
    return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;") if "&amp;" not in s and "&lt;" not in s else s

for d, loc in LOCALES.items():
    os.makedirs(os.path.join(out, d), exist_ok=True)
    with open(os.path.join(out, d, "strings.xml"), "w", encoding="utf-8") as f:
        f.write('<?xml version="1.0" encoding="utf-8"?>\n<resources>\n')
        for k in sorted(data[loc]):
            v = convert(k, data[loc][k], loc)
            f.write(f'    <string name="{k}">{esc(v)}</string>\n')
        f.write("</resources>\n")
with open(os.path.join("docs", "ios_string_float_keys.txt"), "w") as f:
    for k in sorted(float_keys):
        f.write(f"{k}\t{','.join(sorted(float_keys[k]))}\n")
print(f"en={len(en)} ar={len(ar)} float_keys={len(float_keys)} problems={len(problems)}")
for p_ in problems[:40]:
    print("PROBLEM:", p_)
sys.exit(1 if problems else 0)
