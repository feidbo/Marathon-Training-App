package com.feidbo.marathon

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Today
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.feidbo.marathon.core.Plan
import com.feidbo.marathon.ui.AmendmentsScreen
import com.feidbo.marathon.ui.AppViewModel
import com.feidbo.marathon.ui.CalfActions
import com.feidbo.marathon.ui.InjuryActions
import com.feidbo.marathon.ui.WHATS_NEW_VERSION
import com.feidbo.marathon.ui.WhatsNewDialog
import com.feidbo.marathon.ui.CatchUpDialog
import com.feidbo.marathon.ui.CelebrationOverlay
import com.feidbo.marathon.ui.ExerciseScreen
import com.feidbo.marathon.ui.FoodActions
import com.feidbo.marathon.ui.FoodScreen
import com.feidbo.marathon.ui.LogScreen
import com.feidbo.marathon.ui.MissedDialog
import com.feidbo.marathon.ui.OnboardingScreen
import com.feidbo.marathon.ui.ProgressScreen
import com.feidbo.marathon.ui.SettingsScreen
import com.feidbo.marathon.ui.TodayScreen
import com.feidbo.marathon.ui.XpToast
import com.feidbo.marathon.ui.theme.MarathonTheme
import com.feidbo.marathon.timer.Timers
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.toMutableStateList
import java.time.LocalDate

/** Full-screen pages that open on top of the tabs. */
sealed interface Screen {
    data class Log(val dayIndex: Int) : Screen
    data class Exercise(val id: String, val dayIndex: Int) : Screen
    data object Amendments : Screen
}

enum class Tab(val label: String, val icon: ImageVector) {
    TODAY("Today", Icons.Filled.Today),
    PROGRESS("Progress", Icons.Filled.Insights),
    FOOD("Food", Icons.Filled.Restaurant),
    SETTINGS("Settings", Icons.Filled.Settings),
}

class MainActivity : ComponentActivity() {
    private val vm: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            MarathonTheme {
                Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                    App(vm)
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        Timers.appVisible = true
    }

    override fun onStop() {
        Timers.appVisible = false
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        vm.refreshDate()
    }
}

@Composable
private fun App(vm: AppViewModel) {
    val state by vm.state.collectAsStateWithLifecycle()
    val celebration by vm.celebration.collectAsStateWithLifecycle()
    val toast by vm.toast.collectAsStateWithLifecycle()

    if (!state.data.onboarded) {
        OnboardingScreen(onDone = vm::finishOnboarding)
        return
    }

    var tab by rememberSaveable { mutableStateOf(Tab.TODAY) }
    // Saved so the open screen (e.g. a strength session) comes back even if Android closes the app.
    val stack = rememberSaveable(saver = screenStackSaver) { mutableStateListOf<Screen>() }
    var date by remember { mutableStateOf(clampToPlan(state.today)) }
    var missedFor by remember { mutableStateOf<Int?>(null) }
    var catchUp by remember { mutableStateOf(false) }
    var whatsNew by rememberSaveable { mutableStateOf(state.data.whatsNewSeen < WHATS_NEW_VERSION) }
    val calfActions = remember(vm) { CalfActions(vm::setCalf, vm::addCalfTest, vm::toggleCalfDay) }
    val injuryActions = remember(vm) { InjuryActions(
        vm::startInjury, vm::saveFootCheck, vm::startLadder, vm::setInjuryCleared, vm::logWalkRun, vm::undoWalkRun,
        vm::toggleCrossTrain, vm::endInjury,
    ) }
    val context = androidx.compose.ui.platform.LocalContext.current
    val foodActions = remember(vm) { FoodActions(
                vm::toggleShopItem, vm::addPick, vm::removePick, vm::adjustPick, vm::saveRecipeEdit, vm::toggleCooked,
            ) }
    fun push(s: Screen) = stack.add(s)
    fun pop() { if (stack.isNotEmpty()) stack.removeAt(stack.lastIndex) }

    // A new day (app left open past midnight, or resumed the next morning) moves Today along with it.
    LaunchedEffect(state.today) { date = clampToPlan(state.today) }

    BackHandler(enabled = stack.isNotEmpty()) { pop() }
    BackHandler(enabled = stack.isEmpty() && tab != Tab.TODAY) { tab = Tab.TODAY }
    BackHandler(enabled = stack.isEmpty() && tab == Tab.TODAY && date != clampToPlan(state.today)) {
        date = clampToPlan(state.today)
    }

    val top = stack.lastOrNull()
    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            if (top == null) {
                NavigationBar {
                    Tab.entries.forEach { t ->
                        NavigationBarItem(
                            selected = tab == t,
                            onClick = {
                                if (t == Tab.TODAY && tab == Tab.TODAY) date = clampToPlan(state.today)
                                tab = t
                            },
                            icon = { Icon(t.icon, contentDescription = null) },
                            label = { Text(t.label) },
                        )
                    }
                }
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)) {
            when (top) {
                // Keyed so each day or exercise gets fresh screen state.
                is Screen.Log -> key(top) {
                    LogScreen(
                        state, top.dayIndex,
                        draft = remember { vm.loadDraft(top.dayIndex) },
                        onDraft = vm::saveDraft,
                        onBack = ::pop,
                    ) { run, lifts ->
                        vm.saveWorkout(top.dayIndex, run, lifts)
                        pop()
                    }
                }
                is Screen.Exercise -> key(top) { ExerciseScreen(state, top.id, top.dayIndex, onBack = ::pop) }
                Screen.Amendments -> AmendmentsScreen(onBack = ::pop)
                null -> when (tab) {
                    Tab.TODAY -> TodayScreen(
                        state = state,
                        date = date,
                        onDateChange = { date = it.coerceIn(Plan.start, Plan.raceDay) },
                        onOpenProgress = { tab = Tab.PROGRESS },
                        onLog = { push(Screen.Log(it)) },
                        onMissed = { missedFor = it },
                        onOpenExercise = { id, day -> push(Screen.Exercise(id, day)) },
                        onToggleStretch = vm::toggleStretch,
                        onUndo = vm::clearLog,
                        onCatchUp = { catchUp = true },
                        onStretchDone = vm::markStretchDone,
                        calfActions = calfActions,
                        onMoveStrength = vm::moveStrength,
                        onSwapDay = vm::swapDay,
                        injuryActions = injuryActions,
                        onWeighIn = vm::addWeighIn,
                        onClearWeighIn = vm::clearWeighIn,
                    )
                    Tab.PROGRESS -> ProgressScreen(
                        state = state,
                        onOpenDay = { date = it; tab = Tab.TODAY },
                        onOpenExercise = { push(Screen.Exercise(it, -1)) },
                    )
                    Tab.FOOD -> FoodScreen(state, foodActions)
                    Tab.SETTINGS -> SettingsScreen(
                        state,
                        onSaved = { tab = Tab.TODAY },
                        onSave = vm::updateSettings,
                        onReset = { vm.resetAll(); tab = Tab.TODAY },
                        onOpenAmendments = { push(Screen.Amendments) },
                        onOpenWhatsNew = { whatsNew = true },
                        onShareReport = { shareText(context, "Marathon progress report", vm.progressReport(appVersion(context))) },
                        onShareData = { shareText(context, "Marathon app data", vm.rawData()) },
                    )
                }
            }
            XpToast(
                toast?.text, key = toast?.id, onShown = { toast?.let(vm::clearToast) },
                modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding(),
            )
        }
    }

    missedFor?.let { idx ->
        MissedDialog(onDismiss = { missedFor = null }) { reason ->
            vm.markMissed(idx, reason)
            missedFor = null
        }
    }
    if (catchUp) {
        CatchUpDialog(onDismiss = { catchUp = false }) { reason ->
            vm.markUnloggedMissed(reason)
            catchUp = false
        }
    }
    if (whatsNew) {
        WhatsNewDialog(
            onDismiss = { whatsNew = false; vm.markWhatsNewSeen() },
            onOpenAmendments = { whatsNew = false; vm.markWhatsNewSeen(); push(Screen.Amendments) },
        )
    }
    celebration?.let { CelebrationOverlay(it, onDismiss = vm::dismissCelebration) }
}

/** Opens the system share sheet with [text] (copy, email, messages, notes…). */
private fun shareText(context: android.content.Context, subject: String, text: String) {
    val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(android.content.Intent.EXTRA_SUBJECT, subject)
        putExtra(android.content.Intent.EXTRA_TEXT, text)
    }
    context.startActivity(android.content.Intent.createChooser(send, subject))
}

private fun appVersion(context: android.content.Context): String = try {
    context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "?"
} catch (_: Exception) {
    "?"
}

private fun clampToPlan(d: LocalDate): LocalDate = d.coerceIn(Plan.start, Plan.raceDay)

private val screenStackSaver = listSaver<SnapshotStateList<Screen>, String>(
    save = { stack ->
        stack.map {
            when (it) {
                is Screen.Log -> "log:${it.dayIndex}"
                is Screen.Exercise -> "ex:${it.id}:${it.dayIndex}"
                Screen.Amendments -> "amend"
            }
        }
    },
    restore = { saved ->
        saved.mapNotNull { s ->
            val p = s.split(":")
            when (p[0]) {
                "log" -> p.getOrNull(1)?.toIntOrNull()?.let { Screen.Log(it) }
                "ex" -> p.getOrNull(2)?.toIntOrNull()?.let { Screen.Exercise(p[1], it) }
                "amend" -> Screen.Amendments
                else -> null
            }
        }.toMutableStateList()
    },
)
