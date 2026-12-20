package com.civileg.app.domain.calculations.ecp

/**
 * ECP 201-2012 Table 7-1, "سرعة الرياح الأساسية V" (basic wind speed V), printed 86, read off the scan at native
 * resolution. Five rows, twenty-one named locations, values in metres per second as the table prints them.
 *
 * The table's own rule for a location it does not name is clause 7-4-2: "تؤخذ قيم V من جدول (7-1) وذلك تبعاً لموقع
 * المبنى. وللمناطق غير الواردة بالجدول تؤخذ قيمة سرعة الرياح الأساسية لأقرب موقع موجود بالجدول" - the value of the
 * nearest location that is in the table. So an unnamed location is not a free number in the code; it is the nearest
 * listed one, and this object carries the list so the page can say which entry a value came from.
 *
 * Nothing here is interpolated, averaged or defaulted. A city absent from this list has no value from this table.
 */
object Ecp201WindSpeedTable {

    /** One named location and the value the table prints against it. */
    data class Entry(val city: String, val cityAr: String, val speedMs: Double)

    /** The table's heading, kept so a page can name what it read rather than saying "the code". */
    const val TABLE_HEADING = "ECP 201-2012 Table 7-1, سرعة الرياح الأساسية V (m/s), printed 86"

    /** The twenty-one named locations, in the table's own order, top row first. */
    val entries: List<Entry> = listOf(
        Entry("Marsa Matruh", "مرسى مطروح", 42.0),
        Entry("El Dabaa", "الضبعة", 42.0),
        Entry("Zaafarana", "الزعفرانة", 42.0),
        Entry("Sallum", "السلوم", 39.0),
        Entry("Ras Sedr", "رأس سدر", 39.0),
        Entry("Ain Sokhna", "العين السخنة", 39.0),
        Entry("Aswan", "أسوان", 36.0),
        Entry("Asyut", "أسيوط", 36.0),
        Entry("Hurghada", "الغردقة", 36.0),
        Entry("Abu Sweir", "أبو صوير", 36.0),
        Entry("Alexandria", "الإسكندرية", 36.0),
        Entry("Cairo", "القاهرة", 33.0),
        Entry("Dakhla", "الداخلة", 33.0),
        Entry("Siwa", "سيوة", 33.0),
        Entry("Luxor", "الأقصر", 33.0),
        Entry("Minya", "المنيا", 30.0),
        Entry("Fayoum", "الفيوم", 30.0),
        Entry("Tanta", "طنطا", 30.0),
        Entry("Tahreer Directorate", "مديرية التحرير", 30.0),
        Entry("Damanhour", "دمنهور", 30.0),
        Entry("Mansoura", "المنصورة", 30.0)
    )

    /** The row of the table that also names the coastal areas, which is not a city and cannot be picked. */
    const val COASTAL_NOTE_AR = "والمناطق الساحلية"
    const val COASTAL_SPEED_MS = 36.0

    /** The value the table prints for [city], or null when the table does not name it. Never a default. */
    fun valueFor(city: String): Double? =
        entries.firstOrNull { it.city.equals(city, ignoreCase = true) || it.cityAr == city }?.speedMs

    /** The distinct values the table prints, high to low, so a page can state the range it is choosing within. */
    fun distinctSpeeds(): List<Double> = entries.map { it.speedMs }.distinct().sortedDescending()
}
