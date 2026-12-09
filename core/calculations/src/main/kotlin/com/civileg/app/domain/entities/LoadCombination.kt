package com.civileg.app.domain.entities

/**
 * مجموعات التحميل حسب الكود المصري ECP 203-2025 الباب الثالث (معادلات [3-1] إلى [3-12]، ص 2-3 و 3-3)
 * والكود الأمريكي ACI 318 البند 5.3 والكود السعودي SBC 304-CR-2018 جدول 5.3.1 (ص 30)
 *
 * The factors of each combination, per code, are in [getLoadFactors] and nowhere else. There is deliberately no
 * single factor per combination: one averaged over dead and live is exact only where dead equals live, and it
 * under-factors the live side on every member where live is the heavier of the two. A page that has the entered pair
 * forms the load from the pair, as GoverningGravityLoad does.
 */
enum class LoadCombination(val description: String) {
    DEAD_ONLY("Dead Load Only (1.4D)"),
    DEAD_LIVE("Dead + Live Load (1.4D+1.6L / 1.2D+1.6L)"),
    DEAD_LIVE_WIND("Dead + Live + Wind"),
    DEAD_LIVE_EARTHQUAKE("Dead + Live + Earthquake"),
    DEAD_EARTHQUAKE("Dead + Earthquake");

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
            DEAD_ONLY -> 1.4 to 0.0              // ACI 318-19 5.3.1 case (1): U = 1.4D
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

    companion object {
        fun getByCode(code: DesignCode): List<LoadCombination> = when(code) {
            DesignCode.ECP -> listOf(DEAD_ONLY, DEAD_LIVE, DEAD_LIVE_WIND, DEAD_LIVE_EARTHQUAKE)
            DesignCode.ACI -> listOf(DEAD_ONLY, DEAD_LIVE, DEAD_LIVE_WIND, DEAD_EARTHQUAKE)
            DesignCode.SBC -> listOf(DEAD_ONLY, DEAD_LIVE, DEAD_LIVE_EARTHQUAKE)
        }
    }
}
