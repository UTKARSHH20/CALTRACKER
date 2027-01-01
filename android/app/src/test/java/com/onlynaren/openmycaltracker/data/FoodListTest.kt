package com.onlynaren.openmycaltracker.data

import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The food table is data, and data goes wrong quietly: duplicate ids, a dish at 0 kcal. */
class FoodListTest {

    private fun read(): JSONArray {
        val file = java.io.File("src/main/assets/indianFoods.json")
        return JSONArray(file.readText())
    }

    @Test
    fun everyFoodHasAUniqueIdAndAName() {
        val arr = read()
        val ids = mutableSetOf<String>()
        val names = mutableSetOf<String>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val id = o.getString("id")
            val name = o.getString("name").trim().lowercase()
            assertTrue("duplicate id $id", ids.add(id))
            assertTrue("duplicate name $name", names.add(name))
            assertTrue("empty name for $id", name.isNotEmpty())
        }
    }

    @Test
    fun everyFoodHasFiguresAndAPortion() {
        val arr = read()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val name = o.getString("name")
            val zeroAllowed = Regex("zero|diet|sugar ?free", RegexOption.IGNORE_CASE).containsMatchIn(name)
            assertTrue("$name has no kcal", o.getInt("kcal") > 0 || zeroAllowed)
            assertTrue("${o.getString("name")} has no portion", o.optDouble("gramsPerUnit", 0.0) > 0.0)
            assertTrue("${o.getString("name")} has no unit label", o.getString("unitLabel").isNotBlank())
        }
    }

    @Test
    fun importedFoodsSayWhereTheyCameFrom() {
        // The hand-written entries carry short tags of their own ("Label", "IFCT 2017", "Estimate").
        // The imported blocks are the ones that must name a published source.
        val arr = read()
        var imported = 0
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val id = o.getString("id")
            if (!id.startsWith("us_") && !id.startsWith("mcd_") && !id.startsWith("bk_")) continue
            imported++
            val source = o.optString("source", "")
            assertTrue("$id has no published source", source.length > 10)
        }
        assertTrue("no imported foods found", imported >= 70)
    }
}
