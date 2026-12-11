package com.civileg.app.domain.calculations.seismic

import com.civileg.app.domain.calculations.base.SeismicZone
import com.civileg.app.utils.LocaleHelper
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

    /** ZONE in the app language; one language per locale, never both in one string. */
    val ZONE: String get() = LocaleHelper.text("اختر المنطقة الزلزالية", "Select the seismic zone (ECP 201)")
    /** SOIL in the app language; one language per locale, never both in one string. */
    val SOIL: String get() = LocaleHelper.text("اختر فئة التربة", "Select the soil class (ECP 201)")
    /** CT in the app language; one language per locale, never both in one string. */
    val CT: String get() = LocaleHelper.text("اختر النظام الإنشائي لحساب Ct", "Select the structural system for Ct (ECP 201)")
    /** NUM_FLOORS in the app language; one language per locale, never both in one string. */
    val NUM_FLOORS: String get() = LocaleHelper.text("أدخل عدد الأدوار", "Enter the number of floors")
    /** AVG_FLOOR_HEIGHT in the app language; one language per locale, never both in one string. */
    val AVG_FLOOR_HEIGHT: String get() = LocaleHelper.text("أدخل متوسط ارتفاع الدور (م)", "Enter the average floor height in m")
    /** TOTAL_WEIGHT in the app language; one language per locale, never both in one string. */
    val TOTAL_WEIGHT: String get() = LocaleHelper.text("أدخل الوزن الزلزالي الكلي (kN)", "Enter the total seismic weight in kN")
    /** IMPORTANCE_FACTOR in the app language; one language per locale, never both in one string. */
    val IMPORTANCE_FACTOR: String get() = LocaleHelper.text("أدخل معامل الأهمية (I)", "Enter the importance factor I")
    /** RESPONSE_MODIFICATION in the app language; one language per locale, never both in one string. */
    val RESPONSE_MODIFICATION: String get() = LocaleHelper.text("أدخل معامل تعديل الاستجابة (R)", "Enter the response modification factor R")
    /** RISK_CATEGORY in the app language; one language per locale, never both in one string. */
    val RISK_CATEGORY: String get() = LocaleHelper.text("اختر فئة المخاطر", "Select the risk category (SBC 301)")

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
     * The SBC page's building data. Its R comes from the system choice and its Ie from the risk
     * category, so neither is on this list; the risk category itself is added by the caller, which
     * holds the SBC engine's own type.
     */
    fun sbcMissing(
        numFloors: String,
        avgFloorHeight: String,
        totalWeight: String
    ): List<String> = buildList {
        if (numFloors.isBlank()) add(NUM_FLOORS)
        if (avgFloorHeight.isBlank()) add(AVG_FLOOR_HEIGHT)
        if (totalWeight.isBlank()) add(TOTAL_WEIGHT)
    }
}
