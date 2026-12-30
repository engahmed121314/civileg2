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

/** The material and section line under the member name. */
private fun sectionLine(card: FrameMemberCardModel): String {
    val steel = card.steel
    if (steel != null) return "ستيل · ${steel.selectedSection}"
    val concrete = card.concrete
    val section = concrete?.section
    if (section != null) {
        return "خرسانة · ${section.width.roundToText()}×${section.depth.roundToText()}"
    }
    return "خرسانة"
}

private fun Double.roundToText(): String = String.format(Locale.ROOT, "%.0f", this)

private fun governingMoment(card: FrameMemberCardModel): Double? {
    card.steel?.let { return it.maxMoment }
    card.concrete?.let { return it.maxMoment }
    return null
}

private fun governingUtilisation(card: FrameMemberCardModel): Pair<Double, String>? {
    val steel = card.steel
    if (steel != null) {
        val ratio = if (steel.combinedUtilization > 0.0) steel.combinedUtilization else steel.flexuralUtilization
        return ratio to "مزدوج"
    }
    val concrete = card.concrete ?: return null
    val column = concrete.column
    if (column != null && column.assessed) {
        val ratio = maxOf(column.pmUtilization, column.axialUtilization, column.shearUtilization)
        return ratio to "الانحناء"
    }
    return concrete.momentUtilization to "الانحناء"
}

/**
 * PARKED, not wired. This composable has no call site anywhere in the app: the canvas became the page and a member
 * opens on tap, so the strip this drew is not part of any screen. It is left here rather than deleted because its
 * card model is still the shape the member card uses, but nothing may wait on the tags it sets - a device case that
 * waited on "frame_results_strip_ready" could never see it and spent two runs reporting a frames page that had solved
 * as a page that could not solve. The page's own statement that a result exists is the maximum-value readout's
 * "frame_results_ready" tag in FrameWorkspaceScreen.kt.
 */
@Suppress("unused")
@Composable
fun FrameMemberCardStrip(
    cards: List<FrameMemberCardModel>,
    nodes: List<FrameNode>,
    hasResults: Boolean,
    onExpand: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    // The strip says out loud whether a result exists, in a tag and not only in its sentence: the two sentences it
    // can print ("appears after the solve" and "no members designed yet") are prose, and a case that waited for one
    // of them would be matching wording. The tag is the page's own statement, and a repaint cannot change it.
    val stripState = modifier.testTag(
        if (hasResults) "frame_results_strip_ready" else "frame_results_strip_waiting"
    )
    if (!hasResults || cards.isEmpty()) {
        Box(
            modifier = stripState
                .fillMaxWidth()
                .height(76.dp)
                .padding(horizontal = 12.dp)
                .border(1.dp, CardBorder, RoundedCornerShape(14.dp)),
            contentAlignment = Alignment.Center
        ) {
            AppText(
                text = if (hasResults) "لا توجد أعضاء مصممة بعد" else "صف النتائج — يظهر بعد الحل",
                color = CardMuted,
                fontSize = FrameCanvasType.value
            )
        }
        return
    }

    Row(
        modifier = stripState
            .fillMaxWidth()
            .padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        for (card in cards.take(3)) {
            FrameMemberCard(
                card = card,
                nodes = nodes,
                modifier = Modifier.weight(1f),
                onExpand = { onExpand(card.member.id) }
            )
        }
    }
}

@Composable
private fun FrameMemberCard(
    card: FrameMemberCardModel,
    nodes: List<FrameNode>,
    modifier: Modifier = Modifier,
    onExpand: () -> Unit
) {
    val utilisation = governingUtilisation(card)
    val safe = card.steel?.isSafe ?: card.concrete?.isSafe ?: false
    // The third state, beside safe and failed: a member this app refuses to design carries a sentence and no verdict,
    // so it gets neither the green tick nor the warning mark.
    val notDesigned = card.concrete?.notDesignedReason != null
    Surface(
        modifier = modifier
            .height(150.dp)
            // A stable handle for the instrumented case: the card's visible text is a generated member name, which is
            // not something a test should match on. Nothing about the card's look depends on this.
            .testTag("frame_member_card")
            .clickable { onExpand() },
        color = CardBackground,
        shape = RoundedCornerShape(14.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, CardBorder)
    ) {
        Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ExpandGlyph(color = CardMuted, modifier = Modifier.size(12.dp))
                Spacer(Modifier.weight(1f))
                if (safe) {
                    Icon(
                        Icons.Default.CheckCircle,
                        contentDescription = null,
                        tint = SafeGreen,
                        modifier = Modifier.size(13.dp)
                    )
                } else if (notDesigned) {
                    Icon(
                        Icons.Default.Info,
                        contentDescription = null,
                        tint = CardMuted,
                        modifier = Modifier.size(13.dp)
                    )
                } else {
                    Icon(
                        Icons.Default.Warning,
                        contentDescription = null,
                        tint = BarWatch,
                        modifier = Modifier.size(13.dp)
                    )
                }
                Spacer(Modifier.width(3.dp))
                AppText(
                    text = frameMemberDisplayName(card.member),
                    color = CardValue,
                    fontSize = FrameCanvasType.subtitle,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            AppText(
                text = sectionLine(card),
                color = CardMuted,
                fontSize = FrameCanvasType.caption,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 1.dp)
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(38.dp),
                contentAlignment = Alignment.Center
            ) {
                MiniSectionGlyph(card = card, modifier = Modifier.fillMaxWidth(0.62f).height(36.dp))
            }
            Row(verticalAlignment = Alignment.Bottom) {
                AppText(
                    text = governingMoment(card)?.let { String.format(Locale.ROOT, "%.1f", it) } ?: "—",
                    color = CardValue,
                    fontSize = FrameCanvasType.value,
                    fontWeight = FontWeight.Bold
                )
                AppText(
                    text = " kN·m",
                    color = CardMuted,
                    fontSize = FrameCanvasType.micro
                )
                Spacer(Modifier.weight(1f))
                AppText("M", color = CardMuted, fontSize = FrameCanvasType.micro)
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(top = 3.dp)
            ) {
                AppText(
                    text = utilisation?.let { String.format(Locale.ROOT, "%.0f%%", it.first * 100) } ?: "—",
                    color = if (utilisation == null) CardMuted
                    else utilisationColor(utilisation.first, safe),
                    fontSize = FrameCanvasType.label,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.width(4.dp))
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(4.dp)
                        .background(BarTrack, RoundedCornerShape(2.dp))
                ) {
                    val fraction = (utilisation?.first ?: 0.0).coerceIn(0.0, 1.0).toFloat()
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(fraction)
                            .fillMaxHeight()
                            .background(
                                if (utilisation == null) BarTrack
                                else utilisationColor(utilisation.first, safe),
                                RoundedCornerShape(2.dp)
                            )
                    )
                }
                Spacer(Modifier.width(4.dp))
                AppText(
                    text = utilisation?.second ?: "—",
                    color = CardMuted,
                    fontSize = FrameCanvasType.micro,
                    maxLines = 1
                )
            }
        }
    }
}

/** The small section drawing on a collapsed card: a bar cage for concrete, an I shape for steel. */
@Composable
private fun MiniSectionGlyph(card: FrameMemberCardModel, modifier: Modifier = Modifier) {
    val concrete = card.concrete
    val steel = card.steel
    Canvas(modifier = modifier) {
        if (steel != null) {
            val w = size.width * 0.55f
            val h = size.height
            val cx = size.width / 2f
            val flange = h * 0.16f
            val web = w * 0.22f
            val path = Path().apply {
                moveTo(cx - w / 2f, size.height - h)
                lineTo(cx + w / 2f, size.height - h)
                lineTo(cx + w / 2f, size.height - h + flange)
                lineTo(cx + web / 2f, size.height - h + flange)
                lineTo(cx + web / 2f, size.height - flange)
                lineTo(cx + w / 2f, size.height - flange)
                lineTo(cx + w / 2f, size.height)
                lineTo(cx - w / 2f, size.height)
                lineTo(cx - w / 2f, size.height - flange)
                lineTo(cx - web / 2f, size.height - flange)
                lineTo(cx - web / 2f, size.height - h + flange)
                lineTo(cx - w / 2f, size.height - h + flange)
                close()
            }
            drawPath(path, color = FrameCanvasColors.memberSteel, style = Stroke(width = 2.4f))
            return@Canvas
        }
        val section = concrete?.section
        val b = section?.width ?: 300.0
        val d = section?.depth ?: 600.0
        val isColumn = card.member.memberType == FrameMemberType.Column
        val aspect = if (isColumn) 1f else (b / d).toFloat().coerceIn(0.35f, 2.4f)
        val boxH = size.height * 0.92f
        val boxW = min(size.width * 0.9f, boxH * aspect)
        val left = size.width / 2f - boxW / 2f
        val top = size.height / 2f - boxH / 2f
        drawRoundRect(
            color = FrameCanvasColors.memberConcrete,
            topLeft = Offset(left, top),
            size = Size(boxW, boxH),
            cornerRadius = CornerRadius(3f, 3f),
            style = Stroke(width = 2f)
        )
        // The bars the design result placed: corner bars plus one mid bar per face when the count allows.
        val bars = concrete?.let { maxOf(it.numBarsTop, it.numBarsBot) } ?: 4
        val corners = listOf(
            Offset(left + boxW * 0.22f, top + boxH * 0.18f),
            Offset(left + boxW * 0.78f, top + boxH * 0.18f),
            Offset(left + boxW * 0.22f, top + boxH * 0.82f),
            Offset(left + boxW * 0.78f, top + boxH * 0.82f)
        )
        for (point in corners) {
            drawCircle(color = FrameCanvasColors.memberSteel, radius = 2.4f, center = point)
        }
        if (bars > 4) {
            drawCircle(
                color = FrameCanvasColors.memberSteel,
                radius = 2.4f,
                center = Offset(left + boxW * 0.5f, top + boxH * 0.82f)
            )
        }
    }
}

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

/** Two corner brackets: the card opens, drawn here so the page depends on no icon the app does not resolve. */
@Composable
private fun ExpandGlyph(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val arm = size.minDimension * 0.42f
        val stroke = 1.6f
        drawLine(color, Offset(0f, arm), Offset(0f, 0f), strokeWidth = stroke)
        drawLine(color, Offset(0f, 0f), Offset(arm, 0f), strokeWidth = stroke)
        drawLine(color, Offset(size.width - arm, size.height), Offset(size.width, size.height), strokeWidth = stroke)
        drawLine(color, Offset(size.width, size.height), Offset(size.width, size.height - arm), strokeWidth = stroke)
    }
}
