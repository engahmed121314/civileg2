package com.civileg.app.domain.plan2d

import com.civileg.app.domain.entities.DesignCode

/**
 * A type the plan carries, written the way the page that designs it reads its own fields.
 *
 * The plan holds the type; the page holds the design. These classes are the seam between the two: one function per
 * type, copying each number across without scaling, rounding or substituting anything. A page opened from the plan
 * must design the element the plan draws, so a number that moved here would be a design of something else. A number
 * the type does not hold - the beam's support condition, the raft's column layout, the hordi's support and loading
 * declaration - stays the engineer's to enter on the page, and the page says so where it asks.
 */
data class BeamPageFields(
    /** Section width, mm, as the plan's beam type holds it. */
    val widthMm: Double,
    /** Overall depth, mm. */
    val depthMm: Double,
    /**
     * Span, m: the unit the beam page's span field takes, taken from the grid-line segment the beam was placed on.
     * Null when the type was opened without one - a beam type the plan carries but has not placed - and the page
     * then asks for the span rather than carrying a length nobody entered.
     */
    val spanM: Double?,
    /** Service dead load, kN/m. */
    val deadLoadKnPerM: Double,
    /** Service live load, kN/m. */
    val liveLoadKnPerM: Double,
    val fcuMpa: Double,
    val fyMpa: Double,
    val code: DesignCode
)

fun BeamTypeDef.pageFields(spanM: Double? = null): BeamPageFields = BeamPageFields(
    widthMm = widthMm,
    depthMm = depthMm,
    spanM = spanM,
    deadLoadKnPerM = deadLoadKnPerM,
    liveLoadKnPerM = liveLoadKnPerM,
    fcuMpa = fcuMpa,
    fyMpa = fyMpa,
    code = code
)

/** A raft type as the raft page reads it: plan dimensions and thickness in mm, bearing capacity in kPa. */
data class RaftPageFields(
    val lengthMm: Double,
    val widthMm: Double,
    val thicknessMm: Double,
    val soilBearingKpa: Double,
    val fcuMpa: Double,
    val fyMpa: Double,
    val code: DesignCode
)

fun RaftTypeDef.pageFields(): RaftPageFields = RaftPageFields(
    lengthMm = lengthMm,
    widthMm = widthMm,
    thicknessMm = thicknessMm,
    soilBearingKpa = soilBearingKpa,
    fcuMpa = fcuMpa,
    fyMpa = fyMpa,
    code = code
)

/** A hordi type as the hordi page reads it: rib and thickness in mm, span in mm, moment in kN.m and shear in kN. */
data class HordiPageFields(
    val spanMm: Double,
    val ribWidthMm: Double,
    val ribSpacingMm: Double,
    val totalThicknessMm: Double,
    val toppingThicknessMm: Double,
    val designMomentKnM: Double,
    val designShearKn: Double,
    val fcuMpa: Double,
    val fyMpa: Double,
    val code: DesignCode
)

fun HordiTypeDef.pageFields(): HordiPageFields = HordiPageFields(
    spanMm = spanMm,
    ribWidthMm = ribWidthMm,
    ribSpacingMm = ribSpacingMm,
    totalThicknessMm = totalThicknessMm,
    toppingThicknessMm = toppingThicknessMm,
    designMomentKnM = designMomentKnM,
    designShearKn = designShearKn,
    fcuMpa = fcuMpa,
    fyMpa = fyMpa,
    code = code
)

/**
 * A plan number as the text a design page's field holds.
 *
 * A whole value is printed whole and anything else keeps two decimals: the pages read their fields back with
 * FormValidator.parseNumber, so this only decides how many digits are shown, never whether the number is the
 * engineer's. Nothing is rounded away that he entered - a span typed as 5.25 m reads back as 5.25 m.
 */
fun planFieldNumber(value: Double): String =
    if (value == Math.floor(value) && !value.isInfinite()) value.toInt().toString()
    else String.format(java.util.Locale.US, "%.2f", value)
