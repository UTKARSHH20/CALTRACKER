package com.onlynaren.openmycaltracker

import android.content.Intent
import android.net.Uri
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.FormatListBulleted
import androidx.compose.material.icons.outlined.Restaurant
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.TrackChanges
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.health.connect.client.PermissionController
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.onlynaren.openmycaltracker.data.DayMeta
import com.onlynaren.openmycaltracker.data.CsvExport
import com.onlynaren.openmycaltracker.data.HealthConnectManager
import com.onlynaren.openmycaltracker.data.LogEntry
import com.onlynaren.openmycaltracker.data.LocalStore
import com.onlynaren.openmycaltracker.data.Reminders
import com.onlynaren.openmycaltracker.data.SavedRecipe
import com.onlynaren.openmycaltracker.data.SavedRecipeItem
import com.onlynaren.openmycaltracker.ui.CalBottomNav
import com.onlynaren.openmycaltracker.ui.CalNavDestination
import com.onlynaren.openmycaltracker.data.WeightEntry
import com.onlynaren.openmycaltracker.engine.computeAdaptiveExpenditure
import com.onlynaren.openmycaltracker.engine.computeMacroTargets
import com.onlynaren.openmycaltracker.engine.computeTrendWeights
import com.onlynaren.openmycaltracker.ui.DashboardScreen
import com.onlynaren.openmycaltracker.ui.LogScreen
import com.onlynaren.openmycaltracker.ui.MessScreen
import com.onlynaren.openmycaltracker.ui.OpenMyCalTrackerTheme
import com.onlynaren.openmycaltracker.ui.rememberReduceMotion
import com.onlynaren.openmycaltracker.ui.PlanScreen
import com.onlynaren.openmycaltracker.ui.ProfileSetupScreen
import com.onlynaren.openmycaltracker.ui.QuickLogSheet
import com.onlynaren.openmycaltracker.ui.PhotoScanDialog
import com.onlynaren.openmycaltracker.ui.SettingsScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime

private const val RELEASE_API_URL = "https://api.github.com/repos/UTKARSHH20/CALTRACKER/releases/latest"
private const val APK_DOWNLOAD_URL = "https://github.com/UTKARSHH20/CALTRACKER/releases/latest/download/CALTRACKER-release.apk"
private const val APK_ASSET_NAME = "CALTRACKER-release.apk"
private const val LEGACY_APK_ASSET_NAME = "CALTRACKER-debug.apk"

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val store = LocalStore(applicationContext)
        val builtinFoods = store.loadFoods()

        setContent {
            var logs by remember { mutableStateOf(store.loadLogs()) }
            var dayMeta by remember { mutableStateOf(store.loadDayMeta()) }
            var weights by remember { mutableStateOf(store.loadWeights()) }
            var customFoods by remember { mutableStateOf(store.loadCustomFoods()) }
            var recipes by remember { mutableStateOf(store.loadRecipes()) }
            var plan by remember { mutableStateOf(store.loadPlan()) }
            var settings by remember { mutableStateOf(store.loadSettings()) }
            val allFoods = remember(customFoods, builtinFoods) { customFoods + builtinFoods }

            var selectedDate by remember { mutableStateOf(LocalDate.now().toString()) }
            var quickLogHour by remember { mutableIntStateOf(-1) }
            // Photo scanning: the key is held in its own preference, so it never reaches a backup.
            var photoScanOpen by remember { mutableStateOf(false) }
            var photoScanKey by remember { mutableStateOf(store.loadPhotoScanKey()) }
            var healthStatusText by remember { mutableStateOf<String?>(null) }
            var showEditProfile by remember { mutableStateOf(false) }
            var messStartOnToday by remember { mutableStateOf(false) }
            var availableUpdateAt by remember { mutableStateOf<String?>(null) }
            var showBadges by remember { mutableStateOf(false) }
            val loggedDates = remember(logs) { com.onlynaren.openmycaltracker.engine.loggedDates(logs) }
            val streaks = remember(loggedDates) {
                com.onlynaren.openmycaltracker.engine.computeStreaks(loggedDates, LocalDate.now())
            }
            val badges = remember(logs, dayMeta, plan, settings) {
                com.onlynaren.openmycaltracker.engine.computeBadges(
                    logs = logs,
                    dayMeta = dayMeta,
                    plan = plan,
                    scans = com.onlynaren.openmycaltracker.engine.ScanEvents(
                        photoScan = settings.photoScanUsed,
                        barcodeScan = settings.barcodeScanUsed
                    ),
                    today = LocalDate.now()
                )
            }

            val navController = rememberNavController()
            val snackbarHostState = remember { SnackbarHostState() }
            val scope = rememberCoroutineScope()
            val lifecycleOwner = LocalLifecycleOwner.current
            // Which app the activity numbers came from, shown on the card so he can compare it
            // with the screen he is looking at. Null until a sync has told us.
            var healthSourceLabel by remember { mutableStateOf<String?>(null) }
            // Health Connect's "what changed since this" token, so the periodic refresh only
            // re-reads when something actually changed.
            var healthChangesToken by remember { mutableStateOf<String?>(null) }

            // A rest day or a workout day, stored on the day itself so the dashboard, the log and
            // the week all read the same figure.
            fun setDayType(date: String, type: String) {
                val existing = dayMeta.find { it.date == date } ?: DayMeta(date)
                val updated = dayMeta.filterNot { it.date == date } + existing.copy(dayType = type)
                dayMeta = updated
                store.saveDayMeta(updated)
            }

            fun saveActivity(date: String, active: Int, total: Int, steps: Int, manual: Boolean) {
                val existing = dayMeta.find { it.date == date } ?: DayMeta(date)
                val updated = dayMeta.filterNot { it.date == date } +
                    existing.copy(
                        activeBurnedKcal = active,
                        totalBurnedKcal = total,
                        steps = steps,
                        manualActivity = manual
                    )
                dayMeta = updated
                store.saveDayMeta(updated)
            }

            // Keeps a meal as a recipe in the same shape the web app saves: id, name, and the
            // food/quantity/prep of each item, so it restores and opens on either platform.
            fun saveRecipe(name: String, entries: List<LogEntry>) {
                val recipe = SavedRecipe(
                    id = "rec_${System.currentTimeMillis()}",
                    name = name,
                    items = entries.map { entry ->
                        SavedRecipeItem(
                            foodId = entry.foodId,
                            quantity = entry.quantity,
                            prepStyle = entry.prepStyle
                        )
                    }
                )
                val updated = listOf(recipe) + recipes.filterNot { it.id == recipe.id }
                recipes = updated
                store.saveRecipes(updated)
                scope.launch {
                    snackbarHostState.showSnackbar("Saved \"$name\" to your recipes")
                }
            }

            fun deleteRecipe(id: String) {
                val removed = recipes.find { it.id == id } ?: return
                recipes = recipes.filterNot { it.id == id }
                store.saveRecipes(recipes)
                scope.launch {
                    val res = snackbarHostState.showSnackbar(
                        message = "Removed ${removed.name}",
                        actionLabel = "Undo",
                        duration = SnackbarDuration.Short
                    )
                    if (res == SnackbarResult.ActionPerformed) {
                        recipes = listOf(removed) + recipes
                        store.saveRecipes(recipes)
                    }
                }
            }

            fun syncTodayHealth(isAutomatic: Boolean) {
                scope.launch {
                    runCatching {
                        val today = LocalDate.now()
                        val todayStr = today.toString()
                        val existing = dayMeta.find { it.date == todayStr }
                        if (isAutomatic && existing?.manualActivity == true) {
                            return@launch
                        }
                        val summary = HealthConnectManager.readDailySummary(applicationContext, today)
                        if (summary != null) {
                            // A day with no total-burn record stores 0, which the card reads as
                            // "no total reported" rather than as a burn of zero.
                            saveActivity(todayStr, summary.activeBurnedKcal, summary.totalBurnedKcal ?: 0, summary.steps, manual = false)
                            val now = System.currentTimeMillis()
                            val nextSettings = settings.copy(lastHealthSyncAt = now)
                            settings = nextSettings
                            store.saveSettings(nextSettings)
                            val shownBurn = summary.totalBurnedKcal ?: summary.activeBurnedKcal
                            healthSourceLabel = summary.totalSourceLabel ?: summary.activeSourceLabel
                            healthStatusText = "Synced from Health Connect: $shownBurn kcal, ${summary.steps} steps"
                        } else if (!isAutomatic) {
                            healthStatusText = "Health Connect is not installed on this device"
                        }
                    }.onFailure {
                        if (!isAutomatic) {
                            healthStatusText = "Health Connect sync failed — try Manual entry"
                        }
                    }
                }
            }

            fun tryAutoSyncHealth() {
                if (!HealthConnectManager.isAvailable(applicationContext)) return
                scope.launch {
                    val granted = runCatching {
                        HealthConnectManager.hasPermissions(applicationContext)
                    }.getOrDefault(false)
                    if (granted) {
                        syncTodayHealth(isAutomatic = true)
                    }
                }
            }

            val healthPermissionLauncher = rememberLauncherForActivityResult(
                contract = PermissionController.createRequestPermissionResultContract()
            ) { granted ->
                if (granted.containsAll(HealthConnectManager.permissions)) {
                    syncTodayHealth(isAutomatic = false)
                } else {
                    healthStatusText = "Permission not granted — grant access in Health Connect or use Manual entry"
                }
            }

            // Auto-sync once on launch if permissions are already granted (never prompt automatically)
            LaunchedEffect(Unit) {
                tryAutoSyncHealth()
            }

            // Auto-sync on ON_RESUME
            DisposableEffect(lifecycleOwner) {
                val observer = LifecycleEventObserver { _, event ->
                    if (event == Lifecycle.Event.ON_RESUME) {
                        tryAutoSyncHealth()
                    }
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
            }

            // In-app update check once per launch on IO dispatcher
            LaunchedEffect(Unit) {
                val updatedAt = withContext(Dispatchers.IO) {
                    runCatching {
                        val conn = (URL(RELEASE_API_URL).openConnection() as HttpURLConnection).apply {
                            requestMethod = "GET"
                            connectTimeout = 5000
                            readTimeout = 5000
                            setRequestProperty("Accept", "application/vnd.github+json")
                        }
                        try {
                            if (conn.responseCode != HttpURLConnection.HTTP_OK) return@runCatching null
                            val body = conn.inputStream.bufferedReader().use { it.readText() }
                            val json = JSONObject(body)
                            val assets = json.optJSONArray("assets") ?: return@runCatching null
                            var fallbackUpdatedAt: String? = null
                            for (i in 0 until assets.length()) {
                                val asset = assets.getJSONObject(i)
                                val name = asset.optString("name")
                                val updatedAt = asset.optString("updated_at").ifEmpty { null }
                                if (name == APK_ASSET_NAME && updatedAt != null) {
                                    return@runCatching updatedAt
                                }
                                if (name == LEGACY_APK_ASSET_NAME && updatedAt != null) {
                                    fallbackUpdatedAt = updatedAt
                                }
                            }
                            fallbackUpdatedAt
                        } finally {
                            conn.disconnect()
                        }
                    }.getOrNull()
                }
                if (updatedAt != null && updatedAt != settings.dismissedUpdateAt) {
                    val assetEpochMs = runCatching { Instant.parse(updatedAt).toEpochMilli() }.getOrNull()
                    val lastUpdateMs = runCatching {
                        packageManager.getPackageInfo(packageName, 0).lastUpdateTime
                    }.getOrNull()
                    if (assetEpochMs != null && lastUpdateMs != null && assetEpochMs > lastUpdateMs + 60_000L) {
                        availableUpdateAt = updatedAt
                    }
                }
            }

            fun runCheckIn() {
                val today = LocalDate.now().toString()
                val (exp, _, _) = computeAdaptiveExpenditure(logs, dayMeta, weights, plan, today)
                val trend = computeTrendWeights(weights)
                val refW = trend.lastOrNull()?.trendKg ?: plan.goalWeightKg
                val next = computeMacroTargets(exp, plan, refW).copy(lastCheckInDate = today)
                plan = next
                store.savePlan(next)
            }

            // The reminder follows the setting, wherever it was changed from: armed when it is on,
            // cancelled when it is off, re-armed when the time moves. Doing it here rather than at
            // each call site means the alarm cannot drift out of step with what Settings shows.
            val notificationsGranted = Build.VERSION.SDK_INT < 33 ||
                ContextCompat.checkSelfPermission(
                    applicationContext,
                    android.Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED
            val notificationPermission = rememberLauncherForActivityResult(
                ActivityResultContracts.RequestPermission()
            ) { }
            LaunchedEffect(settings.reminderEnabled, settings.reminderMinuteOfDay) {
                if (settings.reminderEnabled) {
                    Reminders.schedule(applicationContext, settings.reminderMinuteOfDay)
                    if (!notificationsGranted && Build.VERSION.SDK_INT >= 33) {
                        notificationPermission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                    }
                } else {
                    Reminders.cancel(applicationContext)
                }
            }

            OpenMyCalTrackerTheme(
                themeMode = settings.themeMode,
                accentColor = settings.accentColor
            ) {
                if (showBadges) {
                    val lastSeven = com.onlynaren.openmycaltracker.engine.lastSevenDays(loggedDates, LocalDate.now())
                        .mapIndexed { index, logged ->
                            val day = LocalDate.now().minusDays((6 - index).toLong())
                            com.onlynaren.openmycaltracker.ui.DayMark(
                                initial = day.dayOfWeek.getDisplayName(
                                    java.time.format.TextStyle.NARROW,
                                    java.util.Locale.getDefault()
                                ),
                                logged = logged
                            )
                        }
                    com.onlynaren.openmycaltracker.ui.BadgesSheet(
                        streaks = streaks,
                        badges = badges,
                        lastSevenDays = lastSeven,
                        todayLogged = loggedDates.contains(LocalDate.now().toString()),
                        onDismiss = { showBadges = false }
                    )
                }

                if (availableUpdateAt != null) {
                    val ts = availableUpdateAt!!
                    AlertDialog(
                        onDismissRequest = {
                            val next = settings.copy(dismissedUpdateAt = ts)
                            settings = next
                            store.saveSettings(next)
                            availableUpdateAt = null
                        },
                        title = { Text("Update available") },
                        text = { Text("A newer version of CALTRACKER is ready. Install it over this one and your data stays.") },
                        confirmButton = {
                            Button(
                                onClick = {
                                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(APK_DOWNLOAD_URL))
                                    runCatching { startActivity(intent) }
                                    availableUpdateAt = null
                                }
                            ) {
                                Text("Download")
                            }
                        },
                        dismissButton = {
                            TextButton(
                                onClick = {
                                    val next = settings.copy(dismissedUpdateAt = ts)
                                    settings = next
                                    store.saveSettings(next)
                                    availableUpdateAt = null
                                }
                            ) {
                                Text("Later")
                            }
                        }
                    )
                }

                if (settings.profileCompletedAt == null || showEditProfile) {
                    val latestWeight = weights.maxByOrNull { it.date }?.weightKg ?: settings.startWeightKg
                    ProfileSetupScreen(
                        plan = plan,
                        initialWeightKg = latestWeight,
                        isEditing = showEditProfile,
                        onCancel = if (showEditProfile) ({ showEditProfile = false }) else null,
                        onSave = { _, weightKg, nextPlan ->
                            val today = LocalDate.now().toString()
                            val nextWeights = weights.filterNot { it.date == today } + WeightEntry(today, weightKg)
                            weights = nextWeights
                            store.saveWeights(nextWeights)

                            plan = nextPlan
                            store.savePlan(nextPlan)

                            val nextSettings = settings.copy(
                                profileCompletedAt = settings.profileCompletedAt ?: System.currentTimeMillis(),
                                startWeightKg = settings.startWeightKg ?: weightKg,
                                startDate = settings.startDate ?: today
                            )
                            settings = nextSettings
                            store.saveSettings(nextSettings)
                            showEditProfile = false
                        }
                    )
                    return@OpenMyCalTrackerTheme
                }

                val backStackEntry by navController.currentBackStackEntryAsState()
                val currentRoute = backStackEntry?.destination?.route ?: "dashboard"

                // Re-read Health Connect every 60s ONLY while Dashboard is visible in the foreground
                LaunchedEffect(currentRoute, lifecycleOwner) {
                    if (currentRoute != "dashboard") return@LaunchedEffect
                    while (true) {
                        delay(60_000L)
                        if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                            // Ask Health Connect what changed rather than re-reading the day
                            // every minute: the token costs one cheap call and only a real change
                            // triggers the read. If the call fails it answers "changed", so a
                            // failure shows fresh numbers rather than stale ones.
                            val (changed, nextToken) = runCatching {
                                HealthConnectManager.hasChanges(applicationContext, healthChangesToken)
                            }.getOrDefault(true to null)
                            healthChangesToken = nextToken
                            if (changed) tryAutoSyncHealth()
                        }
                    }
                }

                // Tab changes are a move, not a repaint. With reduce motion on, the screens
                // simply swap: nothing is lost, the app still answers every tap.
                val reduceMotion = rememberReduceMotion()

                // The dashboard carries its own add-food control in the title row, so the floating
                // button stays off that screen and takes its reserved band with it. The other tabs
                // have no such control, so they keep the button.
                val showFab = currentRoute != "dashboard"
                Scaffold(
                    snackbarHost = { SnackbarHost(snackbarHostState) },
                    floatingActionButton = {
                        if (showFab) {
                            FloatingActionButton(
                                onClick = { quickLogHour = LocalTime.now().hour },
                                modifier = Modifier.size(com.onlynaren.openmycaltracker.ui.CalTokens.fabSize),
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = com.onlynaren.openmycaltracker.ui.Cal.extras.accentInk,
                                shape = RoundedCornerShape(com.onlynaren.openmycaltracker.ui.CalTokens.fabRadius)
                            ) {
                                Icon(
                                    Icons.Outlined.Add,
                                    contentDescription = "Quick add food",
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                    },
                    bottomBar = {
                        CalBottomNav(
                            currentRoute = currentRoute,
                            destinations = listOf(
                                CalNavDestination("dashboard", "Dashboard", Icons.Outlined.Dashboard),
                                CalNavDestination("log", "Log", Icons.Outlined.FormatListBulleted),
                                CalNavDestination("mess", "Mess", Icons.Outlined.Restaurant),
                                CalNavDestination("plan", "Plan", Icons.Outlined.TrackChanges),
                                CalNavDestination("settings", "Settings", Icons.Outlined.Settings)
                            ),
                            onSelect = { route ->
                                if (route == "mess") messStartOnToday = false
                                navController.navigate(route) {
                                    popUpTo(navController.graph.findStartDestination().id) {
                                        saveState = true
                                    }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            }
                        )
                    }
                ) { innerPadding ->
                    NavHost(
                        navController = navController,
                        startDestination = "dashboard",
                        enterTransition = {
                            if (reduceMotion) EnterTransition.None
                            else fadeIn(tween(220)) + slideInVertically(tween(220)) { it / 60 }
                        },
                        exitTransition = {
                            if (reduceMotion) ExitTransition.None else fadeOut(tween(160))
                        },
                        // innerPadding covers the navigation bar but not the floating add button,
                        // which floats over the content. Without this the last card on every
                        // screen ends up underneath it and its bottom row cannot be tapped.
                        // [CalTokens.fabClearance] plus each screen's 32dp of list padding is the
                        // button's own height, its spacing and a little air - not a band.
                        modifier = Modifier
                            .padding(innerPadding)
                            .padding(
                                bottom = if (showFab) com.onlynaren.openmycaltracker.ui.CalTokens.fabClearance
                                else 0.dp
                            )
                    ) {
                        composable("dashboard") {
                            DashboardScreen(
                                onAddFood = { quickLogHour = LocalTime.now().hour },
                                streakDays = streaks.current,
                                longestStreak = streaks.longest,
                                onOpenBadges = { showBadges = true },
                                onSetDayType = { type -> setDayType(selectedDate, type) },
                                logs = logs,
                                dayMeta = dayMeta,
                                weights = weights,
                                foods = allFoods,
                                plan = plan,
                                settings = settings,
                                onSaveWeight = { kg ->
                                    val today = LocalDate.now().toString()
                                    val updated = weights.filterNot { it.date == today } + WeightEntry(today, kg)
                                    weights = updated
                                    store.saveWeights(updated)
                                },
                                onSaveActivity = { active, total, steps ->
                                    saveActivity(LocalDate.now().toString(), active, total, steps, manual = true)
                                    healthStatusText = "Saved manually"
                                },
                                onSyncHealthConnect = {
                                    if (!HealthConnectManager.isAvailable(applicationContext)) {
                                        healthStatusText = "Install Health Connect from Play Store or use Manual entry"
                                    } else {
                                        scope.launch {
                                            val granted = runCatching {
                                                HealthConnectManager.hasPermissions(applicationContext)
                                            }.getOrDefault(false)
                                            if (granted) {
                                                syncTodayHealth(isAutomatic = false)
                                            } else {
                                                healthPermissionLauncher.launch(HealthConnectManager.permissions)
                                            }
                                        }
                                    }
                                },
                                healthStatusText = healthStatusText,
                                healthSourceLabel = healthSourceLabel,
                                onRunCheckIn = {
                                    runCheckIn()
                                    navController.navigate("plan")
                                },
                                onOpenLog = { navController.navigate("log") },
                                onOpenMess = { startOnToday ->
                                    messStartOnToday = startOnToday
                                    navController.navigate("mess")
                                },
                                onLogMess = { entries ->
                                    logs = logs + entries
                                    store.saveLogs(logs)
                                },
                                onOpenSettings = { navController.navigate("settings") }
                            )
                        }
                        composable("log") {
                            LogScreen(
                                selectedDate = selectedDate,
                                onSelectDate = { selectedDate = it },
                                logs = logs,
                                dayMeta = dayMeta,
                                plan = plan,
                                settings = settings,
                                onDeleteLog = { entry ->
                                    logs = logs.filterNot { it.id == entry.id }
                                    store.saveLogs(logs)
                                    scope.launch {
                                        val res = snackbarHostState.showSnackbar(
                                            message = "Removed ${entry.name}",
                                            actionLabel = "Undo",
                                            duration = SnackbarDuration.Short
                                        )
                                        if (res == SnackbarResult.ActionPerformed) {
                                            logs = logs + entry
                                            store.saveLogs(logs)
                                        }
                                    }
                                },
                                onDeleteGroup = { entries ->
                                    val ids = entries.map { it.id }.toSet()
                                    val label = entries.firstOrNull()?.groupName ?: "meal"
                                    logs = logs.filterNot { it.id in ids }
                                    store.saveLogs(logs)
                                    scope.launch {
                                        val res = snackbarHostState.showSnackbar(
                                            message = "Removed $label",
                                            actionLabel = "Undo",
                                            duration = SnackbarDuration.Short
                                        )
                                        if (res == SnackbarResult.ActionPerformed) {
                                            logs = logs + entries
                                            store.saveLogs(logs)
                                        }
                                    }
                                },
                                onAddWater = { date, ml ->
                                    val existing = dayMeta.find { it.date == date } ?: DayMeta(date)
                                    val updated = dayMeta.filterNot { it.date == date } +
                                        existing.copy(waterMl = existing.waterMl + ml)
                                    dayMeta = updated
                                    store.saveDayMeta(updated)
                                },
                                onSetDayStatus = { date, status ->
                                    val existing = dayMeta.find { it.date == date } ?: DayMeta(date)
                                    val updated = dayMeta.filterNot { it.date == date } +
                                        existing.copy(status = status)
                                    dayMeta = updated
                                    store.saveDayMeta(updated)
                                },
                                onToggleFast = {
                                    val nextStart = if (settings.fastingStartAt != null) null else System.currentTimeMillis()
                                    settings = settings.copy(fastingStartAt = nextStart)
                                    store.saveSettings(settings)
                                },
                                onOpenQuickLog = { hr -> quickLogHour = hr },
                                onSaveRecipe = { name, entries -> saveRecipe(name, entries) }
                            )
                        }
                        composable("mess") {
                            MessScreen(
                                settings = settings,
                                foods = allFoods,
                                photoScanKey = photoScanKey,
                                onUpdateSettings = { next ->
                                    settings = next
                                    store.saveSettings(next)
                                },
                                onLogEntries = { entries ->
                                    logs = logs + entries
                                    store.saveLogs(logs)
                                },
                                startOnToday = messStartOnToday
                            )
                        }
                        composable("plan") {
                            PlanScreen(
                                plan = plan,
                                weights = weights,
                                onUpdatePlan = { next ->
                                    plan = next
                                    store.savePlan(next)
                                },
                                onRunCheckIn = { runCheckIn() }
                            )
                        }
                        composable("settings") {
                            SettingsScreen(
                                settings = settings,
                                plan = plan,
                                customFoods = customFoods,
                                onAddCustomFood = { food ->
                                    val updated = listOf(food) + customFoods.filterNot { it.id == food.id }
                                    customFoods = updated
                                    store.saveCustomFoods(updated)
                                },
                                onDeleteCustomFood = { id ->
                                    val updated = customFoods.filterNot { it.id == id }
                                    customFoods = updated
                                    store.saveCustomFoods(updated)
                                },
                                onUpdateSettings = { next ->
                                    settings = next
                                    store.saveSettings(next)
                                },
                                onUpdatePlan = { next ->
                                    plan = next
                                    store.savePlan(next)
                                },
                                onEditProfile = { showEditProfile = true },
                                onExportJson = { passphrase -> store.exportBackupJson(passphrase) },
                                onExportCsv = { CsvExport.buildLogsCsv(logs) },
                                photoScanKey = photoScanKey,
                                onSavePhotoScanKey = { key ->
                                    photoScanKey = key
                                    store.savePhotoScanKey(key)
                                },
                                onImportJson = { raw, passphrase ->
                                    val result = store.importBackupJson(raw, passphrase)
                                    logs = store.loadLogs()
                                    dayMeta = store.loadDayMeta()
                                    weights = store.loadWeights()
                                    customFoods = store.loadCustomFoods()
                                    recipes = store.loadRecipes()
                                    plan = store.loadPlan()
                                    settings = store.loadSettings()
                                    "Backup imported: ${result.logs} logs, ${result.weights} weigh-ins, ${result.recipes} recipes"
                                }
                            )
                        }
                    }
                }

                if (quickLogHour >= 0) {
                    QuickLogSheet(
                        foods = allFoods,
                        recipes = recipes,
                        selectedDate = selectedDate,
                        initialHour = quickLogHour,
                        onDismiss = { quickLogHour = -1 },
                        onLogEntries = { entries ->
                            logs = logs + entries
                            store.saveLogs(logs)
                        },
                        onAddCustomFood = { food ->
                            val updated = listOf(food) + customFoods.filterNot { it.id == food.id }
                            customFoods = updated
                            store.saveCustomFoods(updated)
                        },
                        onDeleteRecipe = { id -> deleteRecipe(id) },
                        onOpenPhotoScan = { photoScanOpen = true },
                        onBarcodeScan = {
                            if (!settings.barcodeScanUsed) {
                                settings = settings.copy(barcodeScanUsed = true)
                                store.saveSettings(settings)
                            }
                        }
                    )
                }

                if (photoScanOpen) {
                    PhotoScanDialog(
                        foods = allFoods,
                        apiKey = photoScanKey,
                        model = settings.photoScanModel,
                        date = selectedDate,
                        hour = if (quickLogHour >= 0) quickLogHour else 12,
                        onLogEntries = { entries ->
                            logs = logs + entries
                            store.saveLogs(logs)
                            // The scan badge is about the act, not the result: a scan that found
                            // nothing still counts as having scanned once.
                            if (!settings.photoScanUsed) {
                                settings = settings.copy(photoScanUsed = true)
                                store.saveSettings(settings)
                            }
                        },
                        onDismiss = { photoScanOpen = false }
                    )
                }
            }
        }
    }
}
