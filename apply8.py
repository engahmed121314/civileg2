import io, subprocess

def run(cmd):
    return subprocess.run(cmd, shell=True, capture_output=True, text=True)

r = run('cd ~/civileg2 && git checkout -q feat/plan2d-section-facade')
print('checkout', r.returncode, r.stderr[:200])

p = '/home/sandbox/civileg2/app/src/androidTest/java/com/civileg/app/PageArtifactTest.kt'
s = io.open(p, encoding='utf-8').read()

old = """        k.scrollTo(hasTestTag("plan2d_canvas"))
        planNode(0, 0)
        planNode(1, 0)
        k.waitVisible(hasTestTag("plan2d_quantities_total"))

        k.step("section opened") {"""
new = """        k.scrollTo(hasTestTag("plan2d_canvas"))
        planNode(0, 0)
        planNode(1, 0)
        k.waitVisible(hasTestTag("plan2d_quantities_total"))

        // The three rates the plan prices with, typed here rather than assumed: a card that shows a cost only because
        // the case left a rate behind would be showing a number nobody entered, and the page is meant to price from
        // his rates and nothing else.
        k.setField("Concrete rate per m3", "2000")
        k.setField("Steel rate per ton", "30000")
        k.setField("Formwork rate per m2", "300")
        k.hideKeyboard()

        k.step("section opened") {"""
if old not in s:
    raise SystemExit('rates anchor missing')
s = s.replace(old, new, 1)
io.open(p, 'w', encoding='utf-8').write(s)

r = run('cd ~/civileg2 && git add -A && git commit -q -m "plan2d section case: the plan rates are typed before the card is opened, so the cost on the card is a priced one" && git push -q origin feat/plan2d-section-facade && git rev-parse HEAD')
print('commit+push', r.returncode, r.stdout.strip(), r.stderr[:200])
