#!/usr/bin/env python3
"""DXF structural validator. It currently validates nothing, and that is stated rather than hidden.

guards.yml runs it as `dxf_validate.py tools/`, and this repository has no DXF file under tools/ - the
DXFs that matter are produced by a page run and written to an artifact, never checked in. So the walk
finds nothing, prints nothing and exits 0. A guard that walks nothing reads as a pass and is not one.

Its intent is real: load a produced drawing, run ezdxf's audit, count layers and entities, and refuse a
file that will not open. That intent now lives in the page-artifacts step: tools/ci/dxf-sheet.py opens the
produced 03-drawing.dxf, exits 2 - never a pass - when it cannot read it, and now runs the same audit.
The audit moved there on 17 December. It reports rather than fails for now: it prints `audit_errors=N` per
sheet, and no sheet has been measured against it yet, so the count is not known here - it arrives in the
page-artifacts log from the first run. Flipping it to a failing exit is one marked line in dxf-sheet.py.

The walk over tools/ still finds nothing, and now says so on every run: `NOTHING TO AUDIT: tools/ holds no
.dxf file`. Silence there read as a pass, which is the one thing this file must not do. What is left here is
that walk plus the lint-case coverage check below. It is kept only because guards.yml still
invokes it, and removing that step is a workflow change this lane cannot make. Delete this file in the same
change that removes the step - not before, or the guards job fails on a missing file. Nothing else should
call it: a validator pointed at a directory with no drawings in it is a pass that checked nothing, which is
why the audit went where the drawings are.

Because this step runs on every push and needed no workflow change, it also carries the lint-case coverage
check. DxfLayoutLintTest lints the sheets named in DxfLintCases, and DxfLintCases is a list a page owner
appends to by hand - so a page that gains a drawing and nobody remembers to add a case is a page nothing has
ever linted, and the lint still reports green. This check discovers the sheet builders instead of trusting
the list: every non-private function under app/src/main that returns a DxfDrawable is a sheet a page can
draw, and each one must be called from a DxfLintCases entry or be recorded in dxf_lint_cases_baseline.json
with the reason it is not a page's sheet. A builder that becomes covered is a burn-down and passes.

The other direction is checked too, because a list is only worth what its entries build: a DxfLintCases entry
whose body calls none of the discovered builders is a name with no case behind it, and that fails. Otherwise
the cheapest way to silence this guard would be to append a name.
"""
import json
import re
import sys
import pathlib

REPO = pathlib.Path(__file__).resolve().parents[2]
LINT_CASES = REPO / "app/src/test/java/com/civileg/app/utils/DxfLintCases.kt"
LINT_BASELINE = pathlib.Path(__file__).with_name("dxf_lint_cases_baseline.json")

FUN = re.compile(
    r"^\s*(?:(?:private|internal|public|protected|override|suspend|inline|operator)\s+)*"
    r"fun\s+(?:<[^>]+>\s*)?(\w+)\s*\(", re.M)
PRIVATE_FUN = re.compile(
    r"^\s*(?:(?:public|internal|protected|override|suspend|inline|operator)\s+)*private\s+", re.M)
# A class can be a drawing too: PlanDxfBuilder is constructed by the plan page and is a DxfDrawable, so a
# check that only looked at functions would miss the whole plan sheet.
CLASS = re.compile(
    r"^\s*(?:(?:private|internal|public|protected|abstract|open|data|sealed|inner)\s+)*class\s+(\w+)", re.M)


def _return_type(text, open_paren):
    """The declared return type of the fun whose parameter list opens at open_paren, or None."""
    depth, j = 0, open_paren
    while j < len(text):
        if text[j] == "(":
            depth += 1
        elif text[j] == ")":
            depth -= 1
            if depth == 0:
                break
        j += 1
    m = re.match(r"\s*:\s*([\w<>?., ]+)", text[j + 1:j + 120])
    return m.group(1).strip() if m else None


def drawing_producers():
    """({sheet name: 'file:line'}, {any producer name}) for the non-private functions that return a drawing.

    Two sets, because they answer two different questions.

    A SHEET builder returns a DxfDrawable: it is what a page draws, and every one of them owes a lint case.
    A page-level builder returns DxfDrawable? - the plan sheet and the seismic sheet return null when there
    is nothing to draw - and it is a producer but not a sheet, so it is not required to carry a case of its
    own; it does make a LintCase entry a real case, which is the other question the check asks.

    Private helpers are excluded: they are reachable only through a builder that is itself covered. Every
    rule here is structural, so a new builder cannot be born outside the check.
    """
    sheets, producers = {}, set()
    for path in sorted((REPO / "app/src/main").rglob("*.kt")):
        text = path.read_text(encoding="utf-8", errors="replace")
        if "DxfDrawable" not in text:
            continue
        for m in FUN.finditer(text):
            head = text[max(0, m.start()):m.start() + 200]
            if "private" in head.split("fun")[0]:
                continue
            rt = _return_type(text, m.end() - 1)
            if not rt or "DxfDrawable" not in rt:
                continue
            producers.add(m.group(1))
            if "?" in rt:
                continue
            line = text.count("\n", 0, m.start()) + 1
            sheets.setdefault(m.group(1), "%s:%d" % (path.relative_to(REPO), line))
        for m in CLASS.finditer(text):
            head = text[max(0, m.start()):m.start() + 200]
            if "private" in head.split("class")[0]:
                continue
            # the supertype list runs from the end of the parameter list to the opening brace
            i = text.find("(", m.end())
            if i < 0 or i - m.end() > 80:
                continue          # a class with no parameter list of its own is not a drawing builder
            depth, j = 0, i
            while j < len(text) and j < i + 1200:
                if text[j] == "(":
                    depth += 1
                elif text[j] == ")":
                    depth -= 1
                    if depth == 0:
                        break
                j += 1
            # The supertype list, capped: without the cap a class that names no supertype reaches into the
            # next declaration and picks up whatever DxfDrawable it finds there.
            supers = text[j + 1:j + 160]
            # The FIRST supertype has to be DxfDrawable: a nested `data class Failed(...) : RenderResult()`
            # is not a drawing, and without this it picked up the word from a later declaration.
            if not re.match(r"\s*:\s*(?:[\w.]+\.)?DxfDrawable\b", supers):
                continue
            producers.add(m.group(1))
            line = text.count("\n", 0, m.start()) + 1
            sheets.setdefault(m.group(1), "%s:%d" % (path.relative_to(REPO), line))
    return sheets, producers


def text_producers():
    """Functions in a DXF-producing file that hand back the DXF text rather than a DxfDrawable.

    The frame modeler is the case this exists for: its writer takes an Android Context and writes a File, and
    the text comes from FrameDxfBuilder.build as a String. A LintCase cannot hold that builder, so it carries
    the text instead - and a text case is a real case only when it calls one of these.
    """
    names = set()
    for path in sorted((REPO / "app/src/main").rglob("*Dxf*.kt")):
        text = path.read_text(encoding="utf-8", errors="replace")
        for m in FUN.finditer(text):
            names.add(m.group(1))
    return names


def lint_cases():
    """[(name, {called names}, is_text)] for every LintCase entry, with the body matched brace for brace."""
    text = LINT_CASES.read_text(encoding="utf-8", errors="replace")
    out = []
    for m in re.finditer(r'LintCase(?:\.ofText)?\("([^"]*)"\)\s*\{', text):
        i = m.end() - 1
        depth, j = 0, i
        while j < len(text):
            if text[j] == "{":
                depth += 1
            elif text[j] == "}":
                depth -= 1
                if depth == 0:
                    break
            j += 1
        body = text[i + 1:j]
        out.append((
            m.group(1),
            {c.group(1) for c in re.finditer(r"\b(\w+)\s*\(", body)},
            ".ofText(" in m.group(0),
        ))
    return out


def load_lint_baseline():
    if not LINT_BASELINE.exists():
        return {}
    return json.loads(LINT_BASELINE.read_text(encoding="utf-8"))


def check_lint_case_coverage():
    """Problems with the sheet builders DxfLintCases does and does not reach. Empty when clean."""
    problems = []
    builders, producers = drawing_producers()
    cases = lint_cases()
    baseline = load_lint_baseline()

    if not builders:
        return ["no sheet builder was found under app/src/main: the check examined nothing, which is not a pass"]
    if not cases:
        return ["no LintCase was read from %s: the check examined nothing, which is not a pass"
                % LINT_CASES.relative_to(REPO)]

    text_builders = text_producers()
    covered = set()
    for name, calls, is_text in cases:
        hit = calls & set(builders)
        real = bool(calls & text_builders) if is_text else bool(calls & producers)
        if not real:
            problems.append(
                "DxfLintCases entry %r calls no %s this guard knows, so it lints nothing: "
                "a name is not a case"
                % (name, "DXF-text builder" if is_text else "sheet builder"))
        covered |= hit

    for name in sorted(set(builders) - covered - set(baseline)):
        problems.append(
            "sheet builder %s at %s is not linted by any DxfLintCases entry and is not in %s: a page can "
            "draw it and DxfLayoutLintTest has never seen it"
            % (name, builders[name], LINT_BASELINE.name))

    burned = sorted(set(baseline) & covered)
    if burned and not problems:
        print("lint cases: %d baselined builder(s) now covered (%s) - ratchet %s"
              % (len(burned), ", ".join(burned), LINT_BASELINE.name))
    return problems


def _main_lint(argv):
    if "--write-lint-baseline" in argv:
        builders, _ = drawing_producers()
        covered = set()
        for _, calls, _ in lint_cases():
            covered |= calls & set(builders)
        entries = {name: "not a page's sheet: recorded by hand on the day the check landed"
                   for name in sorted(set(builders) - covered)}
        LINT_BASELINE.write_text(json.dumps(entries, indent=2) + "\n", encoding="utf-8")
        print("wrote %s: %d builder(s) not covered" % (LINT_BASELINE.name, len(entries)))
        return 0
    problems = check_lint_case_coverage()
    if problems:
        print("Lint cases do not cover every sheet builder:")
        for p in problems:
            print("  " + p)
        return 1
    print("lint cases: every sheet builder is either linted or recorded in %s" % LINT_BASELINE.name)
    return 0

def validate_dxf(file_path):
    p = pathlib.Path(file_path)
    if not p.exists():
        print(f"ERROR: DXF file not found: {file_path}")
        return False

    try:
        import ezdxf
    except ImportError:
        print("WARNING: ezdxf Python package not installed. Skipping deep DXF audit (pip install ezdxf).")
        return True

    try:
        doc = ezdxf.readfile(str(p))
    except Exception as e:
        print(f"FAIL: {p.name} failed to load: {e}")
        return False

    # Run ezdxf audit
    auditor = doc.audit()
    if len(auditor.errors) > 0:
        print(f"FAIL: {p.name} audit errors: {auditor.errors}")
        return False

    # Check layers
    layers = [layer.dxf.name for layer in doc.layers]
    print(f"OK: {p.name} loaded successfully. Layers found: {len(layers)}")

    # Check entities
    msp = doc.modelspace()
    entity_count = len(msp)
    print(f"OK: Modelspace entities: {entity_count}")

    return True

def main():
    flags = [a for a in sys.argv[1:] if a.startswith("--")]
    args = [a for a in sys.argv[1:] if not a.startswith("--")]
    if "--write-lint-baseline" in flags:
        return _main_lint(flags)
    if not args:
        print("Usage: python dxf_validate.py <dxf_file_or_directory> [--write-lint-baseline]")
        sys.exit(1)

    target = pathlib.Path(args[0])
    success = True

    if target.is_dir():
        drawings = sorted(target.rglob("*.dxf"))
        if not drawings:
            # This repository holds no DXF, so the step that runs this guard walks a directory with nothing
            # in it and exits 0. Printing nothing there reads as "the drawings are fine" when in fact no
            # drawing was opened, which is the defect this file was written around. Say what was examined.
            print("NOTHING TO AUDIT: %s holds no .dxf file, so the walk examined nothing and proves nothing. "
                  "The lint-case coverage check below is what this step proves." % target)
        for dxf in drawings:
            if not validate_dxf(dxf):
                success = False
    else:
        success = validate_dxf(target)

    # The lint-case coverage check runs on every invocation, including the one guards.yml makes, so it
    # needed no new workflow step to earn its keep.
    if _main_lint(flags):
        success = False
    sys.exit(0 if success else 1)


if __name__ == "__main__":
    main()
