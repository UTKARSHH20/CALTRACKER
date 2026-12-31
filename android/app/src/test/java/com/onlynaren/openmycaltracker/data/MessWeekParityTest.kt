package com.onlynaren.openmycaltracker.data

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The shipped week, in the one place both apps read it.
 *
 * `shared/mess-week.json` is generated from this app's transcription by
 * `scripts/generate-mess-week.py`, and the web build imports it so the site can show the same week
 * the app does. This test is the tether: if the Kotlin week changes and the JSON is not
 * regenerated, the two disagree here rather than on his phone.
 */
class MessWeekParityTest {

    private fun sharedWeek(): JSONObject {
        val stream = javaClass.getResourceAsStream("/mess-week.json")
        assertTrue("shared/mess-week.json is on the test classpath", stream != null)
        return JSONObject(stream!!.bufferedReader().use { it.readText() })
    }

    private fun jsonDayKcal(day: JSONObject): Int {
        var total = 0
        val mealKeys = day.keys()
        while (mealKeys.hasNext()) {
            val meal = day.getJSONObject(mealKeys.next())
            val dishes = meal.getJSONArray("dishes")
            for (i in 0 until dishes.length()) total += dishes.getJSONObject(i).getInt("kcal")
            // The app counts the staple the meal is set to, and rice is the default.
            if (meal.has("rice")) total += meal.getJSONObject("rice").getInt("kcal")
            else if (meal.has("roti")) total += meal.getJSONObject("roti").getInt("kcal")
        }
        return total
    }

    @Test
    fun theKotlinWeekAndTheSharedJsonAgreeOnEveryDay() {
        val shared = sharedWeek()
        val kotlinWeek = MessMenu.defaultWeek()
        assertEquals(7, kotlinWeek.size)
        kotlinWeek.forEach { (day, meals) ->
            val kotlinTotal = meals.values.sumOf { it.kcalFor(true) }
            val jsonTotal = jsonDayKcal(shared.getJSONObject(day.toString()))
            assertEquals("day $day", kotlinTotal, jsonTotal)
        }
    }

    @Test
    fun theSharedJsonCarriesTheSameDishCounts() {
        val shared = sharedWeek()
        val kotlinWeek = MessMenu.defaultWeek()
        kotlinWeek.forEach { (day, meals) ->
            val jsonMeals = shared.getJSONObject(day.toString())
            MessMenu.MEAL_KEYS.forEach { key ->
                val kotlinMeal = meals[key] ?: return@forEach
                val jsonMeal = jsonMeals.optJSONObject(key) ?: return@forEach
                assertEquals(
                    "day $day $key dishes",
                    kotlinMeal.dishes.size,
                    jsonMeal.getJSONArray("dishes").length()
                )
            }
        }
    }
}
