package com.civileg.app.pricing

import android.content.Context
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Stored material prices: one entry that cannot be read must not cost the user the others.
 *
 * Fixtures. A missing key and a wrong type are the realistic ones (a partly written prefs file, or a schema that
 * moved). The category text "LEGACY_CAT" is synthetic: no shipped build is known to have written a category this
 * enum lacks.
 */
@RunWith(RobolectricTestRunner::class) // org.json and SharedPreferences are stubs on the plain JVM classpath
@Config(sdk = [34])
class PriceManagerStoredPricesTest {
    private lateinit var context: Context

    @Before fun setUp() {
        context = RuntimeEnvironment.getApplication()
        context.getSharedPreferences("price_prefs", Context.MODE_PRIVATE).edit().clear().commit()
    }

    private fun entry(price: Double, category: String? = "CONCRETE", priceAsText: Boolean = false) =
        JSONObject().apply {
            put("name", "n"); put("nameAr", "ع"); put("unit", "m3"); put("unitAr", "م3")
            if (priceAsText) put("price", "not a number") else put("price", price)
            if (category != null) put("category", category)
            put("lastUpdated", 1L)
        }

    private fun store(blob: JSONObject) {
        context.getSharedPreferences("price_prefs", Context.MODE_PRIVATE).edit()
            .putString("material_prices", blob.toString()).commit()
    }

    private fun stored(): JSONObject =
        JSONObject(context.getSharedPreferences("price_prefs", Context.MODE_PRIVATE).getString("material_prices", "{}")!!)

    @Test fun anUnknownCategoryKeepsThePriceAndReadsAsOther() {
        store(JSONObject().put("conc_c25", entry(1111.0, category = "LEGACY_CAT")).put("steel_16", entry(2222.0)))
        val all = PriceManager.getAllPrices(context)
        assertEquals(1111.0, all.getValue("conc_c25").price, 0.0)
        assertEquals(MaterialCategory.OTHER, all.getValue("conc_c25").category)
        assertEquals(2222.0, all.getValue("steel_16").price, 0.0)
    }

    @Test fun anUnknownCategoryIsWrittenBackVerbatimEvenWhenThatPriceIsEdited() {
        store(JSONObject().put("conc_c25", entry(1111.0, category = "LEGACY_CAT")).put("steel_16", entry(2222.0)))
        PriceManager.updatePrice(context, "steel_16", 2300.0)
        assertEquals("LEGACY_CAT", stored().getJSONObject("conc_c25").getString("category"))
        PriceManager.updatePrice(context, "conc_c25", 1200.0)
        assertEquals("LEGACY_CAT", stored().getJSONObject("conc_c25").getString("category"))
        assertEquals(1200.0, stored().getJSONObject("conc_c25").getDouble("price"), 0.0)
    }

    @Test fun theUnreadableBlobKeyIsOverwrittenNotAppended() {
        val prefs = context.getSharedPreferences("price_prefs", Context.MODE_PRIVATE)
        prefs.edit().putString("material_prices", "{first bad").commit()
        PriceManager.updatePrice(context, "steel_16", 31000.0)
        prefs.edit().putString("material_prices", "{second bad").commit()
        PriceManager.updatePrice(context, "steel_16", 31001.0)
        assertEquals("{second bad", prefs.getString("material_prices_unreadable", null))
    }

    @Test fun aMissingCategoryStaysMissingAfterASaveThatDoesNotTouchIt() {
        store(JSONObject().put("conc_c25", entry(1111.0, category = null)).put("steel_16", entry(2222.0)))
        PriceManager.updatePrice(context, "steel_16", 2300.0)
        val conc = stored().getJSONObject("conc_c25")
        assertFalse(conc.has("category"))
        assertEquals(1111.0, conc.getDouble("price"), 0.0)
    }

    @Test fun aMissingCategoryKeepsThePriceToo() {
        store(JSONObject().put("conc_c25", entry(1111.0, category = null)))
        assertEquals(1111.0, PriceManager.getAllPrices(context).getValue("conc_c25").price, 0.0)
    }

    @Test fun oneEntryWithAWrongTypeDoesNotCostTheOthers() {
        store(JSONObject().put("conc_c25", entry(1.0, priceAsText = true)).put("steel_16", entry(2222.0)))
        val all = PriceManager.getAllPrices(context)
        assertEquals(2222.0, all.getValue("steel_16").price, 0.0)
        // The unreadable one reads as its default (1400.0 in defaultPrices).
        assertEquals(1400.0, all.getValue("conc_c25").price, 0.0)
    }

    @Test fun savingAnotherPriceKeepsAnUnreadableEntryAsStoredAndTheOthers() {
        val bad = entry(1.0, priceAsText = true)
        store(JSONObject().put("conc_c25", bad).put("steel_16", entry(2222.0)).put("from_a_newer_version", entry(5.0)))
        PriceManager.updatePrice(context, "cement_ordinary", 9999.0)
        val after = stored()
        assertEquals(bad.toString(), after.getJSONObject("conc_c25").toString())
        assertEquals(2222.0, after.getJSONObject("steel_16").getDouble("price"), 0.0)
        assertTrue(after.has("from_a_newer_version"))
        assertEquals(9999.0, after.getJSONObject("cement_ordinary").getDouble("price"), 0.0)
    }

    @Test fun replacingTheUnreadableEntryItselfIsAllowed() {
        store(JSONObject().put("conc_c25", entry(1.0, priceAsText = true)))
        PriceManager.updatePrice(context, "conc_c25", 1500.0)
        assertEquals(1500.0, stored().getJSONObject("conc_c25").getDouble("price"), 0.0)
    }

    @Test fun anUnparseableBlobIsMovedAsideBeforeItIsReplaced() {
        val prefs = context.getSharedPreferences("price_prefs", Context.MODE_PRIVATE)
        prefs.edit().putString("material_prices", "{not json").commit()
        PriceManager.updatePrice(context, "steel_16", 31000.0)
        assertEquals("{not json", prefs.getString("material_prices_unreadable", null))
        assertFalse(prefs.getString("material_prices", "")!!.startsWith("{not"))
    }
}
