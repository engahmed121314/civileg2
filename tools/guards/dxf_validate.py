#!/usr/bin/env python3
"""DXF structural validator. It currently validates nothing, and that is stated rather than hidden.

guards.yml runs it as `dxf_validate.py tools/`, and this repository has no DXF file under tools/ - the
DXFs that matter are produced by a page run and written to an artifact, never checked in. So the walk
finds nothing, prints nothing and exits 0. A guard that walks nothing reads as a pass and is not one.

Its intent is real: load a produced drawing, run ezdxf's audit, count layers and entities, and refuse a
file that will not open. That intent now lives in the page-artifacts step, where tools/ci/dxf-sheet.py
opens the produced 03-drawing.dxf and exits 2 - never a pass - when it cannot read it.

Kept rather than deleted, deliberately: the audit itself is not yet in that step, so deleting this would
lose the intent rather than move it. Delete it in the same change that adds the audit to dxf-sheet.py.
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
