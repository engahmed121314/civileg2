"""Pins check-mark-overlap.py in both directions on one real sheet.

The real direction: the beam sheet's three schedule marks are found, at the coordinates measured off that exact
file, bracketed by the rows the panel drew - the topmost by the frame's own polyline rather than a row line.
The synthetic direction: a mark placed on a shape is reported as an overlap, with the layer named.

A checker that only ever reports zero has not been shown to work, and a checker that fires on a clean sheet is
worse than none. This test fails if either direction stops holding.

  python3 tools/ci/check-mark-overlap-test.py
"""
import importlib.util
import os
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
CHECKER = os.path.join(HERE, 'check-mark-overlap.py')
FIXTURE = os.path.join(HERE, 'fixtures', '03-drawing-beam.dxf')

# Measured off the fixture itself: artifact 18047605815, run 52287189127.
EXPECTED_MARKS = [(4168.57, 64.29), (2959.05, 64.29), (1749.52, 64.29)]


def load_checker():
    spec = importlib.util.spec_from_file_location('check_mark_overlap', CHECKER)
    mod = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(mod)
    return mod


def failing(msg):
    print('FAIL: ' + msg)
    return 1


def main():
    if not os.path.exists(FIXTURE):
        return failing('fixture missing: ' + FIXTURE)
    mod = load_checker()
    rc = 0

    real = mod.check(FIXTURE, verbose=False)
    if 'error' in real:
        return failing('the fixture produced no panel frame: ' + real['error'])

    got = sorted([(round(r['mark'][1], 2), round(r['mark'][2], 2)) for r in real['rows']], reverse=True)
    want = sorted([(y, r) for (y, r) in EXPECTED_MARKS], reverse=True)
    if got != want:
        rc = failing('marks found %s, expected %s' % (got, want))
    else:
        print('ok: three marks at %s' % (got,))

    top = max(real['rows'], key=lambda r: r['mark'][1])
    if top['band'] is None or abs(top['band'][0] - real['frame'][3]) > 0.01:
        rc = failing('the topmost mark is not bracketed by the frame polyline (band %s, frame top %.2f)'
                     % (top['band'], real['frame'][3]))
    else:
        print('ok: the topmost mark is bracketed by the frame polyline at %.2f' % real['frame'][3])

    if real['hits']:
        rc = failing('the fixture reports %d overlap(s) on a clean sheet: %s' % (len(real['hits']), real['hits']))
    else:
        print('ok: the clean sheet reports no overlap')

    # Synthetic: put a mark exactly on a shape segment inside the top band, and it must be caught.
    ents = mod.entities(mod.pairs(FIXTURE))
    top_band = top['band']
    target = None
    fx0, fy0, fx1, fy1 = real['frame'][0], real['frame'][1], real['frame'][2], real['frame'][3]
    for (x1, y1, x2, y2, lay) in mod.segments(ents):
        if lay in ('TEXT', 'DIMENSIONS'):
            continue
        # The same rule the checker pairs by: inside the panel, not merely in the same band. A segment of another
        # view that happens to share the band is not a shape this cell can collide with.
        if not (fx0 <= min(x1, x2) and max(x1, x2) <= fx1):
            continue
        if top_band[1] <= min(y1, y2) and max(y1, y2) <= top_band[0]:
            target = (x1, y1, x2, y2, lay)
            break
    if target is None:
        return failing('no shape segment inside the topmost row to build the synthetic case from')

    x1, y1, x2, y2, lay = target
    mx, my = (x1 + x2) / 2.0, (y1 + y2) / 2.0
    lines = open(FIXTURE, encoding='utf-8', errors='replace').read().split('\n')
    circle = ['0', 'CIRCLE', '8', 'TEXT', '10', '%.4f' % mx, '20', '%.4f' % my, '30', '0', '40', '10.0']
    lines = lines[:2] + circle + lines[2:]          # after the header pair, before the first entity
    tmp = FIXTURE + '.synthetic.dxf'
    open(tmp, 'w', encoding='utf-8').write('\n'.join(lines))
    try:
        synth = mod.check(tmp, verbose=False)
        if len(synth['hits']) != 1:
            rc = failing('the synthetic overlap produced %d finding(s), expected exactly 1' % len(synth['hits']))
        elif synth['hits'][0][4] != lay:
            rc = failing('the overlap names layer %s, expected %s' % (synth['hits'][0][4], lay))
        else:
            print('ok: a mark placed on a %s shape is reported, at distance %.2f' % (lay, synth['hits'][0][3]))
    finally:
        os.remove(tmp)

    return rc


if __name__ == '__main__':
    sys.exit(main())
