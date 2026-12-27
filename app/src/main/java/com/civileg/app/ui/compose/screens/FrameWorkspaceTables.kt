// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.ui.compose.screens

import com.civileg.app.ui.theme.FrameCanvasColors
import com.civileg.app.ui.theme.FrameCanvasType
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.civileg.app.domain.entities.FrameAnalysisResult
import com.civileg.app.domain.entities.FrameMember
import com.civileg.app.domain.entities.FrameNode
import com.civileg.app.ui.components.AppText
import java.util.Locale

/**
 * The results tables of the frames workspace, opened from the app-bar table icon.
 *
 * It sits over the canvas as a sheet: the drawing underneath keeps its size, so the reader can move between a member
 * on the canvas and its row without losing the layout. Every cell is a value the analysis computed. A table with no
 * solved result says that instead of printing zeros.
 */

private val SheetBackground = FrameCanvasColors.panel
private val SheetBorder = FrameCanvasColors.line
private val CellText = FrameCanvasColors.textOnDarkBright
private val CellMuted = FrameCanvasColors.textMutedOnDark
private val ChipSelected = FrameCanvasColors.accent

private fun num(value: Double, decimals: Int): String =
    String.format(Locale.ROOT, "%.${decimals}f", value)

@Composable
fun FrameTablesSheet(
    result: FrameAnalysisResult?,
    nodes: List<FrameNode>,
    members: List<FrameMember>,
    summary: String,
    combinationLabel: String,
    onDismiss: () -> Unit
) {
    var tab by remember { mutableIntStateOf(0) }
    val solved = result?.hasResults == true

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(FrameCanvasColors.scrim.copy(alpha = 0.45f))
            .clickable { onDismiss() }
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.74f)
                .align(Alignment.BottomCenter)
                .pointerInput(Unit) { detectTapGestures { } },
            color = SheetBackground,
            shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp),
            border = androidx.compose.foundation.BorderStroke(1.dp, SheetBorder)
        ) {
            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .width(44.dp)
                            .height(4.dp)
                            .background(SheetBorder, RoundedCornerShape(2.dp))
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = FrameCanvasColors.raisedStrong,
                        modifier = Modifier
                            .size(28.dp)
                            .clickable { onDismiss() }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Default.Close,
                                contentDescription = "إغلاق",
                                tint = CellText,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    Column(horizontalAlignment = Alignment.End) {
                        AppText(
                            text = "جداول النتائج",
                            color = CellText,
                            fontSize = FrameCanvasType.title,
                            fontWeight = FontWeight.Bold
                        )
                        AppText(
                            text = summary,
                            color = CellMuted,
                            fontSize = FrameCanvasType.caption,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        AppText(
                            text = combinationLabel,
                            color = CellMuted,
                            fontSize = FrameCanvasType.caption,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Spacer(Modifier.height(8.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val tabs = listOf("الإزاحات", "ردود الأفعال", "القوى الداخلية")
                    for (index in tabs.indices) {
                        val selected = tab == index
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .height(34.dp)
                                .clickable { tab = index },
                            color = if (selected) ChipSelected else FrameCanvasColors.raised,
                            shape = RoundedCornerShape(8.dp),
                            border = androidx.compose.foundation.BorderStroke(1.dp, SheetBorder)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                AppText(
                                    text = tabs[index],
                                    color = if (selected) FrameCanvasColors.onDark else CellMuted,
                                    fontSize = FrameCanvasType.body,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(8.dp))

                if (!solved || result == null) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        AppText(
                            text = "لا توجد نتائج — اضغط «حل» على شريط الصفحة",
                            color = CellMuted,
                            fontSize = FrameCanvasType.value
                        )
                    }
                    return@Column
                }

                when (tab) {
                    0 -> DisplacementTable(result)
                    1 -> ReactionTable(result)
                    else -> InternalForceTable(result, members)
                }

                AppText(
                    text = "الجدول للتقرير والمراجعة — نفس الأرقام مكتوبة على الأعضاء في الرسم",
                    color = CellMuted,
                    fontSize = FrameCanvasType.caption,
                    modifier = Modifier.padding(top = 6.dp)
                )
            }
        }
    }
}

@Composable
private fun TableHeader(cells: List<String>, weights: List<Float>) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        for (index in cells.indices) {
            AppText(
                text = cells[index],
                color = CellMuted,
                fontSize = FrameCanvasType.caption,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                modifier = Modifier.weight(weights[index])
            )
        }
    }
}

@Composable
private fun TableRow(cells: List<String>, weights: List<Float>, highlightFirst: Boolean = true) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        for (index in cells.indices) {
            AppText(
                text = cells[index],
                color = if (index == 0 && highlightFirst) CellText else CellMuted,
                fontSize = FrameCanvasType.label,
                fontWeight = if (index == 0 && highlightFirst) FontWeight.Bold else FontWeight.Normal,
                textAlign = TextAlign.Center,
                maxLines = 1,
                modifier = Modifier.weight(weights[index])
            )
        }
    }
}

@Composable
private fun ColumnScope.DisplacementTable(result: FrameAnalysisResult) {
    val weights = listOf(0.9f, 1f, 1f, 1f)
    TableHeader(listOf("العقدة", "dx مم", "dy مم", "θ راديان"), weights)
    if (result.nodeResults.isEmpty()) {
        EmptyTableNote("لم يُنتج التحليل إزاحات لهذا الحل")
        return
    }
    LazyColumn(modifier = Modifier.fillMaxWidth().weight(1f, fill = false)) {
        items(result.nodeResults) { row ->
            TableRow(
                listOf(
                    "J${row.nodeId}",
                    num(row.dx * 1000.0, 2),
                    num(row.dy * 1000.0, 2),
                    num(row.rz, 4)
                ),
                weights
            )
        }
    }
}

@Composable
private fun ColumnScope.ReactionTable(result: FrameAnalysisResult) {
    val weights = listOf(0.9f, 1f, 1f, 1f)
    TableHeader(listOf("العقدة", "Rx kN", "Ry kN", "M kN·m"), weights)
    val reactions = result.nodeResults.filter {
        it.reactionFx != 0.0 || it.reactionFy != 0.0 || it.reactionMz != 0.0
    }
    if (reactions.isEmpty()) {
        EmptyTableNote("لا توجد ردود أفعال — تأكد من وجود مسندات على الإطار")
        return
    }
    LazyColumn(modifier = Modifier.fillMaxWidth().weight(1f, fill = false)) {
        items(reactions) { row ->
            TableRow(
                listOf(
                    "J${row.nodeId}",
                    num(row.reactionFx, 2),
                    num(row.reactionFy, 2),
                    num(row.reactionMz, 2)
                ),
                weights
            )
        }
    }
}

@Composable
private fun ColumnScope.InternalForceTable(result: FrameAnalysisResult, members: List<FrameMember>) {
    val weights = listOf(0.8f, 0.9f, 0.9f, 0.9f, 0.9f, 0.9f, 0.9f)
    TableHeader(
        listOf("العضو", "N عند I", "V عند I", "M عند I", "N عند J", "V عند J", "M عند J"),
        weights
    )
    if (result.memberEndForces.isEmpty()) {
        EmptyTableNote("لم يُنتج التحليل قوى داخلية لهذا الحل")
        return
    }
    LazyColumn(modifier = Modifier.fillMaxWidth().weight(1f, fill = false)) {
        itemsIndexed(result.memberEndForces) { _, row ->
            val member = members.firstOrNull { it.id == row.memberId }
            TableRow(
                listOf(
                    member?.let { frameMemberDisplayName(it) } ?: "M${row.memberId}",
                    num(row.fi_x, 1),
                    num(row.fi_y, 1),
                    num(row.mi_z, 1),
                    num(row.fj_x, 1),
                    num(row.fj_y, 1),
                    num(row.mj_z, 1)
                ),
                weights
            )
        }
    }
}

@Composable
private fun ColumnScope.EmptyTableNote(text: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .weight(1f, fill = false)
            .padding(vertical = 20.dp),
        contentAlignment = Alignment.Center
    ) {
        AppText(text = text, color = CellMuted, fontSize = FrameCanvasType.body, textAlign = TextAlign.Center)
    }
}
