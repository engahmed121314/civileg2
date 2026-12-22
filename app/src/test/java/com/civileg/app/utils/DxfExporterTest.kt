package com.civileg.app.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import com.civileg.app.domain.calculations.utils.BbsEntry

class DxfExporterTest {

    private fun count(dxf: String, entity: String): Int =
        Regex("\n0\n$entity\n").findAll(dxf).count()

    @Test fun stairDrawingUsesDistinctTreadAndRiserCounts() {
        val drawing = ElementDxfDrawings.stairSection(
            "STAIR", 3900.0, 150.0, 14, 160.0, 25.0, 12.0, 150.0, treadCount = 13
        )
        val text = DxfExporter().renderToString(drawing)
        assertTrue(text.contains("14 risers / 13 treads"))
        assertTrue(text.contains("3900"))
        assertTrue(text.contains("2260")) // total rise plus waist
    }

    @Test
    fun stairSheet_showsStepStirrupCageSizedFromTheStairDesignWithNoInventedSpacing() {
        val on = DxfExporter().renderToString(ElementDxfDrawings.stairSection("STAIR", 3900.0, 150.0, 14, 160.0, 25.0, 12.0, 150.0, treadCount = 13, distBarDiaMm = 10.0, distBarSpacingMm = 200.0, stairWidthMm = 1200.0))
        assertTrue(on.contains("SD-Stirrups"))
        assertTrue(!on.contains("NOT CALCULATED") && !on.contains("UNVERIFIED") && !on.contains("SITE PRACTICE"))
        // Blank dia and spacing: the row states the size only. Nothing is printed in place of the missing values.
        assertTrue(on.contains("7 = STIRRUP CAGE PER STEP, 110 x 285.4 MM"))
        assertTrue(!on.contains("NOT DEFINED") && !on.contains("not defined"))
        // The row says why it schedules nothing. What must never happen is a row that ends on the pipe itself: a
        // promise of a value with nothing behind it. So the pipe has to be followed by the refusal, and no line may
        // end with a bare "MM |".
        assertTrue("the cage row states the size and then the refusal: $on",
            on.contains("285.4 MM | NOT SCHEDULED"))
        assertTrue("no row may end on a bare pipe",
            on.lineSequence().none { it.trimEnd().endsWith("MM |") })
        // Hand check (args: rise 150, waist 160, cover 25): step run 3900/13 = 300; slope step = sqrt(300^2 + 150^2) = 335.41;
        // cage length = 335.41 - 2*25 = 285.4; cage height = waist 160 - 2*25 = 110.
        assertTrue(on.contains("110 x 285.4 MM"))
        val custom = DxfExporter().renderToString(ElementDxfDrawings.stairSection("STAIR", 3900.0, 150.0, 14, 160.0, 25.0, 12.0, 150.0, treadCount = 13, distBarDiaMm = 10.0, distBarSpacingMm = 200.0, stairWidthMm = 1200.0, stepCageHeightMm = 200.0, stepCageLengthMm = 500.0, stepCageSpacingMm = 150.0))
        assertTrue(custom.contains("200 x 500 MM"))
        assertTrue(custom.contains("SPACING 150 MM"))
        assertTrue(!custom.contains("NOT DEFINED"))
        val withDia = DxfExporter().renderToString(ElementDxfDrawings.stairSection("STAIR", 3900.0, 150.0, 14, 160.0, 25.0, 12.0, 150.0, treadCount = 13, distBarDiaMm = 10.0, distBarSpacingMm = 200.0, stairWidthMm = 1200.0, stepCageDiaMm = 8.0, stepCageSpacingMm = 150.0))
        // DxfExporter writes the diameter sign as the AutoCAD code %%c.
        assertTrue(withDia.contains("110 x 285.4 MM | %%c8 | SPACING 150 MM"))
        val off = DxfExporter().renderToString(ElementDxfDrawings.stairSection("STAIR", 3900.0, 150.0, 14, 160.0, 25.0, 12.0, 150.0, treadCount = 13, distBarDiaMm = 10.0, distBarSpacingMm = 200.0, stairWidthMm = 1200.0, stepCage = false))
        assertTrue(!off.contains("STIRRUP CAGE PER STEP"))
    }

    @Test
    fun beamSection_emitsEntities_insideEntitiesSection() {
        val drawing = ElementDxfDrawings.beamSection(
            title = "BEAM B1",
            widthMm = 300.0,
            depthMm = 600.0,
            coverMm = 40.0,
            mainBarDiaMm = 16.0,
            mainBarCount = 4,
            stirrupDiaMm = 8.0,
            stirrupSpacingMm = 150.0
        )
        val dxf = DxfExporter().renderToString(drawing)

        assertTrue(dxf.startsWith("0\nSECTION"))
        assertTrue(dxf.contains("2\nENTITIES"))
        assertTrue(dxf.endsWith("0\nEOF\n"))

        val entitiesStart = dxf.indexOf("2\nENTITIES")
        val entitiesEnd = dxf.indexOf("0\nENDSEC\n", entitiesStart)
        assertTrue("ENTITIES section must be closed", entitiesEnd > entitiesStart)

        val entityRegion = dxf.substring(entitiesStart, entitiesEnd)
        // regression: entities previously dropped because the file builder shadowed `sb`
        assertTrue("beam outline lines missing", count(entityRegion, "LINE") >= 4)
        assertEquals("one circle per main bar", 4, count(entityRegion, "CIRCLE"))
        assertTrue(entityRegion.contains("0\nTEXT\n"))
    }

    @Test
    fun document_hasCompleteAc1027StructureAndUniqueHandles() {
        val drawing = ElementDxfDrawings.beamSection(
            title = "BEAM B1", widthMm = 300.0, depthMm = 600.0, coverMm = 40.0,
            mainBarDiaMm = 16.0, mainBarCount = 4, stirrupDiaMm = 8.0, stirrupSpacingMm = 150.0
        )
        val dxf = DxfExporter().renderToString(drawing)

        // Every section a modern CAD application expects.
        listOf("HEADER", "TABLES", "BLOCKS", "ENTITIES", "OBJECTS").forEach { section ->
            assertTrue("missing $section section", dxf.contains("0\nSECTION\n2\n$section\n"))
        }
        assertTrue(dxf.contains("1\nAC1027\n"))
        assertTrue(dxf.contains("0\nTABLE\n2\nSTYLE\n"))
        assertTrue(dxf.contains("0\nTABLE\n2\nLAYER\n"))
        assertTrue(dxf.contains("0\nTABLE\n2\nBLOCK_RECORD\n"))
        assertTrue(dxf.contains("0\nTABLE\n2\nDIMSTYLE\n"))
        assertTrue(dxf.contains("2\n*Model_Space\n"))
        assertTrue(dxf.contains("2\n*Paper_Space\n"))

        // Regression: the old writer emitted an empty text-height tag (42) in STYLE,
        // which made ezdxf/AutoCAD reject the whole file.
        assertTrue("empty 42 tag in STYLE table", !dxf.contains("\n42\n\n"))

        // Entity handles must be unique or CAD readers silently drop objects.
        val handles = dxf.lines().map { it.trim() }.chunked(2)
            .filter { it.size == 2 && (it[0] == "5" || it[0] == "105") }
            .map { it[1] }
        assertTrue("no handles emitted", handles.size > 30)
        val duplicates = handles.groupBy { it }.filter { it.value.size > 1 }
        assertEquals("duplicate DXF handles: $duplicates", handles.size, handles.distinct().size)
    }

    @Test
    fun everyFactory_producesNonEmptyEntitySection() {
        val drawings = listOf(
            ElementDxfDrawings.beamElevation("BEAM", 6000.0, 600.0, 40.0, 16.0, 8.0, 150.0),
            ElementDxfDrawings.columnSection("COLUMN", 400.0, 400.0, 40.0, 16.0, 8, 8.0, 150.0),
            ElementDxfDrawings.slabSection("SLAB", 5000.0, 200.0, 25.0, 12.0, 150.0),
            ElementDxfDrawings.footingSection("FOOTING", 2000.0, 500.0, 50.0, 16.0, 150.0, 400.0,
                countSpacedAcrossWidth = SheetBarCallout.runCount(2000.0, 50.0, 150.0)),
            ElementDxfDrawings.combinedFootingSection(
                "COMBINED", 6000.0, 600.0, 50.0, 16.0, 150.0, 400.0, listOf(1000.0, 5000.0),
                fyMpa = 400.0, fcuMpa = 30.0, code = "SBC"
            ),
            ElementDxfDrawings.pileElevation("PILE", 12000.0, 600.0, 50.0, 16.0, 6, 8.0, 200.0),
            ElementDxfDrawings.retainingWallSection("WALL", 2500.0, 400.0, 4000.0, 300.0, 50.0, 16.0, 150.0),
            ElementDxfDrawings.stairSection("STAIR", 3000.0, 175.0, 15, 200.0, 25.0, 12.0, 150.0),
            ElementDxfDrawings.tankSection("TANK", 4000.0, 3000.0, 250.0, 40.0, 16.0, 150.0),
            ElementDxfDrawings.steelISection("IPE 300", 300.0, 150.0, 7.1, 10.7),
            ElementDxfDrawings.basePlate("BASE PLATE", 500.0, 500.0, 25.0, 20.0, 4, 300.0, 300.0),
            ElementDxfDrawings.generic("ELEMENT", 1000.0, 500.0)
        )

        val exporter = DxfExporter()
        drawings.forEachIndexed { i, drawing ->
            val dxf = exporter.renderToString(drawing)
            val start = dxf.indexOf("2\nENTITIES")
            val end = dxf.indexOf("0\nENDSEC\n", start)
            val region = dxf.substring(start, end)
            assertTrue("drawing #$i produced no entities", region.contains("0\nLINE\n"))
            assertTrue("drawing #$i not terminated", dxf.endsWith("0\nEOF\n"))
        }
    }

    @Test
    fun exportBoth_producesDxfFileWithEntities() {
        val drawing = ElementDxfDrawings.generic("TEST", 1000.0, 500.0)
        val dir = File(System.getProperty("java.io.tmpdir"), "civileg-dxf-${System.nanoTime()}")
        dir.mkdirs()
        val out = File(dir, "element.dxf")

        val file = DxfExporter().exportDxf(drawing, out.absolutePath)

        assertNotNull(file)
        val text = out.readText()
        assertTrue(text.contains("0\nEOF"))
        assertTrue("DXF file must contain line entities", count(text, "LINE") >= 4)
        dir.deleteRecursively()
    }

    @Test
    fun exportWithBbs_appendsScheduleTable() {
        val drawing = ElementDxfDrawings.generic("BEAM B1", 1000.0, 500.0)
        val entries = listOf(
            BbsEntry(
                memberMark = "B1", barMark = "01", diameter = 16, shapeCode = 0,
                count = 4, lengthA = 6000.0, totalLengthPerBar = 6300.0,
                totalWeightKg = 4 * 6300.0 / 1000.0 * (16.0 * 16.0 / 162.0)
            ),
            BbsEntry(
                memberMark = "B1", barMark = "02", diameter = 8, shapeCode = 51,
                count = 20, lengthA = 200.0, lengthB = 500.0, totalLengthPerBar = 1400.0,
                totalWeightKg = 20 * 1400.0 / 1000.0 * (8.0 * 8.0 / 162.0)
            )
        )
        val dir = File(System.getProperty("java.io.tmpdir"), "civileg-bbs-${System.nanoTime()}")
        dir.mkdirs()
        val out = File(dir, "beam.dxf")

        val file = DxfExporter().exportDxf(drawing, out.absolutePath, entries)

        assertNotNull(file)
        val text = out.readText()
        assertTrue(text.contains("BAR BENDING SCHEDULE"))
        assertTrue(text.contains("TOTAL STEEL"))
        assertTrue(text.contains("B1"))
        assertTrue(text.contains("51"))
        dir.deleteRecursively()
    }

    @Test
    fun genericDrawing_writesSummaryLinesBelowSheet() {
        val drawing = ElementDxfDrawings.generic(
            title = "SEISMIC SUMMARY",
            widthMm = 600.0,
            heightMm = 400.0,
            summaryLines = listOf("Base shear V = 812.4 kN", "Zone 3 / Soil C")
        )

        val dxf = DxfExporter().renderToString(drawing)

        assertTrue(dxf.contains("SEISMIC SUMMARY"))
        assertTrue(dxf.contains("Base shear V = 812.4 kN"))
        assertTrue(dxf.contains("Zone 3 / Soil C"))
        assertTrue(count(dxf, "TEXT") >= 5)
    }
}
