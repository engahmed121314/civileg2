"""Mark-circle versus bar-shape overlap, from the exported DXF.

Pairs every CIRCLE on the TEXT layer with the schedule row band its centre falls in, and compares that disc only
against segments on the shape layer inside the same band. The row bands come from the panel frame's own polyline
(top and bottom) plus the full-width row lines on DIMENSIONS; the shape layer is whatever the caller passed, so it
is taken from the segments present rather than assumed.
"""
import sys, math


def pairs(path):
    with open(path, encoding='utf-8', errors='replace') as f:
        lines = f.read().split('\n')
    out = []
    i = 0
    while i + 1 < len(lines):
        out.append((lines[i].strip(), lines[i + 1].rstrip('\r')))
        i += 2
    return out


def entities(ps):
    ents, cur = [], None
    for code, val in ps:
        if code == '0':
            if cur:
                ents.append(cur)
            cur = {'type': val.strip(), 'p': []}
        elif cur is not None:
            cur['p'].append((code, val.strip()))
    if cur:
        ents.append(cur)
    return ents


def fnum(v):
    try:
        return float(v)
    except ValueError:
        return None


def get(ent, code):
    for c, v in ent['p']:
        if c == code:
            return v
    return None


def layer(ent):
    return get(ent, '8') or '0'


def circles(ents):
    out = []
    for e in ents:
        if e['type'] != 'CIRCLE':
            continue
        x, y, r = fnum(get(e, '10') or ''), fnum(get(e, '20') or ''), fnum(get(e, '40') or '')
        if None not in (x, y, r):
            out.append((x, y, r, layer(e)))
    return out


def segments(ents):
    """(x1, y1, x2, y2, layer) for every LINE and every consecutive pair of a polyline's vertices."""
    out = []
    for e in ents:
        t = e['type']
        if t == 'LINE':
            x1, y1 = fnum(get(e, '10') or ''), fnum(get(e, '20') or '')
            x2, y2 = fnum(get(e, '11') or ''), fnum(get(e, '21') or '')
            if None not in (x1, y1, x2, y2):
                out.append((x1, y1, x2, y2, layer(e)))
        elif t in ('LWPOLYLINE', 'POLYLINE'):
            xs, ys = [], []
            for c, v in e['p']:
                if c == '10':
                    f = fnum(v)
                    if f is not None:
                        xs.append(f)
                elif c == '20':
                    f = fnum(v)
                    if f is not None:
                        ys.append(f)
            for a, b in zip(range(len(xs) - 1), range(1, len(xs))):
                out.append((xs[a], ys[a], xs[b], ys[b], layer(e)))
    return out


def closed_polys(ents):
    out = []
    for e in ents:
        if e['type'] not in ('LWPOLYLINE', 'POLYLINE'):
            continue
        flag = fnum(get(e, '70') or '0') or 0.0
        xs, ys = [], []
        for c, v in e['p']:
            if c == '10':
                f = fnum(v)
                if f is not None:
                    xs.append(f)
            elif c == '20':
                f = fnum(v)
                if f is not None:
                    ys.append(f)
        if len(xs) >= 4 and int(flag) & 1:
            out.append((min(xs), min(ys), max(xs), max(ys), layer(e)))
    return out


def seg_dist(px, py, ax, ay, bx, by):
    dx, dy = bx - ax, by - ay
    if dx == 0 and dy == 0:
        return math.hypot(px - ax, py - ay)
    t = ((px - ax) * dx + (py - ay) * dy) / (dx * dx + dy * dy)
    t = max(0.0, min(1.0, t))
    return math.hypot(px - (ax + t * dx), py - (ay + t * dy))


def check(path, verbose=True):
    ents = entities(pairs(path))
    polys = closed_polys(ents)
    if not polys:
        return {'path': path, 'error': 'no closed polyline: no panel frame to band the marks by'}
    # The panel frame is the largest closed polyline on DIMENSIONS, and the largest at all if that layer is absent.
    dims = [p for p in polys if p[4] == 'DIMENSIONS'] or polys
    fx0, fy0, fx1, fy1, flay = max(dims, key=lambda p: (p[2] - p[0]) * (p[3] - p[1]))

    # Row boundaries: full-width LINEs on the frame's layer, plus the frame's own top and bottom edges.
    bounds = {fy0, fy1}
    for x1, y1, x2, y2, lay in segments(ents):
        if lay != flay or abs(y1 - y2) > 1e-6:
            continue
        span = abs(x2 - x1)
        if span >= (fx1 - fx0) * 0.9 and fx0 - 1.0 <= min(x1, x2) and max(x1, x2) <= fx1 + 1.0:
            bounds.add(round(y1, 6))
    bounds = sorted(bounds, reverse=True)
    bands = list(zip(bounds, bounds[1:]))

    all_text = [c for c in circles(ents) if c[3] == 'TEXT']
    marks = [c for c in all_text if fx0 <= c[0] <= fx1 and fy0 <= c[1] <= fy1]
    # A shape is only a shape if it is inside the panel: a segment in the same band but outside the frame belongs to
    # another view on the sheet, and pairing a mark against it measures the sheet, not the cell.
    shape_segs = [(x1, y1, x2, y2, lay) for (x1, y1, x2, y2, lay) in segments(ents)
                  if lay not in ('TEXT', 'DIMENSIONS')
                  and fx0 <= min(x1, x2) and max(x1, x2) <= fx1]

    rows = []
    hits = []
    for (mx, my, mr, _lay) in marks:
        band = None
        for (top, bot) in bands:
            if bot <= my <= top:
                band = (top, bot)
                break
        if band is None:
            rows.append({'mark': (mx, my, mr), 'band': None, 'shapes': 0})
            continue
        top, bot = band
        inside = [(x1, y1, x2, y2, lay) for (x1, y1, x2, y2, lay) in shape_segs
                  if bot <= min(y1, y2) and max(y1, y2) <= top]
        best = None
        best_lay = None
        for (x1, y1, x2, y2, lay) in inside:
            d = seg_dist(mx, my, x1, y1, x2, y2)
            if best is None or d < best:
                best, best_lay = d, lay
        rows.append({'mark': (mx, my, mr), 'band': (top, bot), 'shapes': len(inside),
                     'nearest': best, 'nearest_layer': best_lay})
        if best is not None and best < mr:
            hits.append((mx, my, mr, best, best_lay, top, bot))

    # No row/mark count comparison: a band is a pair of consecutive full-width rules, and a cell draws rules of its
    # own inside itself, so bands outnumber rows (nine to three on the beam sheet). Counting them would report the
    # panel's own rules as rows without marks - it fired on 5 of the 8 sheets this was developed against, which is a
    # gate crying wolf, and it was removed rather than tuned.
    result = {'path': path, 'frame': (fx0, fy0, fx1, fy1, flay), 'bands': bands,
              'marks': len(marks), 'rows': rows, 'hits': hits,
              'text_circles_outside': len(all_text) - len(marks),
              'layers': sorted({s[4] for s in shape_segs})}
    if verbose:
        print('%s' % path.split('/')[-1])
        print('  frame %s layer %s, %d row bands, %d marks on TEXT (%d more TEXT circles outside the frame)'
              % (('%.1f,%.1f - %.1f,%.1f' % (fx0, fy0, fx1, fy1)), flay, len(bands), len(marks),
                 result['text_circles_outside']))
        for r in rows:
            m = r['mark']
            if r['band'] is None:
                print('    mark (%.2f, %.2f) r=%.2f  NO BAND - its centre is not inside any row' % m)
            else:
                print('    mark (%.2f, %.2f) r=%.2f  band %.2f..%.2f  %d shape segs  nearest %s on %s'
                      % (m[0], m[1], m[2], r['band'][1], r['band'][0], r['shapes'],
                         ('%.2f' % r['nearest']) if r['nearest'] is not None else '-',
                         r['nearest_layer']))
        print('  OVERLAPS: %d' % len(hits))
        for h in hits:
            print('    !! mark (%.2f, %.2f) r=%.2f crosses %s at distance %.2f (band %.2f..%.2f)'
                  % (h[0], h[1], h[2], h[4], h[3], h[6], h[5]))
    return result


if __name__ == '__main__':
    for p in sys.argv[1:]:
        check(p)
        print()
