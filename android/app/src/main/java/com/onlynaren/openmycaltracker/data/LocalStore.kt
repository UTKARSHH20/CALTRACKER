package com.onlynaren.openmycaltracker.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

class LocalStore(private val context: Context) {
    private val prefs = context.getSharedPreferences("openmycaltracker_store", Context.MODE_PRIVATE)
    private val io = java.util.concurrent.Executors.newSingleThreadExecutor()

    fun loadFoods(): List<FoodItem> {
        val text = context.assets.open("indianFoods.json").bufferedReader().use { it.readText() }
        val arr = JSONArray(text)
        return buildList(arr.length()) {
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val aliasesArr = o.optJSONArray("aliases")
                val aliases = if (aliasesArr != null) {
                    List(aliasesArr.length()) { idx -> aliasesArr.getString(idx) }
                } else emptyList()
                add(
                    FoodItem(
                        id = o.getString("id"),
                        name = o.getString("name"),
                        aliases = aliases,
                        category = o.getString("category"),
                        unitLabel = o.getString("unitLabel"),
                        gramsPerUnit = o.optDouble("gramsPerUnit", 100.0),
                        kcal = o.getInt("kcal"),
                        protein = o.optDouble("protein", 0.0),
                        carbs = o.optDouble("carbs", 0.0),
                        fat = o.optDouble("fat", 0.0),
                        fiber = o.optDouble("fiber", 0.0),
                        prepScalable = o.optBoolean("prepScalable", false),
                        estimated = o.optBoolean("estimated", false)
                    )
                )
            }
        }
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
            lastHealthSyncAt = if (!o.isNull("lastHealthSyncAt")) o.optLong("lastHealthSyncAt") else null,
            dismissedUpdateAt = if (o.isNull("dismissedUpdateAt")) null else o.optString("dismissedUpdateAt", "").ifEmpty { null }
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
                if (settings.lastHealthSyncAt != null) put("lastHealthSyncAt", settings.lastHealthSyncAt)
                if (settings.dismissedUpdateAt != null) put("dismissedUpdateAt", settings.dismissedUpdateAt)
            }
            prefs.edit().putString("settings", o.toString()).apply()
        }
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
                isCustom = true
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
                        put("isCustom", true)
                    }
                )
            }
            prefs.edit().putString("custom_foods", arr.toString()).apply()
        }
    }

    /**
     * Writes the whole store as a backup. With a passphrase the JSON is wrapped in the same
     * AES-GCM envelope the web app writes, so either app can restore it.
     */
    fun exportBackupJson(passphrase: String? = null): String {
        // Mark the weekday convention so a web import reads this menu as Monday-first.
        val settingsJson = JSONObject(prefs.getString("settings", "{}"))
            .put("messMenuIndex", MESS_MENU_INDEX_VERSION)
        val plain = JSONObject().apply {
            put("version", 1)
            put("exportedAt", System.currentTimeMillis())
            put("logs", JSONArray(prefs.getString("logs", "[]")))
            put("dayMeta", JSONArray(prefs.getString("day_meta", "[]")))
            put("weights", JSONArray(prefs.getString("weights", "[]")))
            put("customFoods", JSONArray(prefs.getString("custom_foods", "[]")))
            put("plan", JSONObject(prefs.getString("plan", "{}")))
            put("settings", settingsJson)
        }.toString(2)
        val pass = passphrase?.trim().orEmpty()
        if (pass.isEmpty()) return plain
        return BackupCrypto.encrypt(plain, pass).toString(2)
    }

    /**
     * Restores a JSON backup written by this app or by the web app, encrypted or plain.
     *
     * Throws [BackupImportException] with a message meant for the user when the file cannot be
     * restored. An encrypted backup without its passphrase is refused rather than half-imported.
     */
    fun importBackupJson(json: String, passphrase: String? = null): ImportResult {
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
        val planJson = root.optJSONObject("plan")
        val settingsJson = root.optJSONObject("settings")
        if (logsJson == null && dayMetaJson == null && weightsJson == null &&
            customFoodsJson == null && planJson == null && settingsJson == null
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
        } catch (e: Exception) {
            throw BackupImportException("That backup is damaged or incomplete; nothing was imported")
        }

        prefs.edit().apply {
            logsJson?.let { putString("logs", it.toString()) }
            dayMetaJson?.let { putString("day_meta", it.toString()) }
            weightsJson?.let { putString("weights", it.toString()) }
            customFoodsJson?.let { putString("custom_foods", it.toString()) }
            if (planJson != null && planJson.length() > 0) {
                putString("plan", planJson.toString())
            }
            if (settingsJson != null && settingsJson.length() > 0) {
                putString("settings", normalizeImportedSettings(settingsJson).toString())
            }
        }.apply()

        return ImportResult(
            logs = logsJson?.length() ?: 0,
            dayMeta = dayMetaJson?.length() ?: 0,
            weights = weightsJson?.length() ?: 0,
            customFoods = customFoodsJson?.length() ?: 0
        )
    }

    /**
     * Rewrites Sunday-first mess menus (the old web format) to the Monday-first keys this app uses.
     * Backups that already carry the marker are left alone.
     */
    private fun normalizeImportedSettings(raw: JSONObject): JSONObject {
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
