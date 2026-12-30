package com.onlynaren.openmycaltracker.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import kotlin.math.roundToInt
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Open Food Facts lookup, so a packaged food anywhere in the world can be logged without typing
 * its label by hand. Open Food Facts is free and keyless: no account, no key, nothing to register.
 *
 * Privacy: only the search text (or a barcode) leaves the device. The query is not stored
 * locally, and the local food library keeps working with the network off. Requests carry the
 * app's own User-Agent, which Open Food Facts asks for, and no cookies or identifiers.
 *
 * Open Food Facts asks clients to stay under about 10 searches a minute, so the UI searches on an
 * explicit tap rather than on every keystroke.
 */
object RemoteFoods {
    const val SOURCE = "Open Food Facts"

    private const val SEARCH_ENDPOINT = "https://world.openfoodfacts.org/cgi/search.pl"
    private const val PRODUCT_ENDPOINT = "https://world.openfoodfacts.org/api/v2/product"
    private const val FIELDS =
        "code,product_name,product_name_en,brands,quantity,serving_size,serving_quantity,nutriments"
    // Open Food Facts asks clients to identify themselves with a contactable UA.
    private const val USER_AGENT =
        "CALTRACKER/0.2 (Android; https://github.com/UTKARSHH20/CALTRACKER)"

    /**
     * The same floor the web app uses. Open Food Facts answers 503 to a burst of searches, which
     * is what "no connection" was really reporting: six back-to-back requests all came back 503,
     * while the same request spaced three seconds apart answers normally.
     */
    internal const val MIN_SEARCH_GAP_MS = 3000L

    /** One retry, because a 503 from Open Food Facts is usually a momentary throttle. */
    internal const val RETRY_DELAY_MS = 1500L

    private val searchGate = Mutex()
    private var lastSearchAt = 0L

    /** Serialises searches and keeps them at least [MIN_SEARCH_GAP_MS] apart. */
    private suspend fun awaitSearchSlot() {
        searchGate.withLock {
            val since = System.currentTimeMillis() - lastSearchAt
            val wait = MIN_SEARCH_GAP_MS - since
            if (wait > 0) delay(wait)
            lastSearchAt = System.currentTimeMillis()
        }
    }

    /** True when Open Food Facts answered but was not willing to serve us right now. */
    internal fun isServerBusy(error: Throwable): Boolean =
        Regex("answered 5\\d\\d").containsMatchIn(error.message ?: "")

    private fun getJsonWithRetry(url: String): JSONObject {
        var attempt = 0
        while (true) {
            try {
                return getJson(url)
            } catch (error: IOException) {
                attempt++
                if (attempt >= 2 || !isServerBusy(error)) throw error
                Thread.sleep(RETRY_DELAY_MS)
            }
        }
    }

    /** EAN-8, UPC-A, EAN-13 and GTIN-14 are the lengths the product API answers for. */
    fun normalizeBarcode(raw: String): String? {
        val digits = raw.filter { it.isDigit() }
        return if (digits.length == 8 || digits.length == 12 || digits.length == 13 || digits.length == 14) {
            digits
        } else {
            null
        }
    }

    private fun num(obj: JSONObject, key: String): Double? {
        if (!obj.has(key) || obj.isNull(key)) return null
        val value = obj.optDouble(key, Double.NaN)
        return if (value.isNaN() || value.isInfinite()) null else value
    }

    private fun text(obj: JSONObject, key: String): String {
        val value = obj.optString(key, "")
        return value.replace(Regex("\\s+"), " ").trim()
    }

    private fun round1(value: Double): Double = Math.round(value * 10.0) / 10.0

    /** Grams in one serving, from `serving_quantity` or a "(32 g)" hint in `serving_size`. */
    private fun servingGrams(product: JSONObject): Double? {
        val direct = num(product, "serving_quantity")
        if (direct != null && direct > 0 && direct <= 5000) return direct
        val match = Regex("(\\d+(?:[.,]\\d+)?)\\s*g\\b", RegexOption.IGNORE_CASE)
            .find(text(product, "serving_size"))
        if (match != null) {
            val grams = match.groupValues[1].replace(',', '.').toDoubleOrNull()
            if (grams != null && grams > 0 && grams <= 5000) return grams
        }
        return null
    }

    /**
     * Turns one Open Food Facts product into a loggable food, or null when the record cannot be
     * logged (no barcode, no name, no usable energy). Macros arrive per 100 g and are stored per
     * serving, which is what `scaleMacros` multiplies by quantity.
     */
    fun mapProduct(product: JSONObject?): FoodItem? {
        if (product == null) return null

        val code = normalizeBarcode(product.opt("code")?.toString() ?: "") ?: return null

        var name = text(product, "product_name")
        if (name.isEmpty()) name = text(product, "product_name_en")
        if (name.isEmpty()) return null

        val brands = text(product, "brands")
            .split(",")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        // "Ferrero, Nutella" for a product already called Nutella should stay "Nutella".
        val brandInName = brands.any { name.contains(it, ignoreCase = true) }
        val displayName = if (brands.isNotEmpty() && !brandInName) "$name (${brands.first()})" else name

        val nutriments = product.optJSONObject("nutriments") ?: JSONObject()
        val protein = num(nutriments, "proteins_100g") ?: 0.0
        val carbs = num(nutriments, "carbohydrates_100g") ?: 0.0
        val fat = num(nutriments, "fat_100g") ?: 0.0
        val fiber = num(nutriments, "fiber_100g") ?: 0.0

        var estimated = false
        var kcal = num(nutriments, "energy-kcal_100g") ?: num(nutriments, "energy-kcal")
        if (kcal == null) {
            val kj = num(nutriments, "energy-kj_100g")
                ?: num(nutriments, "energy-kj")
                ?: num(nutriments, "energy_100g")
            if (kj != null && kj > 0) kcal = kj / 4.184
        }
        if (kcal == null) {
            // Nothing but macros on the label: 4/4/9 is the standard estimate, marked "est." in the UI.
            kcal = protein * 4 + carbs * 4 + fat * 9
            estimated = true
        }
        if (kcal <= 0) return null
        if (protein == 0.0 && carbs == 0.0 && fat == 0.0) estimated = true

        val grams = servingGrams(product)
        val gramsPerUnit = grams ?: 100.0
        val factor = gramsPerUnit / 100.0

        return FoodItem(
            id = "off_$code",
            name = displayName,
            category = "pan_indian",
            unitLabel = if (grams != null) "1 serving (${grams.roundToInt()}g)" else "100g",
            gramsPerUnit = gramsPerUnit,
            kcal = Math.round(kcal * factor).toInt(),
            protein = round1(protein * factor),
            carbs = round1(carbs * factor),
            fat = round1(fat * factor),
            fiber = round1(fiber * factor),
            prepScalable = false,
            isCustom = true,
            estimated = estimated,
            source = SOURCE
        )
    }

    /** The search request the app sends. Pure, so a unit test can check it without a network. */
    internal fun searchUrl(terms: String, limit: Int = 15): String =
        SEARCH_ENDPOINT +
            "?search_terms=" + URLEncoder.encode(terms.trim(), "UTF-8") +
            "&search_simple=1&action=process&json=1" +
            "&page_size=" + limit.coerceIn(1, 50) +
            "&fields=" + URLEncoder.encode(FIELDS, "UTF-8")

    /** The barcode request. Also pure, for the same reason. */
    internal fun productUrl(code: String): String =
        "$PRODUCT_ENDPOINT/$code.json?fields=" + URLEncoder.encode(FIELDS, "UTF-8")

    /**
     * A failure the user can act on. Every failure used to read "No connection", including
     * Open Food Facts answering 503, which sends you looking at your wifi for no reason.
     */
    fun describeFailure(error: Throwable): String {
        return if (isServerBusy(error)) {
            "Open Food Facts is busy right now. Try again in a moment."
        } else {
            "No connection to Open Food Facts. Your local foods still work offline."
        }
    }

    private fun getJson(url: String): JSONObject {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 6000
            readTimeout = 9000
            setRequestProperty("User-Agent", USER_AGENT)
            setRequestProperty("Accept", "application/json")
        }
        try {
            val code = connection.responseCode
            if (code != HttpURLConnection.HTTP_OK) {
                throw IOException("Open Food Facts answered $code")
            }
            val body = connection.inputStream.bufferedReader().use { it.readText() }
            return JSONObject(body)
        } finally {
            connection.disconnect()
        }
    }

    /** Full-text search over packaged food worldwide. Throws [IOException] when offline. */
    suspend fun search(query: String, limit: Int = 15): List<FoodItem> = withContext(Dispatchers.IO) {
        val terms = query.trim()
        if (terms.length < 2) return@withContext emptyList()

        awaitSearchSlot()
        val products = getJsonWithRetry(searchUrl(terms, limit)).optJSONArray("products") ?: return@withContext emptyList()
        val seen = HashSet<String>()
        val foods = ArrayList<FoodItem>()
        for (i in 0 until products.length()) {
            val item = products.optJSONObject(i) ?: continue
            val food = mapProduct(item) ?: continue
            if (seen.add(food.id)) foods.add(food)
            if (foods.size >= limit) break
        }
        foods
    }

    /** One product by barcode, or null when Open Food Facts does not know the code. */
    suspend fun lookupBarcode(barcode: String): FoodItem? = withContext(Dispatchers.IO) {
        val code = normalizeBarcode(barcode) ?: return@withContext null
        val payload = getJsonWithRetry(productUrl(code))
        if (payload.optInt("status", 0) == 0) return@withContext null
        mapProduct(payload.optJSONObject("product"))
    }
}
