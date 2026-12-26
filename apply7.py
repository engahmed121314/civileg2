import io, subprocess, sys

def run(cmd):
    return subprocess.run(cmd, shell=True, capture_output=True, text=True)

def patch_section():
    p = '/home/sandbox/civileg2/app/src/main/java/com/civileg/app/ui/compose/screens/Plan2DSectionScreen.kt'
    s = io.open(p, encoding='utf-8').read()
    old = """    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val boxHeight = maxOf(240.dp, minOf(520.dp, maxWidth / (spanX / spanY).toFloat()))"""
    new = """    BoxWithConstraints(Modifier.fillMaxWidth()) {
        // Held in a local: inside the Box below the width belongs to that box's own scope, and the outer one is not
        // reachable there. This is what broke the instrumentation compile on the diagnostic run of this branch.
        val boxWidth = maxWidth
        val boxHeight = maxOf(240.dp, minOf(520.dp, boxWidth / (spanX / spanY).toFloat()))"""
    if old not in s:
        raise SystemExit('box scope anchor missing')
    s = s.replace(old, new, 1)
    old = """        val density = LocalDensity.current
        val widthPx = with(density) { maxWidth.toPx() }
        val heightPx = with(density) { boxHeight.toPx() }"""
    new = """        val density = LocalDensity.current
        val widthPx = with(density) { boxWidth.toPx() }
        val heightPx = with(density) { boxHeight.toPx() }"""
    if old not in s:
        raise SystemExit('width px anchor missing')
    s = s.replace(old, new, 1)
    io.open(p, 'w', encoding='utf-8').write(s)
    print('section screen fixed')

def patch_stranded_case():
    p = '/home/sandbox/civileg2/app/src/androidTest/java/com/civileg/app/PageArtifactTest.kt'
    s = io.open(p, encoding='utf-8').read()
    old = '''            k.write(
                "12-stranded-room.txt",'''
    new = '''            k.write(
                "14-stranded-room.txt",'''
    if old not in s:
        raise SystemExit('stranded write anchor missing')
    s = s.replace(old, new, 1)
    old = """            k.tap(k.R_("plan2d_apply_grid"))
            val dump = k.dump("12-stranded-room")"""
    new = """            k.tap(k.R_("plan2d_apply_grid"))
            rule.waitForIdle()
            val dump = k.dump("12-stranded-room")"""
    if old not in s:
        raise SystemExit('stranded dump anchor missing')
    s = s.replace(old, new, 1)
    io.open(p, 'w', encoding='utf-8').write(s)
    print('stranded case fixed')

which = sys.argv[1]
if which == 'section':
    r = run('cd ~/civileg2 && git checkout -q feat/plan2d-section-facade')
    print('checkout', r.returncode, r.stderr[:200])
    patch_section()
    r = run('cd ~/civileg2 && git add -A && git commit -q -m "plan2d section: the drawing box width is held in a local, so the instrumentation sources compile" && git push -q origin feat/plan2d-section-facade && git rev-parse HEAD')
    print('commit+push', r.returncode, r.stdout.strip(), r.stderr[:200])
elif which == 'stranded':
    r = run('cd ~/civileg2 && git checkout -q fix/plan2d-stranded-room-named')
    print('checkout', r.returncode, r.stderr[:200])
    patch_stranded_case()
    r = run('cd ~/civileg2 && git add -A && git commit -q -m "plan2d stranded room: the case record no longer overwrites the dump it is about, and the dump waits for the grid to settle" && git push -q origin fix/plan2d-stranded-room-named && git rev-parse HEAD')
    print('commit+push', r.returncode, r.stdout.strip(), r.stderr[:200])
