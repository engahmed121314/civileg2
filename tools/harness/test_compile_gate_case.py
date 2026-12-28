#!/usr/bin/env python3
"""compile-gate.sh must refuse a compile that produced nothing, whatever the exit code says.

Each case below is a fake compiler, so the gate is proven without a Kotlin toolchain: a good compile, a
compile with an error line, a crash that exits 0 and writes nothing, a crash that exits 1, an empty output
directory, and a stack trace on a run that otherwise looks clean.

The case that matters is "a crash that exits 0 and writes nothing". A gate that greps only for ": error:"
passes it, which is how a lane reported a green on a compiler that never ran. This test asserts both halves:
the gate fails that case, and the grep-only check passes it - so the test would fail if the gate were ever
narrowed back to the grep.

Run: python3 tools/harness/test_compile_gate_case.py
"""
import os
import pathlib
import subprocess
import sys
import tempfile

HERE = pathlib.Path(__file__).resolve().parent
GATE = HERE / "compile-gate.sh"


def fake(tmp, name, body):
    path = pathlib.Path(tmp) / name
    path.write_text("#!/usr/bin/env bash\n" + body, encoding="utf-8")
    path.chmod(0o755)
    return path


def run_gate(outdir, command, artefact=None):
    args = [str(GATE), str(outdir)]
    if artefact:
        args += ["--artefact", str(artefact)]
    args += ["--", *map(str, command)]
    done = subprocess.run(args, capture_output=True, text=True)
    return done.returncode, done.stdout + done.stderr


def grep_only(command):
    """What the lanes' check used to be: run it, and call it clean when no line says ': error:'."""
    done = subprocess.run([*map(str, command)], capture_output=True, text=True)
    return 0 if ": error:" not in (done.stdout + done.stderr) else 1


def main():
    failures = []
    with tempfile.TemporaryDirectory() as tmp:
        tmp = pathlib.Path(tmp)

        good = fake(tmp, "good.sh", '''
out="$1"; mkdir -p "$out/pkg"; echo "class" > "$out/pkg/A.class"; echo "compiled 1 file"
''')

        errline = fake(tmp, "errline.sh", '''
out="$1"; mkdir -p "$out/pkg"; echo "class" > "$out/pkg/A.class"
echo "A.kt:3:5: error: unresolved reference: nope"; exit 1
''')

        crash_zero = fake(tmp, "crash_zero.sh", '''
echo "Exception in thread \\"main\\" java.lang.StackOverflowError"
echo "\\tat org.jetbrains.kotlin.cli.jvm.K2JVMCompiler.exec(K2JVMCompiler.kt:1)"
exit 0
''')

        crash_one = fake(tmp, "crash_one.sh", '''
echo "Exception in thread \\"main\\" java.lang.StackOverflowError" >&2
exit 1
''')

        empty_out = fake(tmp, "empty_out.sh", '''
out="$1"; mkdir -p "$out"; echo "ok"
''')

        # A real stack frame is a tab, then "at". printf writes the tab; echo would print a literal backslash-t.
        stack_but_clean = fake(tmp, "stack_but_clean.sh", '''
out="$1"; mkdir -p "$out/pkg"; echo "class" > "$out/pkg/A.class"
echo "warning: something odd"
printf '\\tat com.example.Thing.method(Thing.kt:12)\\n'
''')

        out = tmp / "classes"

        code, log = run_gate(out, [good, out])
        if code != 0 or "COMPILE GATE: OK" not in log or "1 class file" not in log:
            failures.append(f"a good compile should pass and name the artefact; exit {code}: {log.strip()[:300]}")

        code, log = run_gate(out, [errline, out])
        if code != 1 or "': error:'" not in log:
            failures.append(f"an error line should fail the gate; exit {code}: {log.strip()[:300]}")

        # The case the row exists for: a crash that exits 0 and writes nothing.
        crash_out = tmp / "crash-classes"
        code, log = run_gate(crash_out, [crash_zero, crash_out])
        if code != 1 or "does not exist" not in log:
            failures.append(f"a crash that exits 0 with no output should fail the gate; exit {code}: {log.strip()[:300]}")
        if grep_only([crash_zero, crash_out]) != 0:
            failures.append("the grep-only check should PASS the crash case - if it does not, this test is proving "
                            "the wrong thing and the row it documents no longer holds")

        code, log = run_gate(out, [crash_one, out])
        if code != 1 or "stack trace" not in log:
            failures.append(f"a crash with a stack trace should fail and say so; exit {code}: {log.strip()[:300]}")

        code, log = run_gate(tmp / "nothing", [empty_out, tmp / "nothing"])
        if code != 1 or "produced nothing" not in log:
            failures.append(f"an empty output directory should fail; exit {code}: {log.strip()[:300]}")

        code, log = run_gate(out, [stack_but_clean, out])
        if code != 1 or "stack trace" not in log:
            failures.append(f"a stack frame with no exception line should still fail; exit {code}: {log.strip()[:300]}")

        # An artefact path instead of a class directory: the pdf lane's shape, where the output is one file.
        pdf = tmp / "sheet.pdf"
        writer = fake(tmp, "writer.sh", 'echo "%PDF-1.4" > "$1"\n')
        code, log = run_gate(tmp / "unused", [writer, pdf], artefact=pdf)
        if code != 0 or "byte(s) in" not in log:
            failures.append(f"a non-empty artefact should pass and be measured; exit {code}: {log.strip()[:300]}")

        empty_pdf = fake(tmp, "empty_pdf.sh", ': > "$1"\n')
        code, log = run_gate(tmp / "unused", [empty_pdf, tmp / "blank.pdf"], artefact=tmp / "blank.pdf")
        if code != 1 or "empty" not in log:
            failures.append(f"an empty artefact should fail; exit {code}: {log.strip()[:300]}")

    if failures:
        print("compile-gate case test: FAILED")
        for f in failures:
            print("  " + f)
        return 1
    print("compile-gate case test: OK - a good compile passes and is measured; an error line, a crash that exits 0, "
          "a crash that exits 1, an empty output directory, a bare stack frame and an empty artefact all fail")
    return 0


if __name__ == "__main__":
    sys.exit(main())
