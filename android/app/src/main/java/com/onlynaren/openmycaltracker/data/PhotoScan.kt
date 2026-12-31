package com.onlynaren.openmycaltracker.data

import com.onlynaren.openmycaltracker.engine.scaleMacros
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Photo food scanning: recognition only, ported from the web app's `src/engine/photoScan.ts`.
 *
 * The vision model is asked to name the foods in a photo and estimate the portion. It is NOT
 * trusted for calories or macros. Its names are matched against the app's own food table (and the
 * user's custom foods), and the numbers come from there. Only when nothing matches does the
 * model's own estimate get used, and every item built that way is labelled [ScanSource.ESTIMATE]
 * so the screen can say so.
 *
 * Nothing here logs anything. [buildPhotoLogEntries] is called by the review screen after the
 * person has looked at the list, which is the only path from a photo to a log entry.
 *
 * The matching rule, the parser and the prompt are kept line for line with the web version, and
 * `PhotoScanTest` mirrors the web's `photoScan.test.ts` cases, so a rule change on one platform
 * fails the other's tests.
 */

const val PHOTO_SCAN_PROVIDER_ID = "gemma-ai-studio"

/**
 * Google's Gemma docs, "Run Gemma with the Gemini API": the Gemini API hosts `gemma-4-26b-a4b-it`
 * and `gemma-4-31b-it`, both taking image input through `generateContent`. The 26B MoE is the
 * default because it is the lighter of the two on quota.
 */
const val PHOTO_SCAN_DEFAULT_MODEL = "gemma-4-26b-a4b-it"
val PHOTO_SCAN_MODELS = listOf("gemma-4-26b-a4b-it", "gemma-4-31b-it")
const val PHOTO_SCAN_KEY_URL = "https://aistudio.google.com/apikey"

/** Where the key is kept: device preferences, deliberately outside the JSON backup. */
const val PHOTO_SCAN_KEY_PREF = "photo_scan_key"

const val RECOGNITION_PROMPT =
    "You are looking at a photo of food. Identify every distinct food and drink you can see. " +
        "For each one, estimate the portion actually shown, in grams. " +
        "Use the everyday Indian name for the dish when it is Indian (for example \"masala dosa\", " +
        "\"sambar\", \"paneer butter masala\", \"curd rice\", \"chapati\"). Keep names short and singular. " +
        "If you can see how many pieces there are, put the count in the name, for example \"2 idli\". " +
        "Do not describe the photo. Do not give advice. Do not add notes. " +
        "Reply with JSON only, no prose and no markdown fences, as an array of objects with exactly " +
        "these keys: name (string), grams (number), confidence (number 0 to 1). " +
        "If the photo shows no food at all, reply with []. " +
        "Example: [{\"name\":\"masala dosa\",\"grams\":180,\"confidence\":0.8},{\"name\":\"sambar\",\"grams\":120,\"confidence\":0.6}]"

/** The four macros plus fiber, as a photo row carries them. */
data class PhotoMacros(
    val kcal: Int,
    val protein: Double,
    val carbs: Double,
    val fat: Double,
    val fiber: Double
) {
    companion object {
        val ZERO = PhotoMacros(0, 0.0, 0.0, 0.0, 0.0)
    }
}

/** Base64 of the image bytes, no `data:` prefix. */
data class VisionImage(val base64: String, val mimeType: String)

data class VisionRequest(
    val url: String,
    val headers: Map<String, String>,
    val body: String
)

/**
 * One vision model. Adding another means writing one more object here and adding its id to the
 * Settings picker; the prompt, the parser, the matching and the review screen do not change.
 */
interface VisionProvider {
    val id: String
    val label: String
    val defaultModel: String
    val keyUrl: String
    val docsUrl: String
    fun buildRequest(model: String, image: VisionImage, prompt: String, apiKey: String): VisionRequest
    fun textFromResponse(payload: String): String
}

/**
 * Auth is the `x-goog-api-key` header, which is what Google's Gemini API reference documents, so
 * the key never lands in a URL, a referrer or a proxy log. `?key=` is the older alternative and is
 * deliberately not used.
 */
object GemmaVisionProvider : VisionProvider {
    private const val BASE = "https://generativelanguage.googleapis.com/v1beta/models"

    override val id: String = PHOTO_SCAN_PROVIDER_ID
    override val label: String = "Gemma 4 (Google AI Studio)"
    override val defaultModel: String = PHOTO_SCAN_DEFAULT_MODEL
    override val keyUrl: String = PHOTO_SCAN_KEY_URL
    override val docsUrl: String = "https://gemma.ai/deployment/gemini-api/"

    override fun buildRequest(
        model: String,
        image: VisionImage,
        prompt: String,
        apiKey: String
    ): VisionRequest {
        val parts = JSONArray().apply {
            put(
                JSONObject().apply {
                    put(
                        "inline_data",
                        JSONObject().apply {
                            put("mime_type", image.mimeType)
                            put("data", image.base64)
                        }
                    )
                }
            )
            put(JSONObject().put("text", prompt))
        }
        val body = JSONObject().apply {
            put(
                "contents",
                JSONArray().put(
                    JSONObject().apply {
                        put("role", "user")
                        put("parts", parts)
                    }
                )
            )
            // Recognition only: a short, factual answer. Thinking costs quota and buys nothing here.
            put(
                "generationConfig",
                JSONObject().apply {
                    put("temperature", 0.2)
                    put("maxOutputTokens", 1024)
                    put("thinkingConfig", JSONObject().put("thinkingLevel", "minimal"))
                }
            )
        }
        return VisionRequest(
            url = "$BASE/${URLEncoder.encode(model, "UTF-8")}:generateContent",
            headers = mapOf(
                "Content-Type" to "application/json",
                "x-goog-api-key" to apiKey
            ),
            body = body.toString()
        )
    }

    override fun textFromResponse(payload: String): String {
        val root = runCatching { JSONObject(payload) }.getOrNull() ?: return ""
        val candidates = root.optJSONArray("candidates") ?: return ""
        if (candidates.length() == 0) return ""
        val parts = candidates.optJSONObject(0)?.optJSONObject("content")?.optJSONArray("parts") ?: return ""
        return buildList {
            for (i in 0 until parts.length()) {
                val text = parts.optJSONObject(i)?.optString("text", "") ?: ""
                if (text.isNotEmpty()) add(text)
            }
        }.joinToString("\n").trim()
    }
}

val VISION_PROVIDERS: Map<String, VisionProvider> = mapOf(PHOTO_SCAN_PROVIDER_ID to GemmaVisionProvider)

fun visionProvider(id: String?): VisionProvider = VISION_PROVIDERS[id] ?: GemmaVisionProvider

data class RecognisedFood(
    val name: String,
    val grams: Double,
    val confidence: Double? = null,
    /** The model's own macros for the portion it named, used only when nothing in the table matches. */
    val modelMacros: PhotoMacros? = null
)

enum class ScanSource { LIBRARY, CUSTOM, ESTIMATE }

data class ScanItem(
    val key: String,
    /** What the model called it. */
    val name: String,
    val grams: Double,
    val source: ScanSource,
    val foodId: String? = null,
    /** The food name to show: the matched table entry, or the model's name for an estimate. */
    val displayName: String,
    val macros: PhotoMacros,
    val confidence: Double? = null,
    val included: Boolean = true
)

enum class PhotoScanErrorCode { NO_KEY, AUTH, RATE, NETWORK, BAD_RESPONSE, NO_FOOD }

class PhotoScanError(
    val code: PhotoScanErrorCode,
    message: String
) : Exception(message)

private const val MAX_ITEMS = 12
private const val MAX_GRAMS = 2000.0

private fun num(value: Any?): Double? = when (value) {
    is Number -> value.toDouble().takeIf { it.isFinite() }
    is String -> {
        val cleaned = value.replace(Regex("[^0-9.\\-]"), "")
        cleaned.toDoubleOrNull()
    }
    else -> null
}

private fun cleanName(value: String?): String =
    value?.replace(Regex("\\s+"), " ")?.trim()?.take(80) ?: ""

private fun macrosFrom(raw: JSONObject): PhotoMacros? {
    val kcal = num(raw.opt("kcal")) ?: num(raw.opt("calories")) ?: num(raw.opt("energy"))
    val protein = num(raw.opt("protein")) ?: num(raw.opt("protein_g"))
    val carbs = num(raw.opt("carbs")) ?: num(raw.opt("carbohydrate")) ?: num(raw.opt("carbs_g"))
    val fat = num(raw.opt("fat")) ?: num(raw.opt("fat_g"))
    val fiber = num(raw.opt("fiber")) ?: num(raw.opt("fiber_g"))
    if (kcal == null && protein == null && carbs == null && fat == null) return null
    fun safe(v: Double?): Double =
        if (v != null && v >= 0 && v < 5000) (v * 10).roundToInt() / 10.0 else 0.0
    val p = safe(protein)
    val c = safe(carbs)
    val f = safe(fat)
    val k = if (kcal != null && kcal >= 0 && kcal < 20000) kcal.roundToInt() else (p * 4 + c * 4 + f * 9).roundToInt()
    return PhotoMacros(k, p, c, f, safe(fiber))
}

/** Pulls the first JSON array (or `{items: [...]}`) out of whatever the model wrapped it in. */
private fun extractJsonArray(text: String): JSONArray? {
    val trimmed = text.trim().replace(Regex("^```(?:json)?", RegexOption.IGNORE_CASE), "")
        .replace(Regex("```$"), "").trim()
    val attempts = mutableListOf<String>()
    attempts.add(trimmed)
    val arrayStart = trimmed.indexOf('[')
    val arrayEnd = trimmed.lastIndexOf(']')
    if (arrayStart >= 0 && arrayEnd > arrayStart) attempts.add(trimmed.substring(arrayStart, arrayEnd + 1))
    val objectStart = trimmed.indexOf('{')
    val objectEnd = trimmed.lastIndexOf('}')
    if (objectStart >= 0 && objectEnd > objectStart) {
        val obj = trimmed.substring(objectStart, objectEnd + 1)
        attempts.add(obj)
        attempts.add("[$obj]")
    }
    for (attempt in attempts) {
        val parsed = runCatching { JSONArray(attempt) }.getOrNull()
        if (parsed != null) return parsed
        val obj = runCatching { JSONObject(attempt) }.getOrNull() ?: continue
        for (key in listOf("items", "foods", "results", "food")) {
            val arr = obj.optJSONArray(key)
            if (arr != null) return arr
        }
    }
    return null
}

/**
 * Turns the model's reply into foods we can work with. Anything unusable is dropped rather than
 * guessed at; a reply with nothing usable throws, so the screen can say the photo could not be
 * read instead of showing an empty list.
 */
fun parseRecognition(text: String): List<RecognisedFood> {
    val raw = extractJsonArray(text)
        ?: throw PhotoScanError(
            PhotoScanErrorCode.BAD_RESPONSE,
            "The model replied with something that is not a list of foods."
        )
    val items = mutableListOf<RecognisedFood>()
    for (i in 0 until raw.length()) {
        val entry = raw.optJSONObject(i) ?: continue
        val name = cleanName(
            entry.optString("name").ifEmpty {
                entry.optString("food").ifEmpty { entry.optString("label") }
            }
        )
        if (name.isEmpty()) continue
        val gramsRaw = num(entry.opt("grams")) ?: num(entry.opt("gram"))
            ?: num(entry.opt("weight")) ?: num(entry.opt("portion_g"))
        val grams = min(MAX_GRAMS, max(1.0, gramsRaw ?: 100.0)).roundToInt().toDouble()
        val confidenceRaw = num(entry.opt("confidence"))
        val confidence = confidenceRaw?.let { min(1.0, max(0.0, (it * 100).roundToInt() / 100.0)) }
        items.add(RecognisedFood(name, grams, confidence, macrosFrom(entry)))
        if (items.size >= MAX_ITEMS) break
    }
    if (items.isEmpty()) {
        throw PhotoScanError(PhotoScanErrorCode.NO_FOOD, "No food was recognised in that photo.")
    }
    return items
}

private val STOPWORDS = setOf(
    "a", "an", "and", "with", "of", "the", "one", "two", "three", "piece", "pieces", "pcs", "pc",
    "cup", "bowl", "plate", "serving", "servings", "small", "medium", "large", "hot", "fresh",
    "homemade", "home", "made", "style", "some", "few"
)

private fun normaliseText(text: String): String =
    text.lowercase().replace(Regex("[^a-z0-9\\s]"), " ").replace(Regex("\\s+"), " ").trim()

/** Words that say nothing about which food it is. Numbers go too: the portion is a separate field. */
private fun tokens(text: String): List<String> =
    normaliseText(text).split(' ').filter { it.isNotEmpty() && it !in STOPWORDS && !Regex("^\\d+$").matches(it) }

/** Every word of a name, stopwords kept: used for position, where "plate idli" must not become "idli". */
private fun words(text: String): List<String> =
    normaliseText(text).split(' ').filter { it.isNotEmpty() && !Regex("^\\d+$").matches(it) }

/**
 * A food answers to its name, its aliases, and whatever sits inside brackets in either:
 * "Curd Rice (Thayir Sadam)" answers to "curd rice" and to "thayir sadam".
 */
private fun foodKeys(food: FoodItem): List<String> {
    val keys = mutableListOf<String>()
    for (raw in listOf(food.name) + food.aliases) {
        val whole = normaliseText(raw)
        if (whole.isNotEmpty()) keys.add(whole)
        for (match in Regex("\\(([^)]*)\\)").findAll(raw)) {
            val inner = normaliseText(match.groupValues[1])
            if (inner.isNotEmpty()) keys.add(inner)
        }
    }
    return keys
}

/** True when `needle` appears as an unbroken run inside `haystack`; returns the start index or -1. */
private fun containsRun(haystack: List<String>, needle: List<String>): Int {
    if (needle.isEmpty() || needle.size > haystack.size) return -1
    for (start in 0..(haystack.size - needle.size)) {
        var hit = true
        for (i in needle.indices) {
            if (haystack[start + i] != needle[i]) {
                hit = false
                break
            }
        }
        if (hit) return start
    }
    return -1
}

/** The dish's own headline: "Idli (Steamed)" -> "idli", "Chapati / Phulka" -> "chapati". */
private fun headline(food: FoodItem): String =
    normaliseText(food.name.split(Regex("[(/,]")).first())

private fun compareScores(a: List<Int>, b: List<Int>): Int {
    for (i in a.indices) {
        if (a[i] != b[i]) return a[i] - b[i]
    }
    return 0
}

/**
 * Matching rule, in order, first hit wins:
 *   1. the recognised name equals a food name, alias or bracketed alias exactly, after normalising
 *      case and punctuation ("thayir sadam" -> "Curd Rice (Thayir Sadam)");
 *   2. the recognised name equals a food's headline: its name up to the first bracket, slash or
 *      comma, so "idli" -> "Idli (Steamed)" and "chapati" -> "Chapati / Phulka (...)";
 *   3. the recognised words appear as an unbroken run inside a food's name or alias, and one clear
 *      winner beats every other food on fewest extra words, then shortest name. A tie means the
 *      name is ambiguous ("dosa" alone), and an ambiguous name is treated as no match.
 * Otherwise there is no match and the item stays a model estimate. Erring towards "no match" is
 * deliberate: a wrong match would put the wrong macros in the log with no warning on the row, and
 * the review screen lets the person point the row at the right table entry in one tap.
 */
/**
 * The name the model gives a dish, ready to be looked up: "3 pizza toast" and "2 milkshakes"
 * are the same dish as "pizza toast" and "milkshake".
 */
internal fun normalizeDishName(raw: String): String {
    var text = normaliseText(raw)
    text = text.replace(Regex("^\\d+\\s*(x|nos?\\.?)?\\s*"), "")
    val stop = setOf("a", "an", "the", "of", "with", "and", "some", "one", "two", "three", "four")
    val kept = text.split(' ')
        .filter { it.isNotEmpty() && it !in stop }
        .map { word -> if (word.length > 3 && word.endsWith("s")) word.dropLast(1) else word }
    return kept.joinToString(" ")
}

fun findFoodForName(name: String, foods: List<FoodItem>): FoodItem? {
    val cleaned = normalizeDishName(name)
    val full = normaliseText(cleaned)
    val nameTokens = tokens(cleaned)
    if (full.isEmpty() || nameTokens.isEmpty()) return null

    var exact: FoodItem? = null
    for (food in foods) {
        for (key in foodKeys(food)) {
            if (key == full) {
                if (exact == null || (food.isCustom && !exact.isCustom)) exact = food
            }
        }
    }
    if (exact != null) return exact

    val bare = nameTokens.joinToString(" ")
    val headlineMatches = foods.filter { food ->
        val head = headline(food)
        head.isNotEmpty() && (head == full || head == bare)
    }
    if (headlineMatches.size == 1) return headlineMatches[0]
    if (headlineMatches.size > 1) {
        val custom = headlineMatches.filter { it.isCustom }
        return if (custom.size == 1) custom[0] else null
    }

    val longest = nameTokens.maxOf { it.length }
    if (longest < 4) return null

    val scored = mutableListOf<Pair<FoodItem, List<Int>>>()
    for (food in foods) {
        var best: List<Int>? = null
        for (key in foodKeys(food)) {
            val keyWords = words(key)
            val start = containsRun(keyWords, nameTokens)
            if (start < 0) continue
            val score = listOf(keyWords.size - nameTokens.size, key.length, start)
            if (best == null || compareScores(score, best) < 0) best = score
        }
        if (best != null) scored.add(food to best)
    }
    if (scored.isEmpty()) {
        // Last resort: the dish name contains a food's own name ("pizza" inside "pizza toast").
        // The longest such name wins, and it has to be a real word, not a fragment.
        var best: FoodItem? = null
        var bestLength = 0
        for (food in foods) {
            for (key in foodKeys(food)) {
                if (key.length < 4 || key.length <= bestLength) continue
                if (Regex("(^| )" + Regex.escape(key) + "( |$)").containsMatchIn(full)) {
                    best = food
                    bestLength = key.length
                }
            }
        }
        return best
    }
    scored.sortWith { a, b -> compareScores(a.second, b.second) }
    if (scored.size > 1 && compareScores(scored[0].second, scored[1].second) == 0) return null
    return scored[0].first
}

private fun macrosForGrams(food: FoodItem, grams: Double): PhotoMacros {
    val quantity = grams / max(1.0, food.gramsPerUnit)
    val scaled = scaleMacros(food, quantity, "standard")
    return PhotoMacros(scaled.kcal, scaled.protein, scaled.carbs, scaled.fat, scaled.fiber)
}

/**
 * Figures for the dishes nothing matched.
 *
 * The recognition prompt names foods and portions, it does not price them, so an unmatched dish
 * used to arrive at 0 kcal with the word "estimate" over it - an estimate of nothing. This asks the
 * model for the figures of those dishes only, from their names and a normal portion, and the
 * result is still marked [ScanSource.ESTIMATE] wherever it shows.
 */
fun estimateDishMacros(
    names: List<String>,
    image: VisionImage,
    apiKey: String,
    model: String? = null,
    provider: VisionProvider = GemmaVisionProvider,
    transport: PhotoScanTransport = HttpUrlConnectionTransport()
): Map<String, EstimatedMacros> {
    val wanted = names.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
    val key = apiKey.trim()
    if (wanted.isEmpty() || key.isEmpty()) return emptyMap()
    val chosenModel = model?.trim()?.takeIf { it.isNotEmpty() } ?: provider.defaultModel
    val prompt = MESS_ESTIMATE_PROMPT + wanted.joinToString("; ")
    val request = runCatching { provider.buildRequest(chosenModel, image, prompt, key) }
        .getOrNull() ?: return emptyMap()
    val response = runCatching { transport.post(request.url, request.headers, request.body) }.getOrNull()
        ?: return emptyMap()
    if (response.status !in 200..299) return emptyMap()
    return parseEstimateResponse(provider.textFromResponse(response.body))
}

/**
 * Builds the review list. A matched food's numbers come from the table, always; the model's own
 * numbers are only used for items nothing matched, and those are marked [ScanSource.ESTIMATE].
 */
fun matchRecognisedFoods(recognised: List<RecognisedFood>, foods: List<FoodItem>): List<ScanItem> =
    // The model can name the same dish twice in one photo. Two identical rows in a review list is
    // a bug he has to fix by hand, so a repeated name is merged into the first one.
    recognised
        .distinctBy { it.name.trim().lowercase().replace(Regex("[^a-z0-9 ]"), "") }
        .mapIndexed { index, item ->
        val food = findFoodForName(item.name, foods)
        val base = ScanItem(
            key = "scan_$index",
            name = item.name,
            // A portion the model guessed at 30 g for every dish is not a portion. Below 40 g the
            // field starts at 100 g, which he can change in one tap.
            grams = if (item.grams >= 40.0) item.grams else 100.0,
            source = ScanSource.ESTIMATE,
            displayName = item.name,
            macros = item.modelMacros ?: PhotoMacros.ZERO,
            confidence = item.confidence,
            included = true
        )
        if (food == null) base
        else base.copy(
            source = if (food.isCustom) ScanSource.CUSTOM else ScanSource.LIBRARY,
            foodId = food.id,
            displayName = food.name,
            macros = macrosForGrams(food, item.grams)
        )
    }

/** Recomputes one row after the person edits the portion or swaps in a food from the table. */
fun recomputeItem(item: ScanItem, foods: List<FoodItem>, grams: Double = item.grams): ScanItem {
    val nextGrams = min(MAX_GRAMS, max(1.0, grams)).roundToInt().toDouble()
    val food = item.foodId?.let { id -> foods.find { it.id == id } }
    if (food == null) {
        // An estimate has no per-100g base, so scale the model's numbers by the portion ratio.
        val ratio = if (item.grams > 0) nextGrams / item.grams else 1.0
        fun scale(v: Double) = (v * ratio * 10).roundToInt() / 10.0
        return item.copy(
            grams = nextGrams,
            macros = PhotoMacros(
                kcal = (item.macros.kcal * ratio).roundToInt(),
                protein = scale(item.macros.protein),
                carbs = scale(item.macros.carbs),
                fat = scale(item.macros.fat),
                fiber = scale(item.macros.fiber)
            )
        )
    }
    return item.copy(
        grams = nextGrams,
        source = if (food.isCustom) ScanSource.CUSTOM else ScanSource.LIBRARY,
        displayName = food.name,
        macros = macrosForGrams(food, nextGrams)
    )
}

/** Swaps an unmatched row onto a food the person picked from their own table. */
fun attachFood(item: ScanItem, food: FoodItem): ScanItem = item.copy(
    foodId = food.id,
    displayName = food.name,
    source = if (food.isCustom) ScanSource.CUSTOM else ScanSource.LIBRARY,
    macros = macrosForGrams(food, item.grams)
)

fun scanTotals(items: List<ScanItem>): PhotoMacros {
    var kcal = 0
    var protein = 0.0
    var carbs = 0.0
    var fat = 0.0
    var fiber = 0.0
    for (item in items) {
        if (!item.included) continue
        kcal += item.macros.kcal
        protein += item.macros.protein
        carbs += item.macros.carbs
        fat += item.macros.fat
        fiber += item.macros.fiber
    }
    return PhotoMacros(kcal, protein, carbs, fat, fiber)
}

/**
 * The only path from a photo to a log entry, and it is called from the review screen's confirm
 * button, never from the scan itself. Matched foods log as a normal quantity of that table entry
 * so editing the entry later behaves like any other; estimates log as a one-off `photo_estimate`.
 */
fun buildPhotoLogEntries(
    items: List<ScanItem>,
    foods: List<FoodItem>,
    date: String,
    hour: Int,
    now: Long,
    nextId: () -> String
): List<LogEntry> {
    val entries = mutableListOf<LogEntry>()
    for (item in items) {
        if (!item.included || item.grams <= 0) continue
        val food = item.foodId?.let { id -> foods.find { it.id == id } }
        if (food != null && food.gramsPerUnit > 0) {
            val quantity = (item.grams / food.gramsPerUnit * 100).roundToInt() / 100.0
            val macros = macrosForGrams(food, item.grams)
            entries.add(
                LogEntry(
                    id = nextId(),
                    date = date,
                    hour = hour,
                    foodId = food.id,
                    name = food.name,
                    unitLabel = food.unitLabel,
                    quantity = quantity,
                    prepStyle = "standard",
                    kcal = macros.kcal,
                    protein = macros.protein,
                    carbs = macros.carbs,
                    fat = macros.fat,
                    fiber = macros.fiber,
                    createdAt = now
                )
            )
            continue
        }
        entries.add(
            LogEntry(
                id = nextId(),
                date = date,
                hour = hour,
                foodId = "photo_estimate",
                name = item.displayName,
                unitLabel = "${item.grams.roundToInt()}g",
                quantity = 1.0,
                prepStyle = "standard",
                kcal = item.macros.kcal,
                protein = item.macros.protein,
                carbs = item.macros.carbs,
                fat = item.macros.fat,
                fiber = item.macros.fiber,
                createdAt = now
            )
        )
    }
    return entries
}

/** One HTTP call, injectable so the tests never touch the network. */
fun interface PhotoScanTransport {
    fun post(url: String, headers: Map<String, String>, body: String): VisionHttpResponse
}

data class VisionHttpResponse(val status: Int, val body: String)

/** The real transport. The key travels in a header, never in the URL. */
class HttpUrlConnectionTransport : PhotoScanTransport {
    override fun post(url: String, headers: Map<String, String>, body: String): VisionHttpResponse {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 30_000
            readTimeout = 60_000
            doOutput = true
            headers.forEach { (name, value) -> setRequestProperty(name, value) }
        }
        try {
            connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() } ?: ""
            return VisionHttpResponse(status, text)
        } finally {
            connection.disconnect()
        }
    }
}

/** Sends one photo to the provider and returns the foods it named. Nothing is stored. */
fun recognisePhoto(
    image: VisionImage,
    apiKey: String,
    model: String? = null,
    provider: VisionProvider = GemmaVisionProvider,
    transport: PhotoScanTransport = HttpUrlConnectionTransport()
): List<RecognisedFood> {
    val key = apiKey.trim()
    if (key.isEmpty()) {
        throw PhotoScanError(PhotoScanErrorCode.NO_KEY, "Add your own API key in Settings first.")
    }
    val chosenModel = model?.trim()?.takeIf { it.isNotEmpty() } ?: provider.defaultModel
    val request = provider.buildRequest(chosenModel, image, RECOGNITION_PROMPT, key)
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
    if (text.isEmpty()) {
        throw PhotoScanError(PhotoScanErrorCode.NO_FOOD, "No food was recognised in that photo.")
    }
    return parseRecognition(text)
}
