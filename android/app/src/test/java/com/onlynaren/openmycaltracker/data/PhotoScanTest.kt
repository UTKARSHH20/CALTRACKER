package com.onlynaren.openmycaltracker.data

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The photo-scan rules, tested without a phone, a camera, a key or a network.
 *
 * These mirror the web app's `src/engine/__tests__/photoScan.test.ts` case for case: the reply
 * shapes the model actually produces, the matching rule including the ambiguous case, macros
 * coming from the table rather than the model, the estimate path, portion edits, the log-entry
 * shape and the request itself. A rule change on one platform is meant to fail on both.
 */
class PhotoScanTest {

    private val idli = FoodItem(
        id = "idli", name = "Idli (Steamed)", category = "south_breakfast",
        unitLabel = "1 idli", gramsPerUnit = 40.0, kcal = 58, protein = 2.0, carbs = 12.0, fat = 0.3
    )
    private val sambar = FoodItem(
        id = "sambar", name = "Sambar", aliases = listOf("sambhar", "kuzhambu"),
        category = "south_sides", unitLabel = "1 bowl", gramsPerUnit = 150.0,
        kcal = 120, protein = 6.0, carbs = 14.0, fat = 4.0, prepScalable = true
    )
    private val curdRice = FoodItem(
        id = "curd_rice", name = "Curd Rice (Thayir Sadam)", category = "south_rice",
        unitLabel = "1 bowl", gramsPerUnit = 200.0, kcal = 210, protein = 6.0, carbs = 32.0, fat = 6.0
    )
    private val chapati = FoodItem(
        id = "chapati", name = "Chapati / Phulka (Roti)", category = "breads",
        unitLabel = "1 chapati", gramsPerUnit = 45.0, kcal = 104, protein = 3.0, carbs = 20.0, fat = 1.5
    )
    private val dosa = FoodItem(
        id = "masala_dosa", name = "Masala Dosa", category = "south_breakfast",
        unitLabel = "1 dosa", gramsPerUnit = 120.0, kcal = 264, protein = 6.0, carbs = 38.0, fat = 9.0
    )
    private val ravaDosa = FoodItem(
        id = "rava_dosa", name = "Rava Dosa", category = "south_breakfast",
        unitLabel = "1 dosa", gramsPerUnit = 110.0, kcal = 230, protein = 5.0, carbs = 32.0, fat = 8.0
    )
    private val foods = listOf(idli, sambar, curdRice, chapati, dosa, ravaDosa)

    @Test
    fun parsesAPlainArray() {
        val items = parseRecognition("""[{"name":"idli","grams":120,"confidence":0.9}]""")
        assertEquals(1, items.size)
        assertEquals("idli", items[0].name)
        assertEquals(120.0, items[0].grams, 0.001)
        assertEquals(0.9, items[0].confidence!!, 0.001)
    }

    @Test
    fun parsesAFencedArray() {
        assertEquals("sambar", parseRecognition("```json\n[{\"name\":\"sambar\",\"grams\":150}]\n```")[0].name)
    }

    @Test
    fun parsesAnObjectWrapper() {
        assertEquals("idli", parseRecognition("""{"items":[{"name":"idli","grams":80}]}""")[0].name)
    }

    @Test
    fun parsesProseAroundTheArray() {
        assertEquals("chapati", parseRecognition("""Here you go: [{"name":"chapati","grams":90}] enjoy""")[0].name)
    }

    @Test
    fun readsNumericStrings() {
        val items = parseRecognition("""[{"name":"idli","grams":"75","confidence":"0.5"}]""")
        assertEquals(75.0, items[0].grams, 0.001)
        assertEquals(0.5, items[0].confidence!!, 0.001)
    }

    @Test
    fun clampsGramsAndConfidence() {
        val items = parseRecognition("""[{"name":"idli","grams":99999,"confidence":4}]""")
        assertEquals(2000.0, items[0].grams, 0.001)
        assertEquals(1.0, items[0].confidence!!, 0.001)
    }

    @Test
    fun keepsAtMostTwelveItems() {
        val body = (1..20).joinToString(",", "[", "]") { """{"name":"food$it","grams":100}""" }
        assertEquals(12, parseRecognition(body).size)
    }

    @Test
    fun dropsEntriesWithNoName() {
        assertEquals(1, parseRecognition("""[{"grams":100},{"name":"idli","grams":100}]""").size)
    }

    @Test
    fun emptyArrayIsNoFood() {
        val error = assertThrows(PhotoScanError::class.java) { parseRecognition("[]") }
        assertEquals(PhotoScanErrorCode.NO_FOOD, error.code)
    }

    @Test
    fun junkIsABadResponse() {
        val error = assertThrows(PhotoScanError::class.java) { parseRecognition("I cannot see food") }
        assertEquals(PhotoScanErrorCode.BAD_RESPONSE, error.code)
    }

    @Test
    fun keepsTheModelsMacrosAsAFallback() {
        val macros = parseRecognition(
            """[{"name":"mithai","grams":60,"kcal":250,"protein":4,"carbs":30,"fat":12}]"""
        )[0].modelMacros!!
        assertEquals(250, macros.kcal)
        assertEquals(12.0, macros.fat, 0.001)
    }

    @Test
    fun matchesAnExactName() {
        assertEquals("sambar", findFoodForName("sambar", foods)?.id)
    }

    @Test
    fun matchesAnAlias() {
        assertEquals("sambar", findFoodForName("Sambhar", foods)?.id)
    }

    @Test
    fun matchesABracketedAlias() {
        assertEquals("curd_rice", findFoodForName("thayir sadam", foods)?.id)
    }

    @Test
    fun matchesAHeadline() {
        assertEquals("idli", findFoodForName("idli", foods)?.id)
        assertEquals("chapati", findFoodForName("chapati", foods)?.id)
    }

    @Test
    fun ignoresTheCountInTheName() {
        assertEquals("idli", findFoodForName("2 idli", foods)?.id)
    }

    @Test
    fun matchesARunInsideALongerName() {
        assertEquals("curd_rice", findFoodForName("curd rice bowl", foods)?.id)
    }

    @Test
    fun anAmbiguousNameIsNoMatch() {
        // Two dosas of the same name length, so nothing says which one was on the plate.
        val otherDosa = dosa.copy(id = "other_dosa", name = "Mysore Dosa")
        assertNull(findFoodForName("dosa", listOf(idli, sambar, curdRice, chapati, dosa, otherDosa)))
    }

    @Test
    fun shortNamesDoNotFuzzyMatch() {
        assertNull(findFoodForName("dal", foods))
    }

    @Test
    fun nothingAtAllIsNoMatch() {
        assertNull(findFoodForName("chocolate cake", foods))
    }

    @Test
    fun macrosComeFromTheTableNotTheModel() {
        val recognised = parseRecognition(
            """[{"name":"sambar","grams":150,"kcal":900,"protein":1,"carbs":1,"fat":1}]"""
        )
        val item = matchRecognisedFoods(recognised, foods)[0]
        assertEquals(ScanSource.LIBRARY, item.source)
        assertEquals("sambar", item.foodId)
        assertEquals(120, item.macros.kcal)
        assertEquals(6.0, item.macros.protein, 0.001)
    }

    @Test
    fun anUnmatchedFoodStaysALabelledEstimate() {
        val item = matchRecognisedFoods(parseRecognition("""[{"name":"mithai","grams":60,"kcal":250}]"""), foods)[0]
        assertEquals(ScanSource.ESTIMATE, item.source)
        assertNull(item.foodId)
        assertEquals(250, item.macros.kcal)
    }

    @Test
    fun aCustomFoodIsMarkedCustom() {
        val custom = FoodItem(
            id = "c1", name = "Mummy's poha", category = "custom", unitLabel = "1 bowl",
            gramsPerUnit = 180.0, kcal = 250, protein = 5.0, carbs = 40.0, fat = 7.0, isCustom = true
        )
        val item = matchRecognisedFoods(parseRecognition("""[{"name":"mummy's poha","grams":180}]"""), foods + custom)[0]
        assertEquals(ScanSource.CUSTOM, item.source)
        assertEquals(250, item.macros.kcal)
    }

    @Test
    fun editingGramsRescalesAMatchedRow() {
        val item = matchRecognisedFoods(parseRecognition("""[{"name":"idli","grams":40}]"""), foods)[0]
        assertEquals(116, recomputeItem(item, foods, 80.0).macros.kcal)
    }

    @Test
    fun editingGramsRescalesAnEstimate() {
        val item = matchRecognisedFoods(parseRecognition("""[{"name":"mithai","grams":60,"kcal":240}]"""), foods)[0]
        assertEquals(120, recomputeItem(item, foods, 30.0).macros.kcal)
    }

    @Test
    fun pointingARowAtAFoodUsesItsNumbers() {
        val item = matchRecognisedFoods(parseRecognition("""[{"name":"mithai","grams":120,"kcal":500}]"""), foods)[0]
        val attached = attachFood(item, dosa)
        assertEquals("masala_dosa", attached.foodId)
        assertEquals(264, attached.macros.kcal)
    }

    @Test
    fun totalsIgnoreUntickedRows() {
        val items = matchRecognisedFoods(
            parseRecognition("""[{"name":"idli","grams":40},{"name":"sambar","grams":150}]"""), foods
        )
        val unticked = items.map { if (it.key == items[1].key) it.copy(included = false) else it }
        assertEquals(58, scanTotals(unticked).kcal)
        assertEquals(178, scanTotals(items).kcal)
    }

    @Test
    fun buildsLogEntriesForMatchedAndEstimatedRows() {
        val items = matchRecognisedFoods(
            parseRecognition("""[{"name":"idli","grams":120},{"name":"mithai","grams":60,"kcal":250}]"""), foods
        )
        var counter = 0
        val entries = buildPhotoLogEntries(items, foods, "2026-12-30", 13, 1_000L) { "id${counter++}" }
        assertEquals(2, entries.size)
        assertEquals("idli", entries[0].foodId)
        assertEquals(3.0, entries[0].quantity, 0.001)
        assertEquals(174, entries[0].kcal)
        assertEquals("standard", entries[0].prepStyle)
        assertEquals("photo_estimate", entries[1].foodId)
        assertEquals("60g", entries[1].unitLabel)
        assertEquals(1.0, entries[1].quantity, 0.001)
        assertEquals(250, entries[1].kcal)
    }

    @Test
    fun nothingLogsFromUntickedRows() {
        val items = matchRecognisedFoods(parseRecognition("""[{"name":"idli","grams":40}]"""), foods)
            .map { it.copy(included = false) }
        assertTrue(buildPhotoLogEntries(items, foods, "2026-12-30", 13, 1L) { "x" }.isEmpty())
    }

    @Test
    fun buildsTheGemmaRequestTheWebBuilds() {
        val image = VisionImage(base64 = "QUJD", mimeType = "image/jpeg")
        val request = GemmaVisionProvider.buildRequest("gemma-4-26b-a4b-it", image, RECOGNITION_PROMPT, "secret-key")
        assertEquals(
            "https://generativelanguage.googleapis.com/v1beta/models/gemma-4-26b-a4b-it:generateContent",
            request.url
        )
        assertEquals("secret-key", request.headers["x-goog-api-key"])
        assertEquals("application/json", request.headers["Content-Type"])
        assertTrue(!request.url.contains("secret-key"))
        val body = JSONObject(request.body)
        val part = body.getJSONArray("contents").getJSONObject(0).getJSONArray("parts")
        assertEquals("QUJD", part.getJSONObject(0).getJSONObject("inline_data").getString("data"))
        assertEquals("image/jpeg", part.getJSONObject(0).getJSONObject("inline_data").getString("mime_type"))
        assertEquals(RECOGNITION_PROMPT, part.getJSONObject(1).getString("text"))
        assertEquals(0.2, body.getJSONObject("generationConfig").getDouble("temperature"), 0.001)
    }

    @Test
    fun readsTextOutOfTheGeminiResponse() {
        val payload = """{"candidates":[{"content":{"parts":[{"text":"[{\"name\":\"idli\",\"grams\":80}]"}]}}]}"""
        val text = GemmaVisionProvider.textFromResponse(payload)
        assertEquals(1, parseRecognition(text).size)
    }

    @Test
    fun anEmptyResponseIsNoFood() {
        assertEquals("", GemmaVisionProvider.textFromResponse("""{"candidates":[]}"""))
    }

    private fun transport(status: Int, body: String) =
        PhotoScanTransport { _, _, _ -> VisionHttpResponse(status, body) }

    @Test
    fun noKeyIsItsOwnError() {
        val error = assertThrows(PhotoScanError::class.java) {
            recognisePhoto(VisionImage("QUJD", "image/jpeg"), "  ", transport = transport(200, "{}"))
        }
        assertEquals(PhotoScanErrorCode.NO_KEY, error.code)
    }

    @Test
    fun aRejectedKeySaysSo() {
        val error = assertThrows(PhotoScanError::class.java) {
            recognisePhoto(VisionImage("QUJD", "image/jpeg"), "k", transport = transport(403, "{}"))
        }
        assertEquals(PhotoScanErrorCode.AUTH, error.code)
    }

    @Test
    fun rateLimitingSaysSo() {
        val error = assertThrows(PhotoScanError::class.java) {
            recognisePhoto(VisionImage("QUJD", "image/jpeg"), "k", transport = transport(429, "{}"))
        }
        assertEquals(PhotoScanErrorCode.RATE, error.code)
    }

    @Test
    fun aNetworkFailureSaysSo() {
        val error = assertThrows(PhotoScanError::class.java) {
            recognisePhoto(
                VisionImage("QUJD", "image/jpeg"), "k",
                transport = PhotoScanTransport { _, _, _ -> throw java.io.IOException("offline") }
            )
        }
        assertEquals(PhotoScanErrorCode.NETWORK, error.code)
    }

    @Test
    fun aServerErrorIsABadResponse() {
        val error = assertThrows(PhotoScanError::class.java) {
            recognisePhoto(VisionImage("QUJD", "image/jpeg"), "k", transport = transport(500, "{}"))
        }
        assertEquals(PhotoScanErrorCode.BAD_RESPONSE, error.code)
    }

    @Test
    fun aPhotoWithNoFoodSaysSo() {
        val body = """{"candidates":[{"content":{"parts":[{"text":"[]"}]}}]}"""
        val error = assertThrows(PhotoScanError::class.java) {
            recognisePhoto(VisionImage("QUJD", "image/jpeg"), "k", transport = transport(200, body))
        }
        assertEquals(PhotoScanErrorCode.NO_FOOD, error.code)
    }

    @Test
    fun aGoodResponseGivesFoods() {
        val body = """{"candidates":[{"content":{"parts":[{"text":"[{\"name\":\"idli\",\"grams\":80}]"}]}}]}"""
        val items = recognisePhoto(VisionImage("QUJD", "image/jpeg"), "k", transport = transport(200, body))
        assertEquals("idli", items[0].name)
        assertEquals(80.0, items[0].grams, 0.001)
    }
    // ---- against the real shipped table, the way the web tests do ----------------------

    private val realFoods: List<FoodItem> by lazy {
        val file = java.io.File("src/main/assets/indianFoods.json")
        check(file.exists()) { "expected the shipped food table at " + file.absolutePath }
        val arr = org.json.JSONArray(file.readText())
        List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            val aliasesArr = o.optJSONArray("aliases")
            FoodItem(
                id = o.getString("id"),
                name = o.getString("name"),
                aliases = if (aliasesArr == null) emptyList()
                else List(aliasesArr.length()) { idx -> aliasesArr.getString(idx) },
                category = o.optString("category", ""),
                unitLabel = o.optString("unitLabel", ""),
                gramsPerUnit = o.optDouble("gramsPerUnit", 100.0),
                kcal = o.optInt("kcal", 0),
                protein = o.optDouble("protein", 0.0),
                carbs = o.optDouble("carbs", 0.0),
                fat = o.optDouble("fat", 0.0),
                fiber = o.optDouble("fiber", 0.0),
                prepScalable = o.optBoolean("prepScalable", false)
            )
        }
    }

    @Test
    fun theRealTableHasEveryFoodIncludingTheImportedBlocks() {
        // A floor plus named entries, not an exact count. The count here is the file compared to
        // itself, so it only ever caught a smaller file - and it turned every food contribution
        // red until the contributor edited a number they had no reason to know about. The named
        // ids below are the real check: one hand-written dish, the newest hand-written dish, a
        // brand row and an imported row, so a truncated or swapped asset fails.
        assertTrue("expected the full table, got ${realFoods.size}", realFoods.size > 4_000)
        val ids = realFoods.map { it.id }.toSet()
        for (id in listOf("si_idli", "pi_thepla", "brand_wpc_myprotein_mango", "csv_cheese_slice")) {
            assertTrue("the shipped table is missing $id", id in ids)
        }
    }

    @Test
    fun matchesAgainstTheRealTable() {
        assertEquals("si_masala_dosa", findFoodForName("Masala Dosa", realFoods)?.id)
        assertEquals("si_idli", findFoodForName("idli", realFoods)?.id)
        assertEquals("si_idli", findFoodForName("2 idli", realFoods)?.id)
        assertEquals("rm_curd_rice", findFoodForName("thayir sadam", realFoods)?.id)
        assertEquals("pi_chapati", findFoodForName("chapati", realFoods)?.id)
    }

    @Test
    fun dosaAloneIsAmbiguousInTheRealTable() {
        // Several dosas contain the word; nothing says which one was on the plate.
        assertNull(findFoodForName("dosa", realFoods))
    }

    @Test
    fun realTableMacrosBeatTheModelsOwnNumbers() {
        val items = matchRecognisedFoods(
            parseRecognition("[{\"name\":\"masala dosa\",\"grams\":180,\"kcal\":999,\"protein\":1,\"carbs\":1,\"fat\":1}]"),
            realFoods
        )
        assertEquals("si_masala_dosa", items[0].foodId)
        assertEquals(310, items[0].macros.kcal)
    }

}
