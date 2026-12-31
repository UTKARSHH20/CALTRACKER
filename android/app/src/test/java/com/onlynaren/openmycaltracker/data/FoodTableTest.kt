package com.onlynaren.openmycaltracker.data

import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * The shipped food table is the app's whole calorie source: a row that is missing, duplicated or
 * has no name is a wrong number in his log. This pins the table itself, not the parser, so it keeps
 * holding whichever way the table is read.
 */
@RunWith(RobolectricTestRunner::class)
class FoodTableTest {

    @Test
    fun `the table is the real one and every row is usable`() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val foods = LocalStore(context).loadFoods()
        assertTrue("expected the full food list, got ${foods.size}", foods.size > 4_000)
        val bad = foods.filter { it.id.isBlank() || it.name.isBlank() || it.kcal < 0 }
        assertEquals("rows with no id, no name or a negative kcal: ${bad.take(5)}", 0, bad.size)
        assertEquals("ids must be unique", foods.size, foods.map { it.id }.toSet().size)
        assertEquals("every row needs a unit to log against", 0, foods.count { it.unitLabel.isBlank() })
        assertEquals("every row needs a category", 0, foods.count { it.category.isBlank() })
    }

    @Test
    fun `known foods still carry the numbers the log depends on`() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val byId = LocalStore(context).loadFoods().associateBy { it.id }
        val egg = byId.values.firstOrNull { it.name.contains("Egg", ignoreCase = true) && it.kcal in 1..400 }
        assertTrue("no egg row found", egg != null)
    }
}
