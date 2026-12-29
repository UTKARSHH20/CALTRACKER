package com.onlynaren.openmycaltracker.data

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The barcode-to-product path, tested without a camera, a phone or a network.
 *
 * A real scan cannot run here: there is no emulator and no camera in this environment, so the
 * decoder is stubbed at [BarcodeScanGate] and the product database at [ProductSource]. What is
 * pinned below is everything between them - which frames count as a retail barcode, what a
 * product record contains, and what each way of failing tells the user.
 *
 * Fixtures are real Open Food Facts records trimmed to the fields the parser reads, the same way
 * RemoteFoodsTest keeps its own.
 */
class BarcodeLookupTest {

    private val nutella = """
        {
          "code": "3017620422003",
          "status": 1,
          "product": {
            "code": "3017620422003",
            "product_name": "Nutella",
            "brands": "Ferrero, Nutella",
            "quantity": "400 g e",
            "serving_size": "15 g",
            "serving_quantity": 15,
            "nutriments": {
              "energy-kcal_100g": 539,
              "proteins_100g": 6.3,
              "carbohydrates_100g": 57.5,
              "fat_100g": 30.9,
              "fiber_100g": 0,
              "sugars_100g": 56.3,
              "saturated-fat_100g": 10.6,
              "salt_100g": 0.107
            },
            "ingredients_text": "Sugar, palm oil, hazelnuts 13%, skimmed milk powder 8.7%, fat-reduced cocoa 7.4%, emulsifier: lecithins, vanillin.",
            "allergens_tags": ["en:milk", "en:nuts"],
            "traces_tags": ["en:soybeans"]
          }
        }
    """.trimIndent()

    /** A record the database has but with nothing loggable on it. */
    private val noNutrition = """
        {
          "code": "4000000000000",
          "status": 1,
          "product": {
            "code": "4000000000000",
            "product_name": "Mystery bottle",
            "nutriments": {}
          }
        }
    """.trimIndent()

    private class StubSource(private val result: FetchResult) : ProductSource {
        var calls = 0
        var lastCode: String? = null
        override suspend fun fetch(code: String): FetchResult {
            calls++
            lastCode = code
            return result
        }
    }

    private fun found(body: String = nutella): ProductInfo =
        (OffProductParser.parse("3017620422003", body) as BarcodeLookupResult.Found).product

    // --- what counts as a barcode -------------------------------------------------------------

    @Test
    fun `accepts the four retail formats at their own lengths`() {
        assertEquals("96385074", BarcodeScanGate.accept("96385074", ScanFormat.EAN_8))
        assertEquals("3017620422003", BarcodeScanGate.accept("3017620422003", ScanFormat.EAN_13))
        assertEquals("012345678905", BarcodeScanGate.accept("012345678905", ScanFormat.UPC_A))
        assertEquals("01234565", BarcodeScanGate.accept("01234565", ScanFormat.UPC_E))
    }

    @Test
    fun `rejects a barcode whose length does not match the format the decoder reported`() {
        assertNull(BarcodeScanGate.accept("3017620422003", ScanFormat.UPC_A))
        assertNull(BarcodeScanGate.accept("30176204", ScanFormat.EAN_13))
        assertNull(BarcodeScanGate.accept("30176204220030", ScanFormat.EAN_13))
    }

    @Test
    fun `rejects anything that is not digits, so a QR payload never becomes a lookup`() {
        assertNull(BarcodeScanGate.accept("https://example.com/menu", ScanFormat.EAN_13))
        assertNull(BarcodeScanGate.accept("4S1T-9K2", ScanFormat.EAN_8))
        assertNull(BarcodeScanGate.accept("", ScanFormat.EAN_13))
        assertNull(BarcodeScanGate.accept(null, ScanFormat.EAN_13))
    }

    @Test
    fun `a QR code in the background is ignored by format, not by what it contains`() {
        val gate = BarcodeScanGate()
        assertNull(gate.offer("3017620422003", "QR_CODE", 1000L))
        assertNull(gate.offer("3017620422003", null, 1000L))
        assertEquals("3017620422003", gate.offer("3017620422003", "EAN_13", 1000L))
    }

    @Test
    fun `the same packet held in front of the camera fires once, then again after the cooldown`() {
        val gate = BarcodeScanGate(cooldownMs = 4000)
        assertEquals("3017620422003", gate.offer("3017620422003", "EAN_13", 1000L))
        assertNull(gate.offer("3017620422003", "EAN_13", 1200L))
        assertNull(gate.offer("3017620422003", "EAN_13", 4000L))
        assertEquals("3017620422003", gate.offer("3017620422003", "EAN_13", 5000L))
    }

    @Test
    fun `a different packet scans immediately`() {
        val gate = BarcodeScanGate()
        assertEquals("3017620422003", gate.offer("3017620422003", "EAN_13", 1000L))
        assertEquals("5449000000996", gate.offer("5449000000996", "EAN_13", 1100L))
    }

    // --- what a product contains --------------------------------------------------------------

    @Test
    fun `a hit carries the name, brand, pack size and the ingredient list`() {
        val product = found()
        assertEquals("3017620422003", product.code)
        assertEquals("Nutella", product.food.name)
        assertEquals("Ferrero", product.brand)
        assertEquals("400 g e", product.packageSize)
        assertTrue(product.ingredients!!.startsWith("Sugar, palm oil, hazelnuts 13%"))
        assertTrue(product.ingredients!!.contains("emulsifier: lecithins"))
    }

    @Test
    fun `allergens and traces are readable, not raw tags`() {
        val product = found()
        assertEquals(listOf("Milk", "Nuts"), product.allergens)
        assertEquals(listOf("Soybeans"), product.traces)
    }

    @Test
    fun `macros are per serving, the same numbers the manual lookup logs`() {
        val product = found()
        // 15 g serving out of the per-100 g record.
        assertEquals("1 serving (15g)", product.food.unitLabel)
        assertEquals(15.0, product.food.gramsPerUnit, 0.001)
        assertEquals(81, product.food.kcal)
        assertEquals(0.9, product.food.protein, 0.001)
        assertEquals(8.6, product.food.carbs, 0.001)
        assertEquals(4.6, product.food.fat, 0.001)
        assertEquals(RemoteFoods.SOURCE, product.food.source)
        assertFalse(product.food.estimated)
    }

    @Test
    fun `the extra nutrients the packet declares are scaled to the same serving`() {
        val product = found()
        assertEquals(8.4, product.sugarG!!, 0.001)
        assertEquals(1.6, product.saturatedFatG!!, 0.001)
        assertEquals(0.0, product.saltG!!, 0.001)
    }

    @Test
    fun `a per-100g product with no serving size reports 100g`() {
        val product = found(
            """
            {
              "status": 1,
              "product": {
                "code": "3017620422003",
                "product_name": "Plain oats",
                "nutriments": { "energy-kcal_100g": 370, "proteins_100g": 13, "carbohydrates_100g": 60, "fat_100g": 7 }
              }
            }
            """.trimIndent()
        )
        assertEquals("100g", product.food.unitLabel)
        assertEquals(370, product.food.kcal)
        assertNull(product.sugarG)
        assertNull(product.ingredients)
        assertTrue(product.allergens.isEmpty())
    }

    // --- every way it can fail ----------------------------------------------------------------

    @Test
    fun `an unknown barcode is a not-found, not an error`() {
        val result = OffProductParser.parse("0000000000000", """{"status":0,"status_verbose":"product not found"}""")
        assertTrue(result is BarcodeLookupResult.NotFound)
        assertEquals(NotFoundReason.NO_PRODUCT, (result as BarcodeLookupResult.NotFound).reason)
        assertTrue(result.message().contains("no product"))
    }

    @Test
    fun `a record with no nutrition is reported as that, not as a missing product`() {
        val result = OffProductParser.parse("4000000000000", noNutrition)
        assertEquals(NotFoundReason.NO_NUTRITION, (result as BarcodeLookupResult.NotFound).reason)
        assertTrue(result.message().contains("no nutrition"))
    }

    @Test
    fun `an HTML error page is a bad response`() {
        val result = OffProductParser.parse("3017620422003", "<html><body>502 Bad Gateway</body></html>")
        assertEquals(FailureReason.BAD_RESPONSE, (result as BarcodeLookupResult.Failed).reason)
    }

    @Test
    fun `an empty body is a bad response`() {
        val result = OffProductParser.parse("3017620422003", "")
        assertTrue(result is BarcodeLookupResult.Failed)
    }

    @Test
    fun `a payload with no product object is a not-found`() {
        val result = OffProductParser.parse("3017620422003", """{"status":1}""")
        assertEquals(NotFoundReason.NO_PRODUCT, (result as BarcodeLookupResult.NotFound).reason)
    }

    // --- the service that ties it together ----------------------------------------------------

    @Test
    fun `a good response becomes a product`() = runBlocking {
        val source = StubSource(FetchResult.Ok(nutella))
        val result = BarcodeLookupService(source).lookup("3017620422003")
        assertEquals(1, source.calls)
        assertEquals("3017620422003", source.lastCode)
        assertEquals("Nutella", (result as BarcodeLookupResult.Found).product.food.name)
        assertEquals("", result.message())
    }

    @Test
    fun `no network says so and does not pretend the product is missing`() = runBlocking {
        val result = BarcodeLookupService(StubSource(FetchResult.Offline)).lookup("3017620422003")
        assertEquals(FailureReason.OFFLINE, (result as BarcodeLookupResult.Failed).reason)
        assertTrue(result.message().contains("No connection"))
    }

    @Test
    fun `a server error is told apart from being offline`() = runBlocking {
        val result = BarcodeLookupService(StubSource(FetchResult.HttpError(503))).lookup("3017620422003")
        assertEquals(FailureReason.SERVER, (result as BarcodeLookupResult.Failed).reason)
    }

    @Test
    fun `a 404 from the product endpoint is a product that does not exist`() = runBlocking {
        val result = BarcodeLookupService(StubSource(FetchResult.HttpError(404))).lookup("3017620422003")
        assertEquals(NotFoundReason.NO_PRODUCT, (result as BarcodeLookupResult.NotFound).reason)
    }

    @Test
    fun `a non-retail code never reaches the network`() = runBlocking {
        val source = StubSource(FetchResult.Ok(nutella))
        val result = BarcodeLookupService(source).lookup("hello")
        assertEquals(NotFoundReason.NOT_A_RETAIL_CODE, (result as BarcodeLookupResult.NotFound).reason)
        assertEquals(0, source.calls)
    }

    @Test
    fun `every non-found outcome has a sentence the user can act on`() {
        val results = listOf(
            BarcodeLookupResult.NotFound("1", NotFoundReason.NO_PRODUCT),
            BarcodeLookupResult.NotFound("1", NotFoundReason.NO_NUTRITION),
            BarcodeLookupResult.NotFound("1", NotFoundReason.NOT_A_RETAIL_CODE),
            BarcodeLookupResult.Failed("1", FailureReason.OFFLINE),
            BarcodeLookupResult.Failed("1", FailureReason.SERVER),
            BarcodeLookupResult.Failed("1", FailureReason.BAD_RESPONSE)
        )
        for (result in results) {
            assertTrue("empty message for $result", result.message().isNotBlank())
        }
    }
}
