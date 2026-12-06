package io.github.jensvh.mailpilot.glance.ui

import android.view.HapticFeedbackConstants
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.jensvh.mailpilot.glance.board.BoardStore
import io.github.jensvh.mailpilot.glance.link.ReleasePlan
import io.github.jensvh.mailpilot.glance.support.AppSettings
import java.time.Instant
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** What a tap opened, as a sheet. */
sealed class Route {
    abstract val id: String

    data class Run(val run: String) : Route() { override val id get() = "run:$run" }
    data class Card(val card: String) : Route() { override val id get() = "card:$card" }
    data class Release(val repo: String) : Route() { override val id get() = "release:$repo" }
    /** A prompt: for the run with this id, or a new run. */
    data class Compose(val run: String?) : Route() { override val id get() = "compose:${run ?: ""}" }
    data object Settings : Route() { override val id get() = "settings" }
}

/**
 * How the board opens: a sheet that is open from the start, and what a prompt sheet starts with. Empty in the app;
 * the build machine's screenshots open each screen in its own state.
 */
data class BoardStart(
    val opening: Route? = null,
    val draft: Draft = Draft(),
    val plan: ReleasePlan? = null,
    val recentOpen: Boolean = false,
)

/**
 * The app's one screen: every run in one list, grouped by what it needs. On top the link, the glasses and four
 * counts that also filter; under it what waits on you, what the agent works on, what is finished and waits for a
 * look, what sits in dev, and what ended lately. A tap opens a run; the plus sends a new prompt.
 */
@Composable
fun BoardView(shell: Shell, board: BoardStore, settings: AppSettings, start: BoardStart = BoardStart()) {
    val store = board
    var route by remember { mutableStateOf(start.opening) }
    /** The lane the list is narrowed to; null shows them all. */
    var filter by rememberSaveable { mutableStateOf<String?>(null) }
    var showRecent by rememberSaveable { mutableStateOf(start.recentOpen) }
    val view = LocalView.current

    // Drawn again every half minute, so "6m" doesn't stand still while nothing else changes.
    var now by remember { mutableStateOf(Instant.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000)
            now = Instant.now()
        }
    }

    // What came of an ask is felt too: done, or not.
    val toast = store.toast
    LaunchedEffect(toast) {
        toast ?: return@LaunchedEffect
        view.performHapticFeedback(if (toast.ok) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.REJECT)
    }
    var lastToast by remember { mutableStateOf(toast) }
    if (toast != null) lastToast = toast

    CompositionLocalProvider(LocalNow provides now) {
        Box(Modifier.fillMaxSize().background(Theme.bg)) {
            if (shell.paired) {
                BoardList(shell, store, filter, { filter = it }, showRecent, { showRecent = it }) { route = it }
                if (store.board != null) {
                    ComposeButton(
                        Modifier
                            .align(Alignment.BottomEnd)
                            .navigationBarsPadding()
                            .padding(end = 20.dp, bottom = 14.dp),
                    ) { route = Route.Compose(null) }
                }
            } else {
                PairView(shell)
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.End))
                        .padding(end = Theme.pad, top = 8.dp),
                ) { Gear { route = Route.Settings } }
            }

            AnimatedVisibility(
                visible = toast != null,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = if (shell.paired && store.board != null) 84.dp else 24.dp),
                enter = slideInVertically(spring(dampingRatio = 0.85f, stiffness = 322f)) { it } + fadeIn(spring(dampingRatio = 0.85f, stiffness = 322f)),
                exit = slideOutVertically(spring(dampingRatio = 0.85f, stiffness = 322f)) { it } + fadeOut(spring(dampingRatio = 0.85f, stiffness = 322f)),
            ) {
                lastToast?.let { ToastView(it.text, it.ok) }
            }
        }

        route?.let { open ->
            key(open.id) {
                Sheets(shell, store, settings, start, open, close = { if (route == open) route = null }, go = { route = it })
            }
        }
    }
}

// MARK: The list

@Composable
private fun BoardList(
    shell: Shell,
    store: BoardStore,
    filter: String?,
    setFilter: (String?) -> Unit,
    showRecent: Boolean,
    setShowRecent: (Boolean) -> Unit,
    open: (Route) -> Unit,
) {
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .statusBarsPadding()
            .navigationBarsPadding()
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
            .padding(horizontal = Theme.pad)
            .padding(bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Header(shell) { open(Route.Settings) }

        if (shell.duty != Shell.Duty.Off) DutyBar(shell)

        shell.banner?.let { banner ->
            SfLabel(banner, "exclamationmark.triangle.fill", 13f, Theme.amber, weight = W.medium, modifier = Modifier.padding(vertical = 4.dp))
        }

        when {
            store.board != null -> {
                Chips(store, filter, setFilter)
                Lanes(shell, store, filter, showRecent, setShowRecent, open)
            }
            store.waiting.isNotEmpty() -> {
                LaneHeader(LaneLook.you, store.waiting.size)
                store.waiting.forEach { card -> CardRow(card) { open(Route.Card(card.id)) } }
                T(
                    "This MailPilot sends no runs yet: they show after its update.", 12f, Theme.faint,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
            else -> WaitingForBoard(shell)
        }
    }
}

@Composable
private fun Header(shell: Shell, settings: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        T("Glance", 28f, Theme.text, weight = W.bold, design = Design.Rounded, lines = 1)
        LinkMark(shell)
        Spacer(Modifier.weight(1f))
        DutyPill(shell)
        Gear(settings)
    }
}

/** The link as a dot: lime when MailPilot answers; with a word when it doesn't. */
@Composable
private fun LinkMark(shell: Shell) {
    val color = linkColor(shell.link)
    val word = linkWord(shell.link)
    Row(
        Modifier.clearAndSetSemantics { contentDescription = "MailPilot: $word" },
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(8.dp).background(color, CircleShape))
        if (shell.link != Shell.LinkState.Online) T(word, 12f, color, weight = W.medium, lines = 1)
    }
}

private fun linkColor(link: Shell.LinkState): Color = when (link) {
    Shell.LinkState.Online -> Theme.lime
    Shell.LinkState.Connecting, Shell.LinkState.Silent -> Theme.amber
    Shell.LinkState.Offline -> Theme.red
    Shell.LinkState.Unpaired -> Theme.faint
}

private fun linkWord(link: Shell.LinkState): String = when (link) {
    Shell.LinkState.Online -> "connected"
    Shell.LinkState.Connecting -> "connecting"
    Shell.LinkState.Silent -> "no answer"
    Shell.LinkState.Offline -> "offline"
    Shell.LinkState.Unpaired -> "not paired"
}

/** On or off duty with the glasses: a tap switches. */
@Composable
private fun DutyPill(shell: Shell) {
    val word = when (shell.duty) {
        Shell.Duty.Off -> "Off"
        Shell.Duty.Starting -> "Starting"
        Shell.Duty.On -> "On duty"
        Shell.Duty.Ending -> "Ending"
    }
    val color = when (shell.duty) {
        Shell.Duty.Off -> Theme.muted
        Shell.Duty.On -> Theme.lime
        else -> Theme.amber
    }
    val enabled = shell.duty != Shell.Duty.Starting && shell.duty != Shell.Duty.Ending
    val label = if (shell.duty == Shell.Duty.Off) "Go on duty with the glasses" else "On duty. Tap to go off duty"
    Row(
        Modifier
            .background(color.copy(alpha = if (shell.duty == Shell.Duty.Off) 0.12f else 0.18f), CircleShape)
            .tap(enabled = enabled) { shell.toggleDuty() }
            .clearAndSetSemantics {
                contentDescription = label
                role = Role.Button
                if (enabled) onClick { shell.toggleDuty(); true }
            }
            .padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SfIcon("eyeglasses", 13f, color)
        T(word, 13f, color, weight = W.semibold, lines = 1)
        if (shell.glasses == Shell.GlassesState.Worn) Box(Modifier.size(6.dp).background(Theme.lime, CircleShape))
    }
}

@Composable
private fun Gear(action: () -> Unit) {
    Box(
        Modifier
            .size(36.dp)
            .background(Theme.panel, CircleShape)
            .tap(action = action)
            .clearAndSetSemantics { contentDescription = "Settings"; role = Role.Button; onClick { action(); true } },
        contentAlignment = Alignment.Center,
    ) { SfIcon("gearshape.fill", 15f, Theme.muted) }
}

// MARK: Counts and lanes

private fun needsYou(store: BoardStore): Int = store.runs("you").size + store.looseCards.size

/** Accepted on dev, ready for main: the runs a release takes (a MailPilot before Acceptance counts every change on dev). */
private fun inDev(store: BoardStore): Int =
    if (store.runs("dev").isEmpty()) store.repos.sumOf { it.ready ?: it.count } else store.runs("dev").size

private fun count(store: BoardStore, lane: String): Int = when (lane) {
    "you" -> needsYou(store)
    "dev" -> inDev(store)
    else -> store.runs(lane).size
}

@Composable
private fun Chips(store: BoardStore, filter: String?, setFilter: (String?) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(bottom = 2.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        LaneLook.chips.forEach { look ->
            CountChip(look, count(store, look.key), selected = filter == look.key) {
                setFilter(if (filter == look.key) null else look.key)
            }
        }
    }
}

@Composable
private fun ColumnScope.Lanes(
    shell: Shell,
    store: BoardStore,
    filter: String?,
    showRecent: Boolean,
    setShowRecent: (Boolean) -> Unit,
    open: (Route) -> Unit,
) {
    fun shows(lane: String) = filter == null || filter == lane
    val recent = store.runs.filter { it.lane == "done" || it.lane == "stopped" }
    val needsYou = needsYou(store)
    val quiet = needsYou == 0 && store.runs("working").isEmpty() && store.runs("review").isEmpty() &&
        store.runs("accept").isEmpty() && store.repos.isEmpty()

    if (shows("you") && needsYou > 0) {
        LaneHeader(LaneLook.you, needsYou)
        store.runs("you").forEach { run -> key(run.id) { RunRow(shell, store, run) { open(Route.Run(run.id)) } } }
        store.looseCards.forEach { card -> key(card.id) { CardRow(card) { open(Route.Card(card.id)) } } }
    }

    for (lane in listOf("working", "review", "accept")) {
        val runs = store.runs(lane)
        if (shows(lane) && runs.isNotEmpty()) {
            LaneHeader(LaneLook.of(lane), runs.size)
            runs.forEach { run -> key(run.id) { RunRow(shell, store, run) { open(Route.Run(run.id)) } } }
        }
    }

    if (shows("dev") && store.repos.isNotEmpty()) {
        LaneHeader(LaneLook.dev, inDev(store))
        store.repos.forEach { repo -> key(repo.id) { ReleaseRow(store, repo) { open(Route.Release(repo.id)) } } }
        store.runs("dev").forEach { run -> key(run.id) { RunRow(shell, store, run) { open(Route.Run(run.id)) } } }
    }

    if (quiet && filter == null) {
        Column(
            Modifier.fillMaxWidth().padding(vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            OrbitArt(size = 150f)
            T("All quiet", 20f, Theme.text, weight = W.semibold, design = Design.Rounded)
            T("Nothing waits, nothing runs.", 14f, Theme.muted)
        }
    } else if (filter != null && count(store, filter) == 0) {
        T("Nothing here.", 14f, Theme.faint, align = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(vertical = 28.dp))
    }

    if (filter == null && recent.isNotEmpty()) {
        LaneHeader(
            LaneLook.recent, recent.size, trailing = if (showRecent) "hide" else "show",
            modifier = Modifier.tap { setShowRecent(!showRecent) },
        )
        AnimatedVisibility(
            visible = showRecent,
            enter = fadeIn(tween(200)) + expandVertically(tween(200)),
            exit = fadeOut(tween(200)) + shrinkVertically(tween(200)),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                recent.forEach { run -> key(run.id) { RunRow(shell, store, run) { open(Route.Run(run.id)) } } }
            }
        }
    }
}

/** Paired, but nothing came yet: connecting, or MailPilot doesn't answer. */
@Composable
private fun WaitingForBoard(shell: Shell) {
    Column(
        Modifier.fillMaxWidth().padding(vertical = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (shell.link == Shell.LinkState.Connecting) {
            Spinner(Theme.muted)
            T("Getting the board…", 15f, Theme.muted, weight = W.medium)
        } else {
            val online = shell.link == Shell.LinkState.Online
            OrbitArt(size = 130f, color = if (online) Theme.violet else Theme.amber)
            T(if (online) "Nothing waits on you" else "Not connected to MailPilot", 18f, Theme.text, weight = W.semibold, design = Design.Rounded)
            val detail = shell.linkDetail
            if (detail != null && !online) T(detail, 13f, Theme.muted, align = TextAlign.Center)
        }
    }
}

/** The plus: a prompt for a new run. */
@Composable
private fun ComposeButton(modifier: Modifier, action: () -> Unit) {
    Box(
        modifier
            .size(56.dp)
            .softShadow(Theme.violet.copy(alpha = 0.35f), radius = 14.dp, y = 6.dp, corner = 28.dp)
            .background(Brush.linearGradient(listOf(Theme.violet, Theme.cyan), start = Offset.Zero, end = Offset.Infinite), CircleShape)
            .tap(action = action)
            .clearAndSetSemantics { contentDescription = "New prompt"; role = Role.Button; onClick { action(); true } },
        contentAlignment = Alignment.Center,
    ) { SfIcon("plus", 22f, Theme.bg) }
}

// MARK: Sheets

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Sheets(
    shell: Shell,
    store: BoardStore,
    settings: AppSettings,
    start: BoardStart,
    route: Route,
    close: () -> Unit,
    go: (Route) -> Unit,
) {
    // Which height it opens at: the card's sheet at half first (.medium, .large), everything else in full.
    val card = (route as? Route.Card)?.let { r -> store.waiting.firstOrNull { it.id == r.card } }
    val half = route is Route.Card && card != null
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = !half)
    val scope = rememberCoroutineScope()
    val dismiss: () -> Unit = {
        scope.launch { state.hide() }.invokeOnCompletion { close() }
    }

    ModalBottomSheet(
        onDismissRequest = close,
        sheetState = state,
        shape = RoundedCornerShape(topStart = 34.dp, topEnd = 34.dp),
        containerColor = Theme.bg,
        contentColor = Theme.text,
        scrimColor = Color.Black.copy(alpha = 0.45f),
        dragHandle = null,
        contentWindowInsets = { WindowInsets(0) },
    ) {
        Box(Modifier.fillMaxWidth()) {
            when (route) {
                is Route.Run -> {
                    val run = store.run(route.run)
                    if (run != null) {
                        RunSheet(shell, store, run, prompt = { go(Route.Compose(run.id)) }, dismiss = dismiss)
                    } else {
                        Gone("This run is no longer on the board.")
                    }
                }
                is Route.Card -> {
                    if (card != null) {
                        Column(
                            Modifier
                                .fillMaxSize()
                                .background(Theme.bg)
                                .verticalScroll(rememberScrollState())
                                .padding(Theme.pad)
                                .padding(top = 12.dp)
                                .navigationBarsPadding(),
                        ) { CardPanel(shell, card) }
                    } else {
                        Gone("Answered: nothing waits here any more.")
                    }
                }
                is Route.Release -> {
                    val repo = store.repos.firstOrNull { it.id == route.repo }
                    if (repo != null) {
                        ReleaseSheet(store, repo, start.plan, dismiss = dismiss)
                    } else {
                        Gone("Released: nothing waits in dev here.")
                    }
                }
                is Route.Compose -> ComposeSheet(store, store.run(route.run), start.draft, dismiss = dismiss)
                Route.Settings -> SettingsView(shell, settings, dismiss = dismiss)
            }
            // The drag indicator: on top of the sheet's content, as iOS draws it.
            Box(
                Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 5.dp)
                    .size(36.dp, 5.dp)
                    .background(Color.White.copy(alpha = 0.3f), CircleShape),
            )
        }
    }
}

/** What a sheet shows when what it was opened for went meanwhile: a quarter of the screen, with a mark and a line. */
@Composable
private fun Gone(text: String) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val screen = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp.dp
        Column(
            Modifier.fillMaxWidth().height(screen * 0.25f).background(Theme.bg),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        ) {
            SfIcon("checkmark.circle", 34f, Theme.lime)
            T(text, 15f, Theme.muted, weight = W.medium, align = TextAlign.Center)
        }
    }
}

/** On duty: what the lens shows and what the microphone does, and your own words when they wait for Send. */
@Composable
fun DutyBar(shell: Shell) {
    val shape = RoundedCornerShape(Theme.radius)
    Column(
        Modifier
            .fillMaxWidth()
            .background(Theme.lime.copy(alpha = 0.07f), shape)
            .border(1.dp, Theme.lime.copy(alpha = 0.22f), shape)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            SfIcon("eyeglasses", 12f, Theme.muted)
            T(shell.lens, 12f, Theme.muted, weight = W.medium, lines = 1)
            T("·", 12f, Theme.faint, weight = W.medium, lines = 1)
            SfIcon("mic.fill", 12f, Theme.muted)
            T(shell.voice, 12f, Theme.muted, weight = W.medium, lines = 1)
            if (shell.partial.isNotEmpty()) {
                T("“${shell.partial}”", 12f, Theme.text, weight = W.medium, lines = 1, modifier = Modifier.weight(1f, fill = false))
            }
        }
        shell.heard?.let { heard ->
            T("“$heard”", 16f, Theme.text, weight = W.semibold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DutyChoice("Send", "arrow.up", filled = true) { shell.sendHeard() }
                DutyChoice("Again", "mic.fill", filled = false) { shell.againHeard() }
                DutyChoice("Cancel", null, filled = false) { shell.cancelHeard() }
            }
        }
    }
}

@Composable
private fun DutyChoice(title: String, icon: String?, filled: Boolean, action: () -> Unit) {
    val color = if (filled) Theme.bg else Theme.lime
    Row(
        Modifier
            .background(if (filled) Theme.lime else Theme.lime.copy(alpha = 0.16f), CircleShape)
            .tap(action = action)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) SfIcon(icon, 12f, color)
        T(title, 14f, color, weight = W.semibold, lines = 1)
    }
}

