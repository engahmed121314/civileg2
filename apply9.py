import io, subprocess

def run(cmd):
    return subprocess.run(cmd, shell=True, capture_output=True, text=True)

r = run('cd ~/civileg2 && git checkout -q fix/plan2d-stranded-room-named')
print('checkout', r.returncode, r.stderr[:200])

p = '/home/sandbox/civileg2/app/src/androidTest/java/com/civileg/app/PageArtifactTest.kt'
s = io.open(p, encoding='utf-8').read()

start = s.index('        k.step("a stranded room is named") {')
end = s.index('        k.step("no report control") {')
old_block = s[start:end]

new_block = '''        k.step("a stranded room is named") {
            // The bathroom drawn above sits on the first bay, so every grid keeps its corners: index 0 and index 1 exist
            // as soon as there is one span. A room has to sit on a line the new grid will not have for the change to
            // strand it, so this step draws a second room over the second bay first, then retypes the grid one bay
            // shorter. Run 49846443307 asserted against the first room and the page was right to keep it: the room was
            // never stranded, and the case was wrong, not the page.
            val spans2 = GridSpec(listOf(5000.0, 5000.0), listOf(4000.0, 4000.0))
            fun node(i: Int, j: Int) {
                val box = rule.onAllNodes(hasTestTag("plan2d_canvas"))[0].fetchSemanticsNode().boundsInRoot
                val drawing = PlanDrawing.of(PlanState(grid = spans2), emptyMap(), emptyMap())
                val margin = 76f * k.context.resources.displayMetrics.density
                val scale = PlanDrawing.fitScale(drawing, box.width, box.height, margin)
                val midX = (drawing.minXMm + drawing.maxXMm) / 2.0
                val midY = (drawing.minYMm + drawing.maxYMm) / 2.0
                val x = box.width / 2f + ((drawing.xLinesMm[i] - midX) * scale).toFloat()
                val y = box.height / 2f - ((drawing.yLinesMm[j] - midY) * scale).toFloat()
                rule.onRoot().performTouchInput { click(Offset(box.left + x, box.top + y)) }
                rule.waitForIdle()
            }
            k.tap(k.R_("plan2d_draw_rooms"))
            k.tap(k.R_("plan2d_room_bedroom"))
            k.scrollTo(hasTestTag("plan2d_canvas"))
            node(1, 0); node(2, 0); node(2, 1); node(1, 1); node(1, 0)

            // Now the grid loses its third line on X: the bedroom's corners on line 2 have nowhere to sit.
            k.setField("X spans (mm, comma separated)", "5000")
            k.hideKeyboard()
            k.tap(k.R_("plan2d_apply_grid"))
            rule.waitForIdle()
            val dump = k.dump("12-stranded-room")
            k.shot("12-stranded-room")
            val res = rule.activity.resources
            val bedroom = res.getString(R.string.plan2d_room_bedroom)
            val bathroom = res.getString(R.string.plan2d_room_bathroom)
            val strandedRow = res.getString(R.string.plan2d_room_stranded, 2, bedroom)
            val zeroArea = String.format(res.getString(R.string.plan2d_room_area), 2, bedroom, 0.0)
            val keptRow = String.format(res.getString(R.string.plan2d_room_area), 1, bathroom, 20.0)
            val wrong = ArrayList<String>()
            if (!dump.contains(strandedRow)) wrong.add("the stranded room is not named as \\"" + strandedRow + "\\"")
            if (dump.contains(zeroArea)) wrong.add("the stranded room is printed with a measured zero area (\\"" + zeroArea + "\\")")
            if (!dump.contains(keptRow)) wrong.add("the room still on the grid lost its area (\\"" + keptRow + "\\")")
            val wrongText = if (wrong.isEmpty()) "none" else wrong.joinToString(" | ")
            k.write(
                "14-stranded-room.txt",
                "change=the grid retyped one bay shorter, so the bedroom corner on line 2 no longer exists\\n" +
                    "expected_named_row=" + strandedRow + "\\n" +
                    "kept_row=" + keptRow + "\\n" +
                    "missing=" + wrongText + "\\n"
            )
            wrong.forEach { k.failures += "STRANDED ROOM: " + it }
        }

'''
s = s.replace(old_block, new_block, 1)
io.open(p, 'w', encoding='utf-8').write(s)
print('stranded step rewritten')

r = run('cd ~/civileg2 && git add -A && git commit -q -m "plan2d stranded room: the case strands a room that actually leaves the grid, over the second bay, and checks the first room keeps its area" && git push -q origin fix/plan2d-stranded-room-named && git rev-parse HEAD')
print('commit+push', r.returncode, r.stdout.strip(), r.stderr[:300])
