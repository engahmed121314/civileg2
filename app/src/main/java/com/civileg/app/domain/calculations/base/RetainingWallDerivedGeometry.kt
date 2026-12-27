package com.civileg.app.domain.calculations.base

import android.os.Parcelable
import kotlinx.parcelize.Parcelize

/**
 * The wall geometry the app chooses for itself, and the sentence that says so.
 *
 * The page asks the engineer for seven numbers: height, wall length, soil density, friction angle, surcharge, fcu and fy.
 * Every dimension the design is actually run on - base width, both stem thicknesses, base thickness, toe, heel and the
 * water table - is derived from the height alone. That is a reasonable first proportion for a preliminary design and it
 * is not a defect; saying nothing about it is. A page that prints 1.50 m of base width beside an engineer's height has
 * told him the app chose it.
 *
 * So a value and its sentence are one object here, and [Geometry] hands out nothing else: every dimension is a [Derived]
 * that carries the number, the rule it came from and the words that say the app derived it. A later refactor can add a
 * dimension without words and the coverage test goes red; it cannot keep the number and drop the sentence, because there
 * is no way to reach the number except through the object that has one.
 */
object RetainingWallDerivedGeometry {

    enum class Key { BASE_WIDTH, STEM_BASE_THICKNESS, STEM_TOP_THICKNESS, BASE_THICKNESS, TOE_LENGTH, HEEL_LENGTH, WATER_TABLE_DEPTH }

    /**
     * One dimension the app chose: what it is, the value it took, the rule it came from, and the sentence in each
     * language. [valueM] is in metres, the unit the engines take.
     */
    @Parcelize
    data class Derived(
        val key: Key,
        val valueM: Double,
        val rule: String,
        val labelEn: String,
        val labelAr: String,
        val noteEn: String,
        val noteAr: String
    ) : Parcelable

    /** The whole derived set. Built only by [forHeight], so the numbers and their sentences always arrive together. */
    @Parcelize
    data class Geometry(val derived: List<Derived>) : Parcelable {
        private fun valueOf(key: Key): Double = derived.first { it.key == key }.valueM

        val baseWidthM: Double get() = valueOf(Key.BASE_WIDTH)
        val stemBaseThicknessM: Double get() = valueOf(Key.STEM_BASE_THICKNESS)
        val stemTopThicknessM: Double get() = valueOf(Key.STEM_TOP_THICKNESS)
        val baseThicknessM: Double get() = valueOf(Key.BASE_THICKNESS)
        val toeLengthM: Double get() = valueOf(Key.TOE_LENGTH)
        val heelLengthM: Double get() = valueOf(Key.HEEL_LENGTH)
        val waterTableDepthM: Double get() = valueOf(Key.WATER_TABLE_DEPTH)

        /** One sentence per derived value, in the order the values are listed. */
        val notesEn: List<String> get() = derived.map { it.noteEn }
        val notesAr: List<String> get() = derived.map { it.noteAr }
    }

    /** Two decimals and a unit, the way the page prints a dimension. */
    private fun m(v: Double): String = String.format(java.util.Locale.US, "%.2f", v)

    /**
     * The geometry the app runs a wall of [heightM] on. The proportions are the ones this page has always used; nothing
     * here is new except that each of them now says where it came from.
     */
    fun forHeight(heightM: Double, waterTableDepthM: Double? = null): Geometry {
        val baseWidth = maxOf(0.5 * heightM, 1.5)
        val stemBase = maxOf(0.1 * heightM, 0.30)
        val stemTop = 0.25
        val baseThick = maxOf(0.1 * heightM, 0.35)
        val toe = 0.3 * baseWidth
        val heel = baseWidth - toe - stemBase
        // The page enters this one; the derived value is only what a caller that says nothing gets. It used to be the
        // only value there was, which made every wall the app designed a dry wall: a real water table above the base
        // was ignored, the thrust came out low and the wall was under-designed with nothing on the page to show it.
        val waterTable = waterTableDepthM ?: (heightM + 1.0)
        val h = m(heightM)
        val derived = listOf(
            Derived(
                Key.BASE_WIDTH, baseWidth, "max(0.5 x H, 1.5 m)", "Base width", "عرض القاعدة",
                "Base width ${m(baseWidth)} m: the app derived it as max(0.5 x H, 1.5 m) from the entered height $h m. " +
                    "It is not an entered value.",
                "عرض القاعدة ${m(baseWidth)} م: اشتقّه التطبيق من الارتفاع المُدخل $h م بالقاعدة " +
                    "\u200Emax(0.5 × H, 1.5 m)\u200E، وليس قيمة مُدخلة."
            ),
            Derived(
                Key.STEM_BASE_THICKNESS, stemBase, "max(0.1 x H, 0.30 m)", "Stem thickness at the base", "سُمك الساق عند القاعدة",
                "Stem thickness at the base ${m(stemBase)} m: the app derived it as max(0.1 x H, 0.30 m) from the " +
                    "entered height $h m. It is not an entered value.",
                "سُمك الساق عند القاعدة ${m(stemBase)} م: اشتقّه التطبيق بالقاعدة " +
                    "\u200Emax(0.1 × H, 0.30 m)\u200E من الارتفاع المُدخل $h م، وليس قيمة مُدخلة."
            ),
            Derived(
                Key.STEM_TOP_THICKNESS, stemTop, "fixed 0.25 m", "Stem thickness at the top", "سُمك الساق عند القمة",
                "Stem thickness at the top ${m(stemTop)} m: a fixed value in the app, the same for every wall. " +
                    "It is not an entered value.",
                "سُمك الساق عند القمة ${m(stemTop)} م: قيمة ثابتة في التطبيق لكل الحوائط، وليست قيمة مُدخلة."
            ),
            Derived(
                Key.BASE_THICKNESS, baseThick, "max(0.1 x H, 0.35 m)", "Base thickness", "سُمك القاعدة",
                "Base thickness ${m(baseThick)} m: the app derived it as max(0.1 x H, 0.35 m) from the entered " +
                    "height $h m. It is not an entered value.",
                "سُمك القاعدة ${m(baseThick)} م: اشتقّه التطبيق بالقاعدة " +
                    "\u200Emax(0.1 × H, 0.35 m)\u200E من الارتفاع المُدخل $h م، وليس قيمة مُدخلة."
            ),
            Derived(
                Key.TOE_LENGTH, toe, "0.3 x B", "Toe length", "طول الإصبع",
                "Toe length ${m(toe)} m: the app derived it as 0.3 x B from the base width ${m(baseWidth)} m. " +
                    "It is not an entered value.",
                "طول الإصبع ${m(toe)} م: اشتقّه التطبيق كـ \u200E0.3 × B\u200E من عرض القاعدة ${m(baseWidth)} م، " +
                    "وليس قيمة مُدخلة."
            ),
            Derived(
                Key.HEEL_LENGTH, heel, "B - toe - stem base", "Heel length", "طول الكعب",
                "Heel length ${m(heel)} m: the app derived it as B - toe - stem base thickness, so the three parts " +
                    "sum to the base width ${m(baseWidth)} m. It is not an entered value.",
                "طول الكعب ${m(heel)} م: اشتقّه التطبيق كـ \u200EB − toe − stem base\u200E حتى يجمع الثلاثة " +
                    "عرض القاعدة ${m(baseWidth)} م، وليس قيمة مُدخلة."
            ),
            Derived(
                Key.WATER_TABLE_DEPTH, waterTable, "H + 1.0 m", "Water table depth", "منسوب الماء الأرضي",
                if (waterTableDepthM != null)
                    "Water table depth ${m(waterTable)} m: the depth entered on the page, measured from the top of " +
                        "the wall. The water pressure and the submerged unit weight below it are computed from it."
                else
                    "Water table depth ${m(waterTable)} m: the app assumed it 1.0 m below the top of the wall, so a " +
                        "wall of $h m has no water above its base unless that is changed. It is not an entered value.",
                "منسوب الماء الأرضي ${m(waterTable)} م: افترضه التطبيق على عمق \u200E1.0 m\u200E تحت قمة الحائط، " +
                    "فلا ماء فوق القاعدة لحائط ارتفاعه $h م إلا إذا غُيّر ذلك، وليس قيمة مُدخلة."
            )
        )
        return Geometry(derived)
    }
}
