// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.seismic

import com.civileg.app.domain.calculations.base.SeismicZone
import com.civileg.app.domain.calculations.base.SoilType

/**
 * The seismic-page inputs that decide the base shear and that the page cannot know for the engineer:
 * the seismic zone, the soil class, the Ct structural system, the number of floors, the average floor
 * height, the total seismic weight, the importance factor, R and the SBC risk category.
 *
 * None of them is prefilled. Each one is refused until the engineer enters it, because a value the
 * page chooses is a design decision taken for the engineer, and every value the page used to prefill
 * pointed the unsafe way: zone 3 at ag = 0.15 g against 0.30 g for zone 5B, soil class C against
 * class D, I = 1.0 against 1.5 for a hospital or a school, R = 5.0 against a system whose R is 3, and
 * SBC risk category II at Ie = 1.0 against III at 1.25 or IV at 1.50. The building data are the same
 * kind of decision: a prefilled weight of 5000 kN is a demand nobody surveyed, five floors and 3.0 m
 * are a building nobody described, and Ct = 0.075 is one structural system (RC moment frames) chosen
 * for a building whose system the engineer has not stated, and it is the choice that gives the longest
 * period and so the lowest base shear of the three.
 *
 * R is refused on the same reasoning as the rest. It is a property of a system the engineer has
 * described, this page offers no list of R values whose least favourable end could stand in for that
 * system, and refusing it blocks no legitimate design: the engineer always enters the R they are
 * designing to. The SBC path takes R from the required system choice instead of this field.
 *
 * Two other defaults on the page are deliberately not in this set. SBC site class D is the code's own
 * soil-not-known class (SBC 301 11.4.2.2). The limited-ductility detailing switch starts unconfirmed,
 * which multiplies R by 0.85 and errs safe (ECP 203-2025 clause 6-8-2-1).
 */
object SeismicRequiredInputs {

    const val ZONE = "Select the seismic zone (ECP 201) / اختر المنطقة الزلزالية"
    const val SOIL = "Select the soil class (ECP 201) / اختر فئة التربة"
    const val CT = "Select the structural system for Ct (ECP 201) / اختر النظام الإنشائي لحساب Ct"
    const val NUM_FLOORS = "Enter the number of floors / أدخل عدد الأدوار"
    const val AVG_FLOOR_HEIGHT = "Enter the average floor height in m / أدخل متوسط ارتفاع الدور (م)"
    const val TOTAL_WEIGHT = "Enter the total seismic weight in kN / أدخل الوزن الزلزالي الكلي (kN)"
    const val IMPORTANCE_FACTOR = "Enter the importance factor I / أدخل معامل الأهمية (I)"
    const val RESPONSE_MODIFICATION = "Enter the response modification factor R / أدخل معامل تعديل الاستجابة (R)"
    const val RISK_CATEGORY = "Select the risk category (SBC 301) / اختر فئة المخاطر"
    const val SYSTEM = "Select the structural system (SBC 301 Table 12-1) / اختر النظام الإنشائي"

    /**
     * Every ECP input still blank, in the order the page shows them. Empty only when all of them have
     * been entered, which is the only state in which the page may calculate.
     */
    fun ecpMissing(
        zone: SeismicZone?,
        soil: SoilType?,
        ct: Double?,
        numFloors: String,
        avgFloorHeight: String,
        totalWeight: String,
        importanceFactor: String,
        responseModificationFactor: String
    ): List<String> = buildList {
        if (zone == null) add(ZONE)
        if (soil == null) add(SOIL)
        if (ct == null) add(CT)
        if (numFloors.isBlank()) add(NUM_FLOORS)
        if (avgFloorHeight.isBlank()) add(AVG_FLOOR_HEIGHT)
        if (totalWeight.isBlank()) add(TOTAL_WEIGHT)
        if (importanceFactor.isBlank()) add(IMPORTANCE_FACTOR)
        if (responseModificationFactor.isBlank()) add(RESPONSE_MODIFICATION)
    }

    /**
     * The SBC page's building data and its structural system. Its Ie comes from the risk category, so I is
     * not on this list; the risk category itself is added by the caller, which holds the SBC engine's own type.
     *
     * The system is here because it is the row of Table 12-1 that supplies R, and R divides the base shear. The
     * page used to open on C4 (special reinforced concrete moment frames, R = 6.5), which is the second-highest R
     * of the fourteen rows: an engineer who never opened the list got almost the smallest seismic force the page
     * can produce, for a system nobody stated. A system is a design decision like R on the ECP side, and that
     * page already refuses R.
     */
    fun sbcMissing(
        numFloors: String,
        avgFloorHeight: String,
        totalWeight: String,
        system: String?
    ): List<String> = buildList {
        if (numFloors.isBlank()) add(NUM_FLOORS)
        if (avgFloorHeight.isBlank()) add(AVG_FLOOR_HEIGHT)
        if (totalWeight.isBlank()) add(TOTAL_WEIGHT)
        if (system.isNullOrBlank()) add(SYSTEM)
    }
}
