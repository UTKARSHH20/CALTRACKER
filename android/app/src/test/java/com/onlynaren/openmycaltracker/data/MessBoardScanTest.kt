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
    fun proseWithoutJsonIsEmptyRatherThanADishCalledHere() {
        assertTrue(parseBoardResponse("I could not read the board.").isEmpty())
    }

    @Test
    fun aNumericDayIsAccepted() {
        val parsed = parseBoardResponse("""{"days":[{"day":"6","meals":{"breakfast":["Upma"]}}]}""")
        assertEquals(setOf(6), parsed.keys)
    }
}
