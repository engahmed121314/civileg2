package com.civileg.app.domain.entities

/**
 * مجموعات التحميل حسب الكود المصري ECP 203-2025 الباب الثالث (معادلات [3-1] إلى [3-12]، ص 2-3 و 3-3)
 * والكود الأمريكي ACI 318 البند 5.3 والكود السعودي SBC 304-CR-2018 جدول 5.3.1 (ص 30)
 *
 * معاملات التحويل (factor) تُستخدم لتحويل الحمل التصميمي (Factored) إلى حمل الخدمة (Service):
 *   P_service = P_factored / factor
 *
 * The factor is an average, and an average is not a combination: it is the number this app divides a
 * factored load by to recover a service load, and it is exact only where the dead-to-live ratio is the
 * one the average was taken at. Design pages apply the code's own pair through appliedLoadFactors below.
 */
enum class LoadCombination(val factor: Double, val description: String) {
    DEAD_ONLY(1.4, "Dead Load Only (1.4D / 1.2D)"),
    DEAD_LIVE(1.5, "Dead + Live Load"),
    DEAD_LIVE_WIND(1.5, "Dead + Live + Wind"),
    DEAD_LIVE_EARTHQUAKE(1.4, "Dead + Live + Earthquake"),
    DEAD_EARTHQUAKE(1.2, "Dead + Earthquake");

    /**
     * معامل التحويل حسب الكود - يُستخدم لتحويل الحمل التصميمي إلى حمل الخدمة
     * P_service = P_factored / getFactorForCode(code)
     */
    fun getFactorForCode(code: DesignCode): Double = when(code) {
        DesignCode.ECP -> when(this) {
            // ECP 203-2025 الباب الثالث: مع.[3-1] U=1.4D+1.6L، مع.[3-4] U=0.8(1.4D+1.6L+1.6W)،
            // مع.[3-5] U=1.12D+αL+S، مع.[3-7] U=0.9D+1.6E (ص 2-3 و 3-3)
            DEAD_ONLY -> 1.4          // 1.4D
            DEAD_LIVE -> 1.5          // متوسط: (1.4D+1.6L) / (D+L) ≈ 1.5 عندما D≈L (مع. 3-1)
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
     * معاملا الميت والحي التي تطبقها الصفحة على الحملين المدخلين.
     *
     * DEAD_LIVE takes the code's own pair: ECP 203-2025 Eq[3-1] (printed 3-2), SBC 304-CR-2018 Table
     * 5.3.1(b), and ACI 318 §5.3 (that one rests on the repo comment, not on a page we hold). Every other
     * combination keeps the averaged factor this app has always applied: none of those pages takes a wind
     * or seismic load to form the real expression with, and DEAD_ONLY must not silently drop a live load
     * the reader typed. The averaged factor and this pair both stay until each of those is reviewed.
     */
    fun appliedLoadFactors(code: DesignCode): Pair<Double, Double> =
        if (this == DEAD_LIVE) getLoadFactors(code)
        else getFactorForCode(code).let { it to it }

    companion object {
        fun getByCode(code: DesignCode): List<LoadCombination> = when(code) {
            DesignCode.ECP -> listOf(DEAD_ONLY, DEAD_LIVE, DEAD_LIVE_WIND, DEAD_LIVE_EARTHQUAKE)
            DesignCode.ACI -> listOf(DEAD_ONLY, DEAD_LIVE, DEAD_LIVE_WIND, DEAD_EARTHQUAKE)
            DesignCode.SBC -> listOf(DEAD_ONLY, DEAD_LIVE, DEAD_LIVE_EARTHQUAKE)
        }
    }
}
