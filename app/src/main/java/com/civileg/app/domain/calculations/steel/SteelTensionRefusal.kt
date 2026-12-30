package com.civileg.app.domain.calculations.steel

import com.civileg.app.domain.entities.DesignCode
import kotlin.math.abs

/**
 * The refusal a steel member in tension gets, in both languages, decided once.
 *
 * The two halves used to be formed separately: the English branched on three reasons and the Arabic on two, so a tensile
 * member carrying a moment read "combined tension and bending has no path in this engine" in English and "the connection
 * at the member end is not known" in Arabic. That is a different fact, and on ACI or SBC with a connection given it is a
 * false one. A refusal that names the wrong reason is the failure this project keeps finding: the verdict is safe, the
 * explanation is not.
 *
 * One `when`, each arm carrying both languages, is the shape that cannot drift: a new reason cannot be added to one
 * language and forgotten in the other, and a test that reads this function reads what the card prints.
 *
 * @return (arabic, english), or null when the tension path can design the member.
 */
object SteelTensionRefusal {

    fun text(code: DesignCode, connectionKnown: Boolean, momentKnM: Double): Pair<String, String>? = when {
        code == DesignCode.ECP -> Pair(
            "عضو في الشد: لا يوجد نص كود مصري للصلب في هذا المستودع، فلا تُصدر نتيجة أمان.",
            "In tension: this repository holds no ECP steel code text, so no ECP tension factors exist here. The " +
                "tension design in this engine is the AISC 360 basis, which is not ECP's, so no verdict is given."
        )
        !connectionKnown -> Pair(
            "عضو في الشد: اتصال طرف العضو غير معروف، فلا يمكن تكوين المساحة الصافية ومعامل تأخر القص ومستوى " +
                "انفصال الكتلة، ولا تُصدر نتيجة أمان.",
            "In tension: the connection at the member end is not known, so the net area, the shear-lag factor and the " +
                "block-shear plane cannot be formed. Rupture or block shear usually governs a tension member, so a " +
                "verdict on the gross area alone would be a green light on the limit that does not govern: the member " +
                "is not pronounced safe."
        )
        abs(momentKnM) > 1e-9 -> Pair(
            "عضو في الشد: التصميم الحالي يأخذ القوة المحورية فقط، والشد مع العزم لا مسار له في هذا المحرك. تصميم " +
                "القوة المحورية وحدها حكم على نصف الطلب، فلا تُصدر نتيجة أمان.",
            "In tension with a moment: the tension design forms the axial force only, and combined tension and bending " +
                "has no path in this engine. Designing the axial force alone would be a verdict on half the demand, so " +
                "no verdict is given."
        )
        else -> null
    }
}
