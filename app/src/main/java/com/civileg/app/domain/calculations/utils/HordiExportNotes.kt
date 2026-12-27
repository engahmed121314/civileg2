// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.utils

/**
 * What keeps a hordi result from being an engineering acceptance, named item by item.
 *
 * The export used to withhold the whole document when the acceptance flag was false, and on this engine's hordi
 * path that flag can never be true: serviceabilityAssessed is set false there because the 50 mm topping is an
 * assumed input, not an entered one. So the PDF button refused every hordi design on the page, and one English
 * sentence was its whole explanation. A design that is drawn on the screen must produce its sheet; the items that
 * are not complete are printed on that sheet instead of replacing it.
 *
 * Plain booleans in, strings out: no Android dependency, so the wording is testable on its own.
 */
object HordiExportNotes {

    /**
     * The items for the filed report. English, because the report body is English-only: its reporter embeds
     * Helvetica and ignores the Arabic title it is handed, so an Arabic line there would print as blank boxes.
     */
    fun itemsEn(
        serviceabilityAssessed: Boolean,
        bondClassAssessed: Boolean,
        barBondClassKnown: Boolean,
        isSafe: Boolean
    ): List<String> = buildList {
        if (!serviceabilityAssessed) add(
            "INCOMPLETE - Serviceability (deflection) not assessed on this sheet: the topping is an assumed 50 mm " +
                "on this screen, not an entered value, so no deflection acceptance was computed. The design and its " +
                "reinforcement stand as drawn; verify the deflection with the entered topping."
        )
        if (!bondClassAssessed || !barBondClassKnown) add(
            "INCOMPLETE - Detailing (bar surface / bond class) not declared: this screen has no bar-surface input, " +
                "so the bond qualification was not run. Development and lap lengths on this sheet are not qualified."
        )
        if (!isSafe) add(
            "Material (engine aggregate verdict) did not pass: flexure, shear or adoption failed, or the engine " +
                "produced no design for these inputs."
        )
    }

    /** The same items for the screen, one line each, naming the check. */
    fun itemsAr(
        serviceabilityAssessed: Boolean,
        bondClassAssessed: Boolean,
        barBondClassKnown: Boolean,
        isSafe: Boolean
    ): List<String> = buildList {
        if (!serviceabilityAssessed) add(
            "غير مكتمل - خدمة الاستخدام (الترخيم) غير مقيمة على هذه اللوحة: سماكة الطبانة 50 مم افتراض تطبيقي وليس مدخلاً، " +
                "فلم يُحسب قبول الترخيم. التصميم وتسليحه كما هو مرسوم، ويلزم التحقق من الترخيم بسماكة طبانة مدخلة."
        )
        if (!bondClassAssessed || !barBondClassKnown) add(
            "غير مكتمل - التفاصيل (سطح الأسياخ / درجة التماسك) غير معلنة: لا يوجد على هذه الصفحة حقل لسطح السيخ، " +
                "فلم يُجرَ فحص التماسك، وأطوال التماسك والتشريك على هذه اللوحة غير مؤهلة."
        )
        if (!isSafe) add(
            "المادة (حكم المحرك المجمع) لم يجتز: فشل الانحناء أو القص أو التبني، أو لم ينتج المحرك تصميماً لهذه المدخلات."
        )
    }
}
