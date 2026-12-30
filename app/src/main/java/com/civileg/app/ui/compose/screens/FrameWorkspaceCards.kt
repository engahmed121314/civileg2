package com.civileg.app.ui.compose.screens

import com.civileg.app.ui.theme.FrameCanvasColors
import com.civileg.app.ui.theme.FrameCanvasType
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.foundation.Canvas
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.civileg.app.R
import com.civileg.app.domain.entities.ConcreteMemberDesignResult
import com.civileg.app.domain.entities.FrameMaterialType
import com.civileg.app.domain.entities.FrameMember
import com.civileg.app.domain.entities.FrameMemberType
import com.civileg.app.domain.entities.FrameNode
import com.civileg.app.domain.entities.SteelMemberDesignResult
import com.civileg.app.ui.components.AppText
import java.util.Locale
import kotlin.math.abs
import kotlin.math.min

/**
 * The member cards of the frames workspace.
 *
 * One row, three cards, no scrolling: the collapsed card carries the member's name, its material and section, its
 * governing moment and one utilisation bar, and expands over a scrim for the full design row set. Every number here
 * is read off the design result the engine produced; a member the engine could not assess says so instead of
 * printing a zero.
 */

/** One member with whichever design result the engine produced for it. */
data class FrameMemberCardModel(
    val member: FrameMember,
    val concrete: ConcreteMemberDesignResult? = null,
    val steel: SteelMemberDesignResult? = null
)

fun frameMemberCards(
    members: List<FrameMember>,
    concreteResults: List<ConcreteMemberDesignResult>,
    steelResults: List<SteelMemberDesignResult>
): List<FrameMemberCardModel> {
    val cards = ArrayList<FrameMemberCardModel>()
    for (member in members) {
        val concrete = concreteResults.firstOrNull { it.memberId == member.id }
        val steel = steelResults.firstOrNull { it.memberId == member.id }
        if (concrete == null && steel == null) continue
        cards.add(FrameMemberCardModel(member, concrete, steel))
    }
    return cards
}

private val CardBackground = FrameCanvasColors.card
private val CardBorder = FrameCanvasColors.line
private val CardValue = FrameCanvasColors.textOnDarkBright
private val CardMuted = FrameCanvasColors.textMutedOnDark
private val BarTrack = FrameCanvasColors.barTrack
private val BarSafe = FrameCanvasColors.barSafe
private val BarWatch = FrameCanvasColors.amber
private val BarOver = FrameCanvasColors.barOver
private val SafeGreen = FrameCanvasColors.success

private fun utilisationColor(ratio: Double, safe: Boolean): Color = when {
    !safe || ratio > 1.0 -> BarOver
    ratio >= 0.85 -> BarWatch
    else -> BarSafe
}

private fun Double.roundToText(): String = String.format(Locale.ROOT, "%.0f", this)

/** The expanded card: the full design row set for one member, over a scrim that closes it. */
@Composable
fun FrameMemberExpandedCard(
    card: FrameMemberCardModel,
    nodes: List<FrameNode>,
    onDismiss: () -> Unit
) {
    val geometry = frameGeometryOf(nodes)
    val member = card.member
    val nodeI = nodes.firstOrNull { it.id == member.nodeI }
    val nodeJ = nodes.firstOrNull { it.id == member.nodeJ }
    val storey = storeyIndex(listOfNotNull(nodeI?.y, nodeJ?.y).minOrNull() ?: 0.0, geometry.levels)
    val kind = when (member.memberType) {
        FrameMemberType.Column -> "عمود"
        FrameMemberType.Brace -> "عنصر مائل"
        else -> "كمرة"
    }
    val lengthMm = (member.getLength(nodes) * 1000.0).toInt()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(FrameCanvasColors.scrim.copy(alpha = 0.55f))
            .clickable { onDismiss() },
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier
                .testTag("frame_member_card_expanded")
                .fillMaxWidth(0.94f)
                .heightIn(max = 520.dp)
                .pointerInput(Unit) { detectTapGestures { } },
            color = FrameCanvasColors.panel,
            shape = RoundedCornerShape(20.dp),
            border = androidx.compose.foundation.BorderStroke(1.dp, CardBorder)
        ) {
            Column(
                modifier = Modifier
                    .padding(14.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    // The close control calls the same onDismiss the scrim behind the card calls. One handler, not
                    // two: the X was decoration until it did, and a card whose visible close button does nothing is
                    // the worst kind of affordance - the reader concludes the app is stuck.
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = FrameCanvasColors.raisedStrong,
                        modifier = Modifier
                            .size(30.dp)
                            .clickable(role = Role.Button) { onDismiss() }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Default.Close,
                                contentDescription = stringResource(R.string.close),
                                tint = CardValue,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    Column(horizontalAlignment = Alignment.End) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            AppText(
                                text = frameMemberDisplayName(member),
                                color = CardValue,
                                fontSize = FrameCanvasType.headline,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(Modifier.width(6.dp))
                            AppText(
                                text = "$kind · طابق $storey",
                                color = CardMuted,
                                fontSize = FrameCanvasType.body
                            )
                        }
                        AppText(
                            text = when {
                                card.steel != null -> "ستيل · ${card.steel.selectedSection} · L $lengthMm مم"
                                card.concrete != null -> {
                                    val section = card.concrete.section
                                    val fcu = section?.fcu ?: 0.0
                                    val width = section?.width ?: 0.0
                                    val depth = section?.depth ?: 0.0
                                    "خرسانة مسلحة · ${width.roundToText()}×${depth.roundToText()} · f'c ${fcu.roundToText()} MPa"
                                }
                                // No design result yet: the section is the one the member was drawn with, read from
                                // the member itself. Falling into the concrete branch printed 0x0 and f'c 0.
                                member.materialType == FrameMaterialType.Steel ->
                                    "ستيل · ${member.steelSectionName ?: "مقطع غير محدد"} · L $lengthMm مم"
                                else -> {
                                    val drawn = member.concreteSection
                                    "خرسانة مسلحة · ${(drawn?.width ?: 0.0).roundToText()}×${(drawn?.depth ?: 0.0).roundToText()} · بلا تصميم بعد"
                                }
                            },
                            color = CardMuted,
                            fontSize = FrameCanvasType.label
                        )
                    }
                }

                Spacer(Modifier.height(10.dp))

                val steel = card.steel
                val concrete = card.concrete
                if (steel != null) {
                    Row {
                        Column(modifier = Modifier.weight(1f)) {
                            DesignValueRow("M", "kN·m", String.format(Locale.ROOT, "%.1f", steel.maxMoment))
                            DesignValueRow("V", "kN", String.format(Locale.ROOT, "%.1f", steel.maxShear))
                            DesignValueRow("N", "kN", String.format(Locale.ROOT, "%.1f", steel.axialForce))
                            DesignValueRow("الوزن", "kg/m", String.format(Locale.ROOT, "%.1f", steel.sectionWeight))
                            DesignValueRow(
                                "Ix / Sx",
                                "",
                                String.format(Locale.ROOT, "%.0f / %.0f", steel.sectionIx, steel.sectionSx)
                            )
                            DesignValueRow("المقطع", "", steel.selectedSection)
                            Spacer(Modifier.height(6.dp))
                            UtilisationRow("الانحناء", steel.flexuralUtilization, steel.isSafe)
                            UtilisationRow("القص", steel.shearUtilization, steel.isSafe)
                            UtilisationRow("المحوري", steel.axialUtilization, steel.isSafe)
                            UtilisationRow("الإجهاد المزدوج", steel.combinedUtilization, steel.isSafe)
                        }
                        Spacer(Modifier.width(10.dp))
                        Surface(
                            color = FrameCanvasColors.canvas,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .widthIn(min = 120.dp, max = 150.dp)
                                .height(200.dp)
                        ) {
                            Box(modifier = Modifier.padding(6.dp)) {
                                com.civileg.app.ui.compose.components.drawings.FrameSteelSectionDrawing(
                                    result = steel,
                                    memberLengthMm = lengthMm.toDouble(),
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }
                    }
                    if (steel.warnings.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        for (warning in steel.warnings) {
                            AppText(
                                text = "• $warning",
                                color = BarWatch,
                                fontSize = FrameCanvasType.caption,
                                modifier = Modifier.padding(bottom = 2.dp)
                            )
                        }
                    }
                } else if (concrete?.notDesignedReason != null) {
                    // No rows and no ratios: this member was not designed, and printing a steel area or a ratio of
                    // zero would read as a design that failed rather than one that was never made.
                    AppText(
                        text = concrete.notDesignedReason,
                        color = CardMuted,
                        fontSize = FrameCanvasType.caption,
                        maxLines = 4
                    )
                } else if (concrete != null) {
                    val column = concrete.column
                    Row {
                        Column(modifier = Modifier.weight(1f)) {
                            if (column != null && !column.assessed) {
                                AppText(
                                    text = "لم يتم تقييم هذا العمود: ${column.reason}",
                                    color = BarWatch,
                                    fontSize = FrameCanvasType.label
                                )
                            } else if (column != null) {
                                DesignValueRow("M", "kN·m", String.format(Locale.ROOT, "%.1f", column.momentKnM))
                                DesignValueRow("V", "kN", String.format(Locale.ROOT, "%.1f", column.shearKn))
                                DesignValueRow("N", "kN", String.format(Locale.ROOT, "%.1f", column.axialKn))
                                DesignValueRow(
                                    "الحديد المطلوب",
                                    "cm²",
                                    String.format(Locale.ROOT, "%.1f", column.asRequiredMm2 / 100.0)
                                )
                                DesignValueRow(
                                    "التسليح",
                                    "",
                                    "${column.numBars}Φ${column.barDia.roundToText()}"
                                )
                                DesignValueRow(
                                    "الكانات",
                                    "",
                                    "Φ${column.tiesDia.roundToText()} @ ${column.tiesSpacingMm.roundToText()} mm"
                                )
                                Spacer(Modifier.height(6.dp))
                                UtilisationRow("الانحناء", column.pmUtilization, column.isSafe)
                                UtilisationRow("القص", column.shearUtilization, column.isSafe)
                                // The biaxial row: both axis utilizations, the interaction factor, its alpha-c and the
                                // governing axis, so a reviewer can check Eq 6-47 against Table 6-12-c themselves.
                                column.biaxial?.let { b ->
                                    Spacer(Modifier.height(4.dp))
                                    AppText(
                                        text = if (b.assessed)
                                            "ثنائي المحور (6-47): Mx/M'x = " +
                                                String.format(Locale.ROOT, "%.3f", b.utilizationX) +
                                                "، My/M'y = " + String.format(Locale.ROOT, "%.3f", b.utilizationY) +
                                                "، αc = " + String.format(Locale.ROOT, "%.2f", b.alphaC) +
                                                "، المجموع = " + String.format(Locale.ROOT, "%.3f", b.factor) +
                                                " (المحور الحاكم " + b.governingAxis + ")"
                                        else
                                            "ثنائي المحور: لم يُجرَ — " + b.reason,
                                        color = CardMuted,
                                        fontSize = FrameCanvasType.caption
                                    )
                                }
                                if (column.axialAssessed) {
                                    UtilisationRow("المحوري", column.axialUtilization, column.isSafe)
                                } else {
                                    // What failed, against which limit, with the two numbers: a bare verdict leaves the
                                    // engineer to work out whether it was the load or the section.
                                    val eMm = column.axialEccentricityMm
                                    val eLimMm = column.axialEccentricityLimitMm
                                    AppText(
                                        text = if (eMm > 0.0 && eLimMm > 0.0)
                                            "المحوري غير محقق: اللامركزية e = ${eMm.roundToText()} مم أعلى من الحد " +
                                                "e_min = ${eLimMm.roundToText()} مم (0.05t بحد أدنى 20 مم)، فلا تُشتق قدرة محورية"
                                        else
                                            "المحوري غير محقق: اللامركزية أعلى من الحد e_min = 0.05t بحد أدنى 20 مم، " +
                                                "فلا تُشتق قدرة محورية",
                                        color = CardMuted,
                                        fontSize = FrameCanvasType.caption
                                    )
                                }
                            } else {
                                DesignValueRow("M", "kN·m", String.format(Locale.ROOT, "%.1f", concrete.maxMoment))
                                DesignValueRow("V", "kN", String.format(Locale.ROOT, "%.1f", concrete.maxShear))
                                DesignValueRow("N", "kN", String.format(Locale.ROOT, "%.1f", concrete.axialForce))
                                DesignValueRow(
                                    "الحديد المطلوب",
                                    "cm²",
                                    String.format(Locale.ROOT, "%.1f", concrete.asRequired / 100.0)
                                )
                                DesignValueRow(
                                    "سفلي / علوي",
                                    "",
                                    "${concrete.numBarsBot}Φ${concrete.barDia.roundToText()} / " +
                                        "${concrete.numBarsTop}Φ${concrete.barDia.roundToText()}"
                                )
                                DesignValueRow(
                                    "الكانات",
                                    "",
                                    "Φ${concrete.stirrupDia.roundToText()} @ ${concrete.stirrupSpacing.roundToText()} mm"
                                )
                                Spacer(Modifier.height(6.dp))
                                val momentReason = concrete.momentNotAssessedReason
                                if (momentReason != null) {
                                    AppText(
                                        momentReason,
                                        color = CardMuted,
                                        fontSize = FrameCanvasType.caption,
                                        maxLines = 4
                                    )
                                } else {
                                    UtilisationRow("الانحناء", concrete.momentUtilization, concrete.isSafe)
                                }
                                val shearReason = concrete.shearNotAssessedReason
                                if (shearReason != null) {
                                    AppText(
                                        shearReason,
                                        color = CardMuted,
                                        fontSize = FrameCanvasType.caption,
                                        maxLines = 3
                                    )
                                } else {
                                    UtilisationRow("القص", concrete.shearUtilization, concrete.isSafe)
                                }
                                if (concrete.forcesFromEnvelope) {
                                    val governing = com.civileg.app.domain.frameview.FrameDesignBasis.governing(
                                        concrete.governingMomentCombination, concrete.governingShearCombination
                                    )
                                    if (governing.isNotEmpty()) {
                                        AppText(
                                            stringResource(R.string.frame_design_on_envelope, governing),
                                            color = CardMuted, fontSize = FrameCanvasType.caption, maxLines = 1
                                        )
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.width(10.dp))
                        Surface(
                            color = FrameCanvasColors.canvas,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .widthIn(min = 120.dp, max = 150.dp)
                                .height(200.dp)
                        ) {
                            Box(modifier = Modifier.padding(6.dp)) {
                                com.civileg.app.ui.compose.components.drawings.FrameRebarSectionDrawing(
                                    result = concrete,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }
                    }
                    if (concrete.warnings.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        for (warning in concrete.warnings) {
                            AppText(
                                text = "• $warning",
                                color = BarWatch,
                                fontSize = FrameCanvasType.caption,
                                modifier = Modifier.padding(bottom = 2.dp)
                            )
                        }
                    }
                } else {
                    // Open before the first solve: the member exists and has no design result. The card says that and
                    // prints no number, because a zero in this row would read as a computed zero.
                    AppText(
                        text = "لا نتيجة تصميم بعد لهذا العضو — احسب الإطار لتظهر نتائجه هنا",
                        color = CardMuted,
                        fontSize = FrameCanvasType.body
                    )
                }
                Spacer(Modifier.height(10.dp))
                AppText(
                    text = "اضغط على أي مكان خارج الكارت للإغلاق",
                    color = CardMuted,
                    fontSize = FrameCanvasType.caption,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
private fun DesignValueRow(label: String, unit: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AppText(
            text = value + if (unit.isBlank()) "" else " $unit",
            color = CardValue,
            fontSize = FrameCanvasType.body,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.weight(1f))
        AppText(text = label, color = CardMuted, fontSize = FrameCanvasType.caption, maxLines = 1)
    }
}

@Composable
private fun UtilisationRow(label: String, ratio: Double, safe: Boolean) {
    val color = utilisationColor(ratio, safe)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AppText(
            text = String.format(Locale.ROOT, "%.0f%%", ratio * 100),
            color = color,
            fontSize = FrameCanvasType.label,
            fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.width(6.dp))
        Box(
            modifier = Modifier
                .weight(1f)
                .height(5.dp)
                .background(BarTrack, RoundedCornerShape(3.dp))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(ratio.coerceIn(0.0, 1.0).toFloat())
                    .fillMaxHeight()
                    .background(color, RoundedCornerShape(3.dp))
            )
        }
        Spacer(Modifier.width(6.dp))
        AppText(text = label, color = CardMuted, fontSize = FrameCanvasType.caption, maxLines = 1)
    }
}
