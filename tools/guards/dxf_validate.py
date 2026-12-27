#!/usr/bin/env python3
# Copyright (c) 2026 Ahmed Magdy. All rights reserved.
# Proprietary and confidential. No copying, modification, distribution,
# or use in training any AI model without written permission.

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

What is left here is the walk over tools/, which finds nothing. It is kept only because guards.yml still
invokes it, and removing that step is a workflow change this lane cannot make. Delete this file in the same
change that removes the step - not before, or the guards job fails on a missing file. Nothing else should
call it: a validator pointed at a directory with no drawings in it is a pass that checked nothing, which is
why the audit went where the drawings are.
"""
import sys
import pathlib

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
    if len(sys.argv) < 2:
        print("Usage: python dxf_validate.py <dxf_file_or_directory>")
        sys.exit(1)

    target = pathlib.Path(sys.argv[1])
    success = True

    if target.is_dir():
        for dxf in target.rglob("*.dxf"):
            if not validate_dxf(dxf):
                success = False
    else:
        success = validate_dxf(target)

    sys.exit(0 if success else 1)

if __name__ == "__main__":
    main()
