package com.onlynaren.openmycaltracker.data

data class FoodItem(
    val id: String,
    val name: String,
    val aliases: List<String> = emptyList(),
    val category: String,
    val unitLabel: String,
    val gramsPerUnit: Double,
    val kcal: Int,
    val protein: Double,
    val carbs: Double,
    val fat: Double,
    val fiber: Double = 0.0,
    val prepScalable: Boolean = false,
    val isCustom: Boolean = false,
    val estimated: Boolean = false,
    // Set for a food cached from Open Food Facts, so the UI can label where it came from.
    val source: String? = null
)

data class LogEntry(
    val id: String,
    val date: String, // YYYY-MM-DD
    val hour: Int,    // 0..23
    // Entries logged together (a saved combo) share a group id and carry the combo name.
    // Same fields the web app writes, so a combo logged on either platform groups the same way.
    val groupId: String? = null,
    val groupName: String? = null,
    val foodId: String,
    val name: String,
    val unitLabel: String,
    val quantity: Double,
    val prepStyle: String, // home | standard | restaurant
    val kcal: Int,
    val protein: Double,
    val carbs: Double,
    val fat: Double,
    val fiber: Double = 0.0,
    val createdAt: Long
)

data class DayMeta(
    val date: String,
    val status: String = "normal", // normal | partial | fasted
    val dayType: String = "rest",  // workout | rest
    val waterMl: Int = 0,
    val activeBurnedKcal: Int = 0,
    val totalBurnedKcal: Int = 0,
    val steps: Int = 0,
    val manualActivity: Boolean = false
)

data class WeightEntry(
    val date: String,
    val weightKg: Double
)

data class UserProfile(
    val sex: String = "male",
    val age: Int = 26,
    val heightCm: Int = 173,
    val activityLevel: String = "moderate",
    val workoutType: String = "strength"
)

data class PlanConfig(
    val goalType: String = "lose", // lose | maintain | gain
    val goalWeightKg: Double = 68.0,
    val rateKgPerWeek: Double = -0.35,
    val proteinLevel: String = "moderate", // low | moderate | high | extra-high
    val targetCalories: Int = 1850,
    val targetProtein: Int = 115,
    val targetFat: Int = 55,
    val targetCarbs: Int = 224,
    val estimatedExpenditure: Int = 2536,
    val carbCycling: Boolean = true,
    val lastCheckInDate: String? = null,
    val profile: UserProfile = UserProfile()
)

data class AppSettings(
    val themeMode: String = "dark", // dark | light | system
    val accentColor: String = "amber", // amber | sage | copper | slate
    val startWeightKg: Double? = null,
    val startDate: String? = null,
    val fastingStartAt: Long? = null,
    val fastingGoalHours: Int = 16,
    val lastBackupAt: Long? = null,
    val profileCompletedAt: Long? = null,
    val messMenu: Map<Int, List<String>> = emptyMap(),
    // 2 = weekday keys are Monday-first (Mon 0 .. Sun 6), shared with the web app.
    // Backups without this marker came from the Sunday-first web format and are remapped on import.
    val messMenuIndex: Int = MESS_MENU_INDEX_VERSION,
    // The four-meal weekly mess menu (day -> meal -> dishes) as JSON, so one dish and its kcal can
    // be edited. Empty until the first edit; the transcribed poster is the default in MessMenu.
    val messWeekJson: String = "",
    val lastHealthSyncAt: Long? = null,
    val dismissedUpdateAt: String? = null,
    // Photo food scanning is off until the person turns it on: it needs their own API key and it
    // is the only feature where something leaves the device. The key itself is not here, so it
    // never reaches a JSON backup (see PHOTO_SCAN_KEY_PREF in PhotoScan.kt).
    val photoScanEnabled: Boolean = false,
    val photoScanModel: String = PHOTO_SCAN_DEFAULT_MODEL,
    // One reminder a day to log, off until he turns it on. Minutes from midnight, so the time
    // survives a timezone change as the time he chose rather than an instant that moved.
    val reminderEnabled: Boolean = false,
    val reminderMinuteOfDay: Int = 20 * 60,
    // The two events a log cannot prove: a scan that found nothing is still a scan the person did,
    // so the badge for it is recorded when it happens rather than inferred later.
    val photoScanUsed: Boolean = false,
    val barcodeScanUsed: Boolean = false
)

const val MESS_MENU_INDEX_VERSION = 2

/** Thrown when a backup file cannot be imported, with a message meant for the user. */
class BackupImportException(message: String) : Exception(message)

/** One food inside a saved recipe, at the quantity and prep style it is logged at. */
data class SavedRecipeItem(
    val foodId: String,
    val quantity: Double,
    val prepStyle: String = "standard"
)

/**
 * A recipe the user saved from a meal, in the same shape the web app stores (`SavedRecipe` in
 * `src/types.ts`), so one saved on either platform opens on the other.
 */
data class SavedRecipe(
    val id: String,
    val name: String,
    val items: List<SavedRecipeItem>
)

/** Counts of what an import actually wrote, so the UI can report it. */
data class ImportResult(
    val logs: Int,
    val dayMeta: Int,
    val weights: Int,
    val customFoods: Int,
    val recipes: Int
)

data class TrendPoint(
    val date: String,
    val scaleKg: Double?,
    val trendKg: Double
)
