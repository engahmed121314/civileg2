package com.civileg.app.ui

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * No edition year on any surface a reader sees. The code name stays - "ECP 203", never "ECP 203-2025".
 *
 * A printed citation that carries an edition year dates the app: the page, the card, the sheet, the DXF and the report
 * are read long after the year in them stopped being true, and a reader who sees "ECP 203-2025" on a 2030 job has been
 * told something false about the document he is holding. The clause numbers are the citation; the year is not.
 *
 * This guards the family that has been cleaned, not the whole tree yet. Two numbers, and both may only go down:
 *
 * - every file in [CLEANED] carries no edition year outside a comment - those are the files this change emptied;
 * - the tree-wide count is at most [REMAINING], so a new literal anywhere raises the count and turns the job red,
 *   while the next family to be cleaned lowers it in the same commit that empties its files.
 *
 * Comments are excluded on purpose. A comment is not a surface, and rewriting every comment that cites an edition
 * would bury a printed-text change under a thousand lines nobody reads.
 */
class NoPrintedEditionYearTest {

    /** The edition-year forms this app has printed: ECP 203-2025, ACI 318-14, ACI318M-14, SBC 304-CR-18, and the like. */
    private val editionYear = Regex("""(ECP ?203-\d{4}|ACI ?318M?-\d{2}|SBC ?304-CR-\d{2,4})""")

    private val mainRoot: File = listOf(File("src/main"), File("app/src/main")).firstOrNull { it.isDirectory }
        ?: throw AssertionError("no source root found from " + File(".").absolutePath)

    private val appRoot: File = File(mainRoot, "java/com/civileg/app")

    /**
     * The files this change cleaned: the beam's notes, its bent-bar reference, the shear review's basis block, the ECP
     * beam engine's notes, and the code-selector label on the advanced page. Each held edition years before.
     */
    private val CLEANED = listOf(
        "domain/calculations/beam/BeamNoteArabic.kt",
        "domain/calculations/beam/BeamBentUpBars.kt",
        "domain/calculations/utils/BeamShearCodeReview.kt",
        "domain/calculations/ecp/ECPBeam.kt",
        "ui/compose/screens/AdvancedDesignScreen.kt",
        "domain/calculations/sbc/SBCAdvancedColumn.kt",
        "domain/calculations/sbc/SBCAdvancedBeam.kt",
        "domain/calculations/sbc/SBCBeam.kt",
        "domain/calculations/sbc/SBCAdvancedSlab.kt",
        "domain/calculations/sbc/SBCColumn.kt",
        "domain/calculations/sbc/SBCStaircase.kt",
        "domain/calculations/sbc/SBCPileFoundation.kt",
        "domain/calculations/sbc/SBCCantileverSlab.kt",
        "domain/calculations/sbc/SBCFlatSlab.kt",
        "domain/calculations/sbc/SBCFooting.kt",
        "domain/calculations/sbc/SBCHordiSlabDesign.kt",
        "domain/calculations/sbc/SBCOneWaySlab.kt",
        "domain/calculations/sbc/SBCPostTensionedSlab.kt",
        "domain/calculations/sbc/SBCPrecastSlab.kt",
        "domain/calculations/sbc/SBCRetainingWall.kt",
        "domain/calculations/sbc/SBCSolidSlabKind.kt",
        "domain/calculations/sbc/SBCTank.kt",
        "domain/calculations/sbc/SBCTwoWaySlab.kt",
        "domain/calculations/ecp/ECP2020JoistCaseReview.kt",
        "domain/calculations/ecp/ECP2020JoistRules.kt",
        "domain/calculations/ecp/ECPAdvancedBeam.kt",
        "domain/calculations/ecp/ECPAdvancedColumn.kt",
        "domain/calculations/ecp/ECPAdvancedSlab.kt",
        "domain/calculations/ecp/ECPColumn.kt",
        "domain/calculations/ecp/ECPCombinedFooting.kt",
        "domain/calculations/ecp/ECPDoublyReinforcedBeam.kt",
        "domain/calculations/ecp/ECPFlatSlab.kt",
        "domain/calculations/ecp/ECPFooting.kt",
        "domain/calculations/ecp/ECPHordiSlabDesign.kt",
        "domain/calculations/ecp/ECPPileFoundation.kt",
        "domain/calculations/ecp/ECPRetainingWall.kt",
        "domain/calculations/ecp/ECPSlab.kt",
        "domain/calculations/ecp/ECPStrapFooting.kt",
        "domain/calculations/ecp/ECPTank.kt",
        "domain/calculations/ecp/ECPWaffleSlabDesign.kt",
        "domain/calculations/ecp/EcpColumnRules.kt",
    )

    /**
     * Lines in `app/src/main` that still carry an edition year outside a comment, stepped down by the family that
     * emptied it, never up: 504 at the start, 452 when the beam family was cleaned, 401 with the advanced column and
     * beam, 355 with SBCBeam and the advanced slab, 337 with the column, the staircase and the pile foundation, 304
     * with the remaining SBC slab, footing and tank engines, 214 with the ECP engines.
     */
    private val REMAINING = 214

    private fun linesCarrying(text: String): Int = text.lineSequence().count { line ->
        val t = line.trim()
        val comment = t.startsWith("//") || t.startsWith("*") || t.startsWith("/*")
        !comment && editionYear.containsMatchIn(t)
    }

    private fun kotlinFiles(root: File): List<File> =
        root.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()

    @Test
    fun `the cleaned files carry no edition year`() {
        CLEANED.forEach { relative ->
            val file = File(appRoot, relative)
            assertTrue("file not found: ${file.path}", file.isFile)
            val count = linesCarrying(file.readText())
            assertTrue(
                "$relative carries $count edition year(s) again. The clause number is the citation; the year dates " +
                    "the document and is wrong the moment the edition moves. Write \"ECP 203\", not \"ECP 203-2025\"",
                count == 0
            )
        }
    }

    @Test
    fun `the tree-wide count only goes down`() {
        val files = kotlinFiles(mainRoot)
        assertTrue("the scan found no Kotlin sources under ${mainRoot.path}", files.size > 100)
        val total = files.sumOf { linesCarrying(it.readText()) }
        assertTrue(
            "printed edition years went from $REMAINING to $total. A new one was added somewhere: find it with " +
                editionYear.pattern + ", remove the year, and keep the code name. If this number fell because a " +
                "family was cleaned, lower REMAINING in this test in the same commit",
            total <= REMAINING
        )
    }
}
