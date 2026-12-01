package com.civileg.shared.charts

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp

data class PieSlice(val label: String, val value: Double)

/** MPAndroidChart "VORDIPLOM" palette. Verified against ColorTemplate.java at tag v3.1.0 (the version in libs.versions.toml). */
val VordiplomColors = listOf(
    Color(0xFFC0FF8C), Color(0xFFFFF78C), Color(0xFFFFD08C), Color(0xFF8CEAFF), Color(0xFFFF8C9D),
)

/** MPAndroidChart "MATERIAL" palette. Verified against ColorTemplate.java at tag v3.1.0. */
val MaterialChartColors = listOf(
    Color(0xFF2ECC71), Color(0xFFF1C40F), Color(0xFFE74C3C), Color(0xFF3498DB),
)

/** Sweep angle in degrees for each slice. Non-positive or non-finite values get 0. Sums to 360 unless all are 0. */
fun pieSweeps(values: List<Double>): List<Float> {
    val v = values.map { if (it.isFinite() && it > 0) it else 0.0 }
    val total = v.sum()
    if (total <= 0.0) return v.map { 0f }
    return v.map { (it / total * 360.0).toFloat() }
}

/** Percent label like MPAndroidChart's default value formatter (one decimal). */
fun piePercent(value: Double, total: Double): String {
    if (total <= 0.0) return "0.0%"
    val tenths = kotlin.math.round(value / total * 1000).toLong()
    return "${tenths / 10}.${tenths % 10}%"
}

@Composable
fun PieChart(
    slices: List<PieSlice>,
    modifier: Modifier = Modifier,
    colors: List<Color> = VordiplomColors,
    holeFraction: Float = 0f,
    showLegend: Boolean = true,
    centerText: String? = null,
) {
    val sweeps = pieSweeps(slices.map { it.value })
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f).aspectRatio(1f), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize().padding(8.dp)) {
                var start = -90f
                sweeps.forEachIndexed { i, sw ->
                    if (sw > 0f) {
                        drawArc(colors[i % colors.size], start, sw, useCenter = true, size = size)
                    }
                    start += sw
                }
                if (holeFraction > 0f) {
                    val d = size.minDimension * holeFraction
                    drawCircle(Color.White, radius = d / 2, center = Offset(size.width / 2, size.height / 2))
                }
            }
            if (centerText != null) Text(centerText, style = MaterialTheme.typography.labelSmall)
        }
        if (showLegend) {
            val total = slices.sumOf { if (it.value.isFinite() && it.value > 0) it.value else 0.0 }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                slices.forEachIndexed { i, s ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Canvas(Modifier.size(10.dp)) { drawRect(colors[i % colors.size], size = Size(size.width, size.height)) }
                        Spacer(Modifier.width(6.dp))
                        Text("${s.label} ${piePercent(s.value, total)}", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}
