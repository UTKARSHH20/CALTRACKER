package com.onlynaren.openmycaltracker.data

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Fixtures are real Open Food Facts records, trimmed to the fields the mapper reads: Nutella from
 * the product API, and a peanut butter that carries a real serving size.
 */
class RemoteFoodsTest {

    private val nutella = JSONObject(
        """
        {
          "code": "3017620422003",
          "product_name": "Nutella",
          "brands": "Ferrero, Nutella",
          "quantity": "400 g e",
          "nutriments": {
            "energy-kcal_100g": 539,
            "energy-kj_100g": 2252,
            "proteins_100g": 6.3,
            "carbohydrates_100g": 57.5,
            "fat_100g": 30.9,
            "fiber_100g": 0
          }
        }
        """.trimIndent()
    )

    private val peanutButter = JSONObject(
        """
        {
          "code": "0041220917358",
          "product_name": "Creamy Peanut ButTer Spread",
          "brands": "H-E-B",
          "serving_size": "2 thsp (32 g)",
          "serving_quantity": 32,
          "nutriments": {
            "energy-kcal_100g": 593.75,
            "proteins_100g": 21.875,
            "carbohydrates_100g": 25,
            "fat_100g": 46.875,
            "fiber_100g": 6.25
          }
        }
        """.trimIndent()
    )

    @Test
    fun `barcode keeps only the lengths the product API answers for`() {
        assertEquals("3017620422003", RemoteFoods.normalizeBarcode("3017620422003"))
        assertEquals("3017620422003", RemoteFoods.normalizeBarcode(" 3017 6204 22003 "))
        assertEquals("3017620422003", RemoteFoods.normalizeBarcode("3-017620-422003"))
        assertNull(RemoteFoods.normalizeBarcode("12345"))
        assertNull(RemoteFoods.normalizeBarcode("nutella"))
        assertNull(RemoteFoods.normalizeBarcode("301762042200311"))
    }

    @Test
    fun `maps a per-100g product into a loggable food`() {
        val food = RemoteFoods.mapProduct(nutella)!!
        assertEquals("off_3017620422003", food.id)
        assertEquals("Nutella", food.name)
        assertEquals("100g", food.unitLabel)
        assertEquals(100.0, food.gramsPerUnit, 0.001)
        assertEquals(539, food.kcal)
        assertEquals(6.3, food.protein, 0.001)
        assertEquals(57.5, food.carbs, 0.001)
        assertEquals(30.9, food.fat, 0.001)
        assertTrue(food.isCustom)
        assertEquals(false, food.prepScalable)
        assertEquals(RemoteFoods.SOURCE, food.source)
        assertEquals(false, food.estimated)
    }

    @Test
    fun `scales per-100g macros onto a real serving size`() {
        val food = RemoteFoods.mapProduct(peanutButter)!!
        assertEquals("1 serving (32g)", food.unitLabel)
        assertEquals(32.0, food.gramsPerUnit, 0.001)
        assertEquals(190, food.kcal)
        assertEquals(7.0, food.protein, 0.001)
        assertEquals(15.0, food.fat, 0.001)
        assertEquals(8.0, food.carbs, 0.001)
    }

    @Test
    fun `keeps the brand out of the name when the name already has it`() {
        assertEquals("Nutella", RemoteFoods.mapProduct(nutella)!!.name)
    }

    @Test
    fun `falls back to kJ when the label has no kcal`() {
        val food = RemoteFoods.mapProduct(
            JSONObject(
                """
                {"code":"12345678","product_name":"Oat drink",
                 "nutriments":{"energy-kj_100g":176,"proteins_100g":1,"carbohydrates_100g":6.7,"fat_100g":1.5}}
                """.trimIndent()
            )
        )!!
        assertEquals(42, food.kcal)
        assertEquals(false, food.estimated)
    }

    @Test
    fun `estimates energy from macros and marks it`() {
        val food = RemoteFoods.mapProduct(
            JSONObject(
                """
                {"code":"12345678","product_name":"Unknown energy bar",
                 "nutriments":{"proteins_100g":10,"carbohydrates_100g":20,"fat_100g":5}}
                """.trimIndent()
            )
        )!!
        assertEquals(165, food.kcal)
        assertTrue(food.estimated)
    }

    @Test
    fun `refuses records that cannot be logged or identified`() {
        assertNull(RemoteFoods.mapProduct(null))
        assertNull(
            RemoteFoods.mapProduct(
                JSONObject("""{"product_name":"No barcode","nutriments":{"energy-kcal_100g":100}}""")
            )
        )
        assertNull(
            RemoteFoods.mapProduct(
                JSONObject("""{"code":"3017620422003","nutriments":{"energy-kcal_100g":100}}""")
            )
        )
        assertNull(
            RemoteFoods.mapProduct(JSONObject("""{"code":"3017620422003","product_name":"Zero","nutriments":{}}"""))
        )
    }
}
