package com.onlynaren.openmycaltracker.engine

import com.onlynaren.openmycaltracker.data.DayMeta
import com.onlynaren.openmycaltracker.data.FoodItem
import com.onlynaren.openmycaltracker.data.LogEntry
import com.onlynaren.openmycaltracker.data.PlanConfig
import com.onlynaren.openmycaltracker.data.TrendPoint
import com.onlynaren.openmycaltracker.data.UserProfile
import com.onlynaren.openmycaltracker.data.WeightEntry
import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

data class ScaledMacros(
    val kcal: Int,
    val protein: Double,
    val carbs: Double,
    val fat: Double,
    val fiber: Double
)

/**
 * How much the cooking oil or ghee moves a dish, as a multiplier on kcal and on fat.
 *
 * These are the web app's numbers, the original implementation: `PREP_SCALING` in
 * `src/engine/search.ts`. They used to differ here (-15 / +45 kcal per unit and 0.85 / 1.35 on fat),
 * which is why the same food logged at home or restaurant prep showed different macros on the phone
 * than on the web. `shared/prep-scaling-parity.json` pins both apps to these values; change one,
 * change all three.
 *
 * Protein, carbs and fiber do not move with prep: the oil is fat, and the water it displaces is
 * already inside the base entry.
 */
object PrepScaling {
    data class Factor(val kcal: Double, val fat: Double)

    val STANDARD = Factor(kcal = 1.0, fat = 1.0)
    val HOME = Factor(kcal = 0.85, fat = 0.65)
    val RESTAURANT = Factor(kcal = 1.25, fat = 1.45)

    /** The multipliers for one entry. A food that is not prep-scalable always uses standard. */
    fun factors(prepScalable: Boolean, prepStyle: String): Factor = when {
        !prepScalable -> STANDARD
        prepStyle == "home" -> HOME
        prepStyle == "restaurant" -> RESTAURANT
        else -> STANDARD
    }
}

fun scaleMacros(food: FoodItem, quantity: Double, prepStyle: String): ScaledMacros {
    val q = max(0.0, quantity)
    val factor = PrepScaling.factors(food.prepScalable, prepStyle)
    val protein = ((food.protein * q) * 10.0).roundToInt() / 10.0
    val carbs = ((food.carbs * q) * 10.0).roundToInt() / 10.0
    val fat = ((food.fat * q * factor.fat) * 10.0).roundToInt() / 10.0
    val fiber = ((food.fiber * q) * 10.0).roundToInt() / 10.0
    val kcal = max(0, (food.kcal * q * factor.kcal).roundToInt())
    return ScaledMacros(kcal, protein, carbs, fat, fiber)
}

fun searchFoods(foods: List<FoodItem>, query: String, category: String = "all"): List<FoodItem> {
    val pool = if (category == "all") foods else foods.filter { it.category == category }
    val q = query.trim().lowercase()
    if (q.isEmpty()) return pool.take(40)
    val tokens = q.split(Regex("""\s+""")).filter { it.isNotEmpty() }
    return pool.filter { food ->
        val haystack = (listOf(food.name) + food.aliases).joinToString(" ").lowercase()
        tokens.all { haystack.contains(it) }
    }.sortedByDescending { if (it.isCustom) 1 else 0 }.take(40)
}

fun computeBmr(profile: UserProfile, weightKg: Double): Int {
    val base = 10.0 * weightKg + 6.25 * profile.heightCm - 5.0 * profile.age
    return (if (profile.sex == "male") base + 5.0 else base - 161.0).roundToInt()
}

fun computeBaselineExpenditure(profile: UserProfile, weightKg: Double): Int {
    val mult = when (profile.activityLevel) {
        "sedentary" -> 1.2
        "light" -> 1.375
        "moderate" -> 1.55
        "active" -> 1.725
        "athlete" -> 1.9
        else -> 1.55
    }
    val workoutAdj = when (profile.workoutType) {
        "strength" -> 1.03
        "mixed" -> 1.04
        "cardio" -> 1.02
        else -> 1.0
    }
    return (computeBmr(profile, weightKg) * mult * workoutAdj).roundToInt()
}

fun computeMacroTargets(expenditure: Int, plan: PlanConfig, refWeightKg: Double): PlanConfig {
    val dailyDelta = (plan.rateKgPerWeek * 7700.0) / 7.0
    val targetCalories = max(1200, (expenditure + dailyDelta).roundToInt())
    val proteinPerKg = when (plan.proteinLevel) {
        "low" -> 1.4
        "moderate" -> 1.8
        "high" -> 2.1
        "extra-high" -> 2.4
        else -> 1.8
    }
    val protein = max(60, (refWeightKg * proteinPerKg).roundToInt())
    val fat = max(35, ((targetCalories * 0.27) / 9.0).roundToInt())
    val remainingKcal = max(0, targetCalories - protein * 4 - fat * 9)
    val carbs = max(20, (remainingKcal / 4.0).roundToInt())
    return plan.copy(
        estimatedExpenditure = expenditure,
        targetCalories = targetCalories,
        targetProtein = protein,
        targetFat = fat,
        targetCarbs = carbs
    )
}

fun computeTrendWeights(weights: List<WeightEntry>): List<TrendPoint> {
    if (weights.isEmpty()) return emptyList()
    val sorted = weights.sortedBy { it.date }
    val out = mutableListOf<TrendPoint>()
    var ewma = sorted.first().weightKg
    val alpha = 0.15
    for (w in sorted) {
        ewma = alpha * w.weightKg + (1.0 - alpha) * ewma
        out.add(TrendPoint(w.date, w.weightKg, (ewma * 100.0).roundToInt() / 100.0))
    }
    return out
}

fun computeAdaptiveExpenditure(
    logs: List<LogEntry>,
    dayMeta: List<DayMeta>,
    weights: List<WeightEntry>,
    plan: PlanConfig,
    today: String
): Triple<Int, Int, Boolean> {
    val todayDate = LocalDate.parse(today)
    val startDate = todayDate.minusDays(20)
    val metaMap = dayMeta.associateBy { it.date }
    val kcalByDate = mutableMapOf<String, Double>()
    for (l in logs) {
        val d = runCatching { LocalDate.parse(l.date) }.getOrNull() ?: continue
        if (!d.isBefore(startDate) && !d.isAfter(todayDate)) {
            kcalByDate[l.date] = (kcalByDate[l.date] ?: 0.0) + l.kcal
        }
    }
    val validIntakes = kcalByDate.entries
        .filter { (date, kcal) ->
            val status = metaMap[date]?.status ?: "normal"
            status == "normal" && kcal > 400.0
        }
        .map { it.value }

    val trend = computeTrendWeights(weights)
    val recentWeighIns = weights.count {
        val d = runCatching { LocalDate.parse(it.date) }.getOrNull() ?: return@count false
        !d.isBefore(startDate) && !d.isAfter(todayDate)
    }

    if (validIntakes.size < 10 || recentWeighIns < 3 || trend.size < 2) {
        return Triple(plan.estimatedExpenditure, validIntakes.size, false)
    }

    val avgIntake = validIntakes.average()
    val latest = trend.last()
    val earliest = trend.firstOrNull {
        val d = LocalDate.parse(it.date)
        !d.isBefore(startDate)
    } ?: trend.first()
    val daysSpan = max(1, java.time.temporal.ChronoUnit.DAYS.between(
        LocalDate.parse(earliest.date),
        LocalDate.parse(latest.date)
    ).toInt())
    val weightChangeKg = latest.trendKg - earliest.trendKg
    val dailySurplus = (weightChangeKg * 7700.0) / daysSpan
    val est = max(1200, (avgIntake - dailySurplus).roundToInt())
    val blended = if (abs(est - plan.estimatedExpenditure) > 600) {
        ((plan.estimatedExpenditure * 0.5) + (est * 0.5)).roundToInt()
    } else {
        est
    }
    return Triple(blended, validIntakes.size, true)
}

/** A day's targets, after the rest/workout swing. */
data class DayTargets(val kcal: Int, val protein: Int, val fat: Int, val carbs: Int)

/**
 * The plan's targets for a rest or a workout day.
 *
 * The web build has had this since the carb-cycling pass: the plan's own numbers are the workout
 * day, and a rest day takes 12% off the calories with the carbs following at 4 kcal a gram, floored
 * at 1,200 kcal. Android had the field on [DayMeta] and nothing read it, so the app showed the
 * workout figure on every day and disagreed with the web on rest days (2,279 against 2,006). Same
 * rule here, so all three screens agree.
 */
fun cycledDayTargets(plan: PlanConfig, dayType: String): DayTargets {
    val base = DayTargets(plan.targetCalories, plan.targetProtein, plan.targetFat, plan.targetCarbs)
    if (!plan.carbCycling) return base
    val delta = (plan.targetCalories * 0.12).roundToInt()
    return if (dayType == "workout") {
        base.copy(kcal = base.kcal + delta, carbs = base.carbs + (delta / 4.0).roundToInt())
    } else {
        val rest = max(1200, plan.targetCalories - delta)
        val drop = plan.targetCalories - rest
        base.copy(kcal = rest, carbs = max(30, base.carbs - (drop / 4.0).roundToInt()))
    }
}
