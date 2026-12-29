package com.onlynaren.openmycaltracker.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Camera barcode scanning for packaged food.
 *
 * The camera itself (CameraX + ML Kit) lives in the UI layer. Everything that decides what a
 * scanned code means and what a product record contains is here, on plain Kotlin, so it can be
 * tested on a JVM without a camera, a phone or a network.
 *
 * Open Food Facts is free and keyless. Only the scanned barcode leaves the device, exactly like
 * the manual barcode lookup that was already here.
 */

/** The retail formats the product database answers for. A QR code in the background is not one. */
enum class ScanFormat {
    EAN_8,
    EAN_13,
    UPC_A,
    UPC_E;

    companion object {
        fun fromName(name: String?): ScanFormat? = values().firstOrNull { it.name == name }
    }
}

/**
 * Decides whether a camera frame produced a code worth looking up.
 *
 * A frame that carries a QR code, a shipping label or a repeat of the code already being looked up
 * is dropped: the scanner has to fire once, not once per frame, or the sheet would reopen on the
 * same packet forever.
 */
class BarcodeScanGate(private val cooldownMs: Long = 4000) {
    private var lastCode: String? = null
    private var lastAt = Long.MIN_VALUE

    fun offer(rawValue: String?, format: String?, now: Long): String? {
        val scanned = ScanFormat.fromName(format) ?: return null
        val code = accept(rawValue, scanned) ?: return null
        if (code == lastCode && now - lastAt < cooldownMs) return null
        lastCode = code
        lastAt = now
        return code
    }

    companion object {
        /**
         * The digits of a retail barcode, or null when the value is not one. Digits only, and the
         * length has to match the format the decoder reported, so a misread cannot become a lookup.
         */
        fun accept(rawValue: String?, format: ScanFormat): String? {
            val raw = rawValue?.trim().orEmpty()
            if (raw.isEmpty()) return null
            if (raw.any { !it.isDigit() }) return null
            val expected = when (format) {
                ScanFormat.EAN_8, ScanFormat.UPC_E -> 8
                ScanFormat.UPC_A -> 12
                ScanFormat.EAN_13 -> 13
            }
            if (raw.length != expected) return null
            return RemoteFoods.normalizeBarcode(raw)
        }
    }
}

/**
 * One product record, with what the label says it contains rather than only its macros.
 *
 * [food] is the loggable item: [RemoteFoods.mapProduct] has already scaled the per-100 g numbers
 * onto one serving, so `food.kcal` is what gets logged. The extra nutrients below are on the same
 * per-serving basis and are shown on the product screen only.
 */
data class ProductInfo(
    val code: String,
    val food: FoodItem,
    val brand: String?,
    val packageSize: String?,
    val sugarG: Double?,
    val saturatedFatG: Double?,
    val saltG: Double?,
    /** The packet's ingredient list, in the order the packet prints it. */
    val ingredients: String?,
    /** Declared allergens, readable: "Milk", "Nuts". */
    val allergens: List<String>,
    /** "May contain" traces, when the packet declares them. */
    val traces: List<String>
)

/** Why a barcode produced no product. */
enum class NotFoundReason { NO_PRODUCT, NO_NUTRITION, NOT_A_RETAIL_CODE }

/** Why the lookup could not be finished. */
enum class FailureReason { OFFLINE, SERVER, BAD_RESPONSE }

/** The outcome of one barcode lookup, with the sentence the UI shows for it. */
sealed class BarcodeLookupResult {
    data class Found(val product: ProductInfo) : BarcodeLookupResult()
    data class NotFound(val code: String, val reason: NotFoundReason) : BarcodeLookupResult()
    data class Failed(val code: String, val reason: FailureReason) : BarcodeLookupResult()

    /** One sentence a person can act on. Empty for [Found], which shows the product instead. */
    fun message(): String = when (this) {
        is Found -> ""
        is NotFound -> when (reason) {
            NotFoundReason.NO_PRODUCT ->
                "Open Food Facts has no product with barcode $code. Check the number under the bars, or quick add it by hand."
            NotFoundReason.NO_NUTRITION ->
                "Open Food Facts has this product but no nutrition data for it. Quick add still works."
            NotFoundReason.NOT_A_RETAIL_CODE ->
                "That is not a retail barcode. This app reads EAN-8, EAN-13, UPC-A and UPC-E, the ones on packaged food."
        }
        is Failed -> when (reason) {
            FailureReason.OFFLINE ->
                "No connection. Looking a barcode up needs the internet; your local foods and quick add still work."
            FailureReason.SERVER ->
                "Open Food Facts answered with an error. Try again in a moment."
            FailureReason.BAD_RESPONSE ->
                "Open Food Facts sent a record this app could not read. Try again, or enter the product by hand."
        }
    }
}

/** What one request to the product database came back with. */
sealed class FetchResult {
    data class Ok(val body: String) : FetchResult()
    data class HttpError(val status: Int) : FetchResult()
    object Offline : FetchResult()
}

/** Where a product record comes from. Swappable, so the lookup is testable without a network. */
interface ProductSource {
    suspend fun fetch(code: String): FetchResult
}

/** The real source: one Open Food Facts product, keyed by barcode. */
class HttpProductSource : ProductSource {
    override suspend fun fetch(code: String): FetchResult = withContext(Dispatchers.IO) {
        val url = "$PRODUCT_ENDPOINT/$code.json?fields=" +
            URLEncoder.encode(BARCODE_PRODUCT_FIELDS, "UTF-8")
        val connection = try {
            URL(url).openConnection() as HttpURLConnection
        } catch (e: IOException) {
            return@withContext FetchResult.Offline
        }
        try {
            connection.requestMethod = "GET"
            connection.connectTimeout = 6000
            connection.readTimeout = 9000
            connection.setRequestProperty("User-Agent", BARCODE_USER_AGENT)
            connection.setRequestProperty("Accept", "application/json")
            val status = connection.responseCode
            if (status == HttpURLConnection.HTTP_OK) {
                val body = connection.inputStream.bufferedReader().use { it.readText() }
                FetchResult.Ok(body)
            } else {
                FetchResult.HttpError(status)
            }
        } catch (e: IOException) {
            FetchResult.Offline
        } finally {
            connection.disconnect()
        }
    }
}

/**
 * Scanned code in, product out. The reasons are kept apart because the screen has to say
 * something different for a product that does not exist, a phone with no signal and a server
 * that answered with nonsense.
 */
class BarcodeLookupService(private val source: ProductSource = HttpProductSource()) {
    suspend fun lookup(raw: String): BarcodeLookupResult {
        val code = RemoteFoods.normalizeBarcode(raw)
            ?: return BarcodeLookupResult.NotFound(raw.trim(), NotFoundReason.NOT_A_RETAIL_CODE)
        return when (val fetched = source.fetch(code)) {
            is FetchResult.Ok -> OffProductParser.parse(code, fetched.body)
            is FetchResult.HttpError ->
                if (fetched.status == 404) BarcodeLookupResult.NotFound(code, NotFoundReason.NO_PRODUCT)
                else BarcodeLookupResult.Failed(code, FailureReason.SERVER)
            FetchResult.Offline -> BarcodeLookupResult.Failed(code, FailureReason.OFFLINE)
        }
    }
}

/**
 * Reads one Open Food Facts product payload. Kept separate from the request so every shape the
 * database actually returns - a hit, a miss, a record with no nutrition, an HTML error page - can
 * be pinned by a test.
 */
object OffProductParser {
    fun parse(code: String, body: String): BarcodeLookupResult {
        val root = try {
            JSONObject(body)
        } catch (e: JSONException) {
            return BarcodeLookupResult.Failed(code, FailureReason.BAD_RESPONSE)
        }

        if (root.optInt("status", 1) == 0) {
            return BarcodeLookupResult.NotFound(code, NotFoundReason.NO_PRODUCT)
        }
        val product = root.optJSONObject("product")
            ?: return BarcodeLookupResult.NotFound(code, NotFoundReason.NO_PRODUCT)
        if (firstText(product, "product_name", "product_name_en").isEmpty()) {
            return BarcodeLookupResult.NotFound(code, NotFoundReason.NO_PRODUCT)
        }

        // The macros, serving size and "est." flag come from the one mapper the manual lookup
        // already uses, so a scanned packet and a typed barcode log identical numbers.
        val food = RemoteFoods.mapProduct(product)
            ?: return BarcodeLookupResult.NotFound(code, NotFoundReason.NO_NUTRITION)

        val nutriments = product.optJSONObject("nutriments") ?: JSONObject()
        val factor = food.gramsPerUnit / 100.0
        fun perServing(key: String): Double? =
            number(nutriments, key)?.let { Math.round(it * factor * 10.0) / 10.0 }

        val brand = splitList(text(product, "brands")).firstOrNull()
        val packageSize = text(product, "quantity").takeIf { it.isNotEmpty() }
        val ingredients = firstText(product, "ingredients_text", "ingredients_text_en")
            .takeIf { it.isNotEmpty() }

        return BarcodeLookupResult.Found(
            ProductInfo(
                code = code,
                food = food,
                brand = brand,
                packageSize = packageSize,
                sugarG = perServing("sugars_100g"),
                saturatedFatG = perServing("saturated-fat_100g"),
                saltG = perServing("salt_100g"),
                ingredients = ingredients,
                allergens = labels(product, "allergens_tags", "allergens"),
                traces = labels(product, "traces_tags", "traces")
            )
        )
    }

    private fun number(obj: JSONObject, key: String): Double? {
        if (!obj.has(key) || obj.isNull(key)) return null
        val value = obj.optDouble(key, Double.NaN)
        return if (value.isNaN() || value.isInfinite()) null else value
    }

    private fun text(obj: JSONObject, key: String): String =
        obj.optString(key, "").replace(Regex("\\s+"), " ").trim()

    private fun firstText(obj: JSONObject, vararg keys: String): String {
        for (key in keys) {
            val value = text(obj, key)
            if (value.isNotEmpty()) return value
        }
        return ""
    }

    private fun splitList(value: String): List<String> =
        value.split(",").map { it.trim() }.filter { it.isNotEmpty() }

    /**
     * Open Food Facts stores allergens as tags ("en:milk", "en:nuts") and, for some products, as
     * loose text. Both end up readable: "Milk", "Nuts".
     */
    private fun labels(product: JSONObject, tagsKey: String, textKey: String): List<String> {
        val out = LinkedHashSet<String>()
        val tags = product.optJSONArray(tagsKey)
        if (tags != null) {
            for (i in 0 until tags.length()) {
                val raw = tags.optString(i, "")
                if (raw.isNotBlank()) out.add(prettyTag(raw))
            }
        }
        splitList(text(product, textKey)).forEach { out.add(prettyTag(it)) }
        return out.toList()
    }

    private fun prettyTag(tag: String): String {
        val bare = tag.substringAfter(':').replace('-', ' ').replace('_', ' ').trim()
        return bare.split(' ')
            .filter { it.isNotEmpty() }
            .joinToString(" ") { word -> word.replaceFirstChar { it.uppercase() } }
    }
}

/** The fields the product screen needs: macros, serving, and what the packet says it contains. */
const val BARCODE_PRODUCT_FIELDS =
    "code,product_name,product_name_en,brands,quantity,serving_size,serving_quantity,nutriments," +
        "ingredients_text,ingredients_text_en,allergens,allergens_tags,traces,traces_tags"

private const val PRODUCT_ENDPOINT = "https://world.openfoodfacts.org/api/v2/product"
private const val BARCODE_USER_AGENT = "CALTRACKER/0.2 (Android; open source calorie tracker)"
