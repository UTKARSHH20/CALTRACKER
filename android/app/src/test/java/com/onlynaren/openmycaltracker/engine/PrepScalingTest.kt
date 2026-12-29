package com.onlynaren.openmycaltracker.engine

import com.onlynaren.openmycaltracker.data.FoodItem
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The prep-scaling bug this guards: the phone used to scale a home or restaurant dish as
 * -15 / +45 kcal per unit and 0.85 / 1.35 on fat, while the web used 0.85 / 1.25 on kcal and
 * 0.65 / 1.45 on fat. The same masala dosa logged at home was 295 kcal on the phone and 264 kcal
 * on the web.
 *
 * The cases come from `shared/prep-scaling-parity.json`, the same file the web test reads
 * (`src/engine/__tests__/prepScalingParity.test.ts`), so both platforms are pinned to one table of
 * numbers instead of each asserting its own. The file reaches this test through the `test`
 * source set's `shared` resources directory in `app/build.gradle.kts`.
 */
class PrepScalingTest {

    private fun fixture(): JSONObject {
        val stream = javaClass.getResourceAsStream("/prep-scaling-parity.json")
            ?: error(
                "shared/prep-scaling-parity.json is not on the test classpath. Check the `shared` " +
                    "resources directory in app/build.gradle.kts."
            )
        return JSONObject(stream.bufferedReader().use { it.readText() })
    }

    private fun food(json: JSONObject) = FoodItem(
        id = json.getString("id"),
        name = json.getString("name"),
        category = json.getString("category"),
        unitLabel = json.getString("unitLabel"),
        gramsPerUnit = json.getDouble("gramsPerUnit"),
        kcal = json.getInt("kcal"),
        protein = json.getDouble("protein"),
        carbs = json.getDouble("carbs"),
        fat = json.getDouble("fat"),
        fiber = json.getDouble("fiber"),
        prepScalable = json.getBoolean("prepScalable")
    )

    @Test
    fun `android uses the same prep factors as the web app`() {
        val factors = fixture().getJSONObject("factors")

        val home = factors.getJSONObject("home")
        assertEquals(home.getDouble("kcal"), PrepScaling.HOME.kcal, 1e-9)
        assertEquals(home.getDouble("fat"), PrepScaling.HOME.fat, 1e-9)

        val standard = factors.getJSONObject("standard")
        assertEquals(standard.getDouble("kcal"), PrepScaling.STANDARD.kcal, 1e-9)
        assertEquals(standard.getDouble("fat"), PrepScaling.STANDARD.fat, 1e-9)

        val restaurant = factors.getJSONObject("restaurant")
        assertEquals(restaurant.getDouble("kcal"), PrepScaling.RESTAURANT.kcal, 1e-9)
        assertEquals(restaurant.getDouble("fat"), PrepScaling.RESTAURANT.fat, 1e-9)
    }

    @Test
    fun `every shared fixture case scales to the same macros as the web app`() {
        val cases = fixture().getJSONArray("cases")

        for (i in 0 until cases.length()) {
            val case = cases.getJSONObject(i)
            val label = case.getString("label")
            val scaled = scaleMacros(
                food(case.getJSONObject("food")),
                case.getDouble("quantity"),
                case.getString("prepStyle")
            )
            val expected = case.getJSONObject("expected")

            assertEquals("$label: kcal", expected.getInt("kcal"), scaled.kcal)
            assertEquals("$label: protein", expected.getDouble("protein"), scaled.protein, 1e-9)
            assertEquals("$label: carbs", expected.getDouble("carbs"), scaled.carbs, 1e-9)
            assertEquals("$label: fat", expected.getDouble("fat"), scaled.fat, 1e-9)
            assertEquals("$label: fiber", expected.getDouble("fiber"), scaled.fiber, 1e-9)
        }
    }

    @Test
    fun `a home-scaled dosa is the web number, not the old per-unit bonus`() {
        val dosa = FoodItem(
            id = "si_masala_dosa",
            name = "Masala Dosa",
            category = "south_breakfast",
            unitLabel = "1 dosa (180g)",
            gramsPerUnit = 180.0,
            kcal = 310,
            protein = 6.2,
            carbs = 48.0,
            fat = 10.2,
            fiber = 3.0,
            prepScalable = true
        )

        val home = scaleMacros(dosa, 1.0, "home")
        assertEquals(264, home.kcal)
        assertEquals(6.6, home.fat, 1e-9)

        val restaurant = scaleMacros(dosa, 1.0, "restaurant")
        assertEquals(388, restaurant.kcal)
        assertEquals(14.8, restaurant.fat, 1e-9)
    }

    @Test
    fun `a non-prep-scalable food is the same at every prep style`() {
        val idli = FoodItem(
            id = "si_idli",
            name = "Idli (Steamed)",
            category = "south_breakfast",
            unitLabel = "1 idli (50g)",
            gramsPerUnit = 50.0,
            kcal = 78,
            protein = 2.4,
            carbs = 16.0,
            fat = 0.4,
            fiber = 0.8,
            prepScalable = false
        )

        val standard = scaleMacros(idli, 2.0, "standard")
        assertEquals(standard, scaleMacros(idli, 2.0, "home"))
        assertEquals(standard, scaleMacros(idli, 2.0, "restaurant"))
    }
}
