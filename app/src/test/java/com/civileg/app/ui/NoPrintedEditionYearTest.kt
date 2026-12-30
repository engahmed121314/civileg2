package com.civileg.app.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
 * The whole tree is clean, so this test is a plain zero: any non-comment line under app/src/main that carries an
 * edition year turns the job red, and [CLEANED] names the files whose every printed string was brought to that
 * state. This test holds no ceiling.
 *
 * The ceiling is in the other guard, and it is the one a new citation has to satisfy: tools/guards/
 * no_printed_edition_year.py reads tools/guards/edition_year_allowlist.json, whose `uncovered_ceiling` is pinned at
 * the number of entries that still carry no document. An entry added without one breaches that ceiling, so a printed
 * citation earns its year by arriving with the document that supports it, or by someone running the guard's own
 * deliberate --ratchet. That rule is the point of the allowlist, not a limit to be lifted.
 *
 * The two are not duplicates, because they read different surfaces. The allowlist covers AISC 360-16, which this
 * pattern does not match at all (it matches ECP 203, ACI 318 and SBC 304), and it covers app/src/main/res/**/*.xml,
 * which this test never reads because it walks .kt files only. Two guards that see different things is a reason to
 * keep both; two guards that see the same thing is how one of them becomes theatre.
 *
 * Comments are excluded on purpose. A comment is not a surface, and rewriting every comment that cites an edition
 * would bury a printed-text change under a thousand lines nobody reads.
 */
class NoPrintedEditionYearTest {

    /**
     * The edition-year forms this app has printed: ECP 203-2025, ACI 318-14, ACI318M-14, SBC 304-CR-18, and the like.
     *
     * The ACI lookahead is the one part of this that is not obvious. ACI numbers a chapter and a section the same way
     * it numbers an edition - "ACI 318-22.4" is chapter 22 section 4, not the 2022 edition - so a two-digit number
     * followed by a dot and another digit is a section citation and must not count. The separator itself is not fixed:
     * the same year has been printed as "SBC 304-CR-18", "SBC 304-CR 2018" and "ECP 203/2025", so the pattern takes a
     * dash, a space or a slash, and refuses the shape that follows with a dot in all three. Every other shape stays a
     * match:
     * an edition at the end of a sentence, an edition before a full stop, and an edition followed by a section with a
     * space ("ACI 318-19 18.8.5") are all editions. A bare chapter with no section ("ACI 318-11") is indistinguishable
     * from the 2011 edition, and is read as an edition; there is no way to tell them apart from the text alone.
     */
    private val editionYear = Regex("""(ECP ?203[-/]\d{4}(?!\.\d)|ACI ?318M?-\d{2}(?!\.\d)|SBC ?304-CR[- ]\d{2,4}(?!\.\d))""")

    /**
     * A citation printed inside Arabic text. The code name is not matched at all - it appears as الكود المصري and الكود
     * السعودي and will appear in other transliterations - so the year-bearing token is what this reads: "203-2025",
     * "304-2018". It is only consulted on a line that carries Arabic script, because a bare "203-2020" in a Latin line
     * is a version key and not a citation (the compliance matrix carries exactly that as data). The digits may be
     * Western, Arabic-Indic or Persian - the code number and the year both - because a pattern that silently missed
     * "\u0662\u0660\u0663-\u0662\u0660\u0662\u0665" would be the same defect one layer down. No surface prints a
     * year that way today; this reads it anyway.
     */
    private val arabicScript = Regex("""[\u0600-\u06FF]""")
    private val arabicEditionYear = Regex(
        """(?<![0-9\u0660-\u0669\u06F0-\u06F9])""" +
            """(?:203|304|\u0662\u0660\u0663|\u0663\u0660\u0664|\u06F2\u06F0\u06F3|\u06F3\u06F0\u06F4)""" +
            """[-/][0-9\u0660-\u0669\u06F0-\u06F9]{4}(?![0-9\u0660-\u0669\u06F0-\u06F9])"""
    )

    /**
     * The one surface where a printed edition is the content and not a date. The compliance matrix exists to say which
     * edition each code family is checked to, and every edition it states is on tools/guards/edition_year_allowlist.json
     * with the held print behind it - an entry there is the proof that a print exists, and an edition that loses its
     * print loses its entry and has to come off the matrix.
     *
     * The exemption is this file alone and the reason is the surface: a sheet that names a year dates the app, a matrix
     * that names an edition answers the question it exists to answer. Every other printed surface keeps the plain zero.
     */
    private val EDITION_IS_CONTENT = setOf("utils/ComplianceMatrix.kt")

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
        "domain/calculations/aci/ACIAdvancedBeam.kt",
        "domain/calculations/aci/ACIAdvancedColumn.kt",
        "domain/calculations/aci/ACIAdvancedSlab.kt",
        "domain/calculations/aci/ACIColumn.kt",
        "domain/calculations/aci/ACIDoublyReinforcedBeam.kt",
        "domain/calculations/aci/ACIFlatSlab.kt",
        "domain/calculations/aci/ACIFooting.kt",
        "domain/calculations/aci/ACIJoistSlab.kt",
        "domain/calculations/aci/ACIPileFoundation.kt",
        "domain/calculations/aci/ACIStaircase.kt",
        "domain/calculations/aci/ACIStrapFooting.kt",
        "domain/calculations/aci/ACITank.kt",
        "domain/calculations/utils/BbsGenerator.kt",
        "domain/calculations/utils/CalculationValidator.kt",
        "domain/calculations/utils/CalculatorEngine.kt",
        "domain/calculations/utils/ColumnMomentReview.kt",
        "domain/calculations/utils/HordiMissingInputClauses.kt",
        "domain/calculations/utils/RaftFoundationEngine.kt",
        "domain/calculations/utils/RcReferenceBasis.kt",
        "domain/calculations/utils/StripFootingEngine.kt",
    )


    private fun linesCarrying(text: String): Int = text.lineSequence().count { line ->
        val t = line.trim()
        val comment = t.startsWith("//") || t.startsWith("*") || t.startsWith("/*")
        !comment && (editionYear.containsMatchIn(t) || (arabicScript.containsMatchIn(t) && arabicEditionYear.containsMatchIn(t)))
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
    fun `the pattern reads a section number as a section and an edition as an edition`() {
        // Editions: every spelling this app has printed, in the shapes a sentence puts them in.
        listOf(
            "ECP 203-2025",
            "ECP 203-2020",
            "the minimum reinforcement of ECP 203-2025 applies",
            "SBC 304-CR-18",
            "SBC 304-CR-2018",
            "SBC 304-CR-18 22.5.6.1: Vc",
            "ACI 318-14",
            "ACI 318-14.",
            "ACI 318M-14",
            "ACI 318-19",
            "ACI 318-10",
            "ACI 318-14 evaluated from SBC 304-CR-18 text",
            "ACI 318-19 18.8.5",
            "SBC 304-CR 2018 10.6.1.1",
            "SBC 304-CR 18",
            "ECP 203/2025 Eq. 4-66",
            "ECP 203/2020"
        ).forEach { line ->
            assertTrue("this is an edition and must still be caught: $line", editionYear.containsMatchIn(line))
        }
        // Sections: the chapter number follows the dash and the section follows a dot.
        listOf(
            "ACI 318-22.4",
            "ACI 318-21.2.1",
            "ACI 318-22.4.2.1",
            "SLENDERNESS ANALYSIS  (ACI 318-22.4)",
            "ACI 318-11.2",
            "ACI 318-9.6"
        ).forEach { line ->
            assertFalse("this is a section citation, not an edition: $line", editionYear.containsMatchIn(line))
        }

        // The Arabic side reads the year-bearing token, not the code name, and reads it in any of the three digit sets.
        listOf(
            "\u0627\u0644\u0643\u0648\u062f \u0627\u0644\u0645\u0635\u0631\u064a 203-2025",
            "\u0627\u0644\u0643\u0648\u062f \u0627\u0644\u0633\u0639\u0648\u062f\u064a 304-2018",
            "\u0662\u0660\u0663-\u0662\u0660\u0662\u0665"
        ).forEach { line ->
            assertTrue("an Arabic citation carrying a year must be caught: $line", arabicEditionYear.containsMatchIn(line))
        }
        // And it stays out of a Latin line, where a bare 203-2020 is a version key rather than a citation.
        assertFalse(
            "a version key in a Latin line is not a citation",
            arabicScript.containsMatchIn("ComplianceStandard(\"ECP\", \"203-2020\")")
        )
        assertFalse(
            "a citation that already lost its year is not caught again",
            arabicEditionYear.containsMatchIn("\u0627\u0644\u0643\u0648\u062f \u0627\u0644\u0645\u0635\u0631\u064a 203 \u0627\u0644\u0628\u0646\u062f 4-2-1-5")
        )
    }

    /**
     * A citation that lost its separator to a de-yearing pass: "ACI 318.7.6" where "ACI 318-25.7.6" belonged. The
     * edition-year check cannot see this - a string with a dot where a clause number belongs matches no year - so it
     * gets its own check, and this one reads comments too, because a mangled comment misleads the next reader as
     * surely as a mangled label misleads the engineer holding the sheet.
     *
     * The scan roots are every source root this app ships: app/src/main, and core/calculations/src/main, which holds
     * the shared engines and the entity names the sheets print. A new module goes in this list in the commit that adds
     * it - the check reads what it is pointed at, and nothing tells it when it is pointed at too little.
     */
    private val mangledCitation = Regex("""(ACI ?318M?|SBC ?304|ECP ?203)\.(?=\d)""")

    /** Every source root that ships printed text. The relative paths cover the test running from the app module or
     *  from the repository root; whichever exists is scanned, and the app root must exist. */
    private val citationRoots: List<File> = listOf(
        mainRoot,
        File("../core/calculations/src/main"),
        File("core/calculations/src/main")
    ).filter { it.isDirectory }

    @Test
    fun `no citation lost its separator`() {
        assertTrue(
            "the check must see the damage it exists for",
            mangledCitation.containsMatchIn("ACI 318.7.6")
        )
        listOf(
            "ACI 318 25.7.6",
            "SBC 304 25.5.2",
            "SBC 304-CR 25.2.1",
            "ECP 203 4-2-5-4-1",
            "ECP 203 Eq. 4-66"
        ).forEach { citation ->
            assertFalse(
                "a clause citation that kept its separator is not damage: $citation",
                mangledCitation.containsMatchIn(citation)
            )
        }
        assertTrue("the app source root must be scanned", citationRoots.contains(mainRoot))
        val hits = citationRoots.flatMap { root -> kotlinFiles(root) }.flatMap { file ->
            file.readText().lineSequence().withIndex().mapNotNull { (index, line) ->
                if (mangledCitation.containsMatchIn(line)) "${file.name}:${index + 1}: ${line.trim()}" else null
            }
        }
        assertTrue(
            "a code name is followed by a dot and a number, so a clause number was read as an edition year and " +
                "deleted, leaving a citation no reader can resolve: " + hits.joinToString(" | "),
            hits.isEmpty()
        )
    }

    @Test
    fun `no printed edition year anywhere`() {
        val files = kotlinFiles(mainRoot)
        assertTrue("the scan found no Kotlin sources under ${mainRoot.path}", files.size > 100)
        val perRoot = citationRoots.map { root ->
            root to kotlinFiles(root)
                .filter { file -> EDITION_IS_CONTENT.none { file.path.replace(File.separatorChar, '/').endsWith(it) } }
                .sumOf { linesCarrying(it.readText()) }
        }
        val total = perRoot.sumOf { it.second }
        assertEquals(
            "printed edition years by source root: " + perRoot.joinToString(", ") { "${it.first.path}=${it.second}" } +
                ". The clause number is the citation; the year dates the document and is wrong the moment the " +
                "edition moves. Write \"ECP 203\", not \"ECP 203-2025\", and find them with " + editionYear.pattern,
            0, total
        )
    }
}
