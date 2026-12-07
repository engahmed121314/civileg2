package com.civileg.app.domain.calculations.slab

import com.civileg.app.domain.entities.DesignCode

/**
 * The one place the slab's cover claim is written: which cover the design used, and the clause it came from.
 *
 * The same sentence used to exist twice - once in the engine's effective-depth note and once in the sheet's cover
 * note - so the two could drift and one of them could name a clause the other did not. Both read this object now:
 * the sheet takes [en], the engine's d-note takes [basisEn] and appends only what only it can say (the formula and
 * the bar diameter). [ar] is the twin for a surface that prints Arabic; no surface prints a cover line on the page
 * today, so nothing reads it yet and nothing here invents one.
 *
 * The clauses are the ones read in the prints: ECP 203 Table 4-13 (class 1: 20 mm; class 2: 20 mm above fcu 25,
 * 25 mm at or below; class 3: 25/30; class 4: 35/40) and SBC 304 Table 20.6.1.3.1 (slabs, joists and walls not
 * exposed to weather or in contact with ground, Dia 36 bar and smaller: 20 mm).
 */
object SlabCoverClaim {

    /** The clause and the exposure the cover was taken for, with no number: the part another note can cite. */
    fun basisEn(code: DesignCode, exposureClass: Int): String = when (code) {
        DesignCode.ECP -> "ECP 203 Table 4-13, slab, exposure class $exposureClass as used"
        else -> "SBC 304 Table 20.6.1.3.1, slab not exposed to weather or in contact with ground, Dia 36 bar and smaller"
    }

    /** The same clause in Arabic, written here and nowhere else. */
    fun basisAr(code: DesignCode, exposureClass: Int): String = when (code) {
        DesignCode.ECP -> "ECP 203 جدول 4-13، بلاطة، فئة التعرض $exposureClass كما استُخدمت"
        else -> "SBC 304 جدول 20.6.1.3.1، بلاطة غير معرضة للجو أو للتربة، حتى قطر 36"
    }

    /** The claim a sheet prints: this cover is the one the calculation used, and here is why. */
    fun en(code: DesignCode, coverMm: Double, exposureClass: Int): String =
        "Cover ${coverMm.toInt()} mm is the value used in the calculation (${basisEn(code, exposureClass)})"

    /** The same claim in Arabic. */
    fun ar(code: DesignCode, coverMm: Double, exposureClass: Int): String =
        "الغطاء ${coverMm.toInt()} مم هو القيمة المستخدمة في الحساب (${basisAr(code, exposureClass)})"
}
