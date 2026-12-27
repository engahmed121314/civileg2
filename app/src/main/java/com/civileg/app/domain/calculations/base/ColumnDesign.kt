// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.base

import com.civileg.app.domain.calculations.ColumnPosition
import com.civileg.app.domain.entities.LoadCombination
import com.civileg.app.domain.entities.ReinforcementResult

interface ColumnDesign {
    
    /**
     * حساب قدرة تحمل العمود للحمل المحوري
     * @return القدرة بالكيلو نيوتن (kN)
     */
    fun calculateAxialCapacity(
        fcu: Double,                    // مقاومة الخرسانة المميزة (MPa)
        fy: Double,                     // إجهاد خضوع الحديد (MPa)
        width: Double,                  // عرض المقطع (mm)
        depth: Double,                  // عمق المقطع (mm)
        reinforcementArea: Double,      // مساحة التسليح الكلية (mm²)
        loadCombination: LoadCombination,
        /**
         * Where the column sits, which decides how much of [reinforcementArea] the capacity may count.
         *
         * ECP 203 6-4-7 (ب) caps the longitudinal steel by position - 4 per cent of Ag at an interior column, 5 at an
         * edge, 6 at a corner - and Eq 4-12-a carries that steel into the capacity, so a column designed at one position
         * and checked against another's cap is checked on steel it does not have. Required, with no default: a caller
         * that has not asked the engineer where the column sits cannot silently receive the interior column's answer,
         * which is exactly how the advanced page's alpha default survived a correct engine. ACI 318 and SBC 304 carry
         * no per-position table, so their implementations take the argument and it changes nothing on those paths.
         */
        position: ColumnPosition
    ): Double

    /**
     * حساب التسليح المطلوب للعمود تحت تأثير حمل محوري وعزوم
     */
    fun calculateReinforcement(
        fcu: Double,
        fy: Double,
        width: Double,
        depth: Double,
        axialLoad: Double,              // kN
        momentX: Double,                // kN.m
        momentY: Double,                // kN.m
        loadCombination: LoadCombination
    ): ReinforcementResult

    /**
     * نسبة التسليح الدنيا حسب الكود
     */
    fun getMinReinforcementRatio(): Double

    /**
     * نسبة التسليح القصوى حسب الكود
     */
    fun getMaxReinforcementRatio(): Double

    /**
     * أقل تباعد مسموح للكانات (مم)
     */
    fun getMinSpacing(): Double

    /**
     * أكبر تباعد مسموح للكانات (مم)
     */
    fun getMaxSpacing(): Double

    /**
     * أقل غطاء خرساني (مم)
     */
    fun getMinCover(): Double = 40.0
}

/**
 * The column steel quantity this app issues: the provided bar area x the clear height, plus the ties at their
 * designed spacing and perimeter. It is a take-off from the designed bars, net of laps and hooks, and no column
 * bar schedule is issued, so it is not a schedule total.
 */
object ColumnSteelBasis {
    /** The sentence the page, the BOQ row and the report print beside the number, so the basis travels with it. */
    val NOTE: String = "designed bars x clear height plus ties, no laps or hooks, not a take-off from the bar " +
        "schedule (the column bar schedule is issued separately and is a different figure)"
}
