package com.onlynaren.openmycaltracker.data

import androidx.test.core.app.ApplicationProvider
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * The food table is now parsed with a streaming reader instead of org.json, for speed. This is the
 * guard that the faster path reads the same table: it parses the shipped asset both ways and
 * compares every field of every food, so a dropped or mistyped field fails here rather than showing
 * up as a wrong calorie count in his log.
 */
@RunWith(RobolectricTestRunner::class)
class FoodTableTest {

    private fun referenceParse(text: String): List<FoodItem> {
        val arr = JSONArray(text)
        return buildList(arr.length()) {
            for (i in 0 until arr.length()) {
                val o: JSONObject = arr.getJSONObject(i)
                val aliasesArr = o.optJSONArray("aliases")
                val aliases = if (aliasesArr != null) {
                    List(aliasesArr.length()) { idx -> aliasesArr.getString(idx) }
                } else emptyList()
                add(
                    FoodItem(
                        id = o.getString("id"),
                        name = o.getString("name"),
                        aliases = aliases,
                        category = o.getString("category"),
                        unitLabel = o.getString("unitLabel"),
                        gramsPerUnit = o.optDouble("gramsPerUnit", 100.0),
                        kcal = o.getInt("kcal"),
                        protein = o.optDouble("protein", 0.0),
                        carbs = o.optDouble("carbs", 0.0),
                        fat = o.optDouble("fat", 0.0),
                        fiber = o.optDouble("fiber", 0.0),
                        prepScalable = o.optBoolean("prepScalable", false),
                        estimated = o.optBoolean("estimated", false)
                    )
                )
            }
        }
    }

    @Test
    fun `the streaming parse reads exactly what the reference parse reads`() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val text = context.assets.open("indianFoods.json").bufferedReader().use { it.readText() }
        val streamed = LocalStore(context).loadFoods()
        val reference = referenceParse(text)
        assertEquals("food count", reference.size, streamed.size)
        assertEquals("the whole table, field by field", reference, streamed)
    }

    @Test
    fun `the table is big enough to be the real one and every row is usable`() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val foods = LocalStore(context).loadFoods()
        assertTrue("expected the full food list, got ${foods.size}", foods.size > 4_000)
        val bad = foods.filter { it.id.isBlank() || it.name.isBlank() || it.kcal < 0 }
        assertEquals("rows with no id, no name or a negative kcal: ${bad.take(5)}", 0, bad.size)
        assertEquals("ids must be unique", foods.size, foods.map { it.id }.toSet().size)
    }

    @Test
    fun `the second load is the cached list`() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val store = LocalStore(context)
        val first = store.loadFoods()
        val second = store.loadFoods()
        assertTrue("the cache should hand back the same list instance", first === second)
    }
}
