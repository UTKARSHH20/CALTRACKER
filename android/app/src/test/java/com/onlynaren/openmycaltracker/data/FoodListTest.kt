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
            assertTrue("${o.getString("name")} has no kcal", o.getInt("kcal") > 0)
            assertTrue("${o.getString("name")} has no portion", o.optDouble("gramsPerUnit", 0.0) > 0.0)
            assertTrue("${o.getString("name")} has no unit label", o.getString("unitLabel").isNotBlank())
        }
    }

    @Test
    fun importedFoodsSayWhereTheyCameFrom() {
        val arr = read()
        var imported = 0
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val source = o.optString("source", "")
            if (source.isBlank()) continue
            imported++
            assertTrue("${o.getString("name")} has a vague source", source.length > 10)
        }
        assertTrue("no imported foods found", imported >= 44)
    }
}
