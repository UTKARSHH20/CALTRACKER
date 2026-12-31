package com.onlynaren.openmycaltracker.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** What a scan must never do: show the same dish twice, or open a dosa at 30 grams. */
class PhotoScanDedupeTest {

    private fun recognised(name: String, grams: Double) = RecognisedFood(
        name = name,
        grams = grams,
        confidence = 0.7,
        modelMacros = null
    )

    @Test
    fun theSameDishTwiceInOneScanBecomesOneRow() {
        val items = matchRecognisedFoods(
            listOf(
                recognised("Creamy White Sauce / Alfredo Pasta", 30.0),
                recognised("creamy white sauce / alfredo pasta", 51.0),
                recognised("Neer Dosa", 150.0)
            ),
            emptyList()
        )
        assertEquals(2, items.size)
        assertEquals(1, items.count { it.displayName.contains("Alfredo", ignoreCase = true) })
    }

    @Test
    fun aNonsensePortionOpensAtAHundredGrams() {
        val items = matchRecognisedFoods(listOf(recognised("Orange sauce", 30.0)), emptyList())
        assertEquals(100.0, items[0].grams, 0.001)
    }

    @Test
    fun aRealPortionIsKept() {
        val items = matchRecognisedFoods(listOf(recognised("Neer Dosa", 150.0)), emptyList())
        assertEquals(150.0, items[0].grams, 0.001)
    }

    @Test
    fun anUnmatchedDishIsStillMarkedAsAnEstimate() {
        val items = matchRecognisedFoods(listOf(recognised("Orange sauce", 100.0)), emptyList())
        assertTrue(items[0].source == ScanSource.ESTIMATE)
    }
}

/** Names as they come off a photo of a plate, against a short stand-in food list. */
class PhotoScanMatchingTest {

    private fun food(name: String, aliases: List<String> = emptyList()) = FoodItem(
        id = name.lowercase().replace(' ', '_'),
        name = name,
        aliases = aliases,
        category = "test",
        unitLabel = "1 serving",
        gramsPerUnit = 100.0,
        kcal = 200,
        protein = 5.0,
        carbs = 20.0,
        fat = 8.0
    )

    private val foods = listOf(
        food("Pizza"),
        food("Chocolate Milkshake", listOf("Choco shake")),
        food("Neer Dosa"),
        food("Orange Sauce", listOf("Orange glaze"))
    )

    @Test
    fun aLeadingQuantityDoesNotStopAMatch() {
        assertEquals("Pizza", findFoodForName("3 pizza toast", foods)?.name)
    }

    @Test
    fun aPluralMatches() {
        assertEquals("Neer Dosa", findFoodForName("2 neer dosas", foods)?.name)
    }

    @Test
    fun aTwoWordDishMatchesOnItsAlias() {
        assertEquals("Chocolate Milkshake", findFoodForName("chocolate milkshake", foods)?.name)
        assertEquals("Chocolate Milkshake", findFoodForName("1 choco shake", foods)?.name)
    }

    @Test
    fun cleaningANameLeavesTheDish() {
        assertEquals("pizza toast", normalizeDishName("3 pizza toast"))
        assertEquals("milkshake", normalizeDishName("2 milkshakes"))
    }

    @Test
    fun aMatchedDishIsNotAnEstimate() {
        val items = matchRecognisedFoods(
            listOf(RecognisedFood("3 pizza toast", 200.0, 0.8, null)),
            foods
        )
        assertTrue(items[0].source == ScanSource.LIBRARY)
    }
}
