package com.onlynaren.openmycaltracker.sync

import com.onlynaren.openmycaltracker.data.DayMeta
import com.onlynaren.openmycaltracker.data.FoodItem
import com.onlynaren.openmycaltracker.data.LogEntry
import com.onlynaren.openmycaltracker.data.SavedRecipe
import com.onlynaren.openmycaltracker.data.WeightEntry

/**
 * How the app's own collections map onto sync records. The value stored in an operation is the
 * same object the app already keeps and the backup already writes, so nothing about the backup
 * format changes and a record pulled from another device drops straight into the existing store.
 *
 * This mirrors `src/sync/records.ts`.
 */
object SyncRecords {
    const val LOG = "log"
    const val DAY_META = "dayMeta"
    const val WEIGHT = "weight"
    const val CUSTOM_FOOD = "customFood"
    const val RECIPE = "recipe"
    const val PLAN = "plan"
    const val SETTINGS = "settings"

    /** The key used for the records there is only one of. */
    const val SINGLETON_KEY = "singleton"

    fun logKey(entry: LogEntry): String = entry.id

    fun dayMetaKey(meta: DayMeta): String = meta.date

    fun weightKey(entry: WeightEntry): String = entry.date

    fun customFoodKey(food: FoodItem): String = food.id

    fun recipeKey(recipe: SavedRecipe): String = recipe.id
}
