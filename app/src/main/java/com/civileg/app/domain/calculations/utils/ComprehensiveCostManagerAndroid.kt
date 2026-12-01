package com.civileg.app.domain.calculations.utils

import android.content.Context
import com.civileg.app.pricing.PriceManager

/**
 * App-layer bridge: reads the user's saved prices from [PriceManager] (Android SharedPreferences).
 * Kept out of the pure :core:calculations module; callers keep using
 * `ComprehensiveCostManager.materialPricesFromContext(context)` unchanged.
 */
fun ComprehensiveCostManager.materialPricesFromContext(context: Context): ComprehensiveCostManager.MaterialPrices {
    val pm = PriceManager

    // سعر الحديد للطن (EGP/ton) — المعرّف steel_16 كمرجع قياسي
    val steelPricePerTon = pm.getMaterialPrice(context, "steel_16")?.price ?: 28000.0

    // سعر الخرسانة للمتر المكعب (EGP/m3) — C25 كافتراضي
    val concretePricePerM3 = pm.getMaterialPrice(context, "conc_c25")?.price ?: 1200.0

    // سعر الرمل للمتر المكعب (EGP/m3)
    val sandPricePerM3 = pm.getMaterialPrice(context, "sand")?.price ?: 250.0

    // سعر السن/الزلط للمتر المكعب (EGP/m3)
    val gravelPricePerM3 = pm.getMaterialPrice(context, "agg_20")?.price ?: 350.0

    // سعر الأسمنت للطن → تحويل إلى كيس 50 كجم
    val cementPricePerTon = pm.getMaterialPrice(context, "cement_ordinary")?.price ?: 2200.0
    val cementPricePerBag = cementPricePerTon * 0.05 // 50 kg = 0.05 ton

    // سعر الشدات الخشبية للمتر المربع (EGP/m2)
    val formworkPricePerM2 = pm.getMaterialPrice(context, "formwork_wood")?.price ?: 280.0

    // تكلفة العمل للمتر المكعب (EGP/m3) — fallback إذا لم يوجد سعر عمل منفصل
    val laborCostPerM3 = pm.getMaterialPrice(context, "labor_concrete")?.price ?: 300.0

    return ComprehensiveCostManager.MaterialPrices(
        steelPricePerTon = steelPricePerTon,
        concretePricePerM3 = concretePricePerM3,
        sandPricePerM3 = sandPricePerM3,
        gravelPricePerM3 = gravelPricePerM3,
        cementPricePerBag = cementPricePerBag,
        laborCostPerM3 = laborCostPerM3,
        formworkPricePerM2 = formworkPricePerM2
    )
}
