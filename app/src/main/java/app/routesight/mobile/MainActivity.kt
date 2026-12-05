package app.routesight.mobile

import android.content.SharedPreferences
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.material3.VerticalDivider
import androidx.compose.ui.platform.LocalView
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.view.WindowCompat
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
        )
        splash.setOnExitAnimationListener { provider ->
            runCatching { provider.iconView.animate().scaleX(1.4f).scaleY(1.4f).setDuration(320L).start() }
            provider.view.animate().alpha(0f).setDuration(320L).withEndAction { provider.remove() }.start()
        }
        val ledger = Ledger(applicationContext)
        val prefs = getSharedPreferences("floor", MODE_PRIVATE)
        AppSettings.load(prefs)
        setContent { RouteSightTheme { RouteSightApp(ledger, prefs) } }
    }
}

@Composable
fun RouteSightApp(ledger: Ledger, prefs: SharedPreferences) {
    // Light or dark status/navigation-bar icons follow the app theme, not just the system.
    val view = LocalView.current
    val dark = AppSettings.dark
    if (!view.isInEditMode) SideEffect {
        (view.context as? android.app.Activity)?.window?.let { w ->
            WindowCompat.getInsetsController(w, view).isAppearanceLightNavigationBars = !dark
        }
    }
    var onboarded by rememberSaveable { mutableStateOf(prefs.getBoolean("onboarded", false)) }
    AnimatedContent(onboarded, transitionSpec = {
        (fadeIn(tween(450)) + scaleIn(tween(450), initialScale = .96f)) togetherWith fadeOut(tween(250))
    }, label = "root") { ready ->
        if (!ready) Onboarding { prefs.edit().putBoolean("onboarded", true).apply(); onboarded = true }
        else Workspace(ledger, prefs) { onboarded = false }
    }
}

/** Overlay routes: "" shows the swipeable tabs; others are pushed screens. */
private fun depth(route: String) = when {
    route.isEmpty() -> 0
    route.startsWith("scan/") || route.startsWith("label/") -> 2
    else -> 1
}
private fun parent(route: String) = when {
    route.startsWith("scan/") -> "detail/" + route.removePrefix("scan/")
    route.startsWith("label/") -> "detail/" + route.removePrefix("label/")
    else -> ""
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Workspace(ledger: Ledger, prefs: SharedPreferences, replayIntro: () -> Unit) {
    val pager = rememberPagerState { destinations.size }
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var overlay by rememberSaveable { mutableStateOf("") }
    var closure by rememberSaveable { mutableStateOf(prefs.getString("closure", "Open floor") ?: "Open floor") }
    var operator by remember { mutableStateOf(prefs.getString("operator", "Local operator") ?: "Local operator") }
    var version by remember { mutableIntStateOf(0) }
    val jobs = remember(version) { ledger.jobs() }
    val history = remember(version) { jobs.associate { it.id to ledger.scans(it.id) } }
    val reviews = remember(version) { ledger.openReviews() }
    val audits = remember(version) { jobs.associate { it.id to ledger.audit(it.id) } }

    fun notify(text: String) { scope.launch { snackbar.currentSnackbarData?.dismiss(); snackbar.showSnackbar(text) } }
    /** Confirmation message with an Undo action, available for the ledger's undo window. */
    fun offerUndo(text: String, job: String, stage: Int) {
        scope.launch {
            snackbar.currentSnackbarData?.dismiss()
            if (snackbar.showSnackbar(text, actionLabel = t("Undo"), duration = SnackbarDuration.Long) == SnackbarResult.ActionPerformed) {
                val e = ledger.undo(job, stage, operator)
                if (e == null) { version++; notify(t("Undone · %s reopened", t(Warehouse.stages[stage]))) } else notify(tm(e))
            }
        }
    }
    fun goTab(name: String) {
        overlay = ""
        scope.launch { pager.animateScrollToPage(destinations.indexOf(name).coerceAtLeast(0)) }
    }
    fun openTransfer(id: String) {
        scope.launch { if (pager.currentPage != 0) pager.scrollToPage(0); overlay = "detail/$id" }
    }
    val tool: (String) -> Unit = { route ->
        when (route) {
            "Guide" -> overlay = "guide"
            "Dashboard" -> overlay = "dashboard"
            "Practice" -> overlay = "practice"
            "Intro" -> replayIntro()
            else -> goTab(route)
        }
    }
    BackHandler(overlay.isNotEmpty() || pager.currentPage != 0) {
        if (overlay.isNotEmpty()) overlay = parent(overlay) else goTab("Work")
    }
    val current = destinations[pager.targetPage]

    Column(Modifier.fillMaxSize().background(paper).imePadding()) {
        Brand()
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val wide = maxWidth >= 640.dp
            val expanded = maxWidth >= 840.dp
            Row(
                Modifier.fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(if (wide) WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom else WindowInsetsSides.Horizontal)),
            ) {
                if (wide) NavBar(current, true, ::goTab)
                Box(Modifier.weight(1f).fillMaxHeight()) {
                    AnimatedContent(overlay, transitionSpec = {
                        val push = depth(targetState) >= depth(initialState)
                        if (push) (slideInHorizontally(tween(340)) { it } + fadeIn(tween(240))) togetherWith
                            (slideOutHorizontally(tween(340)) { -it / 4 } + fadeOut(tween(200)))
                        else (slideInHorizontally(tween(340)) { -it / 4 } + fadeIn(tween(240))) togetherWith
                            (slideOutHorizontally(tween(340)) { it } + fadeOut(tween(200)))
                    }, label = "screen") { route ->
                        if (route.isEmpty()) {
                            HorizontalPager(pager, Modifier.fillMaxSize(), key = { destinations[it] }) { page ->
                                ScreenColumn(wide) {
                                    when (destinations[page]) {
                                        "Work" -> Queue(jobs, history, Warehouse.closures[closure], ::openTransfer, audits) { overlay = "new" }
                                        "Floor" -> FloorControl(jobs, history, closure) { name ->
                                            closure = name; prefs.edit().putString("closure", name).apply()
                                        }
                                        "Photo" -> VisualSearch(ledger, jobs, history, ::openTransfer)
                                        else -> Profile(prefs, operator, { operator = it; prefs.edit().putString("operator", it).apply() },
                                            jobs, history, reviews, { ledger.resolveReview(it); version++; notify(t("Review marked resolved")) }, tool, audits,
                                            ledger, { version++; notify(t("Backup restored.")) })
                                    }
                                }
                            }
                        } else {
                            val id = route.substringAfter('/')
                            val job = jobs.find { it.id == id }
                            val twoPane = expanded && route.startsWith("detail/") && job != null
                            Row(Modifier.fillMaxSize()) {
                            if (twoPane) {
                                // Tablet / wide layout: the queue stays visible beside the open transfer.
                                Box(Modifier.weight(.42f).fillMaxHeight()) {
                                    ScreenColumn(wide) { Queue(jobs, history, Warehouse.closures[closure], ::openTransfer, audits, id) { overlay = "new" } }
                                }
                                VerticalDivider(color = hairline)
                            }
                            Box(Modifier.weight(if (twoPane) .58f else 1f).fillMaxHeight()) {
                            key(route, history[id]?.size) {
                                ScreenColumn(wide) {
                                    when {
                                        route == "new" -> NewTransfer({ overlay = "" }) { j ->
                                            ledger.add(j); version++; overlay = "detail/${j.id}"
                                        }
                                        route == "guide" -> { BackLink(t("Back to profile")) { overlay = "" }; Guide() }
                                        route == "practice" -> { BackLink(t("Back to profile")) { overlay = "" }; Practice() }
                                        route == "dashboard" -> { BackLink(t("Back to profile")) { overlay = "" }; ShiftDashboard(jobs, history, audits, reviews, operator) { overlay = "detail/$it" } }
                                        job == null -> { BackLink(t("Transfer desk")) { overlay = "" }; Title(t("Transfer not found"), t("It may have been removed from this device.")) }
                                        route.startsWith("scan/") -> ScanLabelScreen(job, t(Warehouse.stages[0]), { overlay = parent(route) }) {
                                            prefs.edit().putBoolean("label:$it", true).apply(); overlay = parent(route); notify(t("Product label verified"))
                                        }
                                        route.startsWith("label/") -> LabelScreen(job) { overlay = parent(route) }
                                        else -> TransferScreen(
                                            job, history[job.id].orEmpty(), closure, ledger, prefs.getBoolean("label:${job.id}", false),
                                            back = { overlay = "" }, finish = { goTab("Work") },
                                            scanLabel = { overlay = "scan/${job.id}" }, showLabel = { overlay = "label/${job.id}" },
                                            onConfirm = { stage, input ->
                                                ledger.record(job, stage, input, Warehouse.closures[closure], operator).also {
                                                    if (it == null) {
                                                        version++
                                                        offerUndo(t("%s confirmed · %s", t(Warehouse.stages[stage]), job.stops[stage].code), job.id, stage)
                                                    }
                                                }
                                            },
                                            onReview = { stage, expected, reported ->
                                                ledger.addReview(job.id, stage, expected, reported, operator); version++; notify(t("Review requested"))
                                            },
                                            audit = audits[job.id].orEmpty(), operator = operator,
                                            onCorrect = { name, reason ->
                                                ledger.correct(job.id, name, reason).also { if (it == null) { version++; notify(t("Record corrected · checkpoint reopened")) } }
                                            },
                                        )
                                    }
                                }
                            }
                            }
                            }
                        }
                    }
                    SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(12.dp)) { data ->
                        Snackbar(data, containerColor = forest, contentColor = Color.White, actionColor = mint, shape = RoundedCornerShape(14.dp))
                    }
                }
            }
        }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            if (maxWidth < 640.dp) NavBar(current, false, ::goTab)
        }
    }
}
