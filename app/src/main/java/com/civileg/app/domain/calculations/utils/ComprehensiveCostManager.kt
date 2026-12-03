package com.civileg.app.domain.calculations.utils

import android.content.Context
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.pricing.PriceManager
import com.civileg.app.pricing.Currency

/**
 * Comprehensive Cost Management System - V2
 * يدير تكاليف جميع المواد (حديد، رمل، سن، إسمنت) لكافة العناصر الإنشائية
 * مع دعم التسعير المالي المتغير (Variable Pricing) عبر PriceManager و SettingsManager.
 *
 * الأسعار تُقرأ من مدخلات المستخدم فقط عبر PriceManager (SharedPreferences). لا يوجد
 * تحديث من الإنترنت ولا أسعار افتراضية: بند بلا سعر أدخله المستخدم يُطبع NOT PRICED
 * والإجمالي يُعلَّم كمجموع جزئي.
 */
object ComprehensiveCostManager {

    // ════════════════════════════════════════════════════════════════════════════
    // Models
    // ════════════════════════════════════════════════════════════════════════════

    /**
     * A rate the user entered, with the date of entry. Every printed rate carries this date.
     */
    data class UserRate(val price: Double, val enteredDate: String) {
        /** Same rate expressed per kg (the stored rate is per ton). */
        fun perKg() = UserRate(price / 1000.0, enteredDate)
    }

    /**
     * أسعار المواد المستخدمة في حسابات التكلفة. كل سعر هو [UserRate] أدخله المستخدم أو null.
     * No defaults: a null rate prices nothing, and the line reads NOT PRICED.
     */
    data class MaterialPrices(
        val steelPricePerTon: UserRate? = null,
        val concretePricePerM3: UserRate? = null,
        val sandPricePerM3: UserRate? = null,
        val gravelPricePerM3: UserRate? = null,
        val cementPricePerBag: UserRate? = null,
        val laborCostPerM3: UserRate? = null,
        val formworkPricePerM2: UserRate? = null,
        val excavationPerM3: UserRate? = null,
        val waterproofingPerM2: UserRate? = null,
        val projectLaborPerM2: UserRate? = null
    )

    // The one BOQ row type is the top-level BOQItem in this package (see BOQItem.kt).

    data class FullBOQReport(
        val items: List<BOQItem>,
        val totalCost: Double,
        val concreteM3: Double,
        val steelKg: Double,
        val cementBags: Int,
        val currency: String = "EGP",
        val exchangeRate: Double = 1.0,
        val elementType: String? = null,
        val elementName: String? = null,
        /** Cost lines that could not be priced (quantity not established, or no user-entered rate). Non-empty = totalCost is a PARTIAL known subtotal, not a project cost. */
        val missingCostItems: List<String> = emptyList()
    ) {
        val isCostComplete: Boolean get() = missingCostItems.isEmpty()
    }

    data class ElementBOQInput(
        val name: String,
        val elementType: String,
        val concreteVolumeM3: Double,
        val steelWeightKg: Double
    )

    // ════════════════════════════════════════════════════════════════════════════
    // Variable Pricing — بناء الأسعار ديناميكياً من PriceManager
    // ════════════════════════════════════════════════════════════════════════════

    private fun rateOf(p: com.civileg.app.pricing.MaterialPrice?): UserRate? =
        p?.takeIf { it.price > 0.0 }?.let {
            UserRate(it.price, java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date(it.lastUpdated)))
        }

    /**
     * يبني [MaterialPrices] من الأسعار التي أدخلها المستخدم فقط (SharedPreferences).
     * No catalog defaults and no internet: a material the user never priced comes back null,
     * and its lines read NOT PRICED with the total labelled a partial subtotal.
     */
    fun materialPricesFromContext(context: Context): MaterialPrices {
        val entered = PriceManager.getUserEnteredPrices(context)
        val cementPerTon = rateOf(entered["cement_ordinary"])
        return MaterialPrices(
            steelPricePerTon = rateOf(entered["steel_16"]),
            concretePricePerM3 = rateOf(entered["conc_c25"]),
            sandPricePerM3 = rateOf(entered["sand"]),
            gravelPricePerM3 = rateOf(entered["agg_20"]),
            // 50 kg bag = 0.05 ton; the bag rate keeps the ton rate's entry date.
            cementPricePerBag = cementPerTon?.let { UserRate(it.price * 0.05, it.enteredDate) },
            laborCostPerM3 = rateOf(entered["labor_concrete"]),
            formworkPricePerM2 = rateOf(entered["formwork_wood"]),
            excavationPerM3 = rateOf(entered["equipment_excavator"]),
            waterproofingPerM2 = null,
            projectLaborPerM2 = null
        )
    }

    private fun item(name: String, unit: String, qty: Double, rate: UserRate?): BOQItem =
        BOQItem(name = name, unit = unit, quantity = qty, unitPrice = rate?.price, priceDate = rate?.enteredDate ?: "")

    /**
     * Builds the report and records every unpriced line in missingCostItems, so totalCost is
     * labelled a partial known subtotal whenever any line reads NOT PRICED.
     */
    private fun report(
        items: List<BOQItem>, vol: Double, steelKg: Double, cementBags: Int,
        elementType: String, elementName: String?, extraMissing: List<String> = emptyList()
    ) = FullBOQReport(
        items, items.sumOf { it.total }, vol, steelKg, cementBags,
        elementType = elementType, elementName = elementName,
        missingCostItems = (extraMissing + items.filter { !it.priced }.map { "${it.name}: no user-entered rate" }).distinct()
    )

    /**
     * حساب تكاليف قاعدة منفردة (Isolated Footing).
     */
    fun calculateFootingBOQ(
        concreteVolumeM3: Double,
        steelWeightKg: Double,
        prices: MaterialPrices,
        elementName: String? = null
    ): FullBOQReport {
        val vol = concreteVolumeM3
        val steelKg = steelWeightKg
        val cementBags = (vol * 7.0).toInt()

        val items = mutableListOf<BOQItem>()
        items.add(item("Ready-mix Concrete (Footing)", "m3", vol, prices.concretePricePerM3))
        items.add(item("Reinforcement Steel", "kg", steelKg, prices.steelPricePerTon?.perKg()))
        items.add(item("Cement (Estimated)", "bags", cementBags.toDouble(), prices.cementPricePerBag))
        items.add(item("Sand", "m3", vol * 0.4, prices.sandPricePerM3))
        items.add(item("Gravel/Stone", "m3", vol * 0.8, prices.gravelPricePerM3))
        items.add(item("Wooden Formwork", "m2", vol * 5.0, prices.formworkPricePerM2))
        items.add(item("Excavation & Backfill", "m3", vol * 1.5, prices.excavationPerM3))
        items.add(item("Labor", "m3", vol, prices.laborCostPerM3))

        return report(items, vol, steelKg, cementBags, "FOOTING", elementName)
    }

    /**
     * حساب تكاليف عمود (Column).
     */
    fun calculateColumnBOQ(
        concreteVolumeM3: Double,
        steelWeightKg: Double,
        prices: MaterialPrices,
        elementName: String? = null
    ): FullBOQReport {
        val vol = concreteVolumeM3
        val steelKg = steelWeightKg
        val cementBags = (vol * 7.0).toInt()

        val items = mutableListOf<BOQItem>()
        items.add(item("Ready-mix Concrete (Column)", "m3", vol, prices.concretePricePerM3))
        items.add(item("Reinforcement Steel", "kg", steelKg, prices.steelPricePerTon?.perKg()))
        items.add(item("Cement (Estimated)", "bags", cementBags.toDouble(), prices.cementPricePerBag))
        items.add(item("Sand", "m3", vol * 0.4, prices.sandPricePerM3))
        items.add(item("Gravel/Stone", "m3", vol * 0.8, prices.gravelPricePerM3))
        items.add(item("Column Formwork", "m2", vol * 6.0, prices.formworkPricePerM2))
        items.add(item("Labor", "m3", vol, prices.laborCostPerM3))

        return report(items, vol, steelKg, cementBags, "COLUMN", elementName)
    }

    /**
     * حساب تكاليف كورة (Beam).
     */
    fun calculateBeamBOQ(
        concreteVolumeM3: Double,
        steelWeightKg: Double,
        prices: MaterialPrices,
        elementName: String? = null
    ): FullBOQReport {
        val vol = concreteVolumeM3
        val steelKg = steelWeightKg
        val cementBags = (vol * 7.0).toInt()

        val items = mutableListOf<BOQItem>()
        items.add(item("Ready-mix Concrete (Beam)", "m3", vol, prices.concretePricePerM3))
        items.add(item("Reinforcement Steel", "kg", steelKg, prices.steelPricePerTon?.perKg()))
        items.add(item("Cement (Estimated)", "bags", cementBags.toDouble(), prices.cementPricePerBag))
        items.add(item("Sand", "m3", vol * 0.4, prices.sandPricePerM3))
        items.add(item("Gravel/Stone", "m3", vol * 0.8, prices.gravelPricePerM3))
        items.add(item("Beam Formwork", "m2", vol * 5.0, prices.formworkPricePerM2))
        items.add(item("Labor", "m3", vol, prices.laborCostPerM3))

        return report(items, vol, steelKg, cementBags, "BEAM", elementName)
    }

    /**
     * حساب تكاليف بلاطة (Slab).
     */
    fun calculateSlabBOQ(
        concreteVolumeM3: Double,
        steelWeightKg: Double,
        prices: MaterialPrices,
        elementName: String? = null
    ): FullBOQReport {
        val vol = concreteVolumeM3
        val steelKg = steelWeightKg
        val cementBags = (vol * 7.0).toInt()

        val items = mutableListOf<BOQItem>()
        items.add(item("Ready-mix Concrete (Slab)", "m3", vol, prices.concretePricePerM3))
        items.add(item("Reinforcement Steel", "kg", steelKg, prices.steelPricePerTon?.perKg()))
        items.add(item("Cement (Estimated)", "bags", cementBags.toDouble(), prices.cementPricePerBag))
        items.add(item("Sand", "m3", vol * 0.4, prices.sandPricePerM3))
        items.add(item("Gravel/Stone", "m3", vol * 0.8, prices.gravelPricePerM3))
        items.add(item("Slab Formwork", "m2", vol * 6.0, prices.formworkPricePerM2))
        items.add(item("Labor", "m3", vol, prices.laborCostPerM3))

        return report(items, vol, steelKg, cementBags, "SLAB", elementName)
    }

    /**
     * حساب تكاليف درج (Staircase).
     */
    fun calculateStaircaseBOQ(
        concreteVolumeM3: Double,
        steelWeightKg: Double,
        prices: MaterialPrices,
        elementName: String? = null
    ): FullBOQReport {
        val vol = concreteVolumeM3
        val steelKg = steelWeightKg
        val cementBags = (vol * 7.0).toInt()

        val items = mutableListOf<BOQItem>()
        items.add(item("Ready-mix Concrete (Stair)", "m3", vol, prices.concretePricePerM3))
        items.add(item("Reinforcement Steel", "kg", steelKg, prices.steelPricePerTon?.perKg()))
        items.add(item("Cement (Estimated)", "bags", cementBags.toDouble(), prices.cementPricePerBag))
        items.add(item("Sand", "m3", vol * 0.4, prices.sandPricePerM3))
        items.add(item("Gravel/Stone", "m3", vol * 0.8, prices.gravelPricePerM3))
        items.add(item("Stair Formwork", "m2", vol * 5.0, prices.formworkPricePerM2))
        items.add(item("Labor", "m3", vol, prices.laborCostPerM3))

        return report(items, vol, steelKg, cementBags, "STAIR", elementName)
    }

    /**
     * حساب تكاليف حائط قص (Shear Wall).
     */
    fun calculateShearWallBOQ(
        concreteVolumeM3: Double,
        steelWeightKg: Double,
        prices: MaterialPrices,
        elementName: String? = null
    ): FullBOQReport {
        val vol = concreteVolumeM3
        val steelKg = steelWeightKg
        val cementBags = (vol * 7.0).toInt()

        val items = mutableListOf<BOQItem>()
        items.add(item("Ready-mix Concrete (Shear Wall)", "m3", vol, prices.concretePricePerM3))
        items.add(item("High Tensile Steel", "kg", steelKg, prices.steelPricePerTon?.perKg()))
        items.add(item("Cement (Estimated)", "bags", cementBags.toDouble(), prices.cementPricePerBag))
        items.add(item("Sand", "m3", vol * 0.4, prices.sandPricePerM3))
        items.add(item("Gravel/Stone", "m3", vol * 0.8, prices.gravelPricePerM3))
        items.add(item("Shear Wall Formwork (2 faces)", "m2", vol * 4.0, prices.formworkPricePerM2))
        items.add(item("Labor", "m3", vol, prices.laborCostPerM3))

        return report(items, vol, steelKg, cementBags, "SHEAR_WALL", elementName)
    }

    /**
     * حساب تكاليف أسس ركائز (Pile Foundation).
     */
    fun calculatePileFoundationBOQ(
        concreteVolumeM3: Double,
        steelWeightKg: Double,
        prices: MaterialPrices,
        elementName: String? = null
    ): FullBOQReport {
        val vol = concreteVolumeM3
        val steelKg = steelWeightKg
        val cementBags = (vol * 7.0).toInt()

        val items = mutableListOf<BOQItem>()
        items.add(item("Ready-mix Concrete (Pile)", "m3", vol, prices.concretePricePerM3))
        items.add(item("Reinforcement Steel", "kg", steelKg, prices.steelPricePerTon?.perKg()))
        items.add(item("Cement (Estimated)", "bags", cementBags.toDouble(), prices.cementPricePerBag))
        items.add(item("Sand", "m3", vol * 0.4, prices.sandPricePerM3))
        items.add(item("Gravel/Stone", "m3", vol * 0.8, prices.gravelPricePerM3))
        items.add(item("Pile Boring/Excavation", "m3", vol * 1.2, prices.excavationPerM3))
        items.add(item("Pile Formwork", "m2", vol * 4.0, prices.formworkPricePerM2))
        items.add(item("Labor", "m3", vol, prices.laborCostPerM3))

        return report(items, vol, steelKg, cementBags, "PILE", elementName)
    }

    /**
     * حساب تكاليف بلاطة مسطحة (Flat Slab).
     */
    fun calculateFlatSlabBOQ(
        concreteVolumeM3: Double,
        steelWeightKg: Double,
        prices: MaterialPrices,
        elementName: String? = null
    ): FullBOQReport {
        val vol = concreteVolumeM3
        // Steel is not priced: the flat-slab bar schedule is incomplete, so the supplied weight (engine upper bound) is not used.
        // It is not a free item either: it is listed in missingCostItems and the report is marked incomplete.
        val steelKg = 0.0
        val cementBags = (vol * 7.0).toInt()

        val items = mutableListOf<BOQItem>()
        items.add(item("Ready-mix Concrete (Flat Slab)", "m3", vol, prices.concretePricePerM3))
        items.add(item("Cement (Estimated)", "bags", cementBags.toDouble(), prices.cementPricePerBag))
        items.add(item("Sand", "m3", vol * 0.4, prices.sandPricePerM3))
        items.add(item("Gravel/Stone", "m3", vol * 0.8, prices.gravelPricePerM3))
        items.add(item("Flat Slab Formwork", "m2", vol * 6.0, prices.formworkPricePerM2))
        items.add(item("Labor", "m3", vol, prices.laborCostPerM3))

        return report(items, vol, steelKg, cementBags, "FLAT_SLAB", elementName,
            extraMissing = listOf("Reinforcement steel" + (elementName?.let { " ($it)" } ?: "") + ": flat-slab bar schedule incomplete"))
    }

    /**
     * حساب تكاليف الخزانات (خزانات علوية، أرضية، تحت أرضية)
     */
    fun calculateTankBOQ(
        result: CalculatorEngine.TankResult,
        prices: MaterialPrices
    ): FullBOQReport {
        val vol = result.concreteVolume
        val steelKg = result.steelWeight

        val items = mutableListOf<BOQItem>()
        items.add(item("Ready-mix Concrete (${result.code.displayName})", "m3", vol, prices.concretePricePerM3))
        items.add(item("Reinforcement Steel", "kg", steelKg, prices.steelPricePerTon?.perKg()))

        // Detailed breakdown
        val cementBags = (vol * 7.0).toInt() // 7 bags per m3 for tanks
        items.add(item("Cement (Estimated)", "bags", cementBags.toDouble(), prices.cementPricePerBag))
        items.add(item("Sand", "m3", vol * 0.4, prices.sandPricePerM3))
        items.add(item("Gravel/Stone", "m3", vol * 0.8, prices.gravelPricePerM3))
        items.add(item("Waterproofing/Insulation", "m2", vol * 5.0, prices.waterproofingPerM2)) // Approx 5m2 per m3 of structure
        items.add(item("Labor & Formwork", "m3", vol, prices.laborCostPerM3))

        return report(items, vol, steelKg, cementBags, "TANK", "Tank")
    }

    /**
     * حساب تكاليف حوائط السند (Retaining Wall)
     */
    fun calculateRetainingWallBOQ(
        result: CalculatorEngine.RetainingWallResult,
        prices: MaterialPrices
    ): FullBOQReport {
        val vol = result.concreteVolume
        val steelKg = result.steelWeight

        val items = mutableListOf<BOQItem>()
        items.add(item("Concrete", "m3", vol, prices.concretePricePerM3))
        items.add(item("High Tensile Steel", "kg", steelKg, prices.steelPricePerTon?.perKg()))
        items.add(item("Excavation/Backfill", "m3", vol * 2.0, prices.excavationPerM3))
        items.add(item("Labor", "m3", vol, prices.laborCostPerM3))

        return report(items, vol, steelKg, (vol * 7).toInt(), "RETAINING_WALL", "Retaining Wall")
    }

    /**
     * حساب تقديري لكامل المشروع بناء على مساحته ونسبة البناء وعدد الطوابق
     * (نفس المنطق السابق، مع إمكانية تمرير أسعار متغيرة).
     */
    fun estimateProjectTotal(
        projectType: Any?,
        landArea: Double,
        buildingRatio: Double,
        floors: Int,
        prices: MaterialPrices
    ): FullBOQReport {
        val builtArea = landArea * (buildingRatio / 100.0) * floors

        // Ratios (approx)
        val concreteRatio = 0.45 // Default Residential
        val steelRatio = 110.0 // kg/m3 concrete

        val totalVol = builtArea * concreteRatio
        val totalSteel = totalVol * steelRatio
        val totalCement = (totalVol * 7).toInt()

        val items = listOf(
            item("Total Concrete Structural Work", "m3", totalVol, prices.concretePricePerM3),
            item("Total Reinforcement Steel", "kg", totalSteel, prices.steelPricePerTon?.perKg()),
            item("Project Labor Estimation", "m2", builtArea, prices.projectLaborPerM2)
        )

        return report(items, totalVol, totalSteel, totalCement, "PROJECT", "Project Estimate")
    }

    /**
     * حساب تكلفة مشروع كامل من قائمة العناصر الإنشائية، مع تجميع التكاليف حسب النوع.
     */
    fun calculateProjectBOQ(
        elements: List<ElementBOQInput>,
        prices: MaterialPrices
    ): FullBOQReport {
        var totalConcrete = 0.0
        var totalSteel = 0.0
        var totalCement = 0
        val allItems = mutableListOf<BOQItem>()
        val missing = mutableListOf<String>()

        elements.forEach { element ->
            val report = when (element.elementType.uppercase()) {
                "FOOTING" -> calculateFootingBOQ(element.concreteVolumeM3, element.steelWeightKg, prices, element.name)
                "COLUMN" -> calculateColumnBOQ(element.concreteVolumeM3, element.steelWeightKg, prices, element.name)
                "BEAM" -> calculateBeamBOQ(element.concreteVolumeM3, element.steelWeightKg, prices, element.name)
                "SLAB" -> calculateSlabBOQ(element.concreteVolumeM3, element.steelWeightKg, prices, element.name)
                "STAIR", "STAIRCASE" -> calculateStaircaseBOQ(element.concreteVolumeM3, element.steelWeightKg, prices, element.name)
                "SHEAR_WALL" -> calculateShearWallBOQ(element.concreteVolumeM3, element.steelWeightKg, prices, element.name)
                "PILE", "PILE_FOUNDATION" -> calculatePileFoundationBOQ(element.concreteVolumeM3, element.steelWeightKg, prices, element.name)
                "FLAT_SLAB" -> calculateFlatSlabBOQ(element.concreteVolumeM3, element.steelWeightKg, prices, element.name)
                "TANK" -> {
                    // خزانات لا تدخل عبر هذا المسار عادة، لكن نتعامل معها كخرسانة عادية
                    calculateFootingBOQ(element.concreteVolumeM3, element.steelWeightKg, prices, element.name)
                }
                "RETAINING_WALL" -> {
                    // Retaining walls share the same concrete/steel BOQ as a footing
                    calculateFootingBOQ(element.concreteVolumeM3, element.steelWeightKg, prices, element.name)
                }
                else -> calculateFootingBOQ(element.concreteVolumeM3, element.steelWeightKg, prices, element.name)
            }

            allItems.addAll(report.items)
            missing.addAll(report.missingCostItems)
            totalConcrete += report.concreteM3
            totalSteel += report.steelKg
            totalCement += report.cementBags
        }

        return report(
            items = allItems, vol = totalConcrete, steelKg = totalSteel, cementBags = totalCement,
            elementType = "PROJECT", elementName = "Project Summary", extraMissing = missing
        )
    }

    /**
     * تحويل تقرير التكلفة إلى عملة أخرى باستخدام سعر الصرف المحدد.
     * إذا كانت [targetCurrency] مساوية للعملة الحالية يُعاد التقرير بدون تغيير.
     */
    fun convertReport(
        report: FullBOQReport,
        targetCurrency: Currency,
        rate: Double
    ): FullBOQReport {
        if (report.currency.equals(targetCurrency.name, ignoreCase = true)) {
            return report
        }
        // total recomputes from quantity x unitPrice; unpriced lines stay unpriced.
        val convertedItems = report.items.map { item ->
            item.copy(unitPrice = item.unitPrice?.let { it * rate })
        }
        return report.copy(
            items = convertedItems,
            totalCost = report.totalCost * rate,
            currency = targetCurrency.name,
            exchangeRate = rate
        )
    }


    // ════════════════════════════════════════════════════════════════════════════
    // Extended Models — تكاليف غير إنشائية وتقارير مقارنية
    // ════════════════════════════════════════════════════════════════════════════

    /**
     * فئة التكاليف غير الإنشائية (نقل، معدات، تراخيص، استشارات، إلخ).
     */
    data class NonStructuralCostItem(
        val category: String,           // "نقل", "معدات", "تراخيص", "استشارات", "تأمين"
        val itemName: String,
        val quantity: Double,
        val unit: String,
        val unitPrice: Double,
        val total: Double = quantity * unitPrice
    )

    /**
     * تقرير التكلفة الشامل للمشروع بما في ذلك التكاليف غير الإنشائية.
     */
    data class ComprehensiveProjectCost(
        val structuralCost: FullBOQReport,
        val nonStructuralItems: List<NonStructuralCostItem>,
        val totalNonStructural: Double,
        val grandTotal: Double,
        val currency: String,
        val exchangeRate: Double,
        val projectName: String?,
        val projectLocation: String?,
        val designCode: String?,
        val preparedBy: String?,
        val date: Long = System.currentTimeMillis()
    ) {
        /** false = grandTotal is a partial known subtotal (some structural cost lines are missing). */
        val isCostComplete: Boolean get() = structuralCost.isCostComplete
    }

    /**
     * مدخل للتكلفة غير الإنشائية.
     */
    data class NonStructuralInput(
        val category: String,
        val itemName: String,
        val quantity: Double,
        val unit: String,
        val unitPrice: Double
    )

    /**
     * تقرير مقارني بين تصميمين أو خيارين مختلفين.
     */
    data class ComparativeCostReport(
        val optionA: FullBOQReport,
        val optionB: FullBOQReport,
        val difference: Double,           // B - A
        val differencePercent: Double,    // % differenza
        val cheaperOption: String,        // "A" أو "B" أو "EQUAL"
        val currency: String
    ) {
        /** false = at least one option has unpriced lines, so difference and cheaperOption are not a valid comparison. */
        val isComparable: Boolean get() = optionA.isCostComplete && optionB.isCostComplete
    }

    /**
     * تكلفة الصيانة السنوية المقدرة للعنصر الإنشائي.
     */
    data class MaintenanceCost(
        val elementType: String,
        val annualInspectionCost: Double,
        val annualRepairCost: Double,
        val totalAnnualMaintenance: Double,
        val tenYearMaintenance: Double,
        val currency: String
    )

    // ════════════════════════════════════════════════════════════════════════════
    // Non-Structural Cost Calculations
    // ════════════════════════════════════════════════════════════════════════════

    /**
     * حساب التكاليف غير الإنشائية من قائمة المدخلات.
     */
    fun calculateNonStructuralCosts(
        items: List<NonStructuralInput>,
        currency: String = "EGP"
    ): List<NonStructuralCostItem> {
        return items.map { input ->
            NonStructuralCostItem(
                category = input.category,
                itemName = input.itemName,
                quantity = input.quantity,
                unit = input.unit,
                unitPrice = input.unitPrice,
                total = input.quantity * input.unitPrice
            )
        }
    }

    /**
     * بناء تقرير تكلفة شامل للمشروع incluant التكاليف الإنشائية وغير الإنشائية.
     */
    fun calculateComprehensiveProjectCost(
        structuralReport: FullBOQReport,
        nonStructuralItems: List<NonStructuralCostItem>,
        projectName: String? = null,
        projectLocation: String? = null,
        designCode: String? = null,
        preparedBy: String? = null
    ): ComprehensiveProjectCost {
        val totalNonStructural = nonStructuralItems.sumOf { it.total }
        val grandTotal = structuralReport.totalCost + totalNonStructural

        return ComprehensiveProjectCost(
            structuralCost = structuralReport,
            nonStructuralItems = nonStructuralItems,
            totalNonStructural = totalNonStructural,
            grandTotal = grandTotal,
            currency = structuralReport.currency,
            exchangeRate = structuralReport.exchangeRate,
            projectName = projectName,
            projectLocation = projectLocation,
            designCode = designCode,
            preparedBy = preparedBy
        )
    }

    // ════════════════════════════════════════════════════════════════════════════
    // Comparative Cost Reports — تقارير مقارنية بين خيارات التصميم
    // ════════════════════════════════════════════════════════════════════════════

    /**
     * مقارنة بين تقريرين تكلفيين (خيار A وخيار B) وإرجاع تقرير مقارني.
     */
    fun compareCosts(
        optionA: FullBOQReport,
        optionB: FullBOQReport
    ): ComparativeCostReport {
        val difference = optionB.totalCost - optionA.totalCost
        val differencePercent = if (optionA.totalCost > 0) {
            (difference / optionA.totalCost) * 100.0
        } else 0.0

        val cheaperOption = when {
            difference > 0 -> "A" // A أرخص
            difference < 0 -> "B" // B أرخص
            else -> "EQUAL"
        }

        return ComparativeCostReport(
            optionA = optionA,
            optionB = optionB,
            difference = difference,
            differencePercent = differencePercent,
            cheaperOption = cheaperOption,
            currency = optionA.currency
        )
    }

    // ════════════════════════════════════════════════════════════════════════════
    // Maintenance Cost Estimation — تقدير تكاليف الصيانة السنوية
    // ════════════════════════════════════════════════════════════════════════════

    /**
     * تقدير تكلفة الصيانة السنوية لعنصر إنشائي بناءً على نوعه وحجم الخرسانة.
     * الافتراضات: الصيانة السنوية ≈ 0.5% من تكلفة الإنشاء للعناصر الخرسانية العادية،
     * و 1.0% للعناصر المعرضة للعوامل الجوية (حوائط، خزانات).
     */
    fun estimateMaintenanceCost(
        elementType: String,
        concreteVolumeM3: Double,
        concretePricePerM3: Double,
        exposureFactor: Double = 1.0, // 1.0 عادي، 1.5 معرض للرطوبة، 2.0 ملحوي
        currency: String = "EGP"
    ): MaintenanceCost {
        val constructionCost = concreteVolumeM3 * concretePricePerM3
        val annualInspection = constructionCost * 0.005 * exposureFactor // 0.5% للفحص السنوي
        val annualRepair = constructionCost * 0.01 * exposureFactor // 1.0% للإصلاح السنوي
        val totalAnnual = annualInspection + annualRepair
        val tenYear = totalAnnual * 10.0

        return MaintenanceCost(
            elementType = elementType,
            annualInspectionCost = annualInspection,
            annualRepairCost = annualRepair,
            totalAnnualMaintenance = totalAnnual,
            tenYearMaintenance = tenYear,
            currency = currency
        )
    }

    // ════════════════════════════════════════════════════════════════════════════
    // Price Sensitivity Analysis — تحليل حساسية الأسعار
    // ════════════════════════════════════════════════════════════════════════════

    /**
     * تحليل تأثير تغيير أسعار المواد على تكلفة المشروع الإجمالية.
     * يعيد قائمة بالتأثير النسبي لكل مادة رئيسية.
     */
    data class PriceSensitivityItem(
        val material: String,
        val basePrice: Double,
        val priceChangePercent: Double,
        val costImpactPercent: Double,
        val newTotalCost: Double
    )

    fun analyzePriceSensitivity(
        report: FullBOQReport,
        steelPriceChangePercent: Double = 0.0,
        concretePriceChangePercent: Double = 0.0,
        laborPriceChangePercent: Double = 0.0
    ): List<PriceSensitivityItem> {
        // Sensitivity of a partial subtotal would present percentages of an incomplete total as if they were project-level.
        if (!report.isCostComplete) return emptyList()
        val results = mutableListOf<PriceSensitivityItem>()

        // حساب التكلفة الأساسية للمواد الرئيسية من التقرير
        val baseSteelCost = report.items.filter { it.name.contains("Steel", ignoreCase = true) }.sumOf { it.total }
        val baseConcreteCost = report.items.filter { it.name.contains("Concrete", ignoreCase = true) }.sumOf { it.total }
        val baseLaborCost = report.items.filter { it.name.contains("Labor", ignoreCase = true) }.sumOf { it.total }

        val impacts = listOf(
            Triple("حديد (Steel)", baseSteelCost, steelPriceChangePercent),
            Triple("خرسانة (Concrete)", baseConcreteCost, concretePriceChangePercent),
            Triple("أعمال (Labor)", baseLaborCost, laborPriceChangePercent)
        )

        impacts.forEach { (material, baseCost, changePercent) ->
            if (baseCost > 0) {
                val costImpact = (changePercent / 100.0) * baseCost
                val costImpactPercent = (costImpact / report.totalCost) * 100.0
                val newTotal = report.totalCost + costImpact
                results.add(PriceSensitivityItem(
                    material = material,
                    basePrice = baseCost,
                    priceChangePercent = changePercent,
                    costImpactPercent = costImpactPercent,
                    newTotalCost = newTotal
                ))
            }
        }

        return results.sortedByDescending { it.costImpactPercent }
    }
}
