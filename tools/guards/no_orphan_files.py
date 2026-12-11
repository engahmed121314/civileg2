#!/usr/bin/env python3
"""Guard: no orphan source file - a file whose top-level declarations nothing reads.

The dead-type row that started this asked whether the pair of dead engines in
core/engineering (UnifiedTankDesign, UnifiedRetainingWallDesign) was the shape
of a problem. It was. A count of "top-level types nothing references" was said
to be 117, and the pair was said to be the visible end of it. Both numbers were
wrong, because both were counted by name: the same name counted twice across
packages, and a dead file invisible when its type shares a name with a live one.
UnifiedTankDesign.kt hid behind TankType and UnifiedRetainingWallDesign.kt behind
RetainingWallInput, so the count reported both as used.

This guard resolves every name through the referencing file's own imports, its
wildcard imports and its own package, compares fully-qualified names, and counts
files rather than names, because a file is the unit that gets deleted.

Numbers, measured, with the tree named:
  cb80ee793 (master): 632 production .kt files, 1090 top-level types, 403
    top-level functions and properties, 25 orphan files holding 48
    declarations - including both dead engines.
  3526e84fe (master plus the two deletions): 630 production files, 1083 types,
    25 orphan files holding 49 declarations. The two engines are gone, and two
    entity files, CalculationEntities and ConcreteEntities, appear, because
    those engines were their only readers.
  214 types are excluded as framework-instantiated on both trees and reported
    separately, so the exclusion is visible rather than silent.

That is the proof this guard is worth having: on the same tree a name-based
count called both engines live, and the file count barely moves when the
membership of the dead set changes.

An earlier sweep of the same trees, counting names by text, reported 14 orphan
files. This guard reports 25. All fourteen are inside the twenty-five; the
eleven it could not see include both dead engines. The gap is not effort and it
is not a mistake to be tidied away - it is the instrument. A count that cannot
resolve an import cannot name the file that gets deleted.

Known pre-existing orphans live in orphan_files_baseline.json, one entry per
file with the number of its unreferenced top-level declarations, and must burn
down. The guard fails on (a) any orphan NOT in the baseline, (b) any baseline
entry that has been fixed, and (c) any baselined file that grew another
unreferenced declaration - so the baseline can only shrink.

A private top-level declaration is skipped: it cannot be named outside its own
file, so "nothing outside references it" says nothing about whether it is dead.
A test class is skipped for the same reason: the runner instantiates it. Test
sources are still read as referencing files, so a type only a test uses is
still used.

Run: python3 tools/guards/no_orphan_files.py
"""
import json
import re
import sys
from pathlib import Path

ROOT = Path.cwd()
# Every source set counts as a referencing file: a type used only by a flavor,
# a debug build or a test is still used. Only app/src/*/src/main-like
# production sources can themselves be orphans.
SOURCE_SETS = ("app/src/*", "core/*/src/*")
TEST_SETS = ("test", "androidTest")
SKIP_DIRS = {"build", ".gradle", "generated", ".idea"}
BASELINE = Path(__file__).with_name("orphan_files_baseline.json")

# Annotations whose classes are instantiated by generated code or by the
# framework, so no source file names them.
FRAMEWORK_ANNOTATIONS = {
    "Entity", "Dao", "Database", "TypeConverter", "DatabaseView",
    "Module", "Provides", "Binds", "BindsInstance", "IntoSet", "IntoMap",
    "InstallIn", "Component", "Subcomponent", "HiltViewModel",
    "HiltAndroidApp", "HiltAndroidTest", "AndroidEntryPoint", "Parcelize",
    "Keep", "JsonClass", "Serializable", "SerialName",
}

# Supertypes the platform instantiates for you.
FRAMEWORK_SUPERTYPES = (
    "AppCompatActivity", "FragmentActivity", "DialogFragment", "Fragment",
    "Activity", "Service", "IntentService", "BroadcastReceiver",
    "Application", "ContentProvider", "TileService", "WidgetProvider",
    "InputMethodService", "AccessibilityService", "ViewGroup", "FrameLayout",
    "LinearLayout", "ConstraintLayout", "RecyclerView.Adapter",
    "RecyclerView.ViewHolder", "Adapter", "ViewHolder", "CoroutineWorker",
    "Worker", "View", "InputMethod",
)

DECL_RE = re.compile(
    r"""^(?:@\w+(?:\([^)]*\))?\s+)*"""
    r"""(?P<mods>(?:(?:public|internal|private|protected|abstract|open|sealed|data|enum"""
    r"""|annotation|value|inner|inline|expect|actual|external|const|lateinit"""
    r"""|override|suspend|operator|infix|tailrec|vararg|companion)\s+)*)"""
    r"""(?P<kind>class|interface|object|typealias|fun|val|var)\s+"""
    r"""(?:<[^>]*>\s*)?(?P<name>[A-Za-z_]\w*)"""
)
TYPE_KINDS = {"class", "interface", "object", "typealias"}
PACKAGE_RE = re.compile(r"^\s*package\s+([\w.]+)", re.M)
IMPORT_RE = re.compile(r"^\s*import\s+([\w.*]+)(?:\s+as\s+(\w+))?", re.M)


def strip_code(text):
    """Kotlin source with comments and literal contents blanked out.

    Braces inside a comment or a literal are not structure, and a name inside
    one is not a reference: a comment that mentions a type does not keep the
    type alive. Newlines are preserved so line numbers stay true.

    A string template can hold a string of its own - "${map["k"]}" - so the
    scanner keeps a stack: a template's code is scanned as code until its brace
    closes, then the string resumes. Without that, one template with a quoted
    key ends the string early and everything after it is read as string
    content, which silently blanks the rest of the file and turns a live file
    into a reported orphan. That happened to SteelBasePlateDesign.kt.
    """
    out = []
    i, n = 0, len(text)
    state = "code"
    block_depth = 0
    tpl = 0
    stack = []  # literal states suspended inside a template

    def blank_newline(ch):
        if ch == "\n":
            out.append("\n")

    while i < n:
        c = text[i]
        if state == "code":
            if text.startswith("//", i):
                state = "line"
                i += 2
                continue
            if text.startswith("/*", i):
                state, block_depth = "block", 1
                i += 2
                continue
            if text.startswith('"""', i):
                state = "raw"
                i += 3
                continue
            if c == '"':
                state = "str"
                i += 1
                continue
            if c == "'":
                state = "char"
                i += 1
                continue
            if stack and c == "{":
                tpl += 1
            elif stack and c == "}":
                tpl -= 1
                if tpl == 0:
                    state = stack.pop()
                    i += 1
                    continue
            out.append(c)
            i += 1
            continue
        if state == "line":
            if c == "\n":
                state = "code"
                out.append("\n")
            i += 1
            continue
        if state == "block":
            if text.startswith("/*", i):
                block_depth += 1
                i += 2
                continue
            if text.startswith("*/", i):
                block_depth -= 1
                i += 2
                if block_depth == 0:
                    state = "code"
                continue
            blank_newline(c)
            i += 1
            continue
        if state == "str":
            if c == "\\":
                i += 2
                continue
            if c == "\n":
                state = "code"
                out.append("\n")
                i += 1
                continue
            if c == '"':
                state = "code"
                i += 1
                continue
            if c == "$" and i + 1 < n and text[i + 1] == "{":
                stack.append("str")
                state, tpl = "code", 1
                i += 2
                continue
            i += 1
            continue
        if state == "raw":
            if text.startswith('"""', i):
                state = "code"
                i += 3
                continue
            if c == "$" and i + 1 < n and text[i + 1] == "{":
                stack.append("raw")
                state, tpl = "code", 1
                i += 2
                continue
            blank_newline(c)
            i += 1
            continue
        if state == "char":
            if c == "\\":
                i += 2
                continue
            if c == "'" or c == "\n":
                state = "code"
                if c == "\n":
                    out.append("\n")
                i += 1
                continue
            i += 1
            continue
    return "".join(out)


def declarations(code):
    """Top-level declarations of a file: name -> (kind, annotations, header).

    Top-level means outside every brace and every parenthesis: a primary
    constructor's parameters span lines with no brace in sight, and without the
    parenthesis count each of them looks like a top-level val. A class nested in
    another class is reachable only through its outer name, so the outer name is
    what a reference has to name.
    """
    found = {}
    braces = 0
    parens = 0
    pending = []
    header_parts = []
    for line in code.splitlines():
        stripped = line.strip()
        top = braces == 0 and parens == 0
        if top and stripped.startswith("@"):
            pending.append(stripped[1:].split("(")[0].split(":")[0].strip())
        elif top and stripped:
            m = DECL_RE.match(stripped)
            if m:
                header_parts = [stripped]
                mods = m.group("mods") or ""
                found.setdefault(
                    m.group("name"),
                    (m.group("kind"), list(pending), header_parts, "private" in mods.split()),
                )
                pending = []
            elif header_parts and not stripped.startswith((")", "}", ",")):
                header_parts = []
            if not m and not stripped.endswith(",") and not stripped.startswith((")", "}")):
                pending = []
        elif header_parts and stripped:
            header_parts.append(stripped)
        braces += line.count("{") - line.count("}")
        parens += line.count("(") - line.count(")")
        braces = max(braces, 0)
        parens = max(parens, 0)
    return found


def xml_names():
    """Simple names the manifest and resource XMLs name, so a view inflated from
    a layout is not called an orphan."""
    names = set()
    for pattern in ("app/src/main/AndroidManifest.xml", "app/src/main/res/**/*.xml"):
        for path in ROOT.glob(pattern):
            try:
                text = path.read_text(encoding="utf-8", errors="ignore")
            except OSError:
                continue
            for m in re.finditer(r'(?:android:name|class)\s*=\s*"([\w.$]+)"', text):
                names.add(m.group(1).rsplit(".", 1)[-1])
            for m in re.finditer(r"<([\w.]+\.[\w.$]+)", text):
                names.add(m.group(1).rsplit(".", 1)[-1])
    return names


def is_framework(name, kind, annotations, header, xml):
    if name in xml:
        return True
    if any(a in FRAMEWORK_ANNOTATIONS for a in annotations):
        return True
    head = " ".join(header) if isinstance(header, list) else header
    if kind in TYPE_KINDS and re.search(r":\s*[^{]*\b(" + "|".join(FRAMEWORK_SUPERTYPES) + r")\b", head):
        return True
    return False


def collect():
    files = {}
    dirs = []
    for pattern in SOURCE_SETS:
        dirs.extend(p for p in ROOT.glob(pattern) if p.is_dir())
    for base in sorted(dirs):
        for path in base.rglob("*.kt"):
            if SKIP_DIRS & set(path.parts):
                continue
            rel = path.relative_to(ROOT).as_posix()
            text = path.read_text(encoding="utf-8", errors="ignore")
            code = strip_code(text)
            pkg = PACKAGE_RE.search(code)
            imports = [(m.group(1), m.group(2)) for m in IMPORT_RE.finditer(code)]
            files[rel] = {
                "package": pkg.group(1) if pkg else "",
                "imports": imports,
                "code": code,
                "decls": declarations(code),
            }
    return files


def build_index(files):
    """Reverse index: name -> files that mention it, so no declaration has to
    be compared against every file in the tree (627 files, ~1000 declarations,
    and a per-declaration scan of the whole tree does not finish)."""
    by_name = {}
    by_fqn = {}
    by_import = {}
    by_package = {}
    wildcarders = {}
    for rel, f in files.items():
        for tok in set(re.findall(r"[A-Za-z_]\w*", f["code"])):
            by_name.setdefault(tok, set()).add(rel)
        for fqn in set(re.findall(r"\b(?:[a-z_]\w*\.)+[A-Z]\w*", f["code"])):
            by_fqn.setdefault(fqn, set()).add(rel)
        for imp, _alias in f["imports"]:
            if imp.endswith(".*"):
                wildcarders.setdefault(imp[:-2], set()).add(rel)
                continue
            parts = imp.split(".")
            for i in range(1, len(parts)):
                by_import.setdefault(".".join(parts[:i]), set()).add(rel)
            by_import.setdefault(imp, set()).add(rel)
        by_package.setdefault(f["package"], set()).add(rel)
    return by_name, by_fqn, by_import, by_package, wildcarders


def referenced(decl_file, name, files, index):
    """True when some file other than the declaring one can reach `name`.

    A name reaches a file through: the same package, an explicit import of the
    declaring file or of the declaration, a wildcard import of the declaring
    package, a nested import under the declaration, or a fully-qualified mention.
    Names are resolved to fully-qualified ones, so a live type in another package
    that happens to share the name cannot keep this file alive.
    """
    by_name, by_fqn, by_import, by_package, wildcarders = index
    pkg = files[decl_file]["package"]
    fqn = f"{pkg}.{name}" if pkg else name
    others = lambda s: s - {decl_file}
    if others(by_name.get(name, set())) & by_package.get(pkg, set()):
        return True
    if others(by_name.get(name, set())) & wildcarders.get(pkg, set()):
        return True
    if others(by_import.get(fqn, set())):
        return True
    if others(by_fqn.get(fqn, set())):
        return True
    return False


def main():
    files = collect()
    index = build_index(files)
    xml = xml_names()
    type_count = 0
    fun_count = 0
    excluded = []
    orphans = {}
    # Candidates are production sources only. Test sources are read as
    # referencing files - a type only a test uses is still referenced - but a
    # test class is instantiated by the runner, so it is never an orphan.
    candidates = {
        rel: f
        for rel, f in files.items()
        if not any(f"/src/{t}/" in rel for t in TEST_SETS)
    }
    for rel, f in sorted(candidates.items()):
        dead = {}
        considered = 0
        live = False
        for name, (kind, annotations, header, is_private) in f["decls"].items():
            if is_private:
                # A private top-level declaration can only be named inside its
                # own file, so "nothing outside references it" says nothing
                # about whether it is dead. The file is judged on the
                # declarations that could be used from elsewhere.
                continue
            if kind in TYPE_KINDS:
                type_count += 1
            else:
                fun_count += 1
            if kind == "val" or kind == "var":
                continue
            considered += 1
            if is_framework(name, kind, annotations, header, xml):
                if kind in TYPE_KINDS:
                    excluded.append(f"{rel}: {name}")
                live = True
                continue
            if not referenced(rel, name, files, index):
                dead[name] = kind
        # The file is the unit that gets deleted, so a file is an orphan only
        # when nothing outside it references ANY of its declarations. One live
        # composable next to a dead helper does not make the file dead.
        if dead and len(dead) == considered and not live:
            orphans[rel] = dead

    baseline = {}
    if BASELINE.is_file():
        baseline = json.loads(BASELINE.read_text(encoding="utf-8"))

    current = {rel: len(dead) for rel, dead in orphans.items()}
    new = sorted(set(current) - set(baseline))
    fixed = sorted(set(baseline) - set(current))
    grown = sorted(r for r in set(current) & set(baseline) if current[r] != baseline[r])

    print(
        f"Orphan file guard: {type_count} top-level type(s) and {fun_count} top-level "
        f"function(s)/propert(ies) across {len(candidates)} production .kt file(s) "
        f"({len(files)} with tests); "
        f"{sum(current.values())} unreferenced declaration(s) in {len(current)} file(s) "
        f"({len(baseline)} baselined, {len(new)} new); "
        f"{len(excluded)} framework-instantiated type(s) excluded."
    )
    ok = True
    if new:
        ok = False
        print("FAIL: NEW orphan file(s) - no other file references any of their top-level declarations:")
        for rel in new:
            names = ", ".join(f"{k} {v}" for k, v in sorted(orphans[rel].items()))
            print(f"  {rel}  ({names})")
    if grown:
        ok = False
        print("FAIL: these baselined files grew another unreferenced declaration - update orphan_files_baseline.json only if it is a real orphan:")
        for rel in grown:
            print(f"  {rel}: baseline {baseline[rel]}, now {current[rel]} ({', '.join(sorted(orphans[rel]))})")
    if fixed:
        ok = False
        print("FAIL: these baseline entries are no longer orphans - remove them from orphan_files_baseline.json:")
        for rel in fixed:
            print(f"  {rel}")
    if ok:
        print(f"OK: no new orphan files ({len(current)} known, burning down).")
    return 0 if ok else 1


if __name__ == "__main__":
    sys.exit(main())
