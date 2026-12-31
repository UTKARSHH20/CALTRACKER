package com.onlynaren.openmycaltracker.data

import org.json.JSONArray
import org.json.JSONObject

/**
 * Reading the mess menu board from a photo.
 *
 * The same rule as the paste parser and the food scan: the model transcribes, it does not invent.
 * A dish it can read comes in with its name, a figure only if the board prints one, and nothing
 * else - no estimated calories, no "probably rice" filling a gap. Anything without a printed
 * figure arrives at 0 so he can see what needs one, and anything unreadable is left out rather
 * than guessed at.
 */
const val MESS_BOARD_PROMPT =
    "You are looking at a photo of a hostel mess menu board, photographed on a phone: it may be at " +
        "an angle, behind glass, or lit badly. Read the whole board. " +
        "It lists days of the week, each with up to four meals: breakfast, lunch, snacks and dinner. " +
        "Transcribe the dishes exactly as printed, one entry per dish, in the everyday words on the " +
        "board. Do not invent, translate, correct, merge or complete anything. If a word cannot be " +
        "read, leave that dish out. If a whole meal cannot be read, give it an empty list. " +
        "If the board prints a calorie figure beside a dish, include it as a number; if it does not, " +
        "use null. Never estimate a calorie figure and never add one that is not printed. " +
        "Reply with JSON only, no prose and no markdown fences, in exactly this shape: " +
        "{\"days\":[{\"day\":\"Monday\",\"meals\":{\"breakfast\":[\"Poha\",{\"name\":\"Rice\",\"kcal\":260}],\"lunch\":[],\"snacks\":[],\"dinner\":[]}}]}. " +
        "Day names in English, meals only those four keys. " +
        "If the photo is not a menu board, reply with {\"days\":[]}."

/** The model's estimate for a dish it could not place, from the name and a mess portion. */
data class EstimatedMacros(
    val kcal: Int,
    val protein: Double,
    val carbs: Double,
    val fat: Double
)

/** Asks the model for figures only for the dishes the food list could not place. */
const val MESS_ESTIMATE_PROMPT =
    "You are estimating the nutrition of dishes served in an Indian hostel mess, at the portion a " +
        "mess serves one person. For each dish name in the list, give its calories, protein, " +
        "carbohydrate and fat for that single serving. Use typical Indian mess portions: a katori " +
        "is about 150 ml, a plate of rice about 200 g, two rotis, one piece of a fried snack. " +
        "These are estimates and will be shown as estimates, so be reasonable rather than precise. " +
        "Reply with JSON only, no prose and no markdown fences, as an array of objects with exactly " +
        "these keys: name (string, exactly as given), kcal (number), protein (number of grams), " +
        "carbs (number of grams), fat (number of grams). " +
        "If a name is not a food at all, leave it out. Dishes to estimate: "

/** One dish as the board prints it. [kcal] is null when the board printed no figure. */
data class BoardDish(val name: String, val kcal: Int?)

/** What a scan produced, with the counts the screen needs to be honest about. */
data class BoardScanResult(
    val week: Map<Int, Map<String, MessMeal>>,
    val dishCount: Int,
    /** Dishes whose figure came from a food the app already knows. */
    val matched: Int,
    /** Dishes whose figure is the model's estimate, marked as one wherever it shows. */
    val estimated: Int,
    /** Dishes still without a figure, because the estimate pass did not answer for them. */
    val unmatched: List<String>,
    val daysRead: Int
)

private val DAY_NAMES = listOf("monday", "tuesday", "wednesday", "thursday", "friday", "saturday", "sunday")
private val DAY_SHORT = listOf("mon", "tue", "wed", "thu", "fri", "sat", "sun")
private val MEAL_KEYS = listOf("breakfast", "lunch", "snacks", "dinner")

private fun dayIndex(raw: String?): Int? {
    val text = raw?.trim()?.lowercase() ?: return null
    if (text.isEmpty()) return null
    text.toIntOrNull()?.let { n ->
        // Both conventions appear in the wild; 1-7 is Sunday-first, 0-6 is Monday-first, which is
        // what the app stores.
        if (n in 0..6) return n
        if (n in 1..7) return (n - 1) % 7
    }
    DAY_NAMES.indexOfFirst { text == it || text.startsWith(it.take(3)) }.let { if (it >= 0) return it }
    DAY_SHORT.indexOfFirst { text.startsWith(it) }.let { if (it >= 0) return it }
    return null
}

private fun mealKey(raw: String?): String? {
    val text = raw?.trim()?.lowercase() ?: return null
    if (text.isEmpty()) return null
    return MEAL_KEYS.firstOrNull { text == it || text.contains(it) }
        ?: if (text.contains("snack")) "snacks" else null
}

/**
 * The model's reply, read tolerantly: prose or fences around the JSON are stripped, a day it names
 * twice is merged, and a dish written as a bare string or as an object both work. Anything it got
 * wrong in shape is dropped rather than repaired into a dish that does not exist.
 */
fun parseBoardResponse(text: String): Map<Int, Map<String, List<BoardDish>>> {
    val start = text.indexOf('{')
    val end = text.lastIndexOf('}')
    if (start < 0 || end <= start) return emptyMap()
    val root = runCatching { JSONObject(text.substring(start, end + 1)) }.getOrNull() ?: return emptyMap()
    val days = root.optJSONArray("days") ?: return emptyMap()
    val out = mutableMapOf<Int, MutableMap<String, MutableList<BoardDish>>>()
    for (i in 0 until days.length()) {
        val dayObj = days.optJSONObject(i) ?: continue
        val index = dayIndex(dayObj.optString("day")) ?: continue
        val meals = dayObj.optJSONObject("meals") ?: continue
        val dayMap = out.getOrPut(index) { mutableMapOf() }
        val keys = meals.keys()
        while (keys.hasNext()) {
            val rawKey = keys.next()
            val key = mealKey(rawKey) ?: continue
            val arr = meals.optJSONArray(rawKey) ?: continue
            val bucket = dayMap.getOrPut(key) { mutableListOf() }
            for (j in 0 until arr.length()) {
                val entry = arr.opt(j)
                val dish = when (entry) {
                    is String -> BoardDish(entry.trim(), null)
                    is JSONObject -> {
                        val name = (entry.optString("name").ifBlank { entry.optString("dish") })
                            .ifBlank { entry.optString("item") }.trim()
                        val kcal = when (val raw = entry.opt("kcal") ?: entry.opt("calories")) {
                            is Number -> raw.toInt()
                            is String -> raw.filter { it.isDigit() }.toIntOrNull()
                            else -> null
                        }
                        BoardDish(name, kcal?.takeIf { it > 0 })
                    }
                    else -> null
                }
                if (dish != null && dish.name.isNotBlank()) bucket += dish
            }
        }
    }
    return out
}

/**
 * The model's estimate reply, read the same tolerant way as the board: prose and fences stripped,
 * a number written as a string accepted, a dish it skipped simply absent.
 */
fun parseEstimateResponse(text: String): Map<String, EstimatedMacros> {
    val start = text.indexOf('[')
    val end = text.lastIndexOf(']')
    if (start < 0 || end <= start) return emptyMap()
    val arr = runCatching { JSONArray(text.substring(start, end + 1)) }.getOrNull() ?: return emptyMap()
    val out = mutableMapOf<String, EstimatedMacros>()
    for (i in 0 until arr.length()) {
        val o = arr.optJSONObject(i) ?: continue
        val name = o.optString("name").trim()
        if (name.isEmpty()) continue
        fun num(key: String): Double = when (val raw = o.opt(key)) {
            is Number -> raw.toDouble()
            is String -> raw.filter { it.isDigit() || it == '.' }.toDoubleOrNull() ?: 0.0
            else -> 0.0
        }
        val kcal = num("kcal").toInt()
        if (kcal <= 0) continue
        out[name.lowercase()] = EstimatedMacros(
            kcal = kcal,
            protein = num("protein"),
            carbs = num("carbs"),
            fat = num("fat")
        )
    }
    return out
}

/** The parsed board as the week the app stores, one meal per key, dishes with the figures printed. */
fun boardToWeek(
    parsed: Map<Int, Map<String, List<BoardDish>>>,
    foods: List<FoodItem> = emptyList(),
    estimates: Map<String, EstimatedMacros> = emptyMap(),
    stamp: Long = System.currentTimeMillis()
): Map<Int, Map<String, MessMeal>> {
    val out = mutableMapOf<Int, Map<String, MessMeal>>()
    var seq = 0
    parsed.forEach { (day, meals) ->
        val built = mutableMapOf<String, MessMeal>()
        MEAL_KEYS.forEach { key ->
            val dishes = meals[key].orEmpty()
            if (dishes.isEmpty()) return@forEach
            var rice: MessDish? = null
            var roti: MessDish? = null
            val rest = mutableListOf<MessDish>()
            dishes.forEach { dish ->
                seq += 1
                // A figure printed on the board is the board's word and is kept. Without one, the
                // dish is looked up in the food list - name, then alias - and takes that food's own
                // kcal and macros. A dish nothing knows stays at 0 and is reported as unmatched.
                val food = if (dish.kcal == null) MessMenu.matchFood(dish.name, foods) else null
                val estimate = if (dish.kcal == null && food == null) {
                    estimates[dish.name.lowercase()]
                } else null
                val built = when {
                    food != null -> MessMenu.dishFromFood(food, dish.name, stamp + seq)
                    estimate != null -> MessMenu.estimatedDish(
                        name = dish.name,
                        kcal = estimate.kcal,
                        protein = estimate.protein,
                        carbs = estimate.carbs,
                        fat = estimate.fat,
                        stamp = stamp + seq
                    )
                    else -> MessMenu.customDish(
                        name = dish.name,
                        kcal = dish.kcal ?: 0,
                        stamp = stamp + seq,
                        unit = "1 serving"
                    )
                }
                when {
                    dish.name.equals("rice", ignoreCase = true) -> rice = built
                    dish.name.equals("roti", ignoreCase = true) ||
                        dish.name.equals("chapati", ignoreCase = true) -> roti = built
                    else -> rest += built
                }
            }
            built[key] = MessMeal(dishes = rest, rice = rice, roti = roti)
        }
        if (built.isNotEmpty()) out[day] = built
    }
    return out
}

/** Reads a photo of the board into a week. Nothing is stored until the screen applies it. */
fun scanMessBoard(
    image: VisionImage,
    apiKey: String,
    foods: List<FoodItem> = emptyList(),
    model: String? = null,
    provider: VisionProvider = GemmaVisionProvider,
    transport: PhotoScanTransport = HttpUrlConnectionTransport()
): BoardScanResult {
    val key = apiKey.trim()
    if (key.isEmpty()) {
        throw PhotoScanError(PhotoScanErrorCode.NO_KEY, "Add your own API key in Settings first.")
    }
    val chosenModel = model?.trim()?.takeIf { it.isNotEmpty() } ?: provider.defaultModel
    val request = provider.buildRequest(chosenModel, image, MESS_BOARD_PROMPT, key)
    val response = try {
        transport.post(request.url, request.headers, request.body)
    } catch (error: Exception) {
        throw PhotoScanError(
            PhotoScanErrorCode.NETWORK,
            "Could not reach the model. Check your connection and try again."
        )
    }
    if (response.status == 401 || response.status == 403) {
        throw PhotoScanError(PhotoScanErrorCode.AUTH, "Google rejected that API key. Check it in Settings.")
    }
    if (response.status == 429) {
        throw PhotoScanError(
            PhotoScanErrorCode.RATE,
            "The model is rate limited right now. Wait a minute and try again."
        )
    }
    if (response.status !in 200..299) {
        throw PhotoScanError(
            PhotoScanErrorCode.BAD_RESPONSE,
            "The model returned an error (HTTP ${response.status})."
        )
    }
    val text = provider.textFromResponse(response.body)
    val parsed = parseBoardResponse(text)
    if (parsed.isEmpty()) {
        throw PhotoScanError(
            PhotoScanErrorCode.NO_FOOD,
            "No menu could be read in that photo. Get the whole board in frame, straight on, and try again."
        )
    }
    val dishes = parsed.values.flatMap { it.values }.flatten()
    val needsFigure = dishes
        .filter { it.kcal == null && MessMenu.matchFood(it.name, foods) == null }
        .map { it.name }
        .distinct()

    // Second pass: the model estimates only the dishes the food list could not place. A dish with
    // a figure printed on the board, or one the app already knows, is never sent.
    val estimates = if (needsFigure.isEmpty()) {
        emptyMap()
    } else {
        val request = provider.buildRequest(
            chosenModel,
            image,
            MESS_ESTIMATE_PROMPT + needsFigure.joinToString("; "),
            key
        )
        val estimateResponse = runCatching { transport.post(request.url, request.headers, request.body) }
            .getOrNull()
        if (estimateResponse != null && estimateResponse.status in 200..299) {
            parseEstimateResponse(provider.textFromResponse(estimateResponse.body))
        } else {
            emptyMap()
        }
    }

    val week = boardToWeek(parsed, foods, estimates)
    val matched = dishes.count { it.kcal != null || MessMenu.matchFood(it.name, foods) != null }
    val estimated = dishes.count { dish ->
        dish.kcal == null && MessMenu.matchFood(dish.name, foods) == null &&
            estimates.containsKey(dish.name.lowercase())
    }
    val unmatched = dishes
        .filter { dish ->
            dish.kcal == null && MessMenu.matchFood(dish.name, foods) == null &&
                !estimates.containsKey(dish.name.lowercase())
        }
        .map { it.name }
        .distinct()
    return BoardScanResult(
        week = week,
        dishCount = dishes.size,
        matched = matched,
        estimated = estimated,
        unmatched = unmatched,
        daysRead = week.size
    )
}
