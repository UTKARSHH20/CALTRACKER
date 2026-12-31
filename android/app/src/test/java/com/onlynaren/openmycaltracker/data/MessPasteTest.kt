package com.onlynaren.openmycaltracker.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Turning a pasted menu into dishes. This is how a new week actually arrives, so the rules that
 * matter are the ones a person would notice: a number on the line wins, a known dish takes the
 * figure the app already has, and a dish nobody knows comes in at 0 rather than with a guess.
 */
class MessPasteTest {

    private val foods = listOf(
        FoodItem(
            id = "f1", name = "Idli", aliases = listOf("idly"), unitLabel = "1 idli (50g)",
            gramsPerUnit = 50.0, kcal = 58, protein = 2.0, carbs = 12.0, fat = 0.3,
            category = "south_breakfast"
        ),
        FoodItem(
            id = "f2", name = "Sambar", aliases = emptyList(), unitLabel = "1 katori (150ml)",
            gramsPerUnit = 150.0, kcal = 90, protein = 4.0, carbs = 11.0, fat = 3.0,
            category = "south_sides"
        )
    )

    @Test
    fun aNumberOnTheLineIsTheFigure() {
        val dishes = MessMenu.parseDishLines("Poha 180", foods, 0L)
        assertEquals(1, dishes.size)
        assertEquals("Poha", dishes[0].name)
        assertEquals(180, dishes[0].kcal)
    }

    @Test
    fun aKnownDishTakesItsOwnFigure() {
        val dishes = MessMenu.parseDishLines("Idli", foods, 0L)
        assertEquals(58, dishes[0].kcal)
        assertEquals("1 idli (50g)", dishes[0].unit)
    }

    @Test
    fun anAliasFindsTheDish() {
        val dishes = MessMenu.parseDishLines("idly", foods, 0L)
        assertEquals(58, dishes[0].kcal)
    }

    @Test
    fun aDishNobodyKnowsComesInAtZeroRatherThanAGuess() {
        val dishes = MessMenu.parseDishLines("Mystery cutlet", foods, 0L)
        assertEquals(0, dishes[0].kcal)
    }

    @Test
    fun blanksAndCommentsAreSkippedAndTrailingKcalIsStripped() {
        val text = """
            # Monday lunch
            Rice - 260 kcal

            Sambar 95
        """.trimIndent()
        val dishes = MessMenu.parseDishLines(text, foods, 0L)
        assertEquals(2, dishes.size)
        assertEquals("Rice", dishes[0].name)
        assertEquals(260, dishes[0].kcal)
        assertEquals("Sambar", dishes[1].name)
        assertEquals(95, dishes[1].kcal)
        assertTrue(dishes.all { it.id.isNotEmpty() })
    }
}
