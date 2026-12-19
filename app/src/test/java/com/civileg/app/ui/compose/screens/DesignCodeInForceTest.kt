package com.civileg.app.ui.compose.screens

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Every design page says which design code it is computing under, and the pages whose code lives in a ViewModel
 * re-read the setting when they are shown.
 *
 * The page used to answer "which code?" with a selector. This cut leaves the selector in place and adds the answer
 * as a label, because the cut after this one removes the selector: a page that loses its code control and does not
 * print the code leaves the engineer reading a capacity that cannot say what it was computed under.
 *
 * The check reads the sources rather than a running screen. What it does not prove: that the label shows the same
 * value the engine is given. That is the call sites themselves, one per page, and it is why the label is placed
 * beside the value rather than inside a shared card that could be handed a different one.
 */
class DesignCodeInForceTest {

    private val root: File = generateSequence(File(System.getProperty("user.dir"))) { it.parentFile }
        .firstOrNull { File(it, "app/src/main/java").isDirectory }
        ?: error("no repository root above " + System.getProperty("user.dir"))

    private fun screen(name: String) =
        File(root, "app/src/main/java/com/civileg/app/ui/compose/screens/$name")

    /** Pages that design concrete or steel under a design code and therefore owe the reader the code. */
    private val pagesWithACode = listOf(
        "BeamScreen.kt", "ColumnScreen.kt", "FootingScreen.kt", "StrapFootingScreen.kt",
        "StripFoundationScreen.kt", "RaftFoundationScreen.kt", "PileFoundationScreen.kt", "TankScreen.kt",
        "StairScreen.kt", "RetainingWallScreen.kt", "PostTensionedScreen.kt", "WallOpeningScreen.kt",
        "SlabScreen.kt", "FlatSlabScreen.kt", "HordiSlabScreen.kt", "WaffleSlabScreen.kt",
        "ShearWallScreen.kt", "SeismicScreen.kt", "FrameAnalysisScreen.kt", "FrameWorkspaceScreen.kt",
        "Plan2DScreen.kt", "AdvancedDesignScreen.kt", "SteelDesignScreen.kt", "QualityEngineerScreen.kt"
    )

    @Test
    fun everyPageWithACodePrintsIt() {
        val missing = pagesWithACode.filter { !screen(it).readText().contains("DesignCodeBadge(") }
        assertTrue(
            "these pages compute under a design code and do not print it: " + missing.joinToString(),
            missing.isEmpty()
        )
    }

    /**
     * The pages whose code is held by a ViewModel: the screen re-reads the setting on open, so a code changed on
     * the Settings page reaches the page and the result reached under the old code is dropped.
     */
    @Test
    fun pagesWithTheCodeInTheViewModelResyncOnShow() {
        for (name in listOf("ColumnScreen.kt", "ShearWallScreen.kt", "SeismicScreen.kt", "QualityEngineerScreen.kt")) {
            val source = screen(name).readText()
            assertTrue("$name does not call syncDesignCodeWithSetting()", source.contains("viewModel.syncDesignCodeWithSetting()"))
            // Once per entry into composition, not on every recomposition: the call drops a result, and a result
            // dropped on each recomposition would be a result the engineer can never read.
            assertTrue("$name does not call it from a one-shot effect", source.contains("LaunchedEffect(Unit)"))
        }
    }

    /**
     * No page offers a design code.
     *
     * The control is the thing this change removes, and the shapes it came back in before are why the check names
     * every form it took: the shared row, a page's own chips over the enum, a hand-written list of the three code
     * names, and the two toolboxes' string dropdowns. A page that grows one of these again is a page where the
     * setting and the screen can disagree, which is the defect the whole change is about.
     *
     * The toolboxes are checked here and not for a badge: they already print the code in a read-only field beside
     * where the dropdown was, which is the same information in the same place.
     */
    @Test
    fun noPageOffersADesignCodeChoice() {
        val screens = File(root, "app/src/main/java/com/civileg/app/ui/compose/screens")
        val forms = listOf(
            "DesignCodeSelectorRow(",
            "DesignCode.values().forEach",
            "options = DesignCode.entries",
            "codes = listOf(\"ECP\" to",
            "listOf(\"ECP\", \"ACI\", \"SBC\")",
            "\"ECP_203\", \"ACI_318\", \"SBC_304\"",
            "\"ECP 203\", \"ACI 318\", \"SBC 304\""
        )
        val checked = pagesWithACode + listOf("QuickToolsScreen.kt", "RebarToolScreen.kt")
        val offenders = checked.filter { name ->
            val file = File(screens, name)
            file.isFile && forms.any { file.readText().contains(it) }
        }
        assertTrue("these pages still offer a design code: " + offenders.joinToString(), offenders.isEmpty())
    }
}
