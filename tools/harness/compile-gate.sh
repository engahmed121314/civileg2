#!/usr/bin/env bash
# compile-gate.sh - run a compile and refuse to call it a pass unless it produced something.
#
#   ./compile-gate.sh <outdir> -- <compile command...>
#
# Exit 0 only when all four hold:
#
#   1. the command exited 0;
#   2. its output carries no line matching ": error:";
#   3. <outdir> exists and holds at least one class file (or, with --artefact <path>, that path
#      exists and is not empty);
#   4. its output carries no exception or stack frame - no "Exception in thread", no line starting
#      with a tab and "at ".
#
# Why four and not one. Every lane's compile check used to be a grep for ": error:", and a compiler
# that never found its sources, or died in its own analyzer, prints no error lines at all - so the
# grep reports a clean run and the lane reports a green. A crash is neither a clean exit nor an error
# line: it is a stack trace on stderr and an empty output directory. The four conditions together are
# the smallest set that names the artefact and proves it exists.
#
# The rule underneath, which is the one worth carrying: a check must name the artefact it measured and
# prove the artefact exists. The same shape has appeared here as a DXF validator on an empty directory,
# a lint that wrote none of its sheets, a sweep shard on an empty map, a glyph checker reading zero
# callouts, a test asserting a total of zero, and a compiler that never ran.
#
# --artefact <path>  check that path instead of looking for class files in <outdir>
# --log <path>       keep the combined output there (default: a temporary file, printed on failure)
set -uo pipefail

usage() {
    echo "usage: $0 <outdir> [--artefact <path>] [--log <path>] -- <command...>" >&2
    exit 2
}

[ $# -ge 3 ] || usage
OUT=$1; shift
ARTEFACT=""
LOG=""
while [ $# -gt 0 ]; do
    case "$1" in
        --artefact) ARTEFACT=${2:-}; shift 2 ;;
        --log) LOG=${2:-}; shift 2 ;;
        --) shift; break ;;
        *) usage ;;
    esac
done
[ $# -ge 1 ] || usage
[ -n "$OUT" ] || usage

TMPLOG=$(mktemp "${TMPDIR:-/tmp}/compile-gate.XXXXXX")
KEEP=${LOG:-$TMPLOG}

"$@" >"$TMPLOG" 2>&1
STATUS=$?

problems=()

if [ "$STATUS" -ne 0 ]; then
    problems+=("exit $STATUS: the command did not succeed")
fi

if grep -q ': error:' "$TMPLOG"; then
    problems+=("compiler errors: $(grep -c ': error:' "$TMPLOG") line(s) matching ': error:'")
fi

if [ -n "$ARTEFACT" ]; then
    if [ ! -s "$ARTEFACT" ]; then
        problems+=("artefact: $ARTEFACT does not exist or is empty")
    else
        measured="$(wc -c <"$ARTEFACT" | tr -d ' ') byte(s) in $ARTEFACT"
    fi
else
    if [ ! -d "$OUT" ]; then
        problems+=("artefact: $OUT does not exist")
    else
        count=$(find "$OUT" -name '*.class' -type f 2>/dev/null | wc -l | tr -d ' ')
        if [ "$count" -eq 0 ]; then
            problems+=("artefact: $OUT holds no class files - the compile produced nothing")
        else
            measured="$count class file(s) in $OUT"
        fi
    fi
fi

if grep -qE 'Exception in thread|^[[:space:]]+at [A-Za-z_$][A-Za-z0-9_$.]*\(' "$TMPLOG"; then
    first=$(grep -m1 -E 'Exception in thread|^[[:space:]]+at [A-Za-z_$]' "$TMPLOG")
    problems+=("crash: the output carries a stack trace (${first#"${first%%[![:space:]]*}"})")
fi

if [ ${#problems[@]} -gt 0 ]; then
    echo "COMPILE GATE: FAILED"
    for p in "${problems[@]}"; do echo "  - $p"; done
    echo "  output: $KEEP"
    if [ -z "$LOG" ]; then
        echo "  --- first 20 lines ---"
        head -20 "$TMPLOG" | sed 's/^/  /'
    fi
    [ -n "$LOG" ] || rm -f "$TMPLOG"
    exit 1
fi

echo "COMPILE GATE: OK - exit 0, no ': error:' line, no stack trace, $measured"
[ -n "$LOG" ] || rm -f "$TMPLOG"
exit 0
