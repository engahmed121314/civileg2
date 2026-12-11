import importlib.util
from pathlib import Path

spec = importlib.util.spec_from_file_location(
    "check", Path(__file__).with_name("text_split_equivalence.py"))
check = importlib.util.module_from_spec(spec)
spec.loader.exec_module(check)

# ── the fixture that started this ────────────────────────────────────────────
# One citation, not a pair: the slash joins two code names, and the splitter cut
# it in the middle. The token check is blind to it (every number survives), so
# the bracket rule is what must catch it.
MANGLED_OLD = '                "(ACI 318 / SBC 304 \u0627\u0644\u0628\u0646\u062f 22.5.3.3)"'
MANGLED_NEW = '                LocaleHelper.text("SBC 304 \u0627\u0644\u0628\u0646\u062f 22.5.3.3)", "(ACI 318")'

# ── real lines from the batches, kept verbatim so the tool cannot drift ──────
CLEAN = {
    "guard message": (
        '            "flange dimensions must be non-negative / \u0623\u0628\u0639\u0627\u062f \u0627\u0644\u0634\u0641\u0629 \u064a\u062c\u0628 \u0623\u0646 \u062a\u0643\u0648\u0646 \u063a\u064a\u0631 \u0633\u0627\u0644\u0628\u0629"',
        '            LocaleHelper.text("\u0623\u0628\u0639\u0627\u062f \u0627\u0644\u0634\u0641\u0629 \u064a\u062c\u0628 \u0623\u0646 \u062a\u0643\u0648\u0646 \u063a\u064a\u0631 \u0633\u0627\u0644\u0628\u0629", "flange dimensions must be non-negative")',
    ),
    "guard with a clause reference": (
        '                "Ta = 0.1 N (12.8.2.4.2) applies only where the seismic force-resisting system is entirely concrete or steel moment frames / \u0627\u0644\u0645\u0639\u0627\u062f\u0644\u0629 12-19 \u0644\u0644\u0625\u0637\u0627\u0631\u0627\u062a \u0641\u0642\u0637"',
        '                LocaleHelper.text("\u0627\u0644\u0645\u0639\u0627\u062f\u0644\u0629 12-19 \u0644\u0644\u0625\u0637\u0627\u0631\u0627\u062a \u0641\u0642\u0637", "Ta = 0.1 N (12.8.2.4.2) applies only where the seismic force-resisting system is entirely concrete or steel moment frames")',
    ),
    "message with a type parameter": (
        '            "This footing type ($type) is not designed from the single-column footing page: the inputs it needs are not collected here. Use its dedicated screen; no isolated-footing substitute is issued. / \u0647\u0630\u0627 \u0627\u0644\u0646\u0648\u0639 \u0645\u0646 \u0627\u0644\u0642\u0648\u0627\u0639\u062f \u0644\u0627 \u064a\u064f\u0635\u0645\u0651\u0645 \u0645\u0646 \u0634\u0627\u0634\u0629 \u0627\u0644\u0642\u0627\u0639\u062f\u0629 \u0627\u0644\u0645\u0646\u0641\u0635\u0644\u0629\u061b \u0627\u0633\u062a\u062e\u062f\u0645 \u0627\u0644\u0634\u0627\u0634\u0629 \u0627\u0644\u0645\u062e\u0635\u0635\u0629 \u0644\u0647 \u0648\u0644\u0627 \u062a\u064f\u0635\u062f\u0631 \u0646\u062a\u064a\u062c\u0629 \u0628\u062f\u064a\u0644\u0629."',
        '            LocaleHelper.text("\u0647\u0630\u0627 \u0627\u0644\u0646\u0648\u0639 \u0645\u0646 \u0627\u0644\u0642\u0648\u0627\u0639\u062f \u0644\u0627 \u064a\u064f\u0635\u0645\u0651\u0645 \u0645\u0646 \u0634\u0627\u0634\u0629 \u0627\u0644\u0642\u0627\u0639\u062f\u0629 \u0627\u0644\u0645\u0646\u0641\u0635\u0644\u0629\u061b \u0627\u0633\u062a\u062e\u062f\u0645 \u0627\u0644\u0634\u0627\u0634\u0629 \u0627\u0644\u0645\u062e\u0635\u0635\u0629 \u0644\u0647 \u0648\u0644\u0627 \u062a\u064f\u0635\u062f\u0631 \u0646\u062a\u064a\u062c\u0629 \u0628\u062f\u064a\u0644\u0629.", "This footing type ($type) is not designed from the single-column footing page: the inputs it needs are not collected here. Use its dedicated screen; no isolated-footing substitute is issued.")',
    ),
}


def main() -> int:
    bad = []

    problems = check.problems_for(MANGLED_OLD, MANGLED_NEW)
    kinds = [kind for kind, _ in problems]
    broken = [lit for kind, detail in problems if kind == "broken half" for lit in detail]
    ok = kinds.count("broken half") == 1 and len(broken) == 2
    print(("ok   " if ok else "FAIL ") + "flag    the mangled citation, two unclosed halves")
    if not ok:
        print("       problems were: %s" % problems)
        bad.append("mangled citation")

    for name, (old, new) in CLEAN.items():
        problems = check.problems_for(old, new)
        ok = not problems
        print(("ok   " if ok else "FAIL ") + "clean   " + name)
        if not ok:
            print("       problems were: %s" % problems)
            bad.append(name)

    print("%d fixture(s) failed" % len(bad))
    return 1 if bad else 0


if __name__ == "__main__":
    raise SystemExit(main())
