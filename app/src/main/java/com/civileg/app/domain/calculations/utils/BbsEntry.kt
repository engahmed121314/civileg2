package com.civileg.app.domain.calculations.utils

import android.os.Parcelable
import kotlinx.parcelize.Parcelize

/**
 * One row of a bar-bending schedule. Moved out of BbsGenerator.kt unchanged - same package, same name, same field
 * order, same @Parcelize - so that the DXF exporter's dependency on this one type no longer drags the whole BBS
 * generator (and everything it imports) into any slice that renders a sheet.
 */
@Parcelize
data class BbsEntry(
    val memberMark: String,
    val barMark: String,
    val diameter: Int,
    val shapeCode: Int,
    val count: Int,
    val lengthA: Double, // mm
    val lengthB: Double = 0.0,
    val lengthC: Double = 0.0,
    val totalLengthPerBar: Double,
    val totalWeightKg: Double,
    /**
     * Set when the bar is not sold in the catalog the app designs for now - a design saved before the catalog
     * changed. The row keeps its diameter and prints this beside it; nothing is re-mapped. Null on a sold bar.
     */
    val catalogMarker: String? = null
) : Parcelable
