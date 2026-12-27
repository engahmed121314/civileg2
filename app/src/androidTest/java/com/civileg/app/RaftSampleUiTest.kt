package com.civileg.app

import androidx.compose.ui.test.*
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Rule
import org.junit.Test

/**
 * Raft owner spec. The screen defaults are edited into the hand-checked case: raft 6000 x 3000, h 600, cover 50, soil 150 kPa,
 * fcu 25, fy 360, two 400x400 columns at x 1000 and 5000 (y 1500), Pu 1200 / Ps 800 each.
 * Hand values: service pressure 1600 / 18 = 88.9 kPa at every corner, allowable net 150 - 25 x 0.6 = 135.0 kPa,
 * factored pressure 133.3 kPa, punching 0.55 / 1.29 MPa (ECP Eq 4-46-c), strip X1 M+ 200 / M- 600 kN.m (centre line, ECP)
 * and M+ 128 / M- 600 kN.m (column face, SBC 9.4.2.1).
 * Rigidity (ECP 203-2025 6-7-3-2): Kr 7.333 / Esoil along x and 3.667 / Esoil along y; beta 0.3352 and limit 5221 mm at K 20000,
 * beta 0.5961 and limit 2936 mm at K 200000, against the 4000 mm mean column spacing.
 * CASE1 ECP rigid (Esoil 5: Kr 1.467 / 0.733), CASE2 ECP not rigid (Esoil 20, K 200000: both conditions fail),
 * CASE3 ECP blank soil values (input prompt, no verdict), CASE3B the same page completed (Esoil 5, K 20000, stock
 * 12000) with its export asserted, CASE4 SBC (face moment), CASE5 input change (soil 150 -> 100: net 85 kPa < 88.9 kPa,
 * a known bearing failure) and back. Frames and dumps per case; PDFs for CASE1 and CASE3B.
 */
class RaftSampleUiTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val k by lazy { SampleKit(rule, "raft") }

    /** Several fields share one label (one row per column); this addresses them by index, scrolling until the target is composed. */
    private fun setFieldAt(label: String, index: Int, value: String) {
        val m = (k.L(label) and hasSetTextAction()) or (hasSetTextAction() and hasAnyDescendant(k.L(label)))
        var tries = 0
        while (rule.onAllNodes(m).fetchSemanticsNodes().size <= index && tries++ < 40) { k.smallUp(); rule.waitForIdle() }
        k.scrollTo(m)
        if (rule.onAllNodes(m).fetchSemanticsNodes().size <= index) { k.failures += "FIELD $label[$index]: not enough matches"; return }
        rule.onAllNodes(m)[index].performTextReplacement(value)
        rule.waitForIdle()
    }

    /**
     * The text a field holds, read back from the page rather than from the value the setup wrote.
     *
     * A field that was set and a field that took the value are two different things, and the case's geometry has to
     * be asserted from the page: the engine's column-inside check runs on the numbers the page hands it.
     */
    private fun fieldText(label: String, index: Int): String {
        val m = (k.L(label) and hasSetTextAction()) or (hasSetTextAction() and hasAnyDescendant(k.L(label)))
        val nodes = rule.onAllNodes(m).fetchSemanticsNodes()
        if (nodes.size <= index) return "<no field $label[$index]>"
        return nodes[index].config.getOrNull(SemanticsProperties.EditableText)?.text ?: "<no text in $label[$index]>"
    }

    /**
     * Presses the last column row's حذف control through its own click action, not through a tap at its coordinates.
     *
     * The setup used to press it at its coordinates, and a LazyColumn composes the row just past the fold: the tap
     * landed on empty space, reported success and left the column in the model. The run of 2026-12-26 19:03 dropped
     * two columns that way, the page still held a third, and the engine refused every case with "Column 3 is not
     * inside the raft outline." - a red lane that read as a page defect and was the harness pressing nothing.
     */
    private fun removeLastColumn() {
        val rm = k.R_("raft_remove")
        k.scrollTo(rm)
        val clickable = (rm and hasClickAction()) or (hasClickAction() and hasAnyDescendant(rm))
        val nodes = rule.onAllNodes(clickable)
        val count = nodes.fetchSemanticsNodes().size
        if (count == 0) {
            k.failures += "SETUP: no حذف control is on the page, so a default column cannot be dropped"
            return
        }
        nodes[count - 1].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        rule.waitForIdle()
    }

    /**
     * Presses the page's calculate button through its own click action, not through a tap at its coordinates.
     *
     * The run of 2026-12-26 19:03 settled what the press path is, and it settled it in the page's favour: this press
     * reaches the handler and the engine runs, because the dump taken immediately after it carries the engine's own
     * refusal ("Column 3 is not inside the raft outline."), a sentence that exists only once design() has been called.
     * A tap at the button's coordinates had produced neither a result nor an error, which is what a press that reached
     * nothing looks like; whether that tap landed on the app's navigation bar or on empty space below the fold is not
     * decided here, and this press does not depend on it.
     */
    private fun pressCalculate() {
        val label = k.R_("calculate")
        k.scrollTo(label)
        val clickable = (label and hasClickAction()) or (hasClickAction() and hasAnyDescendant(label))
        rule.onAllNodes(clickable).onFirst().performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        rule.waitForIdle()
    }

    /**
     * The page's notes toggle: the clickable control beside the notes title.
     *
     * The design notes are behind an info button, shut by default: his rule of 9 December is that the reasoning lives
     * behind a button and the result reads on first view. The case proves the toggle rather than working around it, so a
     * later change that silently un-collapses the block - or loses it - goes red here.
     *
     * It is found by the content description the button carries, which is the notes title - not by its testTag: the tag
     * sits under the button's clickable node, so it is not in the merged tree the page is read through, and a case that
     * looked for it there found nothing and pressed nothing. A content description survives the merge because it is what
     * the node is for. The matcher has to be scrolled to before it is pressed for the same kind of reason - the lazy
     * list has not composed the notes item while the viewport sits at the calculate button.
     */
    private fun notesToggle() =
        androidx.compose.ui.test.hasClickAction() and k.RD("raft_notes_title")

    /** Presses the toggle that opens the design notes. See [notesToggle] for why the block starts shut. */
    private fun pressNotes() {
        rule.onAllNodes(notesToggle()).onFirst().performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        rule.waitForIdle()
    }

    private fun design(case: String) {
        pressCalculate()
        // The page's own words at the moment of the press. A rejected input and an engine refusal are both shown in a
        // snackbar, which is gone long before the thirty-second wait below ends: a dump taken after that wait cannot
        // tell "nothing happened" from "it happened and the page said why", and the previous run's dump was read as the
        // first when it could have been the second.
        k.dump("$case-after-press")
        k.waitVisible(k.R_("export_pdf"), 30000)
        // The notes are asserted shut, then opened, then asserted open: the sentences below are the page's own and they
        // are only in the tree once the toggle has been pressed. Every case carries the method note, so it is the probe.
        val noteProbe = "Conventional (rigid) method"
        // Bring the notes item into the composition before the shut dump, or that dump is a dump of a page that never
        // built the block and the assertion below passes for the wrong reason. From the top: the wait above leaves the
        // viewport at the export button, which is below the notes item, so the lazy list has already dropped the notes
        // behind it, and the walk only goes down.
        k.toTop()
        k.scrollTo(notesToggle())
        k.dump("$case-notes-shut")
        if (k.lastDump.contains(noteProbe)) {
            k.failures += "NOTES $case: the design notes are in the tree before the toggle is pressed, so the block no longer starts shut"
        }
        pressNotes()
        k.dump("$case-notes-open")
        if (!k.lastDump.contains(noteProbe)) {
            k.failures += "NOTES $case: the design notes are not in the tree after the toggle is pressed, so the page does not show the basis it designed on"
        }
        k.toTop(); k.shot("$case-viewall"); k.dump("$case-result")
        k.shotCard("$case-results", k.R_("raft_service_pressure"))
        // There is no separate quantities card on this page: concrete volume and steel weight are
        // rows of the result card (RaftFoundationScreen.kt:218-219), which the frame above already
        // covers. A second frame anchored on one of those rows lands on the viewport that is already
        // on screen, so it is not a frame of anything; the note says where the quantities are.
        k.noteOnly("$case-boq", "raft has no separate quantities card: concrete volume and steel weight are rows of the result card, framed by $case-results")
    }

    /**
     * Whether the page's advanced section is shut.
     *
     * Cover, K and the stock length sit inside it, and a shut section composes none of the three, so the section's own
     * state is read from the field it holds rather than from the toggle: a toggle that is in the tree says nothing about
     * whether the row under it was drawn.
     */
    private fun advancedShut() = !k.exists(k.L("Subgrade modulus K (kN/m3, optional)"))

    /**
     * Opens the advanced section, and does nothing when it is already open.
     *
     * The toggle is a switch, not a button: pressing it twice shuts the section again. Every case that needs one of the
     * three fields calls this first, so a step that runs after the section was shut by an earlier step opens it again
     * instead of pressing it twice and putting the field back out of the tree.
     */
    private fun openAdvanced() {
        if (!advancedShut()) return
        k.tapClickable(k.L("Advanced Parameters"))
        k.waitVisible(k.L("Subgrade modulus K (kN/m3, optional)"), 10_000)
    }

    @Test fun raftOwnerCases() {
        k.open("raft_title")
        k.step("0-setup-hand-case") {
            // The geometry this case is designed on, recorded from the page's own fields as each one is set. It is
            // recorded as the fields are set rather than read at the end, because a field that has scrolled away is
            // not composed and cannot be read: raft 6000 x 3000, two 400 x 400 columns at x 1000 and 5000, y 1500.
            // The engine's column-inside check runs on exactly these numbers, so a case whose fields drifted is a
            // case whose refusal is about something else.
            val geometry = ArrayList<Pair<String, String>>()
            // The cover field is inside the advanced section, which the page shuts until it is asked for.
            openAdvanced()
            k.setField("Length L (mm, y)", "3000")
            geometry += "L" to fieldText("Length L (mm, y)", 0)
            geometry += "B" to fieldText("Width B (mm, x)", 0)
            k.setField("Cover (optional)", "50")
            // Drop the third and fourth default columns, then place the two hand-checked columns.
            removeLastColumn(); removeLastColumn()
            // The removal has to have taken, and the count is what says so: a press that reports success and leaves
            // the row in the model is the silent-success shape this harness exists to catch. The page draws one حذف
            // per column while more than one column is left, so two controls means two columns.
            val columnsLeft = rule.onAllNodes(k.R_("raft_remove")).fetchSemanticsNodes().size
            if (columnsLeft != 2) k.failures += "SETUP: the page holds $columnsLeft column row(s) after two removals, expected 2"
            setFieldAt("x (mm)", 0, "1000"); geometry += "x[0]" to fieldText("x (mm)", 0)
            setFieldAt("x (mm)", 1, "5000"); geometry += "x[1]" to fieldText("x (mm)", 1)
            setFieldAt("y (mm)", 0, "1500"); geometry += "y[0]" to fieldText("y (mm)", 0)
            setFieldAt("y (mm)", 1, "1500"); geometry += "y[1]" to fieldText("y (mm)", 1)
            setFieldAt("Pu (kN)", 0, "1200"); setFieldAt("Pu (kN)", 1, "1200")
            setFieldAt("Ps (kN)", 0, "800"); setFieldAt("Ps (kN)", 1, "800")
            val want = listOf("L" to "3000", "B" to "6000", "x[0]" to "1000", "x[1]" to "5000", "y[0]" to "1500", "y[1]" to "1500")
            val got = geometry.map { it.first to it.second.trim().removeSuffix(".0") }
            if (got != want) k.failures += "SETUP: the case is not on the geometry it states. Expected " +
                want.joinToString { "${it.first}=${it.second}" } + ", page reads " + got.joinToString { "${it.first}=${it.second}" }
            k.toTop()
        }
        k.step("1-ecp-rigid") {
            k.tapClickable(k.L("Egyptian Code"))
            k.setField("Soil modulus Esoil (MPa)", "5")
            design("1")
            k.expect("1", "Design is safe", "88.9 / 88.9 / 88.9 / 88.9 kPa", "135.0 kPa", "0.55 / 1.29 MPa",
                "M+ 200 / M- 600 kN.m", "Kr = 1.467 along x / 0.733 along y")
            k.export("1-ecp-rigid", k.R_("export_pdf"))
        }
        k.step("2-ecp-not-rigid") {
            k.setField("Soil modulus Esoil (MPa)", "20")
            openAdvanced()
            k.setField("Subgrade modulus K (kN/m3, optional)", "200000")
            design("2")
            k.expect("2", "Not rigid: 6-7-3-2 conditions are not met", "1.75/beta = 2936 mm")
            k.expectAbsent("2", "Design is safe")
        }
        k.step("3-ecp-blank-prompt") {
            k.clearField("Soil modulus Esoil (MPa)")
            openAdvanced()
            k.clearField("Subgrade modulus K (kN/m3, optional)")
            design("3")
            k.expect("3", "Enter the soil modulus Esoil and the subgrade modulus K to complete the rigidity check")
            k.expectAbsent("3", "Design is safe"); k.expectAbsent("3", "Design is not safe"); k.expectAbsent("3", "INCOMPLETE")
            // No export in this case. The page has withheld the design, so there is nothing behind the export button to
            // export, and a file asserted from here would test the press rather than the export. This case's contract is
            // the prompt above; the export is asserted in 3b, from a design the page completed.
        }
        k.step("3b-ecp-export") {
            // The export case runs on a page a user would export from: Esoil and K, so 6-7-5-2 can decide the method,
            // and the stock length the bars are cut from. "withheld" is the page's own word for a design it has not
            // issued, so both withhold notes have to be gone before the export button has anything behind it.
            k.setField("Soil modulus Esoil (MPa)", "5")
            openAdvanced()
            k.setField("Subgrade modulus K (kN/m3, optional)", "20000")
            k.setField("Stock bar length (mm) - sets the bar lengths, the lap count and the tonnage", "12000")
            design("3b")
            k.expect("3b", "Design is safe")
            k.expectAbsent("3b", "withheld")
            val pdf = k.export("3b-ecp-export", k.R_("export_pdf"))
            // export() waits for the file and copies it, and records its own failure when none appears. This says the same
            // thing in the case's words, so a green run cannot be read as "the button was pressed" when no report was written.
            if (pdf == null) k.failures += "EXPORT 3b: no PDF from a completed design"
            else if (pdf.length() < 1000L) k.failures += "EXPORT 3b: the PDF is ${pdf.length()} bytes, too small to be a report"
        }
        k.step("4-sbc") {
            k.tapClickable(k.L("Saudi Code"))
            // Switching from ECP to SBC clears the strength field (cube vs cylinder, no conversion): enter f'c 25 again.
            k.setField("f'c (cylinder) (MPa)", "25"); design("4")
            k.expect("4", "M+ 128 / M- 600 kN.m", "SBC 304-CR-2018: a mat foundation is designed per 13.3.4")
            k.expectAbsent("4", "Rigidity (ECP 203-2025 6-7-3-2)")
        }
        k.step("5-input-change-pair") {
            k.setField("Allowable soil (kPa)", "100"); design("5a")
            k.expect("5a", "Design is not safe, see the checks", "85.0 kPa")
            k.setField("Allowable soil (kPa)", "150"); design("5b")
            k.expect("5b", "135.0 kPa")
        }
        k.step("6-advanced-does-not-change-the-design") {
            // The advanced section is a display choice: Cover, K and the stock length are the user's, and a section that
            // has never been opened holds no value at all. The same page is designed twice here, once with the section
            // shut and once with it open and those three fields left exactly as the shut section left them, and the
            // result rows have to be the same both times. A number that moves between the two is a default the page
            // invented behind the toggle, and the toggle would then be hiding a fabricated input rather than a layout
            // choice - which is the one thing it must not be.
            k.setField("Allowable soil (kPa)", "150")
            k.setField("Soil modulus Esoil (MPa)", "5")
            openAdvanced()
            // Emptied here so both designs below run on the same blank state: a case that compared a page still holding
            // the K and the stock length from STEP 3b would be comparing two pages that both already had a value in
            // them, which says nothing about what a shut section holds.
            k.clearField("Cover (optional)")
            k.clearField("Subgrade modulus K (kN/m3, optional)")
            k.clearField("Stock bar length (mm) - sets the bar lengths, the lap count and the tonnage")
            k.tapClickable(k.L("Advanced Parameters")); rule.waitForIdle()
            if (!advancedShut()) k.failures += "ADVANCED 6: the section did not shut, so both designs below run on the open section and the comparison proves nothing"
            design("6a")
            val shut = k.lastDump
            openAdvanced()
            design("6b")
            val open = k.lastDump
            // The result rows are the figures the design printed: a moment, a pressure, a capacity. The labels of the
            // three advanced fields carry no unit these three tests match, so the section's own text cannot make the
            // two sets differ on its own.
            fun resultRows(d: String) = d.lineSequence()
                .filter { it.contains(" kN.m") || it.contains(" kPa") || it.contains(" MPa") }
                .toSet()
            val shutRows = resultRows(shut)
            val openRows = resultRows(open)
            if (shutRows.isEmpty()) k.failures += "ADVANCED 6: no result rows in the shut dump, so the comparison proves nothing"
            else if (shutRows != openRows) k.failures += "ADVANCED 6: the result rows differ between the shut and the open section: shut $shutRows, open $openRows"
        }
        k.finish()
    }
}
