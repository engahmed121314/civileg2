// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.db

import com.google.gson.JsonParser

/** Unit prices the user typed into a design page: concrete per m3 and steel per kg. */
data class UserUnitPrices(val concretePerM3: Double, val steelPerKg: Double)

/** Reads user-entered unit prices from a saved design's input JSON. Null when the design was not priced by the user. */
fun userUnitPricesFrom(inputData: String): UserUnitPrices? = try {
    val o = JsonParser.parseString(inputData).asJsonObject
    val c = o.get("unitPriceConcrete")?.takeIf { !it.isJsonNull }?.asDouble
    val s = o.get("unitPriceSteel")?.takeIf { !it.isJsonNull }?.asDouble
    if (c != null && s != null && c > 0.0 && s > 0.0) UserUnitPrices(c, s) else null
} catch (e: Exception) { null }

fun Design.userUnitPrices(): UserUnitPrices? = userUnitPricesFrom(inputData)

/** A saved design is priced only when the user entered the unit prices. No cost is ever derived from built-in rates. */
fun Design.isPriced(): Boolean = userUnitPrices() != null

/** The cost to show or add up: the stored cost for a user-priced design, otherwise 0 (not priced). */
fun Design.pricedCost(): Double = if (isPriced()) totalCost else 0.0
