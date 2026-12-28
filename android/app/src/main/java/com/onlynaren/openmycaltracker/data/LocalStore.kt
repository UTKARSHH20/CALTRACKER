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

    fun exportBackupJson(): String {
        return JSONObject().apply {
            put("version", 1)
            put("exportedAt", System.currentTimeMillis())
            put("logs", JSONArray(prefs.getString("logs", "[]")))
            put("dayMeta", JSONArray(prefs.getString("day_meta", "[]")))
            put("weights", JSONArray(prefs.getString("weights", "[]")))
            put("customFoods", JSONArray(prefs.getString("custom_foods", "[]")))
            put("plan", JSONObject(prefs.getString("plan", "{}")))
            put("settings", JSONObject(prefs.getString("settings", "{}")))
        }.toString(2)
    }

    fun importBackupJson(json: String) {
        val o = JSONObject(json)
        // Validate top-level arrays/objects before modifying SharedPreferences so a bad
        // backup file can never leave corrupt data behind or crash on next launch.
        val logsJson = if (o.has("logs") && !o.isNull("logs")) o.getJSONArray("logs") else null
        val dayMetaJson = if (o.has("dayMeta") && !o.isNull("dayMeta")) o.getJSONArray("dayMeta") else null
        val weightsJson = if (o.has("weights") && !o.isNull("weights")) o.getJSONArray("weights") else null
        val customFoodsJson = if (o.has("customFoods") && !o.isNull("customFoods")) o.getJSONArray("customFoods") else null
        val planJson = if (o.has("plan") && !o.isNull("plan")) o.getJSONObject("plan") else null
        val settingsJson = if (o.has("settings") && !o.isNull("settings")) o.getJSONObject("settings") else null

        // Pre-validate every entry's required fields before committing anything.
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

        prefs.edit().apply {
            logsJson?.let { putString("logs", it.toString()) }
            dayMetaJson?.let { putString("day_meta", it.toString()) }
            weightsJson?.let { putString("weights", it.toString()) }
            customFoodsJson?.let { putString("custom_foods", it.toString()) }
            if (planJson != null && planJson.length() > 0) {
                putString("plan", planJson.toString())
            }
            if (settingsJson != null && settingsJson.length() > 0) {
                putString("settings", settingsJson.toString())
            }
        }.apply()
    }
}
