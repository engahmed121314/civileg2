package com.civileg.core.engine.rc.sbc

import com.civileg.app.domain.entities.CodeProvisions
import com.civileg.app.domain.entities.DesignCode
import com.civileg.core.engine.rc.aci.ACI318Engine

/**
 * محرك الحسابات الخرسانية لكود البناء السعودي SBC 304 (متوافق مع ACI 318M مع اشتراطات SBC الخاصة).
 * Pure Kotlin — Zero Android / Zero UI dependencies.
 *
 * المراجع المعتمدة:
 * - كود البناء السعودي العام SBC 301 (الأحمال والقوى)
 * - كود البناء السعودي الخرساني SBC 304-2018 (تصميم المنشآت الخرسانية)
 */
object SBC304Engine {

    /**
     * تراكيب الأحمال بكود البناء السعودي SBC 304-CR-2018 جدول 5.3.1:
     * U = 1.4 D (5.3.1a)
     * U = 1.4 D + 1.7 L + 0.5 (Lr or R) (5.3.1b) — لا Lr ولا R في هذه الدالة، فتصبح 1.4 D + 1.7 L
     * المعاملان المخفضان 1.2 D و 1.6 L هما ملاحظة [1] على (5.3.1b)، مسموحان فقط عند وجود مهندس فحص خاص معتمد من
     * الجهة المختصة، والتطبيق لا يسجل هذا الشرط ولا يسأل عنه، فلا يُستخدمان.
     *
     * هذا المحرك كان يبني max(1.4 D, 1.2 D + 1.6 L) ولم يُنتج 1.4 D + 1.7 L قط. لم يُحذف لأن واجهته عامة في وحدة
     * الحسابات التي تستهلكها منافذ أخرى، ولأن حذف دالة عامة تغيير أكبر من تصحيح معامل. المعاملات تُقرأ من
     * CodeProvisions، المصدر الوحيد لها.
     */
    fun factoredLoad(deadLoad: Double, liveLoad: Double): Double {
        val gravity = CodeProvisions.forCode(DesignCode.SBC)
        return gravity.loadFactorDead * deadLoad + gravity.loadFactorLive * liveLoad
    }

    /**
     * تصميم الكمرة للانحناء وفق كود البناء السعودي SBC 304:
     * يعتمد على مصفوفة ويتني والانفعال الانتقالي المتطابق مع ACI 318M مع اشتراطات الحد الأدنى.
     */
    fun designBeamFlexure(input: ACI318Engine.ACIBeamFlexureInput): ACI318Engine.ACIBeamFlexureResult {
        val result = ACI318Engine.designBeamFlexure(input)
        return result.copy(codeReference = "SBC 304-2018 Cl. 22.2")
    }

    /**
     * فحص قص الكمرات وفق كود البناء السعودي SBC 304 مع معامل حجم العنصر λs.
     */
    fun checkBeamShear(input: ACI318Engine.ACIBeamShearInput): ACI318Engine.ACIBeamShearResult {
        val result = ACI318Engine.checkBeamShear(input)
        return result.copy(codeReference = "SBC 304-2018 Cl. 22.5")
    }
}
