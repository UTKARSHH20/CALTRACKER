package com.onlynaren.openmycaltracker.data

import org.json.JSONArray
import org.json.JSONObject

/**
 * The backup file the two apps share: `BackupPayload` in the web app's `src/types.ts`, written by
 * `db.exportBackup` and read by `db.importBackup` in `src/db/storage.ts`.
 *
 * Nothing here touches Android, so the whole format can be exercised on a plain JVM. That is the
 * point: a backup written on the web has to open here and a backup written here has to open on the
 * web, including the user's saved recipes.
 */
object BackupCodec {
    const val VERSION = 1

    /** Every store's JSON exactly as it sits in app storage, ready to be written into a backup. */
    data class Snapshot(
        val logsJson: String,
        val dayMetaJson: String,
        val weightsJson: String,
        val customFoodsJson: String,
        val recipesJson: String,
        val planJson: String,
        val settingsJson: JSONObject
    )

    /**
     * A parsed backup. A null store means the file did not carry it at all, so the app keeps what
     * it already has for that store rather than wiping it.
     */
    data class Parsed(
        val logsJson: String?,
        val dayMetaJson: String?,
        val weightsJson: String?,
        val customFoodsJson: String?,
        val recipesJson: String?,
        val planJson: JSONObject?,
        val settingsJson: JSONObject?
    )

    /** Builds the backup file. Key order matches the web app's payload so the two files diff cleanly. */
    fun build(snapshot: Snapshot, exportedAt: Long, passphrase: String?): String {
        val plain = JSONObject().apply {
            put("version", VERSION)
            put("exportedAt", exportedAt)
            put("logs", JSONArray(snapshot.logsJson))
            put("dayMeta", JSONArray(snapshot.dayMetaJson))
            put("weights", JSONArray(snapshot.weightsJson))
            put("plan", JSONObject(snapshot.planJson))
            put("customFoods", JSONArray(snapshot.customFoodsJson))
            put("recipes", JSONArray(snapshot.recipesJson))
            put("settings", snapshot.settingsJson)
        }.toString(2)
        val pass = passphrase?.trim().orEmpty()
        if (pass.isEmpty()) return plain
        return BackupCrypto.encrypt(plain, pass).toString(2)
    }

    /**
     * Reads a backup written by either app, encrypted or plain.
     *
     * Throws [BackupImportException] with a message meant for the user when the file cannot be
     * read. Everything is validated before the caller writes anything.
     */
    fun parse(json: String, passphrase: String? = null): Parsed {
        val parsed = try {
            JSONObject(json)
        } catch (e: Exception) {
            throw BackupImportException("That file is not a CALTRACKER backup")
        }
        val root = if (BackupCrypto.isEncrypted(parsed)) {
            val pass = passphrase?.trim().orEmpty()
            if (pass.isEmpty()) {
                throw BackupImportException(
                    "This backup is encrypted. Enter its passphrase above, then import it again."
                )
            }
            val plain = BackupCrypto.decrypt(parsed, pass)
            try {
                JSONObject(plain)
            } catch (e: Exception) {
                throw BackupImportException("That backup is not a CALTRACKER backup")
            }
        } else {
            parsed
        }

        val logsJson = root.optJSONArray("logs")
        val dayMetaJson = root.optJSONArray("dayMeta")
        val weightsJson = root.optJSONArray("weights")
        val customFoodsJson = root.optJSONArray("customFoods")
        val recipesJson = root.optJSONArray("recipes")
        val planJson = root.optJSONObject("plan")
        val settingsJson = root.optJSONObject("settings")
        if (logsJson == null && dayMetaJson == null && weightsJson == null &&
            customFoodsJson == null && recipesJson == null && planJson == null && settingsJson == null
        ) {
            throw BackupImportException("That file has no CALTRACKER data in it")
        }

        // Validate every entry before writing anything, so a bad file cannot leave corrupt data behind.
        try {
            logsJson?.let { arr ->
                for (i in 0 until arr.length()) {
                    val e = arr.getJSONObject(i)
                    e.getString("id"); e.getString("date"); e.getInt("hour")
                    e.getString("foodId"); e.getString("name"); e.getInt("kcal")
                }
            }
            dayMetaJson?.let { arr ->
                for (i in 0 until arr.length()) arr.getJSONObject(i).getString("date")
            }
            weightsJson?.let { arr ->
                for (i in 0 until arr.length()) {
                    val e = arr.getJSONObject(i)
                    e.getString("date"); e.getDouble("weightKg")
                }
            }
            customFoodsJson?.let { arr ->
                for (i in 0 until arr.length()) {
                    val e = arr.getJSONObject(i)
                    e.getString("id"); e.getString("name"); e.getInt("kcal")
                }
            }
            recipesJson?.let { arr ->
                for (i in 0 until arr.length()) {
                    val e = arr.getJSONObject(i)
                    e.getString("id"); e.getString("name")
                    val items = e.optJSONArray("items") ?: continue
                    for (j in 0 until items.length()) items.getJSONObject(j).getString("foodId")
                }
            }
        } catch (e: Exception) {
            throw BackupImportException("That backup is damaged or incomplete; nothing was imported")
        }

        return Parsed(
            logsJson = logsJson?.toString(),
            dayMetaJson = dayMetaJson?.toString(),
            weightsJson = weightsJson?.toString(),
            customFoodsJson = customFoodsJson?.toString(),
            recipesJson = recipesJson?.toString(),
            planJson = planJson?.takeIf { it.length() > 0 },
            settingsJson = settingsJson?.takeIf { it.length() > 0 }?.let { normalizeSettings(it) }
        )
    }

    /**
     * Rewrites Sunday-first mess menus (the old web format) to the Monday-first keys this app uses.
     * Backups that already carry the marker are left alone.
     */
    fun normalizeSettings(raw: JSONObject): JSONObject {
        val index = if (raw.has("messMenuIndex") && !raw.isNull("messMenuIndex")) {
            raw.optInt("messMenuIndex", 0)
        } else {
            0
        }
        val menu = raw.optJSONObject("messMenu")
        if (menu == null || index >= MESS_MENU_INDEX_VERSION) {
            raw.put("messMenuIndex", MESS_MENU_INDEX_VERSION)
            return raw
        }
        val remapped = JSONObject()
        val keys = menu.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            val day = key.toIntOrNull() ?: continue
            if (day < 0 || day > 6) continue
            remapped.put(((day + 6) % 7).toString(), menu.optJSONArray(key) ?: JSONArray())
        }
        raw.put("messMenu", remapped)
        raw.put("messMenuIndex", MESS_MENU_INDEX_VERSION)
        return raw
    }
}

/**
 * The saved-recipe rows, in the shape the web app stores in its `recipes` object store and writes
 * into a backup: `{id, name, items: [{foodId, quantity, prepStyle}]}`.
 */
object RecipesJson {
    fun toJson(recipe: SavedRecipe): JSONObject = JSONObject().apply {
        put("id", recipe.id)
        put("name", recipe.name)
        put("items", JSONArray().apply {
            for (item in recipe.items) {
                put(
                    JSONObject().apply {
                        put("foodId", item.foodId)
                        put("quantity", item.quantity)
                        put("prepStyle", item.prepStyle)
                    }
                )
            }
        })
    }

    fun encode(recipes: List<SavedRecipe>): String {
        val arr = JSONArray()
        for (recipe in recipes) arr.put(toJson(recipe))
        return arr.toString()
    }

    fun decode(raw: String): List<SavedRecipe> {
        val arr = try {
            JSONArray(raw)
        } catch (e: Exception) {
            return emptyList()
        }
        val out = ArrayList<SavedRecipe>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val id = o.optString("id", "")
            if (id.isEmpty()) continue
            val itemsArr = o.optJSONArray("items")
            val items = if (itemsArr == null) emptyList() else buildList(itemsArr.length()) {
                for (idx in 0 until itemsArr.length()) {
                    val item = itemsArr.optJSONObject(idx) ?: continue
                    val foodId = item.optString("foodId", "")
                    if (foodId.isEmpty()) continue
                    add(
                        SavedRecipeItem(
                            foodId = foodId,
                            quantity = item.optDouble("quantity", 1.0),
                            prepStyle = item.optString("prepStyle", "standard")
                        )
                    )
                }
            }
            out.add(SavedRecipe(id = id, name = o.optString("name", "Saved recipe"), items = items))
        }
        return out
    }
}
