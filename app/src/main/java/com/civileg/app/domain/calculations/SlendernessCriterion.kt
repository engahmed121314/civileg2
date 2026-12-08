package com.civileg.app.domain.calculations

/**
 * The sentence the column pages print beside their slenderness comparison.
 *
 * Both pages compare klu/r against a single number. That number is the limit for a column NOT braced against sidesway:
 * 6.2.5(a) in SBC 304-CR-18, 22.4.2.1 in ACI 318. The braced criterion - 34 + 12(M1/M2), capped at 40 - needs the two
 * end moments and a declaration that the column is braced. Neither page takes M1 or M2 (each says so in its own note
 * about Cm), and neither takes a bracing declaration, so the braced criterion cannot be formed there at all.
 *
 * So the sentence states which criterion was applied and what the other one needs. It does not say the column is
 * unbraced: the page does not know that either, and a page that claims it is a page the engineer cannot check.
 *
 * The spiral value is printed as quoted and not verified. The pages carry 28 for a spiral section; the clause text that
 * produces that number has not been read, so it is stated as the value applied, not as a clause's limit.
 */
object SlendernessCriterion {

    fun english(citation: String, limit: Double, spiral: Boolean): String {
        val basis = if (spiral) {
            "%.0f for the spiral section, as quoted and not verified against the print".format(limit)
        } else {
            "%.0f, the limit for a column not braced against sidesway (%s)".format(limit, citation)
        }
        return "Slenderness limit applied here: klu/r is compared with $basis. The braced criterion, " +
            "34 + 12(M1/M2) capped at 40, needs the end moments M1 and M2 and a declaration that the column is braced; " +
            "this page takes neither, so that criterion is not applied, and this line does not mean the column is " +
            "unbraced."
    }

    fun arabic(citation: String, limit: Double, spiral: Boolean): String {
        val basis = if (spiral) {
            "%.0f للقطاع الحلزوني، كقيمة منقولة ولم تُتحقَّق من الطبع".format(limit)
        } else {
            "%.0f، وهو حد العمود غير المقيَّد ضد الإزاحة الجانبية (%s)".format(limit, citation)
        }
        return "حد النحافة المطبَّق هنا: تُقارَن نسبة klu/r بـ $basis. ومعيار العمود المقيَّد، 34 + 12(M1/M2) " +
            "بحد أقصى 40، يحتاج العزمين M1 وM2 عند طرفي العضو وتصريحاً بأن العمود مقيَّد؛ ولا تأخذ هذه الصفحة أياً " +
            "منهما، فلا يُطبَّق ذلك المعيار، ولا يعني هذا السطر أن العمود غير مقيَّد."
    }
}
