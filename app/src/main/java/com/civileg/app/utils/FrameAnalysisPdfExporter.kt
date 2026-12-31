package com.civileg.app.utils

import android.content.Context
import android.util.Log
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import com.civileg.app.R
import com.civileg.app.domain.entities.*
import com.civileg.app.domain.frameview.DiagramLabels
import com.civileg.app.domain.calculations.DesignVerdict
import com.civileg.app.domain.calculations.sbc.SbcCh18MemberLimits
import com.civileg.app.domain.calculations.sbc.SbcCh18StrongColumn
import com.civileg.app.domain.calculations.sbc.SbcCh18JointShear
import com.civileg.app.domain.calculations.sbc.SbcCh18Confinement
import com.civileg.app.domain.calculations.exportWarnings
import com.civileg.app.domain.modeler.FrameSceneView
import com.civileg.app.domain.modeler.ModelerLayerVisibility
import com.civileg.app.viewmodel.DiagramType
import com.itextpdf.io.font.PdfEncodings
import com.itextpdf.kernel.font.PdfFont
import com.itextpdf.kernel.font.PdfFontFactory
import com.itextpdf.kernel.geom.PageSize
import com.itextpdf.kernel.pdf.PdfDocument
import com.itextpdf.kernel.pdf.PdfWriter
import com.itextpdf.kernel.pdf.canvas.PdfCanvas
import com.itextpdf.layout.*
import com.itextpdf.layout.element.*
import com.itextpdf.layout.properties.*
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.*

/**
 * تصدير تقرير تحليل الإطارات إلى PDF (عربي/إنجليزي)
 */
/**
 * The label an English sheet prints for a member: the engineer's own name when the field holds one, otherwise the
 * member's role and id - "Column #1", "Beam #3" - which is the pair the report's "#" column and the DXF already use.
 *
 * The name column used to print whatever the field held, and the frame templates wrote their own names into that
 * field in the page's language, so an English sheet printed "عمود أيسر" for a frame the app had created. A name
 * matching one of those generated shapes is treated as no name at all, which is also the migration: a project saved
 * before this change carries the old words and prints exactly as a project created after it.
 */
internal fun frameSheetMemberName(member: FrameMember): String =
    member.typedName().ifEmpty { "${member.memberType.displayNameEn} #${member.id}" }

object FrameAnalysisPdfExporter {

    private fun Paragraph.arabicStyle(font: PdfFont, fontSize: Float): Paragraph {
        // CRITICAL FIX: When Paragraph was created with text directly (e.g., Paragraph("text")),
        // the text is added as a Text run using the DEFAULT font (Helvetica).
        // Setting .setFont() afterwards changes paragraph-level font but the existing
        // Text run still uses Helvetica, causing Arabic to render as boxes.
        //
        // To fix this, callers should use the styledEnglishParagraph() helper below
        // which creates the Paragraph empty and adds the text with the correct font.
        return this.setFont(font).setFontSize(fontSize)
            .setBaseDirection(BaseDirection.RIGHT_TO_LEFT)
    }

    /**
     * Create a Paragraph with proper Arabic shaping.
     * Use this instead of Paragraph(text).arabicStyle(...) for any text containing Arabic.
     *
     * CRITICAL FIX: Shapes Arabic letters to Presentation Forms (0xFE80-0xFEFF)
     * BEFORE passing to iText. iText 8 AGPL does NOT shape Arabic automatically.
     *
     * CRITICAL FIX (2026-07-26): Use PdfTextSegmenter to split mixed Arabic/Latin
     * text into segments, rendering each with the appropriate font. This prevents
     * the "encrypted-looking" output that occurred when Latin chars in mixed text
     * were rendered with the Arabic font (which only has 15 Latin chars).
     */
    private fun styledEnglishParagraph(text: String, font: PdfFont, fontSize: Float, bold: Boolean = false): Paragraph {
        val helFont = try {
            PdfFontFactory.createFont(if (bold) "Helvetica-Bold" else "Helvetica")
        } catch (_: Exception) {
            PdfFontFactory.createFont("Helvetica")
        }
        // A line carrying Arabic goes through the segmenter: the Arabic runs get the shaped Arabic font the caller
        // passed and the Latin runs keep Helvetica. This body used to ignore that font and print every line in Helvetica
        // after SheetGlyphs.printable, which is a WinAnsi map, so an Arabic member name reached the page as "????" while
        // the Latin around it was intact. An Arabic-only sheet line is not a WinAnsi line.
        if (com.civileg.app.utils.SheetGlyphs.carriesArabic(text)) {
            return com.civileg.app.utils.PdfTextSegmenter.buildMixedParagraph(
                text = text, arabicFont = font, latinFont = helFont, fontSize = fontSize
            )
        }
        return Paragraph().add(Text(com.civileg.app.utils.SheetGlyphs.printable(text)).setFont(helFont).setFontSize(fontSize))
    }

    fun generateFrameAnalysisPdf(
        context: Context,
        nodes: List<FrameNode>,
        members: List<FrameMember>,
        nodalLoads: List<NodalLoad>,
        memberLoads: List<MemberLoad>,
        settings: FrameAnalysisSettings,
        result: FrameAnalysisResult?,
        slabs: List<SlabPanel> = emptyList(),
        sceneView: FrameSceneView? = null,
        concreteResults: List<ConcreteMemberDesignResult> = emptyList()
    ): File {
        val file = File(context.getExternalFilesDir(null) ?: context.cacheDir, "FrameAnalysis_${System.currentTimeMillis()}.pdf")
        try {
        val writer = com.civileg.app.trial.TrialQuota.pdfWriter(file)
        val pdfDoc = PdfDocument(writer)
        val document = Document(pdfDoc, PageSize.A4)
        document.setMargins(36f, 36f, 36f, 36f)

        // Arabic font - use ArabicFontProvider (never returns null)
        val arabicFont: PdfFont = ArabicFontProvider.getArabicPdfFont(context, bold = false)
        val arabicBold: PdfFont = ArabicFontProvider.getArabicPdfFont(context, bold = true)

        // === Page 1: Frame Geometry + Drawing ===
        // Title
        document.add(Paragraph("Frame Structural Analysis Report")
            .setFontSize(20f).setTextAlignment(TextAlignment.CENTER)
            .setMarginBottom(5f))
        fun comboEn(name: String): String {
            val c = settings.loadCombinations.firstOrNull { it.name == name } ?: return name
            val base = c.displayName(arabic = false)
            return if (c.requiresSpecialCheck) "$base [requires an approved special check]" else base
        }
        document.add(Paragraph("Design Code: ${settings.designCode.version}")
            .setFontSize(11f).setTextAlignment(TextAlignment.CENTER)
            .setMarginBottom(5f))
        // Which solve the numbers below come from and which basis the verdicts were computed on, read off the result
        // rather than assumed. A report that prints one combination's verdict without naming it reads as the
        // governing one, and the page it was exported from may be showing a combination rather than the envelope.
        if (result != null && result.isSolved) {
            document.add(Paragraph(
                com.civileg.app.domain.frameview.FrameDesignBasis.label(
                    arabic = false, solve = result.designCombination, result = result
                )
            ).setFontSize(10f).setTextAlignment(TextAlignment.CENTER).setMarginBottom(15f))
        }

        // Frame drawing as bitmap
        val bitmap = generateFrameBitmap(
            nodes, members, memberLoads, nodalLoads, slabs, result, DiagramType.BMD, sceneView
        )
        if (bitmap != null) {
            val imgData = com.itextpdf.io.image.ImageDataFactory.create(bitmap.toByteArray(Bitmap.CompressFormat.PNG, 100))
            val img = com.itextpdf.layout.element.Image(imgData)
            img.setWidth(UnitValue.createPointValue(fitImageWidth(bitmap)))
            img.setAutoScaleHeight(true)
            document.add(img)
        }

        // === Nodes Table ===
        document.add(styledEnglishParagraph("Nodes", arabicBold, 14f, bold = true).setMarginTop(15f))
        val nodeTable = Table(UnitValue.createPercentArray(floatArrayOf(15f, 25f, 25f, 35f))).useAllAvailableWidth()
        nodeTable.addHeaderCell(Cell().add(Paragraph("ID").setFontSize(9f).setBold()))
        nodeTable.addHeaderCell(Cell().add(Paragraph("X (m)").setFontSize(9f).setBold()))
        nodeTable.addHeaderCell(Cell().add(Paragraph("Y (m)").setFontSize(9f).setBold()))
        nodeTable.addHeaderCell(Cell().add(Paragraph("Support").setFontSize(9f).setBold()))
        for (node in nodes) {
            nodeTable.addCell(Cell().add(Paragraph("${node.id}").setFontSize(8f)))
            nodeTable.addCell(Cell().add(Paragraph(String.format("%.2f", node.x)).setFontSize(8f)))
            nodeTable.addCell(Cell().add(Paragraph(String.format("%.2f", node.y)).setFontSize(8f)))
            nodeTable.addCell(Cell().add(Paragraph(node.support.displayNameEn).setFontSize(8f)))
        }
        document.add(nodeTable)

        // === Members Table ===
        document.add(styledEnglishParagraph("Members", arabicBold, 14f, bold = true).setMarginTop(15f))
        val memTable = Table(UnitValue.createPercentArray(floatArrayOf(7f, 18f, 11f, 11f, 14f, 27f, 12f))).useAllAvailableWidth()
        memTable.addHeaderCell(Cell().add(Paragraph("#").setFontSize(8f).setBold()))
        memTable.addHeaderCell(Cell().add(Paragraph("Name").setFontSize(8f).setBold()))
        memTable.addHeaderCell(Cell().add(Paragraph("I -> J").setFontSize(8f).setBold()))
        memTable.addHeaderCell(Cell().add(Paragraph("Type").setFontSize(8f).setBold()))
        memTable.addHeaderCell(Cell().add(Paragraph("Material").setFontSize(8f).setBold()))
        memTable.addHeaderCell(Cell().add(Paragraph("Section").setFontSize(8f).setBold()))
        memTable.addHeaderCell(Cell().add(Paragraph("Releases").setFontSize(8f).setBold()))
        for (m in members) {
            memTable.addCell(Cell().add(Paragraph("${m.id}").setFontSize(7f)))
            memTable.addCell(Cell().add(Paragraph(frameSheetMemberName(m)).setFontSize(7f)))
            memTable.addCell(Cell().add(Paragraph("${m.nodeI}->${m.nodeJ}").setFontSize(7f)))
            memTable.addCell(Cell().add(Paragraph(m.memberType.displayNameEn).setFontSize(7f)))
            memTable.addCell(Cell().add(Paragraph(m.materialType.displayNameEn).setFontSize(7f)))
            val secDesc = if (m.materialType == FrameMaterialType.Concrete && m.concreteSection != null)
                "b=${m.concreteSection!!.width} h=${m.concreteSection!!.depth} mm"
            else m.steelSectionName?.trim()?.takeUnless {
                it.isEmpty() || it.equals("Auto", ignoreCase = true)
            } ?: "Auto"
            memTable.addCell(Cell().add(Paragraph(secDesc).setFontSize(7f)))
            val releases = when {
                m.releaseI && m.releaseJ -> "I + J"
                m.releaseI -> "I"
                m.releaseJ -> "J"
                else -> "-"
            }
            memTable.addCell(Cell().add(Paragraph(releases).setFontSize(7f)))
        }
        document.add(memTable)

        // === Slab Panels Table ===
        if (slabs.isNotEmpty()) {
            document.add(styledEnglishParagraph("Slab Panels", arabicBold, 14f, bold = true).setMarginTop(15f))
            val slabTable = Table(UnitValue.createPercentArray(floatArrayOf(8f, 26f, 15f, 15f, 12f, 24f))).useAllAvailableWidth()
            slabTable.addHeaderCell(Cell().add(Paragraph("#").setFontSize(8f).setBold()))
            slabTable.addHeaderCell(Cell().add(Paragraph("Joints").setFontSize(8f).setBold()))
            slabTable.addHeaderCell(Cell().add(Paragraph("Thickness (mm)").setFontSize(8f).setBold()))
            slabTable.addHeaderCell(Cell().add(Paragraph("Load (kN/m2)").setFontSize(8f).setBold()))
            slabTable.addHeaderCell(Cell().add(Paragraph("Case").setFontSize(8f).setBold()))
            slabTable.addHeaderCell(Cell().add(Paragraph("Distribution").setFontSize(8f).setBold()))
            for (s in slabs) {
                slabTable.addCell(Cell().add(Paragraph("${s.id}").setFontSize(7f)))
                slabTable.addCell(Cell().add(Paragraph(s.nodeIds.joinToString(" -> ")).setFontSize(7f)))
                slabTable.addCell(Cell().add(Paragraph(String.format("%.0f", s.thicknessMm)).setFontSize(7f)))
                slabTable.addCell(Cell().add(Paragraph(fmt(s.loadKNm2)).setFontSize(7f)))
                slabTable.addCell(Cell().add(Paragraph(s.loadCase).setFontSize(7f)))
                slabTable.addCell(Cell().add(Paragraph(if (s.distribution == SlabDistribution.OneWay) "One-way" else "Two-way").setFontSize(7f)))
            }
            document.add(slabTable)
        }

        // === SBC 304 Chapter 18 member limits ===
        // Both scope inputs are printed, because the check is an input and never an inference. A check whose inputs
        // the page does not hold is its own row saying so - the report never prints a limit it did not compute.
        val ch18 = SbcCh18MemberLimits.check(
            nodes = nodes, members = members, designs = concreteResults,
            isPartOfSfrs = settings.isPartOfSfrs, seismicSystemCode = settings.seismicSystemCode
        )
        document.add(styledEnglishParagraph("SBC 304 chapter 18 - special moment frame member limits", arabicBold, 14f, bold = true).setMarginTop(15f))
        document.add(Paragraph(
            "Part of the seismic-force-resisting system: ${if (settings.isPartOfSfrs) "yes" else "no"}" +
                "    Seismic system: ${settings.seismicSystemCode.ifBlank { "none" }}"
        ).setFontSize(8f))
        if (!ch18.assessed) {
            document.add(Paragraph("Chapter 18 is not checked: ${ch18.reason}")
                .setFontSize(8f)
                .setFontColor(com.itextpdf.kernel.colors.DeviceRgb(230, 81, 0)))
        } else {
            val ch18Table = Table(UnitValue.createPercentArray(floatArrayOf(15f, 13f, 28f, 12f, 12f, 20f))).useAllAvailableWidth()
            ch18Table.addHeaderCell(Cell().add(Paragraph("Member").setFontSize(8f).setBold()))
            ch18Table.addHeaderCell(Cell().add(Paragraph("Clause").setFontSize(8f).setBold()))
            ch18Table.addHeaderCell(Cell().add(Paragraph("Check").setFontSize(8f).setBold()))
            ch18Table.addHeaderCell(Cell().add(Paragraph("Value").setFontSize(8f).setBold()))
            ch18Table.addHeaderCell(Cell().add(Paragraph("Limit").setFontSize(8f).setBold()))
            ch18Table.addHeaderCell(Cell().add(Paragraph("Result").setFontSize(8f).setBold()))
            for (row in ch18.rows) {
                ch18Table.addCell(Cell().add(styledEnglishParagraph(row.memberName, arabicFont, 7f)))
                ch18Table.addCell(Cell().add(Paragraph(row.clause).setFontSize(7f)))
                ch18Table.addCell(Cell().add(Paragraph(row.item).setFontSize(7f)))
                ch18Table.addCell(Cell().add(Paragraph("${fmt(row.value)} ${row.unit}").setFontSize(7f)))
                ch18Table.addCell(Cell().add(Paragraph(
                    "${if (row.atLeast) ">=" else "<="} ${fmt(row.limit)} ${row.unit}").setFontSize(7f)))
                ch18Table.addCell(Cell().add(Paragraph(if (row.passes) "satisfied" else "NOT satisfied")
                    .setFontSize(7f)
                    .setFontColor(com.itextpdf.kernel.colors.DeviceRgb(
                        if (row.passes) 46 else 198, if (row.passes) 125 else 40, if (row.passes) 50 else 40))))
            }
            for (nf in ch18.notFormed) {
                ch18Table.addCell(Cell().add(styledEnglishParagraph(nf.memberName, arabicFont, 7f)))
                ch18Table.addCell(Cell().add(Paragraph("-").setFontSize(7f)))
                ch18Table.addCell(Cell().add(Paragraph(nf.item).setFontSize(7f)))
                ch18Table.addCell(Cell().add(Paragraph("-").setFontSize(7f)))
                ch18Table.addCell(Cell().add(Paragraph("-").setFontSize(7f)))
                ch18Table.addCell(Cell().add(Paragraph("not formed: ${nf.reason}")
                    .setFontSize(7f)
                    .setFontColor(com.itextpdf.kernel.colors.DeviceRgb(230, 81, 0))))
            }
            document.add(ch18Table)
        }
        // 18.7.3.2, at each joint. The screen and this report print the same check from the same solve: a report that
        // leaves out a ratio the screen shows is the worse of the two, because the report is what leaves the office.
        // Shown only under SBC - the ratio is that code's clause, and a report that prints it under ACI or ECP names a
        // rule the engineer did not select. A frame with no solve still gets the heading and the reason, never silence.
        if (settings.designCode == DesignCode.SBC) {
            document.add(styledEnglishParagraph(
                "SBC 304 18.7.3.2 - strong-column/weak-beam ratio at each joint", arabicBold, 12f, bold = true
            ).setMarginTop(12f))
            val strong = SbcCh18StrongColumn.check(
                nodes = nodes, members = members, designs = concreteResults,
                solves = result?.combinationSolves ?: emptyList(), isPartOfSfrs = settings.isPartOfSfrs
            )
            if (!strong.assessed) {
                document.add(Paragraph("Not checked: ${strong.reason}")
                    .setFontSize(8f)
                    .setFontColor(com.itextpdf.kernel.colors.DeviceRgb(230, 81, 0)))
            } else {
                val scwbTable = Table(UnitValue.createPercentArray(floatArrayOf(10f, 16f, 20f, 10f, 26f, 18f))).useAllAvailableWidth()
                scwbTable.addHeaderCell(Cell().add(Paragraph("Joint").setFontSize(8f).setBold()))
                scwbTable.addHeaderCell(Cell().add(Paragraph("Sum Mnc (kN.m)").setFontSize(8f).setBold()))
                scwbTable.addHeaderCell(Cell().add(Paragraph("(6/5) Sum Mnb (kN.m)").setFontSize(8f).setBold()))
                scwbTable.addHeaderCell(Cell().add(Paragraph("Ratio").setFontSize(8f).setBold()))
                scwbTable.addHeaderCell(Cell().add(Paragraph("Governing combination").setFontSize(8f).setBold()))
                scwbTable.addHeaderCell(Cell().add(Paragraph("Result").setFontSize(8f).setBold()))
                for (row in strong.rows) {
                    scwbTable.addCell(Cell().add(Paragraph("${row.nodeId}").setFontSize(7f)))
                    scwbTable.addCell(Cell().add(Paragraph(fmt(row.columnMomentKnM)).setFontSize(7f)))
                    scwbTable.addCell(Cell().add(Paragraph(fmt(row.beamMomentKnM)).setFontSize(7f)))
                    scwbTable.addCell(Cell().add(Paragraph(fmt(row.ratio)).setFontSize(7f)))
                    scwbTable.addCell(Cell().add(Paragraph(row.governingCombination).setFontSize(7f)))
                    scwbTable.addCell(Cell().add(Paragraph(if (row.passes) "satisfied" else "NOT satisfied")
                        .setFontSize(7f)
                        .setFontColor(com.itextpdf.kernel.colors.DeviceRgb(
                            if (row.passes) 46 else 198, if (row.passes) 125 else 40, if (row.passes) 50 else 40))))
                }
                document.add(scwbTable)
                for (row in strong.rows) {
                    for (nf in row.notFormed) {
                        document.add(Paragraph("Joint ${row.nodeId} not formed: $nf")
                            .setFontSize(7f)
                            .setFontColor(com.itextpdf.kernel.colors.DeviceRgb(230, 81, 0)))
                    }
                    if (row.consequence.isNotBlank()) {
                        document.add(Paragraph("Joint ${row.nodeId}: ${row.consequence}")
                            .setFontSize(7f)
                            .setFontColor(com.itextpdf.kernel.colors.DeviceRgb(198, 40, 40)))
                    }
                }
                document.add(Paragraph(
                    "Nominal strengths: the columns at the factored axial force of the combination named on each row, " +
                        "the beams from the steel in tension for that direction. The slab contribution of 18.7.3.2 is " +
                        "not modelled, so every ratio here is a lower bound."
                ).setFontSize(7f).setFontColor(com.itextpdf.kernel.colors.DeviceRgb(97, 97, 97)))
            }
        }
        // 18.8.4, at each joint. Same solve as the ratio above and the same reason for the SBC gate.
        if (settings.designCode == DesignCode.SBC) {
            document.add(styledEnglishParagraph(
                "SBC 304 18.8.4 - joint shear at each joint", arabicBold, 12f, bold = true
            ).setMarginTop(12f))
            val joints = SbcCh18JointShear.check(
                nodes = nodes, members = members, designs = concreteResults,
                solves = result?.combinationSolves ?: emptyList(), isPartOfSfrs = settings.isPartOfSfrs,
                transverse = settings.jointTransverseBeams
            )
            if (!joints.assessed) {
                document.add(Paragraph("Not checked: ${joints.reason}")
                    .setFontSize(8f)
                    .setFontColor(com.itextpdf.kernel.colors.DeviceRgb(230, 81, 0)))
            } else {
                val jointTable = Table(UnitValue.createPercentArray(floatArrayOf(8f, 12f, 12f, 7f, 13f, 30f, 18f))).useAllAvailableWidth()
                jointTable.addHeaderCell(Cell().add(Paragraph("Joint").setFontSize(8f).setBold()))
                jointTable.addHeaderCell(Cell().add(Paragraph("Vu (kN)").setFontSize(8f).setBold()))
                jointTable.addHeaderCell(Cell().add(Paragraph("phiVn (kN)").setFontSize(8f).setBold()))
                jointTable.addHeaderCell(Cell().add(Paragraph("k").setFontSize(8f).setBold()))
                jointTable.addHeaderCell(Cell().add(Paragraph("Confined faces").setFontSize(8f).setBold()))
                jointTable.addHeaderCell(Cell().add(Paragraph("Governing combination").setFontSize(8f).setBold()))
                jointTable.addHeaderCell(Cell().add(Paragraph("Result").setFontSize(8f).setBold()))
                for (row in joints.rows) {
                    jointTable.addCell(Cell().add(Paragraph("${row.nodeId}").setFontSize(7f)))
                    jointTable.addCell(Cell().add(Paragraph(fmt(row.demandKn)).setFontSize(7f)))
                    jointTable.addCell(Cell().add(Paragraph(fmt(row.capacityKn)).setFontSize(7f)))
                    jointTable.addCell(Cell().add(Paragraph(fmt(row.strengthFactor)).setFontSize(7f)))
                    jointTable.addCell(Cell().add(Paragraph("${row.confinedSides} of 4").setFontSize(7f)))
                    jointTable.addCell(Cell().add(Paragraph(row.governingCombination).setFontSize(7f)))
                    jointTable.addCell(Cell().add(Paragraph(if (row.passes) "satisfied" else "NOT satisfied")
                        .setFontSize(7f)
                        .setFontColor(com.itextpdf.kernel.colors.DeviceRgb(
                            if (row.passes) 46 else 198, if (row.passes) 125 else 40, if (row.passes) 50 else 40))))
                }
                document.add(jointTable)
                for (row in joints.rows) {
                    for (nf in row.notFormed) {
                        document.add(Paragraph("Joint ${row.nodeId} not formed: $nf")
                            .setFontSize(7f)
                            .setFontColor(com.itextpdf.kernel.colors.DeviceRgb(230, 81, 0)))
                    }
                    if (row.consequence.isNotBlank()) {
                        document.add(Paragraph("Joint ${row.nodeId}: ${row.consequence}")
                            .setFontSize(7f)
                            .setFontColor(com.itextpdf.kernel.colors.DeviceRgb(198, 40, 40)))
                    }
                }
                document.add(Paragraph(
                    "Demand: the beam steel at 1.25 fy less the column shear at the joint, both sway directions, the " +
                        "larger governing. Strength: f'c and the joint area only, so joint transverse reinforcement " +
                        "does not raise it. phi is 0.85, the value 21.2.4.3 gives a beam-column joint."
                ).setFontSize(7f).setFontColor(com.itextpdf.kernel.colors.DeviceRgb(97, 97, 97)))
            }
        }
        // 18.6.4 and 18.7.5, at the same place on the page as the two checks above it.
        if (settings.designCode == DesignCode.SBC) {
            document.add(styledEnglishParagraph(
                "SBC 304 18.6.4 and 18.7.5 - confinement and detailing of the hinge regions", arabicBold, 12f, bold = true
            ).setMarginTop(12f))
            val confinement = SbcCh18Confinement.check(
                nodes = nodes, members = members, designs = concreteResults, isPartOfSfrs = settings.isPartOfSfrs
            )
            if (!confinement.assessed) {
                document.add(Paragraph("Not checked: ${confinement.reason}")
                    .setFontSize(8f)
                    .setFontColor(com.itextpdf.kernel.colors.DeviceRgb(230, 81, 0)))
            } else {
                val confTable = Table(UnitValue.createPercentArray(floatArrayOf(14f, 12f, 12f, 12f, 14f, 14f, 22f))).useAllAvailableWidth()
                confTable.addHeaderCell(Cell().add(Paragraph("Member").setFontSize(8f).setBold()))
                confTable.addHeaderCell(Cell().add(Paragraph("Zone (mm)").setFontSize(8f).setBold()))
                confTable.addHeaderCell(Cell().add(Paragraph("Spacing (mm)").setFontSize(8f).setBold()))
                confTable.addHeaderCell(Cell().add(Paragraph("Limit (mm)").setFontSize(8f).setBold()))
                confTable.addHeaderCell(Cell().add(Paragraph("Ash/(s bc)").setFontSize(8f).setBold()))
                confTable.addHeaderCell(Cell().add(Paragraph("Required").setFontSize(8f).setBold()))
                confTable.addHeaderCell(Cell().add(Paragraph("Result").setFontSize(8f).setBold()))
                for (row in confinement.rows) {
                    val confined = row.spacingPasses && row.amountPasses
                    confTable.addCell(Cell().add(styledEnglishParagraph(row.memberName, arabicFont, 7f)))
                    confTable.addCell(Cell().add(Paragraph(fmt(row.zoneLengthMm)).setFontSize(7f)))
                    confTable.addCell(Cell().add(Paragraph(fmt(row.providedSpacingMm)).setFontSize(7f)))
                    confTable.addCell(Cell().add(Paragraph(fmt(row.maxSpacingMm)).setFontSize(7f)))
                    confTable.addCell(Cell().add(Paragraph(if (row.isColumn) fmt4(row.providedRatio) else "-").setFontSize(7f)))
                    confTable.addCell(Cell().add(Paragraph(if (row.isColumn) fmt4(row.requiredRatio) else "-").setFontSize(7f)))
                    confTable.addCell(Cell().add(Paragraph(if (confined) "satisfied" else "NOT satisfied")
                        .setFontSize(7f)
                        .setFontColor(com.itextpdf.kernel.colors.DeviceRgb(
                            if (confined) 46 else 198, if (confined) 125 else 40, if (confined) 50 else 40))))
                }
                document.add(confTable)
                for (row in confinement.rows) {
                    document.add(Paragraph("${row.memberName}: ${row.zoneBasis}; spacing limit: ${row.spacingBasis}; " +
                        "amount: ${if (row.isColumn) row.ratioBasis else "no amount rule for a beam"}")
                        .setFontSize(7f).setFontColor(com.itextpdf.kernel.colors.DeviceRgb(97, 97, 97)))
                    for (nf in row.notFormed) {
                        document.add(Paragraph("${row.memberName} not formed: $nf")
                            .setFontSize(7f)
                            .setFontColor(com.itextpdf.kernel.colors.DeviceRgb(230, 81, 0)))
                    }
                    if (row.consequence.isNotBlank()) {
                        document.add(Paragraph(row.consequence)
                            .setFontSize(7f)
                            .setFontColor(com.itextpdf.kernel.colors.DeviceRgb(198, 40, 40)))
                    }
                }
                document.add(Paragraph(
                    "Compared against the transverse reinforcement the design carries. A member that passes its shear " +
                        "design can still be too loosely confined over the hinge region, which is what this table finds."
                ).setFontSize(7f).setFontColor(com.itextpdf.kernel.colors.DeviceRgb(97, 97, 97)))
            }
        }
        // 18.8.3, the hoops inside the joint, at the same place on the page as the checks above it.
        if (settings.designCode == DesignCode.SBC) {
            document.add(styledEnglishParagraph(
                "SBC 304 18.8.3 - transverse reinforcement inside the joints", arabicBold, 12f, bold = true
            ).setMarginTop(12f))
            val jointHoops = SbcCh18Confinement.checkJoints(
                nodes = nodes, members = members, designs = concreteResults,
                transverse = settings.jointTransverseBeams, isPartOfSfrs = settings.isPartOfSfrs
            )
            if (!jointHoops.assessed) {
                document.add(Paragraph("Not checked: ${jointHoops.reason}")
                    .setFontSize(8f)
                    .setFontColor(com.itextpdf.kernel.colors.DeviceRgb(230, 81, 0)))
            } else {
                val jtTable = Table(UnitValue.createPercentArray(floatArrayOf(7f, 13f, 11f, 11f, 13f, 13f, 32f))).useAllAvailableWidth()
                jtTable.addHeaderCell(Cell().add(Paragraph("Joint").setFontSize(8f).setBold()))
                jtTable.addHeaderCell(Cell().add(Paragraph("Column").setFontSize(8f).setBold()))
                jtTable.addHeaderCell(Cell().add(Paragraph("Spacing").setFontSize(8f).setBold()))
                jtTable.addHeaderCell(Cell().add(Paragraph("Limit").setFontSize(8f).setBold()))
                jtTable.addHeaderCell(Cell().add(Paragraph("Ash/(s bc)").setFontSize(8f).setBold()))
                jtTable.addHeaderCell(Cell().add(Paragraph("Required").setFontSize(8f).setBold()))
                jtTable.addHeaderCell(Cell().add(Paragraph("Result").setFontSize(8f).setBold()))
                for (row in jointHoops.rows) {
                    val hoopOk = row.spacingPasses && row.amountPasses
                    jtTable.addCell(Cell().add(Paragraph("${row.nodeId}").setFontSize(7f)))
                    jtTable.addCell(Cell().add(styledEnglishParagraph(row.columnName, arabicFont, 7f)))
                    jtTable.addCell(Cell().add(Paragraph(fmt(row.providedSpacingMm)).setFontSize(7f)))
                    jtTable.addCell(Cell().add(Paragraph(fmt(row.maxSpacingMm)).setFontSize(7f)))
                    jtTable.addCell(Cell().add(Paragraph(fmt4(row.providedRatio)).setFontSize(7f)))
                    jtTable.addCell(Cell().add(Paragraph(fmt4(row.requiredRatio)).setFontSize(7f)))
                    jtTable.addCell(Cell().add(Paragraph(if (hoopOk) "satisfied" else "NOT satisfied")
                        .setFontSize(7f)
                        .setFontColor(com.itextpdf.kernel.colors.DeviceRgb(
                            if (hoopOk) 46 else 198, if (hoopOk) 125 else 40, if (hoopOk) 50 else 40))))
                }
                document.add(jtTable)
                for (row in jointHoops.rows) {
                    document.add(Paragraph("Joint ${row.nodeId}: ${row.reductionBasis}. Requirement before any " +
                        "reduction: ${fmt4(row.unreducedRatio)}")
                        .setFontSize(7f).setFontColor(com.itextpdf.kernel.colors.DeviceRgb(97, 97, 97)))
                    for (nf in row.notFormed) {
                        document.add(Paragraph("Joint ${row.nodeId} not formed: $nf")
                            .setFontSize(7f)
                            .setFontColor(com.itextpdf.kernel.colors.DeviceRgb(230, 81, 0)))
                    }
                    if (row.consequence.isNotBlank()) {
                        document.add(Paragraph(row.consequence)
                            .setFontSize(7f)
                            .setFontColor(com.itextpdf.kernel.colors.DeviceRgb(198, 40, 40)))
                    }
                }
                document.add(Paragraph(
                    "The joint's hoops are the column's: 18.8.3.1 makes the joint take the column rules, and the app " +
                        "carries no separate joint reinforcement."
                ).setFontSize(7f).setFontColor(com.itextpdf.kernel.colors.DeviceRgb(97, 97, 97)))
            }
        }
        document.add(Paragraph("Still not done here: the 18.14 consequence of a failed strong-column/weak-beam ratio, which is a re-analysis rather than a check.")
            .setFontSize(7f).setMarginTop(3f))

        // === Results (if solved) ===
        if (result != null && result.hasResults) {
            document.add(AreaBreak())

            // BMD Drawing
            val bmdBitmap = generateFrameBitmap(
                nodes, members, memberLoads, nodalLoads, slabs, result, DiagramType.BMD
            )
            if (bmdBitmap != null) {
                document.add(Paragraph("Bending Moment Diagram (BMD)").setFontSize(14f).setMarginTop(10f))
                val imgBmd = com.itextpdf.layout.element.Image(
                    com.itextpdf.io.image.ImageDataFactory.create(bmdBitmap.toByteArray(Bitmap.CompressFormat.PNG, 100))
                )
                imgBmd.setWidth(UnitValue.createPointValue(fitImageWidth(bmdBitmap)))
                imgBmd.setAutoScaleHeight(true)
                document.add(imgBmd)
            }

            // SFD Drawing
            val sfdBitmap = generateFrameBitmap(
                nodes, members, memberLoads, nodalLoads, slabs, result, DiagramType.SFD
            )
            if (sfdBitmap != null) {
                document.add(AreaBreak())
                document.add(Paragraph("Shear Force Diagram (SFD)").setFontSize(14f).setMarginTop(10f))
                val imgSfd = com.itextpdf.layout.element.Image(
                    com.itextpdf.io.image.ImageDataFactory.create(sfdBitmap.toByteArray(Bitmap.CompressFormat.PNG, 100))
                )
                imgSfd.setWidth(UnitValue.createPointValue(fitImageWidth(sfdBitmap)))
                imgSfd.setAutoScaleHeight(true)
                document.add(imgSfd)
            }

            // Member End Forces Table
            document.add(styledEnglishParagraph("Member End Forces", arabicBold, 14f, bold = true).setMarginTop(15f))
            val forcesTable = Table(UnitValue.createPercentArray(floatArrayOf(15f, 17f, 17f, 17f, 17f, 17f))).useAllAvailableWidth()
            forcesTable.addHeaderCell(Cell().add(Paragraph("Member").setFontSize(8f).setBold()))
            forcesTable.addHeaderCell(Cell().add(Paragraph("NI (kN)").setFontSize(8f).setBold()))
            forcesTable.addHeaderCell(Cell().add(Paragraph("VI (kN)").setFontSize(8f).setBold()))
            forcesTable.addHeaderCell(Cell().add(Paragraph("MI (kN.m)").setFontSize(8f).setBold()))
            forcesTable.addHeaderCell(Cell().add(Paragraph("NJ (kN)").setFontSize(8f).setBold()))
            forcesTable.addHeaderCell(Cell().add(Paragraph("MJ (kN.m)").setFontSize(8f).setBold()))
            for (mf in result.memberEndForces) {
                val name = members.find { it.id == mf.memberId }?.let { frameSheetMemberName(it) } ?: "#${mf.memberId}"
                forcesTable.addCell(Cell().add(Paragraph(name).setFontSize(7f)))
                forcesTable.addCell(Cell().add(Paragraph(fmt(mf.fi_x)).setFontSize(7f)))
                forcesTable.addCell(Cell().add(Paragraph(fmt(mf.fi_y)).setFontSize(7f)))
                forcesTable.addCell(Cell().add(Paragraph(fmt(mf.mi_z)).setFontSize(7f)))
                forcesTable.addCell(Cell().add(Paragraph(fmt(mf.fj_y)).setFontSize(7f)))
                forcesTable.addCell(Cell().add(Paragraph(fmt(mf.mj_z)).setFontSize(7f)))
            }
            document.add(forcesTable)

            // Concrete Design Results
            if (result.concreteDesignResults.isNotEmpty()) {
                document.add(AreaBreak())
                document.add(styledEnglishParagraph("Concrete Design Results", arabicBold, 14f, bold = true))
                for (cr in result.concreteDesignResults) {
                    val col = cr.column
                    document.add(styledEnglishParagraph("${cr.memberName} (#${cr.memberId}) - ${cr.memberType.displayNameEn}", arabicBold, 11f, bold = true).setMarginTop(8f))
                    document.add(styledEnglishParagraph("Section: ${cr.section.width} x ${cr.section.depth} mm | f'c = ${cr.section.fcu} MPa | fy = ${cr.section.fy} MPa", arabicFont, 9f))
                    if (col != null) {
                        // Column rows only: no bottom/top bars and no rho_min on b*d for a column.
                        if (!col.assessed) {
                            document.add(styledEnglishParagraph(col.reason, arabicFont, 9f))
                            continue
                        }
                        document.add(styledEnglishParagraph(
                            "N = ${fmt(col.axialKn)} kN compression | M = ${fmt(col.momentKnM)} kN.m | combination ${comboEn(col.governingCombination)} at end ${col.governingEnd}",
                            arabicFont, 9f))
                        if (col.maddKnM > 0.0)
                            document.add(styledEnglishParagraph("Madd = ${fmt(col.maddKnM)} kN.m for slenderness (Eq 6-36, 6-37) | design moment = ${fmt(col.designMomentKnM)} kN.m", arabicFont, 9f))
                        col.slendernessClass?.let {
                            document.add(styledEnglishParagraph("Slenderness: ${it.name} | lambda = ${fmt(col.lambda)} | ${col.slendernessBasis}", arabicFont, 9f))
                        }
                        // The other direction, with the declaration it was designed under, or the reason it has none.
                        if (!col.outOfPlaneEvaluated) {
                            document.add(styledEnglishParagraph("Out of plane (minor axis): not assessed.", arabicFont, 9f))
                        } else {
                            if (col.outOfPlaneNote.isNotEmpty())
                                document.add(styledEnglishParagraph(col.outOfPlaneNote, arabicFont, 9f))
                            if (col.maddOutOfPlaneKnM > 0.0)
                                document.add(styledEnglishParagraph(
                                    "Out of plane: Madd_b = ${fmt(col.maddOutOfPlaneKnM)} kN.m at the governing pair (Eq 6-36, 6-37 on b = ${fmt(col.outOfPlaneSideMm)} mm) | not added to the design moment",
                                    arabicFont, 9f))
                        }
                        // The label is its own text and the row follows it. The gate fails any text carrying an "@" that
                        // does not parse as count, diameter, spacing - "Ties: T10 @ 180 mm" was exactly that - and it fails
                        // a sheet that prints a diameter sign with no parseable callout, so the rows carry neither.
                        document.add(styledEnglishParagraph("Steel", arabicFont, 9f))
                        document.add(styledEnglishParagraph(
                            "${FrameSheetCallouts.longitudinal(col.numBars, col.barDia)} = ${String.format("%.0f", col.asProvidedMm2)} mm^2 (required ${String.format("%.0f", col.asRequiredMm2)} mm^2)",
                            arabicFont, 9f))
                        if (col.tiesDia > 0.0) {
                            document.add(styledEnglishParagraph("Ties", arabicFont, 9f))
                            document.add(styledEnglishParagraph(
                                FrameSheetCallouts.transverse(col.tiesDia, col.tiesSpacingMm), arabicFont, 9f))
                        }
                        val axialRow = if (col.axialAssessed)
                            " | Axial: capacity ${fmt(col.axialCapacityKn)} kN, ${String.format("%.0f", col.axialUtilization * 100)}%"
                        else ""
                        val shearRow = if (col.shearComputed)
                            " | Shear: ${fmt(col.shearKn)} kN, ${String.format("%.0f", col.shearUtilization * 100)}%"
                        else ""
                        document.add(styledEnglishParagraph(
                            "Utilization - P-M: ${String.format("%.0f", col.pmUtilization * 100)}%$axialRow$shearRow | ${DesignVerdict.column(col, cr.basis)}",
                            arabicFont, 9f))
                        col.biaxial?.let { b ->
                            document.add(styledEnglishParagraph(
                                if (b.assessed)
                                    String.format(
                                        java.util.Locale.US,
                                        "Biaxial - ECP 6-47: Mx/M'x = %.3f | My/M'y = %.3f | alpha_c = %.2f | sum = %.3f (governing axis %s)",
                                        b.utilizationX, b.utilizationY, b.alphaC, b.factor, b.governingAxis
                                    )
                                else "Biaxial - ECP 6-47: not assessed - ${b.reason}",
                                arabicFont, 9f
                            ))
                        }
                        for (w in exportWarnings(col.warnings, col.warningsEn)) document.add(styledEnglishParagraph(w, arabicFont, 8f))
                        continue
                    }
                    document.add(styledEnglishParagraph("Max M = ${fmt(cr.maxMoment)} kN.m | Max V = ${fmt(cr.maxShear)} kN | N = ${fmt(cr.axialForce)} kN", arabicFont, 9f))
                    if (cr.forcesFromEnvelope) {
                        document.add(styledEnglishParagraph("Governing combination - M: ${comboEn(cr.governingMomentCombination)} | V: ${comboEn(cr.governingShearCombination)} | N: ${comboEn(cr.governingAxialCombination)}", arabicFont, 9f))
                        if (cr.governingMomentCombination != cr.governingShearCombination)
                            document.add(styledEnglishParagraph("Moment and shear are governed by different load combinations.", arabicFont, 9f))
                    }
                    if (cr.numBarsBot > 0) {
                        document.add(styledEnglishParagraph("As req = ${String.format("%.0f", cr.asRequired)} mm^2", arabicFont, 9f))
                        document.add(styledEnglishParagraph("Bottom", arabicFont, 9f))
                        document.add(styledEnglishParagraph(
                            "${FrameSheetCallouts.longitudinal(cr.numBarsBot, cr.barDia)} = ${String.format("%.0f", cr.asBot)} mm^2",
                            arabicFont, 9f))
                    } else {
                        // No layout was issued for this member: the sheet carries the reason, not a bar count of zero.
                        document.add(styledEnglishParagraph("As req = ${String.format("%.0f", cr.asRequired)} mm^2 | no reinforcement layout: the required steel does not fit the section width in one layer", arabicFont, 9f))
                        for (w in exportWarnings(cr.warnings, cr.warningsEn)) document.add(styledEnglishParagraph(w, arabicFont, 8f))
                    }
                    if (cr.stirrupDia > 0) {
                        document.add(styledEnglishParagraph("Stirrups", arabicFont, 9f))
                        document.add(styledEnglishParagraph(
                            FrameSheetCallouts.transverse(cr.stirrupDia, cr.stirrupSpacing), arabicFont, 9f))
                    }
                    // Only the moment figure changes: the rest of the row, including the verdict expression, is the
                    // row it has always been, so a member with nothing to report reads identically to before. The
                    // sheet's own shape assertion looks for that expression on this line, and it is right to - the
                    // row's behaviour is "reads the verdict object", and substituting the moment cell does not touch it.
                    val momentCell = cr.momentNotAssessedReason?.let { "not formed (" + it.substringAfterLast(" — ") + ")" }
                        ?: (String.format("%.0f", cr.momentUtilization * 100) + "%")
                    document.add(styledEnglishParagraph(
                        "Utilization - Moment: " + momentCell + " | Shear: " +
                            String.format("%.0f", cr.shearUtilization * 100) + "% | ${DesignVerdict.text(cr.isSafe, cr.basis)}",
                        arabicFont, 9f
                    ))
                }
            }

            // Steel Design Results
            if (result.steelDesignResults.isNotEmpty()) {
                document.add(AreaBreak())
                document.add(styledEnglishParagraph("Steel Design Results", arabicBold, 14f, bold = true))
                for (sr in result.steelDesignResults) {
                    document.add(styledEnglishParagraph("${sr.memberName} (#${sr.memberId}) - ${sr.memberType.displayNameEn}", arabicBold, 11f, bold = true).setMarginTop(8f))
                    document.add(styledEnglishParagraph("Selected: ${sr.selectedSection} | W = ${sr.sectionWeight} kg/m | Ix = ${sr.sectionIx} cm^4", arabicFont, 9f))
                    document.add(styledEnglishParagraph("Max M = ${fmt(sr.maxMoment)} kN.m | Max V = ${fmt(sr.maxShear)} kN | N = ${fmt(sr.axialForce)} kN", arabicFont, 9f))
                    if (sr.forcesFromEnvelope) {
                        document.add(styledEnglishParagraph("Governing combination - M: ${comboEn(sr.governingMomentCombination)} | V: ${comboEn(sr.governingShearCombination)} | N: ${comboEn(sr.governingAxialCombination)}", arabicFont, 9f))
                        if (sr.governingMomentCombination != sr.governingShearCombination)
                            document.add(styledEnglishParagraph("Moment and shear are governed by different load combinations.", arabicFont, 9f))
                    }
                    // Steel section checks here are not verified against a supplied steel code
                    // edition, so a pass says PRELIMINARY and hedges the edition; DesignVerdict owns the wording.
                    document.add(styledEnglishParagraph("Utilization - Flexure: ${String.format("%.0f", sr.flexuralUtilization * 100)}% | Shear: ${String.format("%.0f", sr.shearUtilization * 100)}% | Combined: ${String.format("%.0f", sr.combinedUtilization * 100)}% | ${DesignVerdict.steel(sr.assessed, sr.isSafe)}", arabicFont, 9f))
                    if (!sr.assessed && sr.reason.isNotBlank())
                        document.add(styledEnglishParagraph("Not assessed: ${sr.reason}", arabicFont, 8f))
                    if (sr.klMm > 0.0)
                        document.add(styledEnglishParagraph("Compression check used KL = ${sr.klMm.toInt()} mm", arabicFont, 8f))
                }
            }
        }

        document.close()
        return file
        } catch (e: Exception) {
            Log.e("FrameAnalysisPdf", "PDF generation failed", e)
            throw RuntimeException("Error generating PDF report: ${e.message}", e)
        }
    }

    // ========================================================================
    // Bitmap Generation for PDF
    // ========================================================================

    private fun generateFrameBitmap(
        nodes: List<FrameNode>, members: List<FrameMember>,
        memberLoads: List<MemberLoad>, nodalLoads: List<NodalLoad>,
        slabs: List<SlabPanel>, result: FrameAnalysisResult?, diagramType: DiagramType,
        sceneView: FrameSceneView? = null,
        dimensions: List<Dimension> = emptyList()
    ): Bitmap? {
        if (nodes.isEmpty()) return null

        val view = sceneView?.takeIf { it.isValid }
        val layers = view?.layers ?: ModelerLayerVisibility()
        val renderFactor = if (view != null) {
            maxOf(1f, view.width / 1200f, view.height / 1600f)
        } else {
            1f
        }
        val w = ((view?.width ?: 800) / renderFactor).roundToInt().coerceAtLeast(1)
        val h = ((view?.height ?: 500) / renderFactor).roundToInt().coerceAtLeast(1)
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.WHITE)

        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 24f; color = Color.BLACK }
        val smallPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 18f; color = Color.DKGRAY }
        val diagramPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)

        val xMin = nodes.minOf { it.x } - 1; val xMax = nodes.maxOf { it.x } + 1
        val yMin = nodes.minOf { it.y } - 1; val yMax = nodes.maxOf { it.y } + 1
        val xSpan = max(xMax - xMin, 1.0); val ySpan = max(yMax - yMin, 1.0)
        val pad = 60f

        val scale: Float
        val ox: Float
        val oy: Float
        if (view != null) {
            scale = view.scale / renderFactor
            ox = view.panX / renderFactor
            oy = view.panY / renderFactor
        } else {
            scale = min((w - 2 * pad) / xSpan, (h - 2 * pad) / ySpan).toFloat() * 0.8f
            ox = (pad + ((w - 2 * pad) - xSpan * scale) / 2f - xMin.toFloat() * scale).toFloat()
            oy = (pad + ((h - 2 * pad) - ySpan * scale) / 2f + yMax.toFloat() * scale).toFloat()
        }

        fun toScreenX(x: Double) = (x * scale + ox).toFloat()
        fun toScreenY(y: Double) = (-y * scale + oy).toFloat()

        fun drawDimensionsPdf(
            canvas: Canvas,
            dimensions: List<Dimension>,
            nodes: List<FrameNode>,
            scale: Float
        ) {
            if (dimensions.isEmpty()) return
            val dimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#6A1B9A")
                strokeWidth = 1.5f
                style = Paint.Style.STROKE
            }
            val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#4A148C")
                textSize = 12f * scale
                textAlign = Paint.Align.CENTER
            }
            val arrowSize = 6f * scale
            val extOffset = 8f * scale
            val nodeById = nodes.associateBy { it.id }
            for (dim in dimensions) {
                val n1 = nodeById[dim.point1Id] ?: continue
                val n2 = nodeById[dim.point2Id] ?: continue
                val p1x = toScreenX(n1.x); val p1y = toScreenY(n1.y)
                val p2x = toScreenX(n2.x); val p2y = toScreenY(n2.y)
                val dx = p2x - p1x; val dy = p2y - p1y
                val len = hypot(dx, dy)
                if (len < 1f) continue
                val ux = dx / len; val uy = dy / len
                val offsetPx = (dim.offsetDistance * scale).toFloat()
                val offX = -uy * offsetPx; val offY = ux * offsetPx
                val d1x = p1x + offX; val d1y = p1y + offY
                val d2x = p2x + offX; val d2y = p2y + offY
                canvas.drawLine(p1x, p1y, d1x, d1y, dimPaint)
                canvas.drawLine(p2x, p2y, d2x, d2y, dimPaint)
                canvas.drawLine(d1x, d1y, d2x, d2y, dimPaint)
                canvas.drawLine(d1x, d1y, d1x + ux * arrowSize, d1y + uy * arrowSize, dimPaint)
                canvas.drawLine(d2x, d2y, d2x - ux * arrowSize, d2y - uy * arrowSize, dimPaint)
                val midX = (d1x + d2x) / 2f
                val midY = (d1y + d2y) / 2f
                val text = dim.getDisplayText(nodes)
                canvas.drawText(text, midX, midY - 4f * scale, textPaint)
            }
        }

        var gridStep = if (view != null) view.gridMm / 1000.0 else 1.0
        if (gridStep <= 0.0) gridStep = 1.0
        while (gridStep * scale < 18f) gridStep *= 10.0
        val gridLeft = if (view != null) ((0f - ox) / scale).toDouble() else xMin
        val gridRight = if (view != null) ((w - ox) / scale).toDouble() else xMax
        val gridBottom = if (view != null) ((oy - h) / scale).toDouble() else yMin
        val gridTop = if (view != null) (oy / scale).toDouble() else yMax
        val minorGrid = Color.parseColor("#B0BEC5")
        val majorGrid = Color.parseColor("#90A4AE")
        val axisGrid = Color.parseColor("#1565C0")
        paint.strokeWidth = 1f

        var count = 0
        var x = floor(gridLeft / gridStep) * gridStep
        while (x <= gridRight && count < 2000) {
            val major = round(x / (gridStep * 10.0)) * (gridStep * 10.0)
            val isMajor = abs(x - major) < gridStep * 0.5
            val isAxis = abs(x) < gridStep * 0.5
            paint.color = when {
                isAxis -> axisGrid
                isMajor -> majorGrid
                else -> minorGrid
            }
            paint.alpha = when {
                isAxis -> 190
                isMajor -> 110
                else -> 55
            }
            canvas.drawLine(toScreenX(x), 0f, toScreenX(x), h.toFloat(), paint)
            x += gridStep
            count++
        }

        count = 0
        var y = floor(gridBottom / gridStep) * gridStep
        while (y <= gridTop && count < 2000) {
            val major = round(y / (gridStep * 10.0)) * (gridStep * 10.0)
            val isMajor = abs(y - major) < gridStep * 0.5
            val isAxis = abs(y) < gridStep * 0.5
            paint.color = when {
                isAxis -> axisGrid
                isMajor -> majorGrid
                else -> minorGrid
            }
            paint.alpha = when {
                isAxis -> 190
                isMajor -> 110
                else -> 55
            }
            canvas.drawLine(0f, toScreenY(y), w.toFloat(), toScreenY(y), paint)
            y += gridStep
            count++
        }
        paint.alpha = 255

        val gridLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 18f
            color = Color.parseColor("#546E7A")
            alpha = 150
        }
        count = 0
        x = floor(gridLeft / gridStep) * gridStep
        while (x <= gridRight && count < 2000) {
            val major = round(x / (gridStep * 10.0)) * (gridStep * 10.0)
            if (abs(x - major) < gridStep * 0.5 && abs(x) >= gridStep * 0.5) {
                canvas.drawText(formatGridLabel(x), toScreenX(x) + 3f, h - 18f, gridLabelPaint)
            }
            x += gridStep
            count++
        }
        count = 0
        y = floor(gridBottom / gridStep) * gridStep
        while (y <= gridTop && count < 2000) {
            val major = round(y / (gridStep * 10.0)) * (gridStep * 10.0)
            if (abs(y - major) < gridStep * 0.5 && abs(y) >= gridStep * 0.5) {
                canvas.drawText(formatGridLabel(y), 4f, toScreenY(y) - 12f, gridLabelPaint)
            }
            y += gridStep
            count++
        }

        // Slab panels (behind the frame)
        if (slabs.isNotEmpty()) {
            val slabFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#64B5F6")
                alpha = 38
                style = Paint.Style.FILL
            }
            val slabStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#1976D2")
                strokeWidth = 1.5f
                style = Paint.Style.STROKE
            }
            for (slab in slabs) {
                val pts = slab.nodeIds.mapNotNull { id -> nodes.find { it.id == id } }
                if (pts.size != 4) continue
                val path = android.graphics.Path()
                pts.forEachIndexed { index, node ->
                    if (index == 0) path.moveTo(toScreenX(node.x), toScreenY(node.y))
                    else path.lineTo(toScreenX(node.x), toScreenY(node.y))
                }
                path.close()
                canvas.drawPath(path, slabFill)
                canvas.drawPath(path, slabStroke)
            }
        }

        // Diagrams (behind members)
        if (result?.hasResults == true) {
            for (diagram in result.memberDiagrams) {
                val member = members.find { it.id == diagram.memberId } ?: continue
                val ni = nodes.find { it.id == member.nodeI } ?: continue
                val nj = nodes.find { it.id == member.nodeJ } ?: continue
                val x1 = toScreenX(ni.x); val y1 = toScreenY(ni.y)
                val x2 = toScreenX(nj.x); val y2 = toScreenY(nj.y)
                val L = sqrt((x2 - x1).pow(2) + (y2 - y1).pow(2))
                if (L < 1f) continue
                val dx = (x2 - x1) / L; val dy = (y2 - y1) / L
                val nx = -dy; val ny = dx

                val points = when (diagramType) {
                    DiagramType.BMD -> diagram.momentDiagram
                    DiagramType.SFD -> diagram.shearDiagram
                    DiagramType.AFD -> diagram.axialDiagram
                }
                if (points.size < 2) continue
                val maxVal = points.maxOfOrNull { abs(it.value) } ?: 1.0
                if (maxVal < 0.001) continue
                val dScale = 60f / maxVal.toFloat()

                val diagColor = when (diagramType) {
                    DiagramType.BMD -> Color.parseColor("#2196F3")
                    DiagramType.SFD -> Color.parseColor("#4CAF50")
                    DiagramType.AFD -> Color.parseColor("#FF9800")
                }
                diagramPaint.color = diagColor; diagramPaint.strokeWidth = 2f
                fillPaint.color = diagColor; fillPaint.alpha = 50

                val path = android.graphics.Path()
                val t0 = if (member.getLength(nodes) > 0) (points[0].x / member.getLength(nodes)).toFloat() else 0f
                path.moveTo(x1 + dx * L * t0 + nx * (points[0].value * dScale).toFloat(), y1 + dy * L * t0 + ny * (points[0].value * dScale).toFloat())
                for (i in 1 until points.size) {
                    val t = if (member.getLength(nodes) > 0) (points[i].x / member.getLength(nodes)).toFloat() else (i.toFloat() / (points.size - 1))
                    path.lineTo(x1 + dx * L * t + nx * (points[i].value * dScale).toFloat(), y1 + dy * L * t + ny * (points[i].value * dScale).toFloat())
                }
                path.lineTo(x2, y2); path.lineTo(x1, y1); path.close()
                canvas.drawPath(path, fillPaint)
                canvas.drawPath(path, diagramPaint)

                // Max annotation
                val maxPt = points.maxByOrNull { abs(it.value) }
                if (maxPt != null) {
                    val tM = if (member.getLength(nodes) > 0) (maxPt.x / member.getLength(nodes)).toFloat() else 0.5f
                    val annX = x1 + dx * L * tM + nx * (maxPt.value * dScale).toFloat()
                    val annY = y1 + dy * L * tM + ny * (maxPt.value * dScale).toFloat()
                    smallPaint.color = diagColor
                    canvas.drawText(DiagramLabels.peak(maxPt.value, "", 1), annX + 4f, annY - 4f, smallPaint)
                }
            }
        }

        // Members
        paint.strokeWidth = 4f
        for (member in members) {
            val ni = nodes.find { it.id == member.nodeI } ?: continue
            val nj = nodes.find { it.id == member.nodeJ } ?: continue
            paint.color = when (member.materialType) {
                FrameMaterialType.Concrete -> Color.parseColor("#1565C0")
                FrameMaterialType.Steel -> Color.parseColor("#E65100")
            }
            canvas.drawLine(toScreenX(ni.x), toScreenY(ni.y), toScreenX(nj.x), toScreenY(nj.y), paint)
            val releasePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#D84315")
                style = Paint.Style.STROKE
                strokeWidth = 2f
            }
            val releaseFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
            if (member.releaseI) {
                canvas.drawCircle(toScreenX(ni.x), toScreenY(ni.y), 7f, releaseFill)
                canvas.drawCircle(toScreenX(ni.x), toScreenY(ni.y), 7f, releasePaint)
            }
            if (member.releaseJ) {
                canvas.drawCircle(toScreenX(nj.x), toScreenY(nj.y), 7f, releaseFill)
                canvas.drawCircle(toScreenX(nj.x), toScreenY(nj.y), 7f, releasePaint)
            }
        }

        // Supports
        val supportPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#1565C0"); strokeWidth = 3f }
        for (node in nodes) {
            if (node.support == SupportType.Free) continue
            val px = toScreenX(node.x); val py = toScreenY(node.y)
            when (node.support) {
                SupportType.Pin -> {
                    val path = android.graphics.Path()
                    path.moveTo(px, py); path.lineTo(px - 15, py + 20); path.lineTo(px + 15, py + 20); path.close()
                    canvas.drawPath(path, supportPaint)
                }
                SupportType.Fixed -> {
                    canvas.drawLine(px - 12, py + 12, px + 12, py - 12, supportPaint)
                    for (i in -1..1) {
                        canvas.drawLine(px + i * 10 - 12, py + 12 + (i + 1) * 5, px + i * 10 - 20, py + 4 + (i + 1) * 5, supportPaint)
                    }
                }
                SupportType.Roller -> {
                    val path = android.graphics.Path()
                    path.moveTo(px, py); path.lineTo(px - 10, py + 14); path.lineTo(px + 10, py + 14); path.close()
                    canvas.drawPath(path, supportPaint)
                    canvas.drawCircle(px, py + 20f, 5f, supportPaint)
                }
                else -> {}
            }
        }

        // Nodes
        val nodePaint = Paint(Paint.ANTI_ALIAS_FLAG)
        for (node in nodes) {
            val px = toScreenX(node.x); val py = toScreenY(node.y)
            nodePaint.color = Color.WHITE; canvas.drawCircle(px, py, 6f, nodePaint)
            nodePaint.color = Color.BLACK; canvas.drawCircle(px, py, 6f, nodePaint.apply { style = Paint.Style.STROKE; strokeWidth = 2f })
            textPaint.color = Color.parseColor("#1565C0"); textPaint.textAlign = Paint.Align.CENTER
            canvas.drawText("${node.id}", px, py - 12f, textPaint)
        }

        // Dimensions
        if (layers.dimensions && dimensions.isNotEmpty()) {
            drawDimensionsPdf(canvas, dimensions, nodes, scale)
        }

        // Loads
        val loadPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#C62828")
            strokeWidth = 2.5f
            textSize = 18f
        }
        for (load in nodalLoads) {
            val node = nodes.find { it.id == load.nodeId } ?: continue
            val px = toScreenX(node.x); val py = toScreenY(node.y)
            val magnitude = hypot(load.fx, load.fy)
            if (magnitude > 1e-9) {
                val ux = (load.fx / magnitude).toFloat()
                val uy = (-load.fy / magnitude).toFloat()
                val startX = px - ux * 40f
                val startY = py - uy * 40f
                canvas.drawLine(startX, startY, px, py, loadPaint)
                val angle = atan2(py - startY, px - startX)
                val len = 9f
                canvas.drawLine(px, py, px + cos(angle + 2.7f) * len, py + sin(angle + 2.7f) * len, loadPaint)
                canvas.drawLine(px, py, px + cos(angle - 2.7f) * len, py + sin(angle - 2.7f) * len, loadPaint)
            }
            if (abs(load.mz) > 1e-9) {
                canvas.drawCircle(px + 22f, py - 22f, 11f, loadPaint.apply { style = Paint.Style.STROKE })
                loadPaint.style = Paint.Style.FILL
            }
        }
        for (load in memberLoads) {
            val member = members.find { it.id == load.memberId } ?: continue
            val ni = nodes.find { it.id == member.nodeI } ?: continue
            val nj = nodes.find { it.id == member.nodeJ } ?: continue
            val x1 = toScreenX(ni.x); val y1 = toScreenY(ni.y)
            val x2 = toScreenX(nj.x); val y2 = toScreenY(nj.y)
            val dx = x2 - x1; val dy = y2 - y1
            val len = hypot(dx, dy)
            if (len < 1e-3f) continue
            val nx = -dy / len; val ny = dx / len
            val offset = 20f
            when (load.loadType) {
                MemberLoadType.UDL -> {
                    canvas.drawLine(
                        x1 + nx * offset, y1 + ny * offset,
                        x2 + nx * offset, y2 + ny * offset, loadPaint
                    )
                    for (i in 0..5) {
                        val t = i / 5f
                        val px = x1 + dx * t + nx * offset
                        val py = y1 + dy * t + ny * offset
                        canvas.drawLine(px, py, px - nx * 10f, py - ny * 10f, loadPaint)
                    }
                    canvas.drawText(
                        "w=${fmt(load.value)} kN/m",
                        (x1 + x2) / 2f + 6f,
                        (y1 + y2) / 2f + ny * (offset + 12f),
                        loadPaint
                    )
                }
                MemberLoadType.PointLoad -> {
                    val t = (load.position / max(member.getLength(nodes), 1e-9)).toFloat().coerceIn(0f, 1f)
                    val px = x1 + dx * t
                    val py = y1 + dy * t
                    canvas.drawLine(px - nx * 28f, py - ny * 28f, px, py, loadPaint)
                    canvas.drawText("P=${fmt(load.value)}", px + 5f, py - 8f, loadPaint)
                }
                MemberLoadType.Moment -> {
                    val px = (x1 + x2) / 2f
                    val py = (y1 + y2) / 2f
                    canvas.drawCircle(px, py, 12f, loadPaint.apply { style = Paint.Style.STROKE })
                    loadPaint.style = Paint.Style.FILL
                    canvas.drawText("M=${fmt(load.value)}", px + 15f, py - 12f, loadPaint)
                }
                MemberLoadType.LinearVarying -> {
                    canvas.drawLine(
                        x1 + nx * offset, y1 + ny * offset,
                        x2 + nx * offset, y2 + ny * offset, loadPaint
                    )
                    canvas.drawText("w=${fmt(load.value)} (varying)", (x1 + x2) / 2f, (y1 + y2) / 2f - 12f, loadPaint)
                }
                MemberLoadType.Trapezoidal -> {
                    // المرحلة الثالثة: شبه منحرف متماثل — خطا ارتفاع + هضبة + أسهم
                    val memberLen = max(member.getLength(nodes), 1e-9)
                    val tA = (load.position / memberLen).toFloat().coerceIn(0.02f, 0.5f)
                    val r1x = x1 + dx * tA + nx * offset
                    val r1y = y1 + dy * tA + ny * offset
                    val r2x = x2 - dx * tA + nx * offset
                    val r2y = y2 - dy * tA + ny * offset
                    canvas.drawLine(x1 + nx * 3f, y1 + ny * 3f, r1x, r1y, loadPaint)
                    canvas.drawLine(x2 + nx * 3f, y2 + ny * 3f, r2x, r2y, loadPaint)
                    canvas.drawLine(r1x, r1y, r2x, r2y, loadPaint)
                    for (i in 0..5) {
                        val t = tA + (1f - 2f * tA) * i / 5f
                        val px = x1 + dx * t + nx * offset
                        val py = y1 + dy * t + ny * offset
                        canvas.drawLine(px, py, px - nx * 10f, py - ny * 10f, loadPaint)
                    }
                    canvas.drawText(
                        "w=${fmt(load.value)} a=${fmt(load.position)} (trap)",
                        (x1 + x2) / 2f + 6f,
                        (y1 + y2) / 2f + ny * (offset + 12f),
                        loadPaint
                    )
                }
            }
        }

        // Title
        val titlePaint = Paint().apply { textSize = 20f; color = Color.DKGRAY; isFakeBoldText = true; textAlign = Paint.Align.CENTER }
        val titleText = when (diagramType) {
            DiagramType.BMD -> "Bending Moment Diagram (BMD)"
            DiagramType.SFD -> "Shear Force Diagram (SFD)"
            DiagramType.AFD -> "Axial Force Diagram (AFD)"
        }
        if (result?.hasResults == true) canvas.drawText(titleText, w / 2f, 25f, titlePaint)

        // Scale bar
        val scaleBarM = 1.0
        val scaleBarPx = (scaleBarM * scale).toFloat()
        canvas.drawLine(30f, h - 25f, 30f + scaleBarPx, h - 25f, paint.apply { color = Color.DKGRAY; strokeWidth = 2f })
        canvas.drawLine(30f, h - 30f, 30f, h - 20f, paint)
        canvas.drawLine(30f + scaleBarPx, h - 30f, 30f + scaleBarPx, h - 20f, paint)
        canvas.drawText("${scaleBarM.toInt()} m", 30f + scaleBarPx / 2f - 10f, h - 8f, smallPaint)

        return bitmap
    }

    private fun fitImageWidth(
        bitmap: Bitmap,
        maxWidth: Float = 520f,
        maxHeight: Float = 430f
    ): Float {
        if (bitmap.width <= 0 || bitmap.height <= 0) return maxWidth
        val aspect = bitmap.width.toFloat() / bitmap.height.toFloat()
        return min(maxWidth, maxHeight * aspect).coerceAtLeast(1f)
    }

    private fun formatGridLabel(value: Double): String {
        val absValue = abs(value)
        return when {
            absValue < 1e-9 -> "0"
            absValue >= 1.0 -> String.format(java.util.Locale.ROOT, "%.1f m", value)
            else -> String.format(java.util.Locale.ROOT, "%.0f mm", value * 1000.0)
        }
    }

    private fun fmt(d: Double): String = String.format("%.2f", d)
    private fun fmt4(d: Double): String = String.format("%.5f", d)

    private fun Bitmap.toByteArray(format: Bitmap.CompressFormat, quality: Int): ByteArray {
        val stream = ByteArrayOutputStream()
        this.compress(format, quality, stream)
        return stream.toByteArray()
    }
}

