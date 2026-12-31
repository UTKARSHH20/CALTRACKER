package com.onlynaren.openmycaltracker.data

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.roundToInt

/**
 * The hostel mess menu for KP-25(J), transcribed from the poster effective 14 Dec 2026.
 *
 * The mess publishes no calorie figures, so every number here is an estimate: a kcal figure per
 * dish, plus a category macro split (rice, dal, paneer, chicken ...) that keeps protein, carbs and
 * fat roughly consistent with that figure. Both the dish list and the kcal of any dish are editable
 * in the Mess tab, and a dish logged from here stays editable in the log like any other entry.
 *
 * Left out on purpose:
 *  - sweets he does not eat there: cone ice cream (Mon dinner), gulab jamun (Tue dinner),
 *    rice kheer (Thu dinner), fruit custard (Sat dinner);
 *  - the Wednesday dinner line struck through on the poster (soyabean chop), and the unreadable
 *    struck line on Saturday dinner.
 *
 * The Friday biscuit packet stays: it is the only Friday snack.
 */
data class MessDish(
    val id: String,
    val name: String,
    val kcal: Int,
    val protein: Double = 0.0,
    val carbs: Double = 0.0,
    val fat: Double = 0.0,
    val unit: String = "1 serving",
    // True when the figure is the model's estimate rather than one printed on the board or taken
    // from a food the app knows. The screen says so, and he can edit any dish either way.
    val estimated: Boolean = false
)

/**
 * One meal on one day. [rice] and [roti] are held apart from [dishes] because the poster lists them
 * as alternatives: the meal card shows a Rice/Roti switch and logs whichever one is chosen, so the
 * total changes with the switch instead of counting both.
 */
data class MessMeal(
    val dishes: List<MessDish> = emptyList(),
    val rice: MessDish? = null,
    val roti: MessDish? = null
) {
    val hasStapleChoice: Boolean get() = rice != null && roti != null

    fun staple(riceSelected: Boolean): MessDish? =
        if (hasStapleChoice) (if (riceSelected) rice else roti) else (rice ?: roti)

    /** The staple first, then the dishes, in the order the poster prints them. */
    fun dishesFor(riceSelected: Boolean): List<MessDish> =
        listOfNotNull(staple(riceSelected)) + dishes

    fun kcalFor(riceSelected: Boolean): Int = dishesFor(riceSelected).sumOf { it.kcal }
}

object MessMenu {

    val MEAL_KEYS = listOf("breakfast", "lunch", "snacks", "dinner")

    val MEAL_LABELS = mapOf(
        "breakfast" to "Breakfast",
        "lunch" to "Lunch",
        "snacks" to "Snacks",
        "dinner" to "Dinner"
    )

    /** The hour a meal is logged at when it is logged from its card. */
    val MEAL_HOURS = mapOf("breakfast" to 8, "lunch" to 13, "snacks" to 17, "dinner" to 20)

    val WEEKDAY_LABELS = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")

    const val POSTER_NOTE =
        "KP-25(J) mess menu, w.e.f. 14 Dec 2026. The mess publishes no calories: every figure here is an estimate, and you can change any of them."

    fun label(key: String): String = MEAL_LABELS[key] ?: key.replaceFirstChar { it.uppercase() }

    /** The week in use: what he has edited, or the transcribed poster the first time. */
    fun week(settings: AppSettings): Map<Int, Map<String, MessMeal>> =
        decode(settings.messWeekJson) ?: defaultWeek()

    fun encode(week: Map<Int, Map<String, MessMeal>>): String {
        val root = JSONObject()
        week.forEach { (day, meals) ->
            val dayObj = JSONObject()
            meals.forEach { (key, meal) ->
                val mealObj = JSONObject()
                mealObj.put("dishes", JSONArray().apply { meal.dishes.forEach { put(dishJson(it)) } })
                meal.rice?.let { mealObj.put("rice", dishJson(it)) }
                meal.roti?.let { mealObj.put("roti", dishJson(it)) }
                dayObj.put(key, mealObj)
            }
            root.put(day.toString(), dayObj)
        }
        return root.toString()
    }

    /** Null when there is nothing saved yet, or when what is saved cannot be read. */
    fun decode(json: String?): Map<Int, Map<String, MessMeal>>? {
        if (json.isNullOrBlank()) return null
        return runCatching {
            val root = JSONObject(json)
            val days = mutableMapOf<Int, Map<String, MessMeal>>()
            val dayKeys = root.keys()
            while (dayKeys.hasNext()) {
                val dayKey = dayKeys.next()
                val day = dayKey.toIntOrNull() ?: continue
                val dayObj = root.optJSONObject(dayKey) ?: continue
                val meals = mutableMapOf<String, MessMeal>()
                val mealKeys = dayObj.keys()
                while (mealKeys.hasNext()) {
                    val mealKey = mealKeys.next()
                    val mealObj = dayObj.optJSONObject(mealKey) ?: continue
                    meals[mealKey] = MessMeal(
                        dishes = dishList(mealObj.optJSONArray("dishes")),
                        rice = mealObj.optJSONObject("rice")?.let { dishOf(it) },
                        roti = mealObj.optJSONObject("roti")?.let { dishOf(it) }
                    )
                }
                days[day] = meals
            }
            days
        }.getOrNull()
    }

    fun copyMeal(
        week: Map<Int, Map<String, MessMeal>>,
        day: Int,
        mealKey: String,
        meal: MessMeal
    ): Map<Int, Map<String, MessMeal>> {
        val next = week.toMutableMap()
        val dayMeals = (next[day] ?: emptyMap()).toMutableMap()
        dayMeals[mealKey] = meal
        next[day] = dayMeals
        return next
    }

    // ---------------------------------------------------------------- the poster

    private fun dish(prefix: String, name: String, kcal: Int, kind: String, unit: String = "1 serving"): MessDish {
        val split = MACRO_SPLIT.getValue(kind)
        return MessDish(
            id = "mess:$prefix-${slug(name)}",
            name = name,
            kcal = kcal,
            protein = round1(kcal * split[0] / 4.0),
            carbs = round1(kcal * split[1] / 4.0),
            fat = round1(kcal * split[2] / 9.0),
            unit = unit
        )
    }

    private fun rice(prefix: String, name: String, kcal: Int, unit: String = "1 plate") =
        dish(prefix, name, kcal, "rice", unit)

    private fun roti(prefix: String, kcal: Int = 120, unit: String = "2 roti") =
        dish(prefix, "Roti", kcal, "roti", unit)

    /** Fractions of the dish's kcal that come from protein, carbs and fat. */
    private val MACRO_SPLIT: Map<String, DoubleArray> = mapOf(
        "rice" to doubleArrayOf(0.08, 0.88, 0.04),
        "roti" to doubleArrayOf(0.12, 0.76, 0.12),
        "dal" to doubleArrayOf(0.26, 0.52, 0.22),
        "veg" to doubleArrayOf(0.15, 0.45, 0.40),
        "fried" to doubleArrayOf(0.10, 0.48, 0.42),
        "paneer" to doubleArrayOf(0.20, 0.18, 0.62),
        "chicken" to doubleArrayOf(0.38, 0.10, 0.52),
        "fish" to doubleArrayOf(0.35, 0.15, 0.50),
        "egg" to doubleArrayOf(0.30, 0.08, 0.62),
        "bread" to doubleArrayOf(0.12, 0.70, 0.18),
        "dairy" to doubleArrayOf(0.16, 0.50, 0.34),
        "tea" to doubleArrayOf(0.08, 0.60, 0.32),
        "snack" to doubleArrayOf(0.10, 0.55, 0.35),
        "salad" to doubleArrayOf(0.15, 0.60, 0.25),
        "fruit" to doubleArrayOf(0.05, 0.93, 0.02),
        "curd" to doubleArrayOf(0.30, 0.40, 0.30),
        "biryani" to doubleArrayOf(0.16, 0.55, 0.29),
        "drink" to doubleArrayOf(0.02, 0.93, 0.05)
    )

    fun defaultWeek(): Map<Int, Map<String, MessMeal>> = mapOf(
        0 to monday(), 1 to tuesday(), 2 to wednesday(), 3 to thursday(),
        4 to friday(), 5 to saturday(), 6 to sunday()
    )

    private fun monday(): Map<String, MessMeal> {
        val p = "mon"
        return mapOf(
            "breakfast" to MessMeal(
                dishes = listOf(
                    dish("$p-bf", "Chole Bhature", 480, "fried", "1 plate"),
                    dish("$p-bf", "Cornflakes with Milk", 180, "dairy", "1 bowl"),
                    dish("$p-bf", "Banana", 105, "fruit", "1 pc"),
                    dish("$p-bf", "Tea", 60, "tea", "1 cup")
                )
            ),
            "lunch" to MessMeal(
                rice = rice("$p-lu", "Rice", 250),
                roti = roti("$p-lu"),
                dishes = listOf(
                    dish("$p-lu", "Arhar Dal Fry", 180, "dal"),
                    dish("$p-lu", "Rajma", 200, "dal"),
                    dish("$p-lu", "Aloo Bhujiya", 160, "veg"),
                    dish("$p-lu", "Papad", 60, "snack", "1 pc"),
                    dish("$p-lu", "Mix Boiled Vegetables", 90, "veg")
                )
            ),
            "snacks" to MessMeal(
                dishes = listOf(
                    dish("$p-sn", "Aloo Sandwich", 250, "snack", "1 sandwich"),
                    dish("$p-sn", "Green Chutney", 20, "salad"),
                    dish("$p-sn", "Tea", 60, "tea", "1 cup")
                )
            ),
            "dinner" to MessMeal(
                rice = rice("$p-di", "Rice", 250),
                roti = roti("$p-di"),
                dishes = listOf(
                    dish("$p-di", "Dal", 150, "dal"),
                    dish("$p-di", "Dry Manchuriyan", 260, "fried"),
                    dish("$p-di", "Green Chutney", 20, "salad"),
                    dish("$p-di", "Mix Boiled Vegetables", 90, "veg")
                )
            )
        )
    }

    private fun tuesday(): Map<String, MessMeal> {
        val p = "tue"
        return mapOf(
            "breakfast" to MessMeal(
                dishes = listOf(
                    dish("$p-bf", "Vada", 180, "fried", "2 pc"),
                    dish("$p-bf", "Ghuguni", 160, "dal", "1 bowl"),
                    dish("$p-bf", "Bread", 70, "bread", "2 slice"),
                    dish("$p-bf", "Butter", 50, "dairy", "1 tsp"),
                    dish("$p-bf", "Jam", 40, "snack", "1 tsp"),
                    dish("$p-bf", "Tea", 60, "tea", "1 cup")
                )
            ),
            "lunch" to MessMeal(
                rice = rice("$p-lu", "Rice", 250),
                roti = roti("$p-lu"),
                dishes = listOf(
                    dish("$p-lu", "Dal", 150, "dal"),
                    dish("$p-lu", "Egg Curry", 180, "egg"),
                    dish("$p-lu", "Aloo Cauliflower Green Peas Curry", 170, "veg"),
                    dish("$p-lu", "Plain Curd", 60, "curd", "1 bowl"),
                    dish("$p-lu", "Nali", 60, "veg"),
                    dish("$p-lu", "Mix Boiled Vegetables", 90, "veg")
                )
            ),
            "snacks" to MessMeal(
                dishes = listOf(
                    dish("$p-sn", "Papdi Chat", 220, "snack", "1 plate"),
                    dish("$p-sn", "Tea", 60, "tea", "1 cup")
                )
            ),
            "dinner" to MessMeal(
                rice = rice("$p-di", "Rice", 250),
                roti = roti("$p-di"),
                dishes = listOf(
                    dish("$p-di", "Dal Fry", 170, "dal"),
                    dish("$p-di", "Mix Bhaji", 130, "veg"),
                    dish("$p-di", "Green Peas Paneer", 240, "paneer"),
                    dish("$p-di", "Mix Boiled Vegetables", 90, "veg")
                )
            )
        )
    }

    private fun wednesday(): Map<String, MessMeal> {
        val p = "wed"
        return mapOf(
            "breakfast" to MessMeal(
                dishes = listOf(
                    dish("$p-bf", "Bread", 70, "bread", "2 slice"),
                    dish("$p-bf", "Butter", 50, "dairy", "1 tsp"),
                    dish("$p-bf", "Jam", 40, "snack", "1 tsp"),
                    dish("$p-bf", "Boiled Egg", 78, "egg", "1 pc"),
                    dish("$p-bf", "Veg Cutlet", 150, "fried", "1 pc"),
                    dish("$p-bf", "Chutney", 20, "salad"),
                    dish("$p-bf", "Tea", 60, "tea", "1 cup")
                )
            ),
            "lunch" to MessMeal(
                rice = rice("$p-lu", "Rice", 250),
                roti = roti("$p-lu"),
                dishes = listOf(
                    dish("$p-lu", "Moong Masur Mix Dal", 160, "dal"),
                    dish("$p-lu", "Fish Curry", 220, "fish"),
                    dish("$p-lu", "Paneer Kofta White Gravy", 300, "paneer"),
                    dish("$p-lu", "Salad", 40, "salad"),
                    dish("$p-lu", "Mix Boiled Vegetables", 90, "veg")
                )
            ),
            "snacks" to MessMeal(
                dishes = listOf(
                    dish("$p-sn", "Sprout Chat", 150, "snack", "1 plate"),
                    dish("$p-sn", "Elaichi Tea", 60, "tea", "1 cup")
                )
            ),
            "dinner" to MessMeal(
                rice = rice("$p-di", "Jeera Rice", 260),
                roti = roti("$p-di"),
                dishes = listOf(
                    dish("$p-di", "Dal", 150, "dal"),
                    dish("$p-di", "Chicken Curry", 250, "chicken"),
                    dish("$p-di", "Paneer Bhurji", 260, "paneer"),
                    dish("$p-di", "Mix Boiled Vegetables", 90, "veg")
                )
            )
        )
    }

    private fun thursday(): Map<String, MessMeal> {
        val p = "thu"
        return mapOf(
            "breakfast" to MessMeal(
                dishes = listOf(
                    dish("$p-bf", "Puri", 240, "fried", "2 pc"),
                    dish("$p-bf", "Aludum", 180, "veg", "1 bowl"),
                    dish("$p-bf", "Cornflakes with Milk", 180, "dairy", "1 bowl"),
                    dish("$p-bf", "Banana", 105, "fruit", "1 pc"),
                    dish("$p-bf", "Tea", 60, "tea", "1 cup")
                )
            ),
            "lunch" to MessMeal(
                rice = rice("$p-lu", "Rice", 250),
                roti = roti("$p-lu"),
                dishes = listOf(
                    dish("$p-lu", "Dal", 150, "dal"),
                    dish("$p-lu", "Alu Pakudi Curry", 200, "veg"),
                    dish("$p-lu", "Alu Finger Chips", 220, "fried"),
                    dish("$p-lu", "Dahi Bundi", 150, "curd", "1 bowl"),
                    dish("$p-lu", "Mix Boiled Vegetables", 90, "veg")
                )
            ),
            "snacks" to MessMeal(
                dishes = listOf(
                    dish("$p-sn", "Alu Chop", 170, "fried", "2 pc"),
                    dish("$p-sn", "Green Chatni", 20, "salad"),
                    dish("$p-sn", "Tea", 60, "tea", "1 cup")
                )
            ),
            "dinner" to MessMeal(
                rice = rice("$p-di", "Rice", 250),
                roti = roti("$p-di"),
                dishes = listOf(
                    dish("$p-di", "Dal", 150, "dal"),
                    dish("$p-di", "Veg Tadka", 140, "veg"),
                    dish("$p-di", "Alu Bhaja", 180, "fried"),
                    dish("$p-di", "Mix Achar", 40, "snack", "1 tsp"),
                    dish("$p-di", "Mix Boiled Vegetables", 90, "veg")
                )
            )
        )
    }

    private fun friday(): Map<String, MessMeal> {
        val p = "fri"
        return mapOf(
            "breakfast" to MessMeal(
                dishes = listOf(
                    dish("$p-bf", "Veg Pasta", 260, "veg", "1 bowl"),
                    dish("$p-bf", "Bread", 70, "bread", "2 slice"),
                    dish("$p-bf", "Butter", 50, "dairy", "1 tsp"),
                    dish("$p-bf", "Jam", 40, "snack", "1 tsp"),
                    dish("$p-bf", "Boiled Egg", 156, "egg", "2 pc"),
                    dish("$p-bf", "Coffee", 60, "tea", "1 cup")
                )
            ),
            "lunch" to MessMeal(
                rice = rice("$p-lu", "Rice", 250),
                roti = roti("$p-lu"),
                dishes = listOf(
                    dish("$p-lu", "Dal", 150, "dal"),
                    dish("$p-lu", "Fish Besar (Potato)", 220, "fish"),
                    dish("$p-lu", "Paneer Tikka", 240, "paneer", "3 pc"),
                    dish("$p-lu", "Fryums", 120, "snack"),
                    dish("$p-lu", "Green Salad", 40, "salad"),
                    dish("$p-lu", "Mix Boiled Vegetables", 90, "veg")
                )
            ),
            "snacks" to MessMeal(
                dishes = listOf(
                    dish("$p-sn", "Happy Happy Biscuits", 150, "snack", "1 pkt"),
                    dish("$p-sn", "Masala Tea", 70, "tea", "1 cup")
                )
            ),
            // Biriyani day: no rice and roti on the poster, so no staple switch here.
            "dinner" to MessMeal(
                dishes = listOf(
                    dish("$p-di", "Veg Biriyani", 380, "biryani", "1 plate"),
                    dish("$p-di", "Chicken Biriyani", 450, "biryani", "1 plate"),
                    dish("$p-di", "Paneer Batar Masala", 300, "paneer"),
                    dish("$p-di", "Jaljeera", 50, "drink", "1 glass")
                )
            )
        )
    }

    private fun saturday(): Map<String, MessMeal> {
        val p = "sat"
        return mapOf(
            "breakfast" to MessMeal(
                dishes = listOf(
                    dish("$p-bf", "Idli", 160, "rice", "3 pc"),
                    dish("$p-bf", "Sambar", 120, "dal", "1 bowl"),
                    dish("$p-bf", "Chatni", 40, "salad"),
                    dish("$p-bf", "Cornflakes with Milk", 180, "dairy", "1 bowl"),
                    dish("$p-bf", "Banana", 105, "fruit", "1 pc"),
                    dish("$p-bf", "Tea", 60, "tea", "1 cup")
                )
            ),
            "lunch" to MessMeal(
                rice = rice("$p-lu", "Rice", 250),
                roti = roti("$p-lu"),
                dishes = listOf(
                    dish("$p-lu", "Channa Dal", 170, "dal"),
                    dish("$p-lu", "Dahi Kadi (Onion Pakudi)", 200, "curd"),
                    dish("$p-lu", "Alu Chokha", 150, "veg"),
                    dish("$p-lu", "Kala Chana Curry", 190, "dal"),
                    dish("$p-lu", "Mix Boiled Vegetables", 90, "veg")
                )
            ),
            "snacks" to MessMeal(
                dishes = listOf(
                    dish("$p-sn", "Pani Puri", 200, "snack", "5 pc"),
                    dish("$p-sn", "Coffee", 60, "tea", "1 cup")
                )
            ),
            "dinner" to MessMeal(
                rice = rice("$p-di", "Rice", 250),
                roti = roti("$p-di"),
                dishes = listOf(
                    dish("$p-di", "Dal", 150, "dal"),
                    dish("$p-di", "Chicken Muglai", 280, "chicken"),
                    dish("$p-di", "Kadhai Paneer", 300, "paneer"),
                    dish("$p-di", "Mix Boiled Vegetables", 90, "veg")
                )
            )
        )
    }

    private fun sunday(): Map<String, MessMeal> {
        val p = "sun"
        return mapOf(
            "breakfast" to MessMeal(
                dishes = listOf(
                    dish("$p-bf", "Dosa", 180, "rice", "1 pc"),
                    dish("$p-bf", "Sambar", 120, "dal", "1 bowl"),
                    dish("$p-bf", "Chatni", 40, "salad"),
                    dish("$p-bf", "Bread Butter", 110, "bread", "1 slice"),
                    dish("$p-bf", "Jam", 40, "snack", "1 tsp")
                )
            ),
            "lunch" to MessMeal(
                rice = rice("$p-lu", "Green Peas Palau", 300),
                roti = roti("$p-lu"),
                dishes = listOf(
                    dish("$p-lu", "Dal Fry", 170, "dal"),
                    dish("$p-lu", "Egg Curry", 180, "egg"),
                    dish("$p-lu", "Manchurian", 240, "fried"),
                    dish("$p-lu", "Tomato Chatni", 30, "salad")
                )
            ),
            "snacks" to MessMeal(
                dishes = listOf(
                    dish("$p-sn", "Pakodi", 220, "fried", "1 plate"),
                    dish("$p-sn", "Masala Tea", 70, "tea", "1 cup")
                )
            ),
            "dinner" to MessMeal(
                rice = rice("$p-di", "Rice", 250),
                roti = roti("$p-di"),
                dishes = listOf(
                    dish("$p-di", "Dal", 150, "dal"),
                    dish("$p-di", "Chilli Chicken", 260, "chicken"),
                    dish("$p-di", "Chilli Paneer", 280, "paneer"),
                    dish("$p-di", "Fryums", 120, "snack"),
                    dish("$p-di", "Mix Boiled Vegetables", 90, "veg")
                )
            )
        )
    }

    /** A dish he adds himself: same estimate treatment, macros from the vegetable split. */
    /**
     * A meal typed or pasted as text, the way a new menu actually reaches him: the mess posts a
     * list, he copies it, and the app turns it into dishes.
     *
     * One dish a line. A number on the line is its kcal ("Poha 180", "Poha - 180 kcal"). Without a
     * number the dish is looked up in the food list by name or alias and takes that figure; a dish
     * that matches nothing comes in at 0, so a missing figure is visible instead of quietly guessed.
     * A line starting with # is a comment, and blank lines are skipped.
     */
    private val TRAILING_KCAL = Regex("(?i)[\\s,\\-–—]*(\\d{2,4})\\s*(?:kcal|cal)?\\s*$")

    /**
     * The food this dish name refers to, if the app already knows one: exact name first, then an
     * alias, then a loose contains either way. One matcher, so a pasted dish and a scanned dish
     * resolve the same way.
     */
    fun matchFood(name: String, foods: List<FoodItem>): FoodItem? {
        val wanted = name.trim()
        if (wanted.isEmpty()) return null
        return foods.firstOrNull { it.name.equals(wanted, ignoreCase = true) }
            ?: foods.firstOrNull { f -> f.aliases.any { it.equals(wanted, ignoreCase = true) } }
            ?: foods.firstOrNull { f ->
                f.name.contains(wanted, ignoreCase = true) || wanted.contains(f.name, ignoreCase = true)
            }
    }

    /** A dish whose figures are the model's estimate, marked so the screen can say so. */
    fun estimatedDish(
        name: String,
        kcal: Int,
        protein: Double,
        carbs: Double,
        fat: Double,
        stamp: Long,
        unit: String = "1 serving"
    ): MessDish = MessDish(
        id = "mess:est-${slug(name)}-$stamp",
        name = name,
        kcal = kcal,
        protein = protein,
        carbs = carbs,
        fat = fat,
        unit = unit,
        estimated = true
    )

    /** A dish built from a food the app knows, so it carries that food's own macros. */
    fun dishFromFood(food: FoodItem, name: String, stamp: Long): MessDish = MessDish(
        id = "mess:food-${slug(name)}-$stamp",
        name = name,
        kcal = food.kcal,
        protein = food.protein,
        carbs = food.carbs,
        fat = food.fat,
        unit = food.unitLabel.ifBlank { "1 serving" }
    )

    fun parseDishLines(text: String, foods: List<FoodItem>, stamp: Long): List<MessDish> {
        val out = mutableListOf<MessDish>()
        text.lineSequence().forEachIndexed { index, rawLine ->
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith("#")) return@forEachIndexed
            val match = TRAILING_KCAL.find(line)
            val explicit = match?.groupValues?.get(1)?.toIntOrNull()
            val name = (if (match != null) line.substring(0, match.range.first) else line)
                .trim().trim('-', '–', '—', ',').trim()
            if (name.isEmpty()) return@forEachIndexed
            val food = matchFood(name, foods)
            out += if (explicit == null && food != null) {
                dishFromFood(food, name, stamp + index)
            } else {
                customDish(
                    name = name,
                    kcal = explicit ?: food?.kcal ?: 0,
                    stamp = stamp + index,
                    unit = food?.unitLabel?.takeIf { it.isNotBlank() } ?: "1 serving"
                )
            }
        }
        return out
    }

    fun customDish(name: String, kcal: Int, stamp: Long, unit: String = "1 serving"): MessDish =
        dish("custom-$stamp", name, kcal, "veg", unit)

    // ---------------------------------------------------------------- json

    private fun dishJson(d: MessDish) = JSONObject().apply {
        if (d.estimated) put("estimated", true)
        put("id", d.id)
        put("name", d.name)
        put("kcal", d.kcal)
        put("protein", d.protein)
        put("carbs", d.carbs)
        put("fat", d.fat)
        put("unit", d.unit)
    }

    private fun dishOf(o: JSONObject) = MessDish(
        estimated = o.optBoolean("estimated", false),
        id = o.optString("id", ""),
        name = o.optString("name", ""),
        kcal = o.optInt("kcal", 0),
        protein = o.optDouble("protein", 0.0),
        carbs = o.optDouble("carbs", 0.0),
        fat = o.optDouble("fat", 0.0),
        unit = o.optString("unit", "1 serving")
    )

    private fun dishList(arr: JSONArray?): List<MessDish> {
        if (arr == null) return emptyList()
        return (0 until arr.length()).mapNotNull { arr.optJSONObject(it)?.let(::dishOf) }
    }

    private fun slug(name: String): String =
        name.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-')

    private fun round1(value: Double): Double = (value * 10).roundToInt() / 10.0
}
