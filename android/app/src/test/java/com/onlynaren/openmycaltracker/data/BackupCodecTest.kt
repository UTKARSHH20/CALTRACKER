package com.onlynaren.openmycaltracker.data

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Guards the one file both apps share.
 *
 * A backup exported on the web and restored here, then exported again, has to come out with the
 * user's saved recipes still in it. That is exactly what used to break: the Android export did not
 * write the recipes store at all, so a single restore-and-re-export threw them away without saying
 * anything. These tests are the thing that fails if it comes back.
 *
 * Plain JVM: no emulator, no Android framework, so they run in CI on every push and pull request.
 * The fixture is the payload shape the web app writes (`exportBackup` in `src/db/storage.ts`,
 * `BackupPayload` in `src/types.ts`), written out the way the browser writes it.
 */
class BackupCodecTest {

    private val exportedAt = 1_767_024_000_000L

    /**
     * A backup as the web app writes it: three log rows (two of them one combo), a day meta, a
     * weigh-in, a plan, a custom food, two saved recipes and settings.
     */
    private val webBackup = """
        {
          "version": 1,
          "exportedAt": 1767024000000,
          "logs": [
            {"id":"log_1","date":"2026-12-29","hour":8,"foodId":"poha","name":"Poha","unitLabel":"bowl",
             "quantity":1,"prepStyle":"home","kcal":250,"protein":5,"carbs":45,"fat":6,"fiber":2,
             "createdAt":1767016800000},
            {"id":"log_2","date":"2026-12-29","hour":8,"foodId":"chai","name":"Chai","unitLabel":"cup",
             "quantity":1,"prepStyle":"home","kcal":90,"protein":3,"carbs":10,"fat":4,"fiber":0,
             "createdAt":1767016800000,"groupId":"grp_1","groupName":"8 AM Meal"},
            {"id":"log_3","date":"2026-12-29","hour":8,"foodId":"idli","name":"Idli","unitLabel":"piece",
             "quantity":3,"prepStyle":"home","kcal":180,"protein":6,"carbs":36,"fat":1,"fiber":1,
             "createdAt":1767016800000,"groupId":"grp_1","groupName":"8 AM Meal"}
          ],
          "dayMeta": [
            {"date":"2026-12-29","status":"normal","dayType":"workout","waterMl":2500,"steps":8100}
          ],
          "weights": [{"date":"2026-12-29","weightKg":72.4}],
          "plan": {"goalType":"lose","goalWeightKg":68,"rateKgPerWeek":-0.35,"targetCalories":1850,
                   "targetProtein":115,"targetFat":55,"targetCarbs":224,"estimatedExpenditure":2536,
                   "carbCycling":true},
          "customFoods": [
            {"id":"custom_1","name":"Hostel dal","category":"dal","unitLabel":"bowl","gramsPerUnit":200,
             "kcal":210,"protein":12,"carbs":30,"fat":5,"fiber":6,"isCustom":true}
          ],
          "recipes": [
            {"id":"rec_1767016800000","name":"8 AM Meal","items":[
              {"foodId":"chai","quantity":1,"prepStyle":"home"},
              {"foodId":"idli","quantity":3,"prepStyle":"home"}]},
            {"id":"rec_1767020400000","name":"Hostel dinner","items":[
              {"foodId":"custom_1","quantity":1.5,"prepStyle":"standard"},
              {"foodId":"dal","quantity":2,"prepStyle":"restaurant"},
              {"foodId":"roti","quantity":3,"prepStyle":"home"}]}
          ],
          "settings": {"themeMode":"dark","accentColor":"amber","fastingGoalHours":16,
                       "messMenuIndex":2,"messMenu":{"0":["Poha","Chai"],"1":["Idli","Sambar"]}}
        }
    """.trimIndent()

    // ---------------------------------------------------------------- recipes

    @Test
    fun recipesSurviveARestoreAndAReExport() {
        val onDevice = RecipesJson.decode(BackupCodec.parse(webBackup).recipesJson!!)
        assertEquals("both recipes should arrive from the web backup", 2, onDevice.size)

        val reExported = BackupCodec.build(snapshotOf(BackupCodec.parse(webBackup)), exportedAt, null)
        val afterSecondImport = RecipesJson.decode(BackupCodec.parse(reExported).recipesJson!!)

        // Whole rows, in order: ids, names and every item.
        assertEquals(onDevice, afterSecondImport)
        assertEquals(
            listOf("rec_1767016800000", "rec_1767020400000"),
            afterSecondImport.map { it.id }
        )
        assertEquals(listOf("8 AM Meal", "Hostel dinner"), afterSecondImport.map { it.name })
        assertEquals(
            listOf(
                SavedRecipeItem(foodId = "chai", quantity = 1.0, prepStyle = "home"),
                SavedRecipeItem(foodId = "idli", quantity = 3.0, prepStyle = "home")
            ),
            afterSecondImport[0].items
        )
        assertEquals(
            listOf(
                SavedRecipeItem(foodId = "custom_1", quantity = 1.5, prepStyle = "standard"),
                SavedRecipeItem(foodId = "dal", quantity = 2.0, prepStyle = "restaurant"),
                SavedRecipeItem(foodId = "roti", quantity = 3.0, prepStyle = "home")
            ),
            afterSecondImport[1].items
        )
    }

    /**
     * The web app's importer reads these keys and nothing else, so the re-export has to keep the
     * item shape exactly as `SavedRecipeItem` in `src/types.ts` declares it.
     */
    @Test
    fun reExportedRecipeItemsKeepTheWebAppsShape() {
        val reExported = BackupCodec.build(snapshotOf(BackupCodec.parse(webBackup)), exportedAt, null)
        val dinner = JSONObject(reExported).getJSONArray("recipes").getJSONObject(1)
        assertEquals("rec_1767020400000", dinner.getString("id"))
        val items = dinner.getJSONArray("items")
        assertEquals(3, items.length())
        for (i in 0 until items.length()) {
            assertEquals(
                "an item carries exactly foodId, quantity and prepStyle",
                setOf("foodId", "quantity", "prepStyle"),
                items.getJSONObject(i).keys().asSequence().toSet()
            )
        }
        assertEquals("custom_1", items.getJSONObject(0).getString("foodId"))
        assertEquals(1.5, items.getJSONObject(0).getDouble("quantity"), 0.0)
        assertEquals("standard", items.getJSONObject(0).getString("prepStyle"))
        assertEquals("dal", items.getJSONObject(1).getString("foodId"))
        assertEquals(2.0, items.getJSONObject(1).getDouble("quantity"), 0.0)
        assertEquals("restaurant", items.getJSONObject(1).getString("prepStyle"))
    }

    /** A recipe saved on the phone has to be written in the shape the web app's store reads. */
    @Test
    fun aRecipeSavedOnThePhoneIsWrittenInTheWebAppsShape() {
        val onDevice = RecipesJson.encode(
            listOf(
                SavedRecipe(
                    id = "rec_1767030000000",
                    name = "Phone meal",
                    items = listOf(
                        SavedRecipeItem(foodId = "idli", quantity = 2.0, prepStyle = "home"),
                        SavedRecipeItem(foodId = "chai", quantity = 1.0, prepStyle = "home")
                    )
                )
            )
        )
        val row = JSONArray(onDevice).getJSONObject(0)
        assertEquals(setOf("id", "name", "items"), row.keys().asSequence().toSet())
        assertEquals("rec_1767030000000", row.getString("id"))
        assertEquals("Phone meal", row.getString("name"))
        assertEquals(2, row.getJSONArray("items").length())

        // And it comes back out of a backup unchanged.
        val file = BackupCodec.build(
            snapshotOf(BackupCodec.parse(webBackup)).copy(recipesJson = onDevice), exportedAt, null
        )
        val afterImport = RecipesJson.decode(BackupCodec.parse(file).recipesJson!!)
        assertEquals("rec_1767030000000", afterImport[0].id)
        assertEquals(
            listOf(
                SavedRecipeItem(foodId = "idli", quantity = 2.0, prepStyle = "home"),
                SavedRecipeItem(foodId = "chai", quantity = 1.0, prepStyle = "home")
            ),
            afterImport[0].items
        )
    }

    /**
     * An older backup has no `recipes` key at all. The import must leave the recipes already on the
     * device alone rather than wiping them, which is why a missing store parses as null.
     */
    @Test
    fun aBackupWithoutRecipesLeavesTheRecipesAlreadyOnTheDevice() {
        val withoutRecipes = JSONObject(webBackup).apply { remove("recipes") }.toString()

        val restored = BackupCodec.parse(withoutRecipes)
        assertNull("a store the file does not carry must stay null", restored.recipesJson)
        assertNotNull(restored.logsJson)

        // Import wrote nothing for recipes, so the device still holds its own; the next export
        // writes them back out, exactly as LocalStore.exportBackup reads them from prefs.
        val onDevice = RecipesJson.encode(
            listOf(
                SavedRecipe(
                    id = "rec_device",
                    name = "Saved on the phone",
                    items = listOf(SavedRecipeItem(foodId = "poha", quantity = 1.0, prepStyle = "home"))
                )
            )
        )
        val reExported = BackupCodec.build(
            snapshotOf(restored).copy(recipesJson = onDevice), exportedAt, null
        )
        val after = RecipesJson.decode(BackupCodec.parse(reExported).recipesJson!!)
        assertEquals(listOf("rec_device"), after.map { it.id })
        assertEquals("Saved on the phone", after[0].name)
    }

    // ------------------------------------------------------------ the payload

    @Test
    fun theExportWritesEveryStoreTheWebAppReads() {
        val reExported = BackupCodec.build(snapshotOf(BackupCodec.parse(webBackup)), exportedAt, null)
        val root = JSONObject(reExported)

        assertEquals(1, root.getInt("version"))
        assertEquals(exportedAt, root.getLong("exportedAt"))
        for (key in listOf("logs", "dayMeta", "weights", "customFoods", "recipes")) {
            assertTrue("$key is missing from the export", root.has(key))
            assertTrue("$key came out empty", root.getJSONArray(key).length() > 0)
        }
        assertTrue(root.has("plan"))
        assertTrue(root.has("settings"))
    }

    @Test
    fun theOtherStoresSurviveTheSameRoundTrip() {
        val reExported = BackupCodec.build(snapshotOf(BackupCodec.parse(webBackup)), exportedAt, null)
        val root = JSONObject(reExported)

        val logs = root.getJSONArray("logs")
        assertEquals(3, logs.length())
        assertEquals("grp_1", logs.getJSONObject(1).getString("groupId"))
        assertEquals("8 AM Meal", logs.getJSONObject(2).getString("groupName"))

        assertEquals("2026-12-29", root.getJSONArray("dayMeta").getJSONObject(0).getString("date"))
        assertEquals(72.4, root.getJSONArray("weights").getJSONObject(0).getDouble("weightKg"), 0.0)
        assertEquals("custom_1", root.getJSONArray("customFoods").getJSONObject(0).getString("id"))
        assertEquals(1850, root.getJSONObject("plan").getInt("targetCalories"))
    }

    @Test
    fun settingsKeepTheSharedMenuIndexAndMenu() {
        val reExported = BackupCodec.build(snapshotOf(BackupCodec.parse(webBackup)), exportedAt, null)
        val settings = JSONObject(reExported).getJSONObject("settings")
        assertEquals("dark", settings.getString("themeMode"))
        assertEquals(MESS_MENU_INDEX_VERSION, settings.getInt("messMenuIndex"))
        assertEquals(2, settings.getJSONObject("messMenu").getJSONArray("0").length())
    }

    // --------------------------------------------------------------- encrypted

    @Test
    fun anEncryptedBackupRoundTripsWithItsRecipes() {
        val file = BackupCodec.build(
            snapshotOf(BackupCodec.parse(webBackup)), exportedAt, "  correct horse battery  "
        )
        val envelope = JSONObject(file)
        assertTrue(envelope.getBoolean("encrypted"))
        assertEquals("AES-GCM", envelope.getString("alg"))
        assertEquals("PBKDF2-SHA256", envelope.getString("kdf"))
        assertEquals(600_000, envelope.getInt("iterations"))
        assertFalse("the file must not carry the recipes in the clear", file.contains("rec_1767016800000"))

        // The passphrase is trimmed on both sides, as the import screen does.
        val recipes = RecipesJson.decode(
            BackupCodec.parse(file, "correct horse battery").recipesJson!!
        )
        assertEquals(listOf("rec_1767016800000", "rec_1767020400000"), recipes.map { it.id })
        assertEquals("Hostel dinner", recipes[1].name)
        assertEquals(3, recipes[1].items.size)
    }

    @Test
    fun aWrongPassphraseIsRefused() {
        val file = BackupCodec.build(snapshotOf(BackupCodec.parse(webBackup)), exportedAt, "right")
        assertRefused(file, "wrong", "Wrong passphrase")
    }

    @Test
    fun anEncryptedBackupWithoutAPassphraseIsRefused() {
        val file = BackupCodec.build(snapshotOf(BackupCodec.parse(webBackup)), exportedAt, "right")
        assertRefused(file, null, "encrypted")
        assertRefused(file, "   ", "encrypted")
    }

    /** Backups the web app wrote before it raised the iteration count to 600k carry 120k, or none. */
    @Test
    fun aBackupEncryptedWithTheOlderIterationCountStillOpens() {
        val plain = BackupCodec.build(snapshotOf(BackupCodec.parse(webBackup)), exportedAt, null)
        for (writeIterations in listOf(true, false)) {
            val legacy = encryptEnvelope(plain, "legacy pass", 120_000, writeIterations)
            val recipes = RecipesJson.decode(BackupCodec.parse(legacy, "legacy pass").recipesJson!!)
            assertEquals(
                "iterations field written: $writeIterations",
                listOf("rec_1767016800000", "rec_1767020400000"),
                recipes.map { it.id }
            )
        }
    }

    // ------------------------------------------------------------- refusals

    @Test
    fun aRecipeWithoutAFoodIdIsRefusedInsteadOfHalfImported() {
        val broken = JSONObject(webBackup).apply {
            getJSONArray("recipes").getJSONObject(0).getJSONArray("items").getJSONObject(0).remove("foodId")
        }.toString()
        assertRefused(broken, null, "damaged or incomplete")
    }

    @Test
    fun aFileThatIsNotABackupIsRefused() {
        assertRefused("not json at all", null, "not a CALTRACKER backup")
        assertRefused("""{"hello":1}""", null, "no CALTRACKER data")
    }

    // ----------------------------------------------------------------- helpers

    /**
     * What the app exports: every store it holds, with the same fallbacks `LocalStore.exportBackup`
     * uses for a store the backup did not carry.
     */
    private fun snapshotOf(parsed: BackupCodec.Parsed) = BackupCodec.Snapshot(
        logsJson = parsed.logsJson ?: "[]",
        dayMetaJson = parsed.dayMetaJson ?: "[]",
        weightsJson = parsed.weightsJson ?: "[]",
        customFoodsJson = parsed.customFoodsJson ?: "[]",
        recipesJson = parsed.recipesJson ?: "[]",
        planJson = parsed.planJson?.toString() ?: "{}",
        settingsJson = parsed.settingsJson ?: JSONObject("{}")
    )

    private fun assertRefused(json: String, passphrase: String?, messageFragment: String) {
        val failure = try {
            BackupCodec.parse(json, passphrase)
            null
        } catch (e: BackupImportException) {
            e
        }
        assertNotNull("expected the import to be refused, but it was accepted", failure)
        assertTrue(
            "unexpected message: ${failure!!.message}",
            failure.message.orEmpty().contains(messageFragment)
        )
    }

    /** Writes the same envelope the web app writes, at a chosen iteration count. */
    private fun encryptEnvelope(
        plain: String,
        passphrase: String,
        iterations: Int,
        writeIterations: Boolean
    ): String {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val iv = ByteArray(12).also { SecureRandom().nextBytes(it) }
        val spec = PBEKeySpec(passphrase.toCharArray(), salt, iterations, 256)
        val key = SecretKeySpec(
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded, "AES"
        )
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, iv))
        val ciphertext = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        val b64 = Base64.getEncoder()
        return JSONObject().apply {
            put("encrypted", true)
            put("alg", "AES-GCM")
            put("kdf", "PBKDF2-SHA256")
            if (writeIterations) put("iterations", iterations)
            put("salt", b64.encodeToString(salt))
            put("iv", b64.encodeToString(iv))
            put("ciphertext", b64.encodeToString(ciphertext))
        }.toString()
    }
}
