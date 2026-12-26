import io, subprocess

def run(cmd):
    return subprocess.run(cmd, shell=True, capture_output=True, text=True)

r = run('cd ~/civileg2 && git checkout -q fix/plan2d-stranded-room-named')
print('checkout', r.returncode, r.stderr[:200])

p = '/home/sandbox/civileg2/app/src/androidTest/java/com/civileg/app/PageArtifactTest.kt'
s = io.open(p, encoding='utf-8').read()

old = """            k.tap(k.R_("plan2d_draw_rooms"))
            k.tap(k.R_("plan2d_room_bedroom"))
            k.scrollTo(hasTestTag("plan2d_canvas"))
            node(1, 0); node(2, 0); node(2, 1); node(1, 1); node(1, 0)"""
new = """            // Room mode is a toggle, and the rooms step above left it on. Tapping it blindly turns it off, and then every
            // corner tap lands on the drawing as a placement instead of as a corner: run 49850345216 drew no second room
            // at all. The hint only exists while room mode is on, so the page itself says whether the toggle is needed.
            k.tap(k.R_("plan2d_room_bedroom"))
            val noCorners = rule.activity.resources.getString(R.string.plan2d_room_hint, 0)
            if (!k.exists(k.L(noCorners))) k.tap(k.R_("plan2d_draw_rooms"))
            k.scrollTo(hasTestTag("plan2d_canvas"))
            node(1, 0); node(2, 0); node(2, 1); node(1, 1); node(1, 0)"""
if old not in s:
    raise SystemExit('room mode anchor missing')
s = s.replace(old, new, 1)
io.open(p, 'w', encoding='utf-8').write(s)
print('room mode fixed')

r = run('cd ~/civileg2 && git add -A && git commit -q -m "plan2d stranded room: room mode is read from the page before it is toggled, so the second room is actually drawn" && git push -q origin fix/plan2d-stranded-room-named && git rev-parse HEAD')
print('commit+push', r.returncode, r.stdout.strip(), r.stderr[:200])
