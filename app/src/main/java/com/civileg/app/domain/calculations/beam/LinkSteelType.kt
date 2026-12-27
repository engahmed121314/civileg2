// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.beam

/**
 * The steel type of the web links, as ECP 203-2025 4-2-2-1-6 item أ states the percentage floor: in words, keyed to
 * the steel type, with no grade of its own. Ordinary plain steel takes 0.15 per cent; high-strength deformed (ribbed)
 * steel takes 0.10 per cent.
 *
 * Three states, because two cannot say what the page needs to say: a Boolean has plain steel and an undeclared type
 * on the same value, so a page that only carries a Boolean cannot tell "he told me it is plain" from "he has not
 * told me". The third state keeps today's behaviour - the plain-steel floor - and keeps the sentence saying the type
 * was not entered, which is the honest reading of an undeclared input.
 */
enum class LinkSteelType(val labelEn: String, val labelAr: String) {
    MILD_PLAIN(
        "Ordinary plain steel (0.15% web steel floor)",
        "حديد عادي أملس (حد أدنى ٠٫١٥٪ لحديد الويب)"
    ),
    HIGH_GRADE_DEFORMED(
        "High-strength deformed steel (0.10% web steel floor)",
        "حديد عالي المقاومة مششر (حد أدنى ٠٫١٠٪ لحديد الويب)"
    ),
    NOT_ENTERED(
        "Not entered",
        "لم يُدخَل"
    );

    /** The percentage floor of ECP 4-2-2-1-6 item أ this type takes. An undeclared type takes the plain-steel floor. */
    val floorRatio: Double
        get() = if (this == HIGH_GRADE_DEFORMED) 0.0010 else 0.0015
}
