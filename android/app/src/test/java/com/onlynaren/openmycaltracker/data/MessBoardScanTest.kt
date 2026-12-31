package com.onlynaren.openmycaltracker.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Reading a photographed board. The model transcribes; the rules that matter are that a figure is
 * only ever one the board printed, an unreadable dish is left out rather than invented, and a reply
 * wrapped in prose or fences still parses.
 */
class MessBoardScanTest {

    @Test
    fun readsDaysMealsAndFiguresFromAFencedReply() {
        val reply = """
            Here is the menu:
            ```json
            {"days":[
              {"day":"Monday","meals":{"breakfast":["Poha","Idli"],"lunch":[{"name":"Rice","kcal":260}],"snacks":[],"dinner":[]}},
              {"day":"Tuesday","meals":{"breakfast":[],"lunch":[],"snacks":["Biscuit"],"dinner":[]}}
            ]}
            ```
        """.trimIndent()
        val parsed = parseBoardResponse(reply)
        assertEquals(setOf(0, 1), parsed.keys)
        assertEquals(2, parsed[0]?.get("breakfast")?.size)
        assertEquals(260, parsed[0]?.get("lunch")?.first()?.kcal)
        assertEquals("Biscuit", parsed[1]?.get("snacks")?.first()?.name)
    }

    @Test
    fun aDishWithoutAPrintedFigureHasNoFigure() {
        val parsed = parseBoardResponse("""{"days":[{"day":"Wednesday","meals":{"dinner":["Dal","Soyabean chop"]}}]}""")
        val week = boardToWeek(parsed, stamp = 0L)
        val dinner = week[2]?.get("dinner")
        assertEquals(2, dinner?.dishes?.size)
        assertTrue(dinner!!.dishes.all { it.kcal == 0 })
    }

    @Test
    fun riceAndRotiBecomeTheStapleChoice() {
        val parsed = parseBoardResponse("""{"days":[{"day":"Thu","meals":{"lunch":["Rice","Roti","Dal"]}}]}""")
        val lunch = boardToWeek(parsed, stamp = 0L)[3]?.get("lunch")
        assertEquals("Rice", lunch?.rice?.name)
        assertEquals("Roti", lunch?.roti?.name)
        assertEquals(1, lunch?.dishes?.size)
        assertTrue(lunch!!.hasStapleChoice)
    }

    @Test
    fun shortDayNamesAndUnknownOnesAreHandled() {
        val parsed = parseBoardResponse(
            """{"days":[{"day":"Sat","meals":{"lunch":["Pulao"]}},{"day":"Funday","meals":{"lunch":["Nope"]}}]}"""
        )
        assertEquals(setOf(5), parsed.keys)
    }

    @Test
    fun aScannedDishTakesItsFiguresFromTheFoodItMatches() {
        val foods = listOf(
            FoodItem(
                id = "f1", name = "Idli", aliases = listOf("idly"), unitLabel = "1 idli (50g)",
                gramsPerUnit = 50.0, kcal = 58, protein = 2.0, carbs = 12.0, fat = 0.3,
                category = "south_breakfast"
            )
        )
        val parsed = parseBoardResponse("""{"days":[{"day":"Mon","meals":{"breakfast":["Idli","Mystery cutlet"]}}]}""")
        val week = boardToWeek(parsed, foods, stamp = 0L)
        val dishes = week[0]?.get("breakfast")?.dishes ?: emptyList()
        val idli = dishes.first { it.name == "Idli" }
        assertEquals(58, idli.kcal)
        assertEquals(2.0, idli.protein, 0.001)
        assertEquals(12.0, idli.carbs, 0.001)
        assertEquals(0.3, idli.fat, 0.001)
        assertEquals(0, dishes.first { it.name == "Mystery cutlet" }.kcal)
    }

    @Test
    fun aPrintedFigureBeatsTheFoodList() {
        val foods = listOf(
            FoodItem(
                id = "f1", name = "Rice", aliases = emptyList(), unitLabel = "1 plate",
                gramsPerUnit = 200.0, kcal = 250, protein = 5.0, carbs = 55.0, fat = 1.0,
                category = "rice_meals"
            )
        )
        val parsed = parseBoardResponse("""{"days":[{"day":"Tue","meals":{"lunch":[{"name":"Rice","kcal":300}]}}]}""")
        val lunch = boardToWeek(parsed, foods, stamp = 0L)[1]?.get("lunch")
        assertEquals(300, lunch?.rice?.kcal)
    }

    @Test
    fun aDishTheFoodListCannotPlaceTakesTheModelsEstimateAndSaysSo() {
        val parsed = parseBoardResponse("""{"days":[{"day":"Fri","meals":{"dinner":["Soyabean chop"]}}]}""")
        val estimates = parseEstimateResponse(
            """[{"name":"Soyabean chop","kcal":210,"protein":9,"carbs":18,"fat":11}]"""
        )
        val dinner = boardToWeek(parsed, emptyList(), estimates, stamp = 0L)[4]?.get("dinner")
        val dish = dinner?.dishes?.first()
        assertEquals(210, dish?.kcal)
        assertEquals(9.0, dish?.protein ?: 0.0, 0.001)
        assertTrue(dish?.estimated == true)
    }

    @Test
    fun aDishFromTheFoodListIsNotMarkedAsAnEstimate() {
        val foods = listOf(
            FoodItem(
                id = "f1", name = "Poha", aliases = emptyList(), unitLabel = "1 bowl (150g)",
                gramsPerUnit = 150.0, kcal = 250, protein = 5.0, carbs = 45.0, fat = 6.0,
                category = "south_breakfast"
            )
        )
        val parsed = parseBoardResponse("""{"days":[{"day":"Sat","meals":{"breakfast":["Poha"]}}]}""")
        val dish = boardToWeek(parsed, foods, emptyMap(), stamp = 0L)[5]?.get("breakfast")?.dishes?.first()
        assertEquals(250, dish?.kcal)
        assertTrue(dish?.estimated == false)
    }

    @Test
    fun anEstimateReplyWrappedInProseStillParses() {
        val reply = """
            Here you go:
            \`\`\`json
            [{"name":"Dal","kcal":"150","protein":"9","carbs":"20","fat":"4"},{"name":"not a food","kcal":0}]
            \`\`\`
        """.trimIndent()
        val estimates = parseEstimateResponse(reply)
        assertEquals(1, estimates.size)
        assertEquals(150, estimates["dal"]?.kcal)
        assertEquals(9.0, estimates["dal"]?.protein ?: 0.0, 0.001)
    }

    @Test
    fun proseWithoutJsonIsEmptyRatherThanADishCalledHere() {
        assertTrue(parseBoardResponse("I could not read the board.").isEmpty())
    }

    @Test
    fun aNumericDayIsAccepted() {
        val parsed = parseBoardResponse("""{"days":[{"day":"6","meals":{"breakfast":["Upma"]}}]}""")
        assertEquals(setOf(6), parsed.keys)
    }
}
