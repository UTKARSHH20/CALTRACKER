package com.onlynaren.openmycaltracker.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

private const val SECRET_PREFS = "openmycaltracker_secret"

class LocalStore(private val context: Context) {
    private val prefs = context.getSharedPreferences("openmycaltracker_store", Context.MODE_PRIVATE)
    // Its own file, because Android's automatic backup works per file: the store is backed up so a
    // new phone gets the logs, and this one is excluded in res/xml/backup_rules.xml so a credential
    // is never carried off the device by the platform, which the app's own export never did either.
    private val secretPrefs = context.getSharedPreferences(SECRET_PREFS, Context.MODE_PRIVATE)
    private val io = java.util.concurrent.Executors.newSingleThreadExecutor()
    // The food table is read once per process; see loadFoods.
    private var cachedFoods: List<FoodItem>? = null

    /**
     * The food table.
     *
     * It used to be read and parsed on every call: 4,888 foods through org.json, 58 ms of work on a
     * desktop JVM and several times that on a phone, paid at launch for a table that cannot change
     * while the app is running - it ships in the APK. Two things changed:
     *
     *  - the parse streams the asset through [android.util.JsonReader] instead of building 4,888
     *    intermediate JSONObjects, which is where most of the 58 ms went;
     *  - the result is kept for the life of the process, so the second call is free.
     *
     * [invalidateFoodCache] exists for the tests and for any future import that replaces the asset;
     * nothing in the app calls it today.
     */
    fun loadFoods(): List<FoodItem> {
        cachedFoods?.let { return it }
        val text = context.assets.open("indianFoods.json").bufferedReader().use { it.readText() }
        val parsed = parseFoods(text)
        cachedFoods = parsed
        return parsed
    }

    private fun parseFoods(text: String): List<FoodItem> {
        val reader = android.util.JsonReader(java.io.StringReader(text))
        val out = ArrayList<FoodItem>(4_900)
        reader.beginArray()
        while (reader.hasNext()) {
            var id = ""
            var name = ""
            var category = ""
            var unitLabel = "100 g"
            var gramsPerUnit = 100.0
            var kcal = 0
            var protein = 0.0
            var carbs = 0.0
            var fat = 0.0
            var fiber = 0.0
            var prepScalable = false
            var estimated = false
            var aliases: List<String> = emptyList()
            reader.beginObject()
            while (reader.hasNext()) {
                when (reader.nextName()) {
                    "id" -> id = reader.nextString()
                    "name" -> name = reader.nextString()
                    "category" -> category = reader.nextString()
                    "unitLabel" -> unitLabel = reader.nextString()
                    "gramsPerUnit" -> gramsPerUnit = reader.nextDoubleOr(100.0)
                    "kcal" -> kcal = reader.nextDoubleOr(0.0).toInt()
                    "protein" -> protein = reader.nextDoubleOr(0.0)
                    "carbs" -> carbs = reader.nextDoubleOr(0.0)
                    "fat" -> fat = reader.nextDoubleOr(0.0)
                    "fiber" -> fiber = reader.nextDoubleOr(0.0)
                    "prepScalable" -> prepScalable = reader.nextBooleanOr(false)
                    "estimated" -> estimated = reader.nextBooleanOr(false)
                    "aliases" -> {
                        val list = ArrayList<String>(4)
                        reader.beginArray()
                        while (reader.hasNext()) list.add(reader.nextString())
                        reader.endArray()
                        aliases = list
                    }
                    else -> reader.skipValue()
                }
            }
            reader.endObject()
            out.add(
                FoodItem(
                    id = id,
                    name = name,
                    aliases = aliases,
                    category = category,
                    unitLabel = unitLabel,
                    gramsPerUnit = gramsPerUnit,
                    kcal = kcal,
                    protein = protein,
                    carbs = carbs,
                    fat = fat,
                    fiber = fiber,
                    prepScalable = prepScalable,
                    estimated = estimated
                )
            )
        }
        reader.endArray()
        return out
    }

    /** A missing or differently typed field falls back instead of failing the whole table. */
    private fun android.util.JsonReader.nextDoubleOr(fallback: Double): Double =
        if (peek() == android.util.JsonToken.NUMBER) nextDouble() else { skipValue(); fallback }

    private fun android.util.JsonReader.nextBooleanOr(fallback: Boolean): Boolean =
        if (peek() == android.util.JsonToken.BOOLEAN) nextBoolean() else { skipValue(); fallback }

    fun invalidateFoodCache() {
        cachedFoods = null
    }

    fun loadLogs(): List<LogEntry> {
        val raw = prefs.getString("logs", null) ?: return emptyList()
        val arr = JSONArray(raw)
        return List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            LogEntry(
                id = o.getString("id"),
                date = o.getString("date"),
                hour = o.getInt("hour"),
                groupId = o.optString("groupId", "").ifEmpty { null },
                groupName = o.optString("groupName", "").ifEmpty { null },
                foodId = o.getString("foodId"),
                name = o.getString("name"),
                unitLabel = o.getString("unitLabel"),
                quantity = o.getDouble("quantity"),
                prepStyle = o.optString("prepStyle", "standard"),
                kcal = o.getInt("kcal"),
                protein = o.getDouble("protein"),
                carbs = o.getDouble("carbs"),
                fat = o.getDouble("fat"),
                fiber = o.optDouble("fiber", 0.0),
                createdAt = o.optLong("createdAt", 0L)
            )
        }
    }

    fun saveLogs(logs: List<LogEntry>) {
        io.execute {
            val arr = JSONArray()
            for (l in logs) {
                arr.put(
                    JSONObject().apply {
                        put("id", l.id)
                        put("date", l.date)
                        put("hour", l.hour)
                        if (l.groupId != null) put("groupId", l.groupId)
                        if (l.groupName != null) put("groupName", l.groupName)
                        put("foodId", l.foodId)
                        put("name", l.name)
                        put("unitLabel", l.unitLabel)
                        put("quantity", l.quantity)
                        put("prepStyle", l.prepStyle)
                        put("kcal", l.kcal)
                        put("protein", l.protein)
                        put("carbs", l.carbs)
                        put("fat", l.fat)
                        put("fiber", l.fiber)
                        put("createdAt", l.createdAt)
                    }
                )
            }
            prefs.edit().putString("logs", arr.toString()).apply()
        }
    }

    fun loadDayMeta(): List<DayMeta> {
        val raw = prefs.getString("day_meta", null) ?: return emptyList()
        val arr = JSONArray(raw)
        return List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            DayMeta(
                date = o.getString("date"),
                status = o.optString("status", "normal"),
                dayType = o.optString("dayType", "rest"),
                waterMl = o.optInt("waterMl", 0),
                activeBurnedKcal = o.optInt("activeBurnedKcal", 0),
                totalBurnedKcal = o.optInt("totalBurnedKcal", 0),
                steps = o.optInt("steps", 0),
                manualActivity = o.optBoolean("manualActivity", false)
            )
        }
    }

    fun saveDayMeta(meta: List<DayMeta>) {
        io.execute {
            val arr = JSONArray()
            for (m in meta) {
                arr.put(
                    JSONObject().apply {
                        put("date", m.date)
                        put("status", m.status)
                        put("dayType", m.dayType)
                        put("waterMl", m.waterMl)
                        if (m.activeBurnedKcal > 0) put("activeBurnedKcal", m.activeBurnedKcal)
                        if (m.totalBurnedKcal > 0) put("totalBurnedKcal", m.totalBurnedKcal)
                        if (m.steps > 0) put("steps", m.steps)
                        if (m.manualActivity) put("manualActivity", true)
                    }
                )
            }
            prefs.edit().putString("day_meta", arr.toString()).apply()
        }
    }

    fun loadWeights(): List<WeightEntry> {
        val raw = prefs.getString("weights", null) ?: return emptyList()
        val arr = JSONArray(raw)
        return List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            WeightEntry(date = o.getString("date"), weightKg = o.getDouble("weightKg"))
        }
    }

    fun saveWeights(weights: List<WeightEntry>) {
        io.execute {
            val arr = JSONArray()
            for (w in weights) {
                arr.put(JSONObject().apply {
                    put("date", w.date)
                    put("weightKg", w.weightKg)
                })
            }
            prefs.edit().putString("weights", arr.toString()).apply()
        }
    }

    fun loadPlan(): PlanConfig {
        val raw = prefs.getString("plan", null) ?: return PlanConfig()
        val o = JSONObject(raw)
        val p = o.optJSONObject("profile")
        val profile = if (p != null) {
            UserProfile(
                sex = p.optString("sex", "male"),
                age = p.optInt("age", 26),
                heightCm = p.optInt("heightCm", 173),
                activityLevel = p.optString("activityLevel", "moderate"),
                workoutType = p.optString("workoutType", "strength")
            )
        } else UserProfile()
        return PlanConfig(
            goalType = o.optString("goalType", "lose"),
            goalWeightKg = o.optDouble("goalWeightKg", 68.0),
            rateKgPerWeek = o.optDouble("rateKgPerWeek", -0.35),
            proteinLevel = o.optString("proteinLevel", "moderate"),
            targetCalories = o.optInt("targetCalories", 1850),
            targetProtein = o.optInt("targetProtein", 115),
            targetFat = o.optInt("targetFat", 55),
            targetCarbs = o.optInt("targetCarbs", 224),
            estimatedExpenditure = o.optInt("estimatedExpenditure", 2536),
            carbCycling = o.optBoolean("carbCycling", true),
            lastCheckInDate = if (o.isNull("lastCheckInDate")) null else o.optString("lastCheckInDate", "").ifEmpty { null },
            profile = profile
        )
    }

    fun savePlan(plan: PlanConfig) {
        io.execute {
            val o = JSONObject().apply {
                put("goalType", plan.goalType)
                put("goalWeightKg", plan.goalWeightKg)
                put("rateKgPerWeek", plan.rateKgPerWeek)
                put("proteinLevel", plan.proteinLevel)
                put("targetCalories", plan.targetCalories)
                put("targetProtein", plan.targetProtein)
                put("targetFat", plan.targetFat)
                put("targetCarbs", plan.targetCarbs)
                put("estimatedExpenditure", plan.estimatedExpenditure)
                put("carbCycling", plan.carbCycling)
                if (plan.lastCheckInDate != null) put("lastCheckInDate", plan.lastCheckInDate)
                put("profile", JSONObject().apply {
                    put("sex", plan.profile.sex)
                    put("age", plan.profile.age)
                    put("heightCm", plan.profile.heightCm)
                    put("activityLevel", plan.profile.activityLevel)
                    put("workoutType", plan.profile.workoutType)
                })
            }
            prefs.edit().putString("plan", o.toString()).apply()
        }
    }

    fun loadSettings(): AppSettings {
        val raw = prefs.getString("settings", null) ?: return AppSettings()
        val o = JSONObject(raw)
        val messMenuObj = o.optJSONObject("messMenu")
        val messMenu = if (messMenuObj != null) {
            buildMap<Int, List<String>> {
                val keys = messMenuObj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val dayIdx = k.toIntOrNull() ?: continue
                    val arr = messMenuObj.optJSONArray(k) ?: continue
                    put(dayIdx, List(arr.length()) { idx -> arr.getString(idx) })
                }
            }
        } else emptyMap()
        return AppSettings(
            themeMode = o.optString("themeMode", "dark"),
            accentColor = o.optString("accentColor", "amber"),
            startWeightKg = if (!o.isNull("startWeightKg")) o.optDouble("startWeightKg").takeIf { !it.isNaN() } else null,
            startDate = if (o.isNull("startDate")) null else o.optString("startDate", "").ifEmpty { null },
            fastingStartAt = if (!o.isNull("fastingStartAt")) o.optLong("fastingStartAt") else null,
            fastingGoalHours = o.optInt("fastingGoalHours", 16),
            lastBackupAt = if (!o.isNull("lastBackupAt")) o.optLong("lastBackupAt") else null,
            profileCompletedAt = if (!o.isNull("profileCompletedAt")) o.optLong("profileCompletedAt") else null,
            messMenu = messMenu,
            messMenuIndex = o.optInt("messMenuIndex", MESS_MENU_INDEX_VERSION),
            messWeekJson = o.optString("messWeekJson", ""),
            lastHealthSyncAt = if (!o.isNull("lastHealthSyncAt")) o.optLong("lastHealthSyncAt") else null,
            dismissedUpdateAt = if (o.isNull("dismissedUpdateAt")) null else o.optString("dismissedUpdateAt", "").ifEmpty { null },
            photoScanEnabled = o.optBoolean("photoScanEnabled", false),
            photoScanModel = o.optString("photoScanModel", PHOTO_SCAN_DEFAULT_MODEL),
            reminderEnabled = o.optBoolean("reminderEnabled", false),
            reminderMinuteOfDay = o.optInt("reminderMinuteOfDay", 20 * 60)
        )
    }

    fun saveSettings(settings: AppSettings) {
        io.execute {
            val o = JSONObject().apply {
                put("themeMode", settings.themeMode)
                put("accentColor", settings.accentColor)
                if (settings.startWeightKg != null) put("startWeightKg", settings.startWeightKg)
                if (settings.startDate != null) put("startDate", settings.startDate)
                if (settings.fastingStartAt != null) put("fastingStartAt", settings.fastingStartAt)
                put("fastingGoalHours", settings.fastingGoalHours)
                if (settings.lastBackupAt != null) put("lastBackupAt", settings.lastBackupAt)
                if (settings.profileCompletedAt != null) put("profileCompletedAt", settings.profileCompletedAt)
                if (settings.messMenu.isNotEmpty()) {
                    val menuJson = JSONObject()
                    settings.messMenu.forEach { (day, ids) ->
                        menuJson.put(day.toString(), JSONArray(ids))
                    }
                    put("messMenu", menuJson)
                }
                put("messMenuIndex", MESS_MENU_INDEX_VERSION)
                if (settings.messWeekJson.isNotEmpty()) put("messWeekJson", settings.messWeekJson)
                if (settings.lastHealthSyncAt != null) put("lastHealthSyncAt", settings.lastHealthSyncAt)
                if (settings.dismissedUpdateAt != null) put("dismissedUpdateAt", settings.dismissedUpdateAt)
                if (settings.photoScanEnabled) put("photoScanEnabled", true)
                if (settings.photoScanModel != PHOTO_SCAN_DEFAULT_MODEL) put("photoScanModel", settings.photoScanModel)
                if (settings.reminderEnabled) put("reminderEnabled", true)
                if (settings.reminderMinuteOfDay != 20 * 60) put("reminderMinuteOfDay", settings.reminderMinuteOfDay)
            }
            prefs.edit().putString("settings", o.toString()).apply()
        }
    }

    /**
     * The photo-scan API key. It lives in its own preference, never inside [AppSettings], so a
     * JSON backup cannot carry it off the device and a restore cannot bring one back.
     */
    fun loadPhotoScanKey(): String {
        val current = secretPrefs.getString(PHOTO_SCAN_KEY_PREF, "") ?: ""
        if (current.isNotEmpty()) return current
        // One-time move from where it used to live, inside the backed-up store.
        val legacy = prefs.getString(PHOTO_SCAN_KEY_PREF, "") ?: ""
        if (legacy.isNotEmpty()) {
            secretPrefs.edit().putString(PHOTO_SCAN_KEY_PREF, legacy).apply()
            prefs.edit().remove(PHOTO_SCAN_KEY_PREF).apply()
        }
        return legacy
    }

    fun savePhotoScanKey(key: String) {
        secretPrefs.edit().putString(PHOTO_SCAN_KEY_PREF, key).apply()
        // Never leave a copy behind in the file that gets backed up.
        prefs.edit().remove(PHOTO_SCAN_KEY_PREF).apply()
    }

    fun loadCustomFoods(): List<FoodItem> {
        val raw = prefs.getString("custom_foods", null) ?: return emptyList()
        val arr = JSONArray(raw)
        return List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            val aliasesArr = o.optJSONArray("aliases")
            val aliases = if (aliasesArr != null) {
                List(aliasesArr.length()) { idx -> aliasesArr.getString(idx) }
            } else emptyList()
            FoodItem(
                id = o.getString("id"),
                name = o.getString("name"),
                aliases = aliases,
                category = o.optString("category", "pan_indian"),
                unitLabel = o.optString("unitLabel", "1 serving"),
                gramsPerUnit = o.optDouble("gramsPerUnit", 100.0),
                kcal = o.getInt("kcal"),
                protein = o.optDouble("protein", 0.0),
                carbs = o.optDouble("carbs", 0.0),
                fat = o.optDouble("fat", 0.0),
                fiber = o.optDouble("fiber", 0.0),
                prepScalable = o.optBoolean("prepScalable", false),
                isCustom = true,
                source = o.optString("source", "").ifEmpty { null }
            )
        }
    }

    fun saveCustomFoods(foods: List<FoodItem>) {
        io.execute {
            val arr = JSONArray()
            for (f in foods) {
                arr.put(
                    JSONObject().apply {
                        put("id", f.id)
                        put("name", f.name)
                        put("aliases", JSONArray(f.aliases))
                        put("category", f.category)
                        put("unitLabel", f.unitLabel)
                        put("gramsPerUnit", f.gramsPerUnit)
                        put("kcal", f.kcal)
                        put("protein", f.protein)
                        put("carbs", f.carbs)
                        put("fat", f.fat)
                        put("fiber", f.fiber)
                        put("prepScalable", f.prepScalable)
                        if (f.source != null) put("source", f.source)
                        put("isCustom", true)
                    }
                )
            }
            prefs.edit().putString("custom_foods", arr.toString()).apply()
        }
    }

    fun loadRecipes(): List<SavedRecipe> {
        val raw = prefs.getString("recipes", null) ?: return emptyList()
        return RecipesJson.decode(raw)
    }

    fun saveRecipes(recipes: List<SavedRecipe>) {
        val json = RecipesJson.encode(recipes)
        io.execute { prefs.edit().putString("recipes", json).apply() }
    }

    /**
     * Writes the whole store as a backup. With a passphrase the JSON is wrapped in the same
     * AES-GCM envelope the web app writes, so either app can restore it.
     */
    fun exportBackupJson(passphrase: String? = null): String {
        // Mark the weekday convention so a web import reads this menu as Monday-first.
        val settingsJson = JSONObject(prefs.getString("settings", "{}"))
            .put("messMenuIndex", MESS_MENU_INDEX_VERSION)
        val snapshot = BackupCodec.Snapshot(
            logsJson = prefs.getString("logs", "[]") ?: "[]",
            dayMetaJson = prefs.getString("day_meta", "[]") ?: "[]",
            weightsJson = prefs.getString("weights", "[]") ?: "[]",
            customFoodsJson = prefs.getString("custom_foods", "[]") ?: "[]",
            recipesJson = prefs.getString("recipes", "[]") ?: "[]",
            planJson = prefs.getString("plan", "{}") ?: "{}",
            settingsJson = settingsJson
        )
        return BackupCodec.build(snapshot, System.currentTimeMillis(), passphrase)
    }

    /**
     * Restores a JSON backup written by this app or by the web app, encrypted or plain.
     *
     * Throws [BackupImportException] with a message meant for the user when the file cannot be
     * restored. An encrypted backup without its passphrase is refused rather than half-imported.
     */
    fun importBackupJson(json: String, passphrase: String? = null): ImportResult {
        val backup = BackupCodec.parse(json, passphrase)

        prefs.edit().apply {
            backup.logsJson?.let { putString("logs", it) }
            backup.dayMetaJson?.let { putString("day_meta", it) }
            backup.weightsJson?.let { putString("weights", it) }
            backup.customFoodsJson?.let { putString("custom_foods", it) }
            // Recipes are part of the payload the web app writes, so a backup restored here and
            // exported again has to keep them or the round trip loses the user's saved meals.
            backup.recipesJson?.let { putString("recipes", it) }
            backup.planJson?.let { putString("plan", it.toString()) }
            backup.settingsJson?.let { putString("settings", it.toString()) }
        }.apply()

        return ImportResult(
            logs = backup.logsJson?.let { JSONArray(it).length() } ?: 0,
            dayMeta = backup.dayMetaJson?.let { JSONArray(it).length() } ?: 0,
            weights = backup.weightsJson?.let { JSONArray(it).length() } ?: 0,
            customFoods = backup.customFoodsJson?.let { JSONArray(it).length() } ?: 0,
            recipes = backup.recipesJson?.let { JSONArray(it).length() } ?: 0
        )
    }
}
