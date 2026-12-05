#!/usr/bin/env bash
# Artifact ratchet: fail the run when a page in the manifest publishes less than it owes.
#
# Usage: check-artifacts.sh [manifest] [drawing-root] [toolbox-root]
# The message names the page and the missing type, because the person reading a red run is usually
# looking at a page they did not touch.
#
# No `set -e` on purpose: the checker accumulates every failure and reports them together. Every command
# below is one whose failure this script has decided about; a later edit must keep that true.
set -u

MANIFEST="${1:-tools/ci/artifact-manifest.txt}"
DRAW_ROOT="${2:-app/build/drawing-samples}"
TOOL_ROOT="${3:-app/build/toolbox-samples}"

if [ ! -f "$MANIFEST" ]; then
  echo "::error::artifact ratchet: manifest not found: $MANIFEST"
  exit 1
fi

fail=0
checked=0
uncovered=0

has_type() { # dir, glob -> 0 when a non-empty match exists
  local dir="$1" pat="$2" f
  for f in "$dir"/$pat; do
    if [ -s "$f" ]; then return 0; fi
  done
  return 1
}

# The not-yet-covered list is a manifest comment; counting it here makes the gap a number in every run.
UNCOVERED_LINE="$(grep -m1 '^# *uncovered:' "$MANIFEST" || true)"
UNCOVERED_NAMES="${UNCOVERED_LINE#*:}"
read -r -a UNCOVERED <<< "$UNCOVERED_NAMES"
uncovered=${#UNCOVERED[@]}

while read -r root folder types; do
  case "${root:-}" in
    ''|\#*) continue ;;
  esac
  if [ -z "${folder:-}" ] || [ -z "${types:-}" ]; then
    echo "::error::artifact ratchet: malformed manifest line: $root $folder $types"
    fail=1
    continue
  fi

  case "$root" in
    drawing) dir="$DRAW_ROOT/$folder" ;;
    toolbox) dir="$TOOL_ROOT" ;;
    *) echo "::error::artifact ratchet: unknown root '$root' for page '$folder'"; fail=1; continue ;;
  esac

  checked=$((checked + 1))
  IFS=',' read -r -a want <<< "$types"
  for t in "${want[@]}"; do
    case "$t" in
      frames|pdf|dump) ;;
      *) echo "::error::artifact ratchet: unknown type '$t' for page '$folder'"; fail=1; continue ;;
    esac

    # A toolbox page writes <tool>-<orientation>.png at the root, so its frames are named, not globbed;
    # every other type is checked with the same tool-name prefix so the type list means the same thing
    # for both roots.
    if [ "$root" = "toolbox" ]; then
      if [ "$t" = "frames" ]; then
        for orientation in portrait landscape; do
          if [ ! -s "$dir/$folder-$orientation.png" ]; then
            echo "::error::artifact ratchet: toolbox '$folder' published no frames ($folder-$orientation.png)"
            fail=1
          fi
        done
        continue
      fi
      case "$t" in
        pdf)  pat="$folder-*.pdf" ;;
        dump) pat="$folder-*-result.txt" ;;
      esac
      if ! has_type "$dir" "$pat"; then
        echo "::error::artifact ratchet: toolbox '$folder' published no $t (no non-empty $pat under $dir)"
        fail=1
      fi
      continue
    fi

    case "$t" in
      frames) pat='*.png' ;;
      pdf)    pat='*.pdf' ;;
      dump)   pat='*-result.txt' ;;
    esac
    if ! has_type "$dir" "$pat"; then
      echo "::error::artifact ratchet: page '$folder' published no $t (no non-empty $pat under $dir)"
      fail=1
    fi
  done
done < "$MANIFEST"

# A page on the uncovered list that publishes evidence anyway is the moment to add it to the manifest.
for name in "${UNCOVERED[@]}"; do
  if has_type "$DRAW_ROOT/$name" '*.png' || has_type "$DRAW_ROOT/$name" '*.pdf' || has_type "$DRAW_ROOT/$name" '*-result.txt'; then
    echo "::warning::artifact ratchet: '$name' is on the not-yet-covered list but published evidence - add it to the manifest with the types it now owes"
  fi
done

if [ "$checked" -eq 0 ]; then
  echo "::error::artifact ratchet: the manifest names no pages, so a green run would prove nothing"
  fail=1
fi

if [ "$fail" -ne 0 ]; then
  echo "artifact ratchet: FAILED - see the lines above; each names the page and what it did not publish"
else
  echo "artifact ratchet: ok - $checked pages published everything they owe, $uncovered still uncovered"
fi
exit "$fail"
