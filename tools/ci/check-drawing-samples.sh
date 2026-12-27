#!/usr/bin/env bash
# Copyright (c) 2026 Ahmed Magdy. All rights reserved.
# Proprietary and confidential. No copying, modification, distribution,
# or use in training any AI model without written permission.

# Fail if the normal UI-test run produced no drawing evidence or omitted a manifest page/file type.
set -euo pipefail

ROOT="${1:-}"
MANIFEST="${2:-tools/ci/drawing-samples-manifest.txt}"
if [[ -z "$ROOT" ]]; then
  echo "FAIL: usage: check-drawing-samples.sh <drawing-samples-dir> [manifest]" >&2
  exit 1
fi
if [[ ! -d "$ROOT" ]]; then
  echo "FAIL: drawing samples path is missing or not a directory: $ROOT" >&2
  exit 1
fi
if [[ ! -f "$MANIFEST" ]]; then
  echo "FAIL: drawing samples manifest is missing: $MANIFEST" >&2
  exit 1
fi

TOTAL_FILES=$(find "$ROOT" -type f -size +0c -print | wc -l | tr -d ' ')
if [[ "$TOTAL_FILES" -eq 0 ]]; then
  echo "FAIL: no non-empty files under $ROOT; drawing-samples artifact set is empty" >&2
  exit 1
fi

PAGES=0
CHECKS=0
while read -r PAGE_ID FOLDER EXTENSIONS; do
  [[ -z "${PAGE_ID:-}" || "$PAGE_ID" == \#* ]] && continue
  if [[ -z "${FOLDER:-}" || -z "${EXTENSIONS:-}" ]]; then
    echo "FAIL: malformed manifest line for page '$PAGE_ID' in $MANIFEST" >&2
    exit 1
  fi
  PAGE_DIR="$ROOT/$FOLDER"
  if [[ ! "$FOLDER" =~ ^[a-z0-9_-]+$ || ! "$EXTENSIONS" =~ ^[a-z0-9,]+$ ]]; then
    echo "FAIL: malformed page folder or extension list for '$PAGE_ID' in $MANIFEST" >&2
    exit 1
  fi
  if [[ ! -d "$PAGE_DIR" ]]; then
    echo "FAIL: page '$PAGE_ID' has no sample folder: $PAGE_DIR" >&2
    exit 1
  fi
  PAGES=$((PAGES + 1))
  IFS=',' read -r -a REQUIRED_EXTENSIONS <<< "$EXTENSIONS"
  for EXT in "${REQUIRED_EXTENSIONS[@]}"; do
    if ! find "$PAGE_DIR" -maxdepth 1 -type f -name "*.$EXT" -size +0c -print -quit | grep -q .; then
      echo "FAIL: page '$PAGE_ID' has no non-empty .$EXT evidence in $PAGE_DIR" >&2
      exit 1
    fi
    CHECKS=$((CHECKS + 1))
  done
done < "$MANIFEST"

if [[ "$PAGES" -eq 0 ]]; then
  echo "FAIL: no page obligations in drawing samples manifest: $MANIFEST" >&2
  exit 1
fi
echo "OK: checked $PAGES page folders and $CHECKS required file types under $ROOT ($TOTAL_FILES non-empty files found)"
