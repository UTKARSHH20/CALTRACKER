package com.onlynaren.openmycaltracker.engine

import com.onlynaren.openmycaltracker.data.PlanConfig
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The three-figures bug this guards: with carb cycling on, the plan screen showed the plan's own
 * 2,279 kcal, a workout day showed 2,552 (the plan plus 12%) and a rest day showed 2,006. The same
 * three numbers appeared on the web, so the two apps agreed with each other and disagreed with
 * themselves.
 *
 * The rule now: the plan's numbers are the workout day, and a rest day takes 12% off. The cases
 * come from `shared/day-target-parity.json`, the same file the web test reads
 * (`src/engine/__tests__/dayTargetParity.test.ts`), so both platforms are pinned to one table.
 */
class DayTargetParityTest {

    private fun fixture(): JSONObject {
        val stream = javaClass.getResourceAsStream("/day-target-parity.json")
            ?: error("shared/day-target-parity.json is not on the unit-test classpath")
        return JSONObject(stream.bufferedReader().use { it.readText() })
    }

    @Test
    fun `matches every shared fixture case`() {
        val cases = fixture().getJSONArray("cases")
        for (i in 0 until cases.length()) {
            val case = cases.getJSONObject(i)
            val p = case.getJSONObject("plan")
            val plan = PlanConfig(
                targetCalories = p.getInt("targetCalories"),
                targetProtein = p.getInt("targetProtein"),
                targetFat = p.getInt("targetFat"),
                targetCarbs = p.getInt("targetCarbs"),
                carbCycling = p.getBoolean("carbCycling")
            )
            val got = cycledDayTargets(plan, case.getString("dayType"))
            val expected = case.getJSONObject("expected")
            val label = case.getString("label")
            assertEquals("$label: kcal", expected.getInt("kcal"), got.kcal)
            assertEquals("$label: protein", expected.getInt("protein"), got.protein)
            assertEquals("$label: fat", expected.getInt("fat"), got.fat)
            assertEquals("$label: carbs", expected.getInt("carbs"), got.carbs)
        }
    }

    @Test
    fun `a workout day is the plan's own number`() {
        val plan = PlanConfig(targetCalories = 2279, targetCarbs = 250)
        assertEquals(2279, cycledDayTargets(plan, "workout").kcal)
        assertEquals(2006, cycledDayTargets(plan, "rest").kcal)
    }
}
