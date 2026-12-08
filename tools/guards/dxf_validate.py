#!/usr/bin/env python3
"""Validate the DXFs the app produced.

Skill 6 in the master plan: load, audit, layer inventory, entity counts, bbox against the frame, ASCII-only text.

Two things this script must never do, both of which it used to do: exit 0 after examining nothing, and skip its checks
when a dependency is missing. The CI job used to point it at a directory that held no .dxf files, so the loop body never
ran; a guard that cannot fail is a false statement about the drawings. It is now pointed at the directory the unit tests
write into (app/build/dxf-samples, written by DxfSampleExportTest), and an empty directory is a failure.
"""
import sys
import pathlib

FRAME_LAYER = "SHEET"


def fail(message):
    print(f"FAIL: {message}")
    return False


def text_entities(msp):
    out = []
    for e in msp:
        kind = e.dxftype()
        if kind == "TEXT":
            out.append((kind, e.dxf.text, e))
        elif kind == "MTEXT":
            out.append((kind, e.plain_text(), e))
    return out


def bbox_of(entity):
    """Entity extents, or None when they cannot be computed."""
    try:
        from ezdxf import bbox as ezbbox
        ext = ezbbox.extents([entity])
        if ext.has_data:
            return (ext.extmin.x, ext.extmin.y, ext.extmax.x, ext.extmax.y)
    except Exception:
        pass
    try:
        p = entity.dxf.insert
        h = getattr(entity.dxf, "height", 0.0) or 0.0
        return (p.x, p.y, p.x, p.y + h)
    except Exception:
        return None


def frame_bbox(doc):
    """Bounding box of the largest closed polyline on the frame layer, or None when the sheet has no frame."""
    best = None
    best_area = 0.0
    for e in doc.modelspace():
        if e.dxftype() != "LWPOLYLINE" and e.dxftype() != "POLYLINE":
            continue
        if not e.dxf.layer.upper() == FRAME_LAYER:
            continue
        closed = getattr(e, "closed", False) or (getattr(e.dxf, "flags", 0) & 1) == 1
        if not closed:
            continue
        pts = [(p[0], p[1]) for p in e.get_points()] if e.dxftype() == "LWPOLYLINE" else [(v.dxf.location.x, v.dxf.location.y) for v in e.vertices]
        if not pts:
            continue
        xs = [p[0] for p in pts]
        ys = [p[1] for p in pts]
        area = (max(xs) - min(xs)) * (max(ys) - min(ys))
        if area > best_area:
            best_area = area
            best = (min(xs), min(ys), max(xs), max(ys))
    return best


def validate_dxf(file_path):
    p = pathlib.Path(file_path)
    if not p.exists():
        return fail(f"DXF file not found: {file_path}")
    try:
        import ezdxf
    except ImportError:
        return fail("the ezdxf package is not installed; it is required to validate DXF files")
    try:
        doc = ezdxf.readfile(str(p))
    except Exception as e:
        return fail(f"{p.name} failed to load: {e}")

    auditor = doc.audit()
    if len(auditor.errors) > 0:
        return fail(f"{p.name} audit errors: {auditor.errors}")

    msp = doc.modelspace()
    entity_count = len(msp)
    layers = [layer.dxf.name for layer in doc.layers]
    print(f"OK: {p.name} loaded. Layers: {len(layers)}. Modelspace entities: {entity_count}")
    if entity_count == 0:
        return fail(f"{p.name} has no entities in the modelspace")

    texts = text_entities(msp)
    if not texts:
        return fail(f"{p.name} carries no text: nothing on this sheet can be read")
    print(f"OK: {p.name} text entities: {len(texts)}")

    # ASCII-only text: the exporter writes the drawing in English, so a non-ASCII byte is either a translation leaking
    # into the sheet or a glyph the DXF reader will render as a box.
    for kind, value, _ in texts:
        try:
            value.encode("ascii")
        except UnicodeEncodeError:
            bad = next(c for c in value if ord(c) > 127)
            return fail(f"{p.name}: {kind} carries a non-ASCII character U+{ord(bad):04X} in its text")

    # Bounding box against the frame: a part sheet has no frame, and then there is nothing to compare against.
    frame = frame_bbox(doc)
    if frame is None:
        print(f"OK: {p.name} has no frame polyline on layer {FRAME_LAYER}: bbox check not applicable to this drawing")
        return True
    fx0, fy0, fx1, fy1 = frame
    outside = 0
    for kind, value, e in texts:
        box = bbox_of(e)
        if box is None:
            continue
        x0, y0, x1, y1 = box
        if x0 < fx0 - 1.0 or y0 < fy0 - 1.0 or x1 > fx1 + 1.0 or y1 > fy1 + 1.0:
            outside += 1
            if outside <= 5:
                print(f"  outside frame: {kind} at ({x0:.1f},{y0:.1f})-({x1:.1f},{y1:.1f}) frame ({fx0:.1f},{fy0:.1f})-({fx1:.1f},{fy1:.1f})")
    if outside:
        return fail(f"{p.name}: {outside} text entity(ies) leave the sheet frame")
    print(f"OK: {p.name} frame {fx0:.1f},{fy0:.1f} to {fx1:.1f},{fy1:.1f}; every text inside it")
    return True


def main():
    if len(sys.argv) < 2:
        print("Usage: python dxf_validate.py <dxf_file_or_directory>")
        sys.exit(1)

    target = pathlib.Path(sys.argv[1])
    if not target.exists():
        print(f"FAIL: {target} does not exist; the guard has nothing to read")
        sys.exit(1)

    if target.is_dir():
        files = sorted(target.rglob("*.dxf"))
        if not files:
            print(f"FAIL: no .dxf files under {target}: the guard examined nothing, which is not a pass")
            sys.exit(1)
        # The dependency is checked only once there is something to validate, so an empty directory fails on its own
        # reason rather than on a missing package.
        global ezdxf
        try:
            import ezdxf
        except ImportError:
            print("FAIL: the ezdxf package is not installed. It is a required dependency of this guard: without it")
            print("      nothing is validated and the job would report a pass over drawings it never opened.")
            print("      Install it (pip install ezdxf).")
            sys.exit(1)
        print(f"examining {len(files)} DXF file(s) under {target}")
        success = True
        for dxf in files:
            if not validate_dxf(dxf):
                success = False
    else:
        success = validate_dxf(target)

    sys.exit(0 if success else 1)


if __name__ == "__main__":
    main()
