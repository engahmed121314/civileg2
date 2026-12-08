package com.civileg.app.domain.entities

/**
 * مجموعات التحميل حسب الكود المصري ECP 203-2025 البند 3-2-1-1، والكود الأمريكي ACI 318 البند 5.3،
 * والكود السعودي SBC 304-CR-18 جدول 5.3.1.
 *
 * الاتجاه الوحيد: من حملَي الخدمة المُدخلين (D.L. و L.L. في [ServiceLoads]) إلى الحمل التصميمي.
 *   حمل الخدمة = D.L. + L.L. مباشرة، والحمل التصميمي = [factored].
 * لا يُستعاد حمل خدمة بقسمة حمل تصميمي على معامل: P_service = P_factored / factor بناء من التطبيق لا من الكود،
 * وليس في ECP 203 ولا ECP 201 ولا SBC 304 بند يفعل ذلك.
 *
 * [getFactorForCode] معامل واحد لمجموع (D+L) يُضرب فيه المجموع، وهو متوسط دقيق فقط عندما D ≈ L.
 * الزوج الحقيقي لكل مجموعة في [getLoadFactors]، والمجموعة المطبَّقة من الحملين في [factored].
 */
enum class LoadCombination(val factor: Double, val description: String) {
    DEAD_ONLY(1.4, "Dead Load Only (1.4D / 1.2D)"),
    DEAD_LIVE(1.5, "Dead + Live Load (1.4D+1.6L / 1.2D+1.6L)"),
    DEAD_LIVE_WIND(1.5, "Dead + Live + Wind"),
    DEAD_LIVE_EARTHQUAKE(1.4, "Dead + Live + Earthquake"),
    DEAD_EARTHQUAKE(1.2, "Dead + Earthquake");

    /**
     * معامل واحد لمجموع حملَي الميتة والحية — للضرب فقط: الحمل التصميمي = المعامل × (D.L. + L.L.).
     * ليس معامل استعادة حمل خدمة: حمل الخدمة هو D.L. + L.L. من [ServiceLoads]، والحمل التصميمي من [factored].
     * القيمة متوسط دقيق فقط عندما D ≈ L (زائد عندما يغلب الميت، وناقص عندما يغلب الحي)؛ الزوج الحقيقي في [getLoadFactors].
     */
    fun getFactorForCode(code: DesignCode): Double = when(code) {
        DesignCode.ECP -> when(this) {
            // ECP 203-2025 البند 3-2-1-1: مع.[3-1] U=1.40D.L.+1.60L.L.، ومع.[3-2] U=1.50(D.L.+L.L.)
            // بشرط ألا يزيد الحمل الحي على 75% من الحمل الميت؛ ومع.[3-4] و[3-5] و[3-7] لبقية الحالات.
            DEAD_ONLY -> 1.4          // 1.4D
            DEAD_LIVE -> 1.5          // متوسط (1.4D+1.6L)/(D+L) ≈ 1.5 عندما D≈L — للضرب فقط؛ المجموعة الصحيحة في factored()
            DEAD_LIVE_WIND -> 1.12    // مع.[3-4]: U = 0.8(1.4D+1.6L+1.6W) = 1.12D+1.28L+1.28W
            DEAD_LIVE_EARTHQUAKE -> 1.12 // مع.[3-5]: U = 1.12D + αL + S (α=0.25 سكني / 0.50 عام / 1.00 خزانات)
            DEAD_EARTHQUAKE -> 0.9    // مع.[3-7]: 0.9D + 1.6E
        }
        DesignCode.ACI -> when(this) {
            // ACI 318 البند 5.3: 1.2D, 1.2D+1.6L, 1.2D+1.0L+1.0W, 0.9D+1.0W, 1.2D+1.0L+1.0E
            // (الرياح بمستوى القوة 1.0W منذ ACI 318-11؛ نفس صيغة SBC 304 جدول 5.3.1 ص 30)
            DEAD_ONLY -> 1.2
            DEAD_LIVE -> 1.4          // متوسط: (1.2D+1.6L) / (D+L) ≈ 1.4
            DEAD_LIVE_WIND -> 1.2     // 1.2D + 1.0L + 1.0W
            DEAD_LIVE_EARTHQUAKE -> 1.2 // 1.2D + 1.0L + 1.0E
            DEAD_EARTHQUAKE -> 0.9    // 0.9D + 1.0E
        }
        DesignCode.SBC -> when(this) {
            // SBC 304-CR-2018 جدول 5.3.1 (ص 30): الافتراضي 1.4D+1.7L؛ ولا يجوز 1.2D+1.6L
            // إلا مع مهندس فحص خاص معتمد (ملاحظة [1] من الجدول)
            DEAD_ONLY -> 1.4          // 1.4D (مجموعة (أ) من الجدول)
            DEAD_LIVE -> 1.55         // متوسط (1.4D+1.7L)/(D+L) ≈ 1.55 عندما D≈L
            DEAD_LIVE_WIND -> 1.2     // 1.2D + 1.0W + 1.0L + 0.5(Lr أو R)
            DEAD_LIVE_EARTHQUAKE -> 1.2 // 1.2D + 1.0E + 1.0L
            DEAD_EARTHQUAKE -> 0.9    // 0.9D + 1.0E
        }
    }

    /**
     * معاملات التحميل الكاملة (للتحقق من التصميم)
     * يُرجع زوج (γ_D, γ_L) للتحميل الأولي
     */
    fun getLoadFactors(code: DesignCode): Pair<Double, Double> = when(code) {
        DesignCode.ECP -> when(this) {
            // ECP 203-2025 الباب الثالث (ص 2-3 و 3-3)
            DEAD_ONLY -> 1.4 to 0.0
            DEAD_LIVE -> 1.4 to 1.6              // مع.[3-1]
            DEAD_LIVE_WIND -> 1.12 to 1.28       // مع.[3-4]: 0.8(1.4D+1.6L+1.6W)
            DEAD_LIVE_EARTHQUAKE -> 1.12 to 0.25 // مع.[3-5]: 1.12D+αL+S (α=0.25 سكني)
            DEAD_EARTHQUAKE -> 0.9 to 0.0        // مع.[3-7]: 0.9D+1.6E
        }
        DesignCode.ACI -> when(this) {
            // ACI 318 البند 5.3
            DEAD_ONLY -> 1.2 to 0.0
            DEAD_LIVE -> 1.2 to 1.6
            DEAD_LIVE_WIND -> 1.2 to 1.0         // 1.2D+1.0L+1.0W
            DEAD_LIVE_EARTHQUAKE -> 1.2 to 1.0
            DEAD_EARTHQUAKE -> 0.9 to 0.0
        }
        DesignCode.SBC -> when(this) {
            // SBC 304-CR-2018 جدول 5.3.1 (ص 30)
            DEAD_ONLY -> 1.4 to 0.0              // 1.4D
            DEAD_LIVE -> 1.4 to 1.7              // الافتراضي؛ 1.2D+1.6L بفحص خاص معتمد فقط
            DEAD_LIVE_WIND -> 1.2 to 1.0         // 1.2D+1.0W+1.0L+0.5(Lr أو R)
            DEAD_LIVE_EARTHQUAKE -> 1.2 to 1.0   // 1.2D+1.0E+1.0L
            DEAD_EARTHQUAKE -> 0.9 to 0.0        // 0.9D+1.0E
        }
    }

    /**
     * الحمل التصميمي المبني من حملَي الميتة والحية المُدخلين على الصفحة، حسب الكود والكود المختار.
     *
     * ECP 203-2025 البند 3-2-1-1: مع.[3-1] U = 1.40 D.L. + 1.60 L.L. هو المعادلة العامة. ومع.[3-2]
     * U = 1.50 (D.L. + L.L.) مسموح به فقط عندما لا يزيد الحمل الحي على 75% من الحمل الميت، وهو داخل هذا
     * المجال أكبر من مع.[3-1] بمقدار 0.1 (D.L. − L.L.)، فالمجموعة المطبَّقة هناك هي مع.[3-2]. فوق 75% لا
     * يُطبَّق إلا مع.[3-1]: عند D=10 و L=30 يعطي [3-1] 62 kN، و1.5×(D+L) يعطي 60 kN، أي نقص 3.2%.
     *
     * SBC 304-CR-18 جدول 5.3.1: 1.4D + 1.7L. الزوج المخفَّض 1.2D + 1.6L تسمح به ملاحظة [1] فقط مع مهندس
     * فحص خاص معتمد، فلا يُطبَّق إلا عندما [specialInspection] = true.
     *
     * ACI 318: 1.2D + 1.6L، وهو زوج المستودع؛ لا نسخة ACI محفوظة، فلا يُنسب إلى بند.
     *
     * بقية المجموعات (ميت فقط، رياح، زلزال) تُبنى من الزوج في [getLoadFactors] لكل كود.
     */
    fun factored(code: DesignCode, loads: ServiceLoads, specialInspection: Boolean = false): Double = when (this) {
        DEAD_LIVE -> when (code) {
            DesignCode.ECP -> {
                val eq31 = 1.40 * loads.dead + 1.60 * loads.live
                if (loads.liveOverDead <= ServiceLoads.ECP_EQ_3_2_LIVE_OVER_DEAD_MAX) {
                    maxOf(eq31, 1.50 * loads.total)
                } else {
                    eq31
                }
            }
            DesignCode.SBC ->
                if (specialInspection) 1.2 * loads.dead + 1.6 * loads.live
                else 1.4 * loads.dead + 1.7 * loads.live
            DesignCode.ACI -> 1.2 * loads.dead + 1.6 * loads.live
        }
        else -> {
            val (gammaDead, gammaLive) = getLoadFactors(code)
            gammaDead * loads.dead + gammaLive * loads.live
        }
    }

    companion object {
        fun getByCode(code: DesignCode): List<LoadCombination> = when(code) {
            DesignCode.ECP -> listOf(DEAD_ONLY, DEAD_LIVE, DEAD_LIVE_WIND, DEAD_LIVE_EARTHQUAKE)
            DesignCode.ACI -> listOf(DEAD_ONLY, DEAD_LIVE, DEAD_LIVE_WIND, DEAD_EARTHQUAKE)
            DesignCode.SBC -> listOf(DEAD_ONLY, DEAD_LIVE, DEAD_LIVE_EARTHQUAKE)
        }
    }
}
