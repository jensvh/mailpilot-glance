package io.github.jensvh.mailpilot.glance.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import io.github.jensvh.mailpilot.glance.board.BoardStore
import io.github.jensvh.mailpilot.glance.link.BoardRun

/**
 * A run, opened: what waits on you first, then where it is on its way from code to main, its git facts, what it runs
 * on, and what can be done to it now. The merge is a slide at the bottom: the facts above it are what you confirm.
 */
@Composable
fun RunSheet(shell: Shell, store: BoardStore, opened: BoardRun, prompt: () -> Unit, dismiss: () -> Unit) {
    /** The ask this sheet sent last, to show its answer when it went wrong. */
    var asked by rememberSaveable { mutableStateOf<String?>(null) }
    var askedAction by rememberSaveable { mutableStateOf<String?>(null) }
    /** Saying what doesn't work on dev, before the rejection goes. */
    var rejecting by rememberSaveable { mutableStateOf(false) }
    var rejectNote by rememberSaveable { mutableStateOf("") }

    // The run as it was when the sheet opened; the board's own copy is drawn while it is still there.
    val run = store.run(opened.id) ?: opened
    val busy = run.busy != null || store.isBusy(run.id)
    val answer = asked?.let { store.answers[it] }
    val failure = answer?.takeIf { !it.ok }?.text
    val look = StageLook.of(run.stage)

    LaunchedEffect(answer) {
        // A merge that went through: the board shows it now, and this sheet has nothing more to ask.
        if (answer != null && answer.ok && (askedAction == "merge" || askedAction == "stop")) dismiss()
    }

    fun send(act: String) {
        askedAction = act
        asked = store.act(act, run)
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(Theme.bg)
            .verticalScroll(rememberScrollState())
            .padding(Theme.pad)
            .padding(top = 8.dp)
            .navigationBarsPadding(),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // The head
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Top) {
            Orb(run.emoji, run.project ?: run.title, run.hue, look.color, live = run.lane == "working" && run.stage != "queued", size = 46f)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                T(run.title, 18f, Theme.text, weight = W.semibold)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    SfIcon(KindLook.icon(run.kind), 13f, KindLook.color(run.kind))
                    T(listOfNotNull(run.project, run.repoName).joinToString(" · "), 13f, Theme.muted, weight = W.medium, lines = 1)
                }
            }
            Spacer(Modifier.width(4.dp))
            Pill(look.label, look.icon, look.color)
        }

        store.cards(run).forEach { card -> CardPanel(shell, card) }

        if (run.kind != "job" && StageLook.step(run.stage) != null) {
            Track(run.stage, Modifier.padding(horizontal = 4.dp))
        }

        Facts(run)
        Where(run)

        run.note?.let { T(it, 14f, Theme.text.copy(alpha = 0.85f)) }

        failure?.let { SfLabel(it, "exclamationmark.circle.fill", 13f, Theme.amber, weight = W.medium) }

        // What can be done now. What is switched off in MailPilot shows with a lock, so it is clear why it isn't there.
        val plain = listOf("prompt", "publish", "resolve", "retry", "stop").filter { run.allows(it) || run.isOff(it) }
        if (busy) {
            Row(
                Modifier.fillMaxWidth().padding(vertical = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Spinner(Theme.muted)
                T(doing(run.busy ?: askedAction ?: ""), 14f, Theme.muted, weight = W.medium)
            }
        } else {
            if (plain.isNotEmpty()) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    plain.forEach { act -> ActionButton(run, act) { if (act == "prompt") prompt() else send(act) } }
                }
            }
            if (run.allows("merge")) {
                SlideToConfirm("Slide to merge into ${run.base ?: "dev"}", "arrow.triangle.merge", Theme.violet) { send("merge") }
            } else if (run.isOff("merge")) {
                OffNote("Merging from the phone is off.")
            }

            // Acceptance: tried on dev, it works (accept) or it doesn't (reject, with what is wrong).
            if (rejecting) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    BasicTextField(
                        value = rejectNote,
                        onValueChange = { rejectNote = it },
                        textStyle = sfStyle(15f, color = Theme.text),
                        cursorBrush = SolidColor(Theme.accent),
                        minLines = 2,
                        maxLines = 5,
                        modifier = Modifier.fillMaxWidth(),
                        decorationBox = { field ->
                            Box(Modifier.background(Theme.panel, RoundedCornerShape(Theme.radiusSmall)).padding(12.dp)) {
                                if (rejectNote.isEmpty()) T("What doesn't work on ${run.base ?: "dev"}?", 15f, Theme.placeholder)
                                field()
                            }
                        },
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        WideButton(null, "Cancel", Theme.muted, Theme.panel) { rejecting = false }
                        val note = rejectNote.trim()
                        WideButton("xmark.circle.fill", "Reject", Theme.red, Theme.red.copy(alpha = 0.14f), enabled = note.isNotEmpty()) {
                            if (note.isEmpty()) return@WideButton
                            askedAction = "reject"
                            asked = store.act("reject", run, words = note)
                            rejecting = false
                            rejectNote = ""
                        }
                    }
                }
            } else if (run.allows("accept") || run.allows("reject")) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (run.allows("reject")) {
                        WideButton("xmark", "Doesn't work", Theme.text, Theme.panel) { rejecting = true }
                    }
                    if (run.allows("accept")) {
                        WideButton(
                            "checkmark.seal.fill", "Accept", Theme.bg, Theme.lime,
                            label = "Accept: it works on ${run.base ?: "dev"}",
                        ) { send("accept") }
                    }
                }
            } else if (run.isOff("accept") || run.isOff("reject")) {
                OffNote("Accepting from the phone is off.")
            }

            if (plain.any { run.isOff(it) }) {
                OffNote("Some of this is off: MailPilot, Glasses, From the phone.")
            }
        }
    }
}

/** Commits, lines and tests: a tile each, only what there is. */
@Composable
private fun Facts(run: BoardRun) {
    if (run.commits == null && run.plus == null && run.tests == null) return
    Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        run.commits?.let { commits ->
            FactTile(if (commits == 1) "commit" else "commits") { FactValue(buildAnnotatedString { append("$commits") }) }
        }
        if (run.plus != null || run.minus != null) {
            FactTile(run.files?.let { if (it == 1) "1 file" else "$it files" } ?: "lines") {
                FactValue(buildAnnotatedString {
                    withStyle(SpanStyle(color = Theme.lime)) { append("+${run.plus ?: 0}") }
                    withStyle(SpanStyle(color = Theme.red)) { append("  −${run.minus ?: 0}") }
                })
            }
        }
        run.tests?.let { tests ->
            FactTile(if (tests) "tests pass" else "tests fail") {
                SfIcon(if (tests) "checkmark" else "xmark", 16f, if (tests) Theme.lime else Theme.red)
            }
        }
    }
}

/** The branch and its pull request, then the model, the thinking level and the rounds. */
@Composable
private fun Where(run: BoardRun) {
    val uri = LocalUriHandler.current
    val now = LocalNow.current
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        run.branch?.let { branch ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    SfIcon("arrow.triangle.branch", 13f, Theme.muted)
                    T(branch, 13f, Theme.text, design = Design.Mono, lines = 1, overflow = TextOverflow.MiddleEllipsis, modifier = Modifier.weight(1f, fill = false))
                    run.base?.let { base ->
                        SfIcon("arrow.right", 10f, Theme.faint)
                        T(base, 13f, Theme.muted, design = Design.Mono, lines = 1)
                    }
                }
                val link = run.pullRequestLink
                val pr = run.pr
                if (link != null && pr != null) {
                    Row(
                        Modifier
                            .tap { uri.openUri(link) }
                            .clearAndSetSemantics { contentDescription = "Open pull request $pr on GitHub"; role = Role.Button },
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        T("#$pr", 13f, Theme.cyan, weight = W.semibold, lines = 1)
                        SfIcon("arrow.up.right", 13f, Theme.cyan)
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Pill(run.model, "cpu", Theme.cyan)
            EffortBars(run.effortLevel, Theme.cyan)
            T(EFFORT_NAMES[run.effortLevel], 12f, Theme.muted, lines = 1)
            Spacer(Modifier.weight(1f))
            if (run.rounds > 1) T("${run.rounds} rounds", 12f, Theme.muted, lines = 1)
            Ago.short(run.since, now)?.let { T(it, 12f, Theme.faint, lines = 1) }
        }
    }
}

@Composable
private fun RowScope.ActionButton(run: BoardRun, act: String, action: () -> Unit) {
    val off = run.isOff(act)
    val (label, icon) = look(act)
    val color = if (off) Theme.faint else if (act == "stop") Theme.red else Theme.text
    Row(
        Modifier
            .weight(1f)
            .background(Theme.panel, RoundedCornerShape(Theme.radiusSmall))
            .tap { if (!off) action() }
            .clearAndSetSemantics {
                contentDescription = if (off) "$label, switched off in MailPilot" else label
                role = Role.Button
                onClick { if (!off) action(); true }
            }
            .padding(vertical = 13.dp),
        horizontalArrangement = Arrangement.spacedBy(7.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SfIcon(if (off) "lock.fill" else icon, 14f, color)
        T(label, 14f, color, weight = W.semibold, lines = 1)
    }
}

/** A button as wide as its share of the row: a word, maybe an icon, on a rounded ground. */
@Composable
private fun RowScope.WideButton(
    icon: String?,
    text: String,
    color: Color,
    ground: Color,
    enabled: Boolean = true,
    label: String = text,
    action: () -> Unit,
) {
    Row(
        Modifier
            .weight(1f)
            .background(ground, RoundedCornerShape(Theme.radiusSmall))
            .tap(enabled = enabled, action = action)
            .clearAndSetSemantics { contentDescription = label; role = Role.Button; if (enabled) onClick { action(); true } }
            .padding(vertical = 13.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) SfIcon(icon, 14f, color)
        T(text, 14f, color, weight = W.semibold, lines = 1)
    }
}

@Composable
private fun OffNote(text: String) {
    SfLabel(text, "lock.fill", 12f, Theme.faint)
}

private fun look(act: String): Pair<String, String> = when (act) {
    "prompt" -> "Prompt" to "square.and.pencil"
    "publish" -> "Open PR" to "arrow.up.circle"
    "resolve" -> "Resolve" to "arrow.triangle.merge"
    "retry" -> "Run again" to "arrow.clockwise"
    "stop" -> "Stop" to "stop.fill"
    else -> capitalized(act) to "circle"
}

private fun doing(what: String): String = when (what) {
    "merging", "merge" -> "Merging…"
    "publishing", "publish" -> "Opening the pull request…"
    "resolving", "resolve" -> "Resolving the conflicts…"
    "starting", "retry" -> "Starting again…"
    "stop" -> "Stopping…"
    "accepting", "accept" -> "Accepting…"
    "rejecting", "reject" -> "Rejecting…"
    else -> "Working…"
}
