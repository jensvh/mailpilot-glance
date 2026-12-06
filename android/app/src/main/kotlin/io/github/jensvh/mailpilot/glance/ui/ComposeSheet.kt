package io.github.jensvh.mailpilot.glance.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.unit.dp
import io.github.jensvh.mailpilot.glance.board.BoardStore
import io.github.jensvh.mailpilot.glance.link.BoardRun
import kotlinx.coroutines.delay

/** What the prompt sheet starts with: empty in the app, filled in for the build machine's screenshots. */
data class Draft(
    val words: String = "",
    val kind: String = "feature",
    val model: String? = null,
    val effort: Int? = null,
)

/**
 * A prompt for the agent: another round for a run on the board, or a new run in a project. The words, then what it
 * runs on: a model and a thinking level, both on Auto until one is picked (MailPilot then chooses as it does at the
 * desk).
 */
@Composable
fun ComposeSheet(store: BoardStore, run: BoardRun?, draft: Draft = Draft(), dismiss: () -> Unit) {
    val projects = store.choices?.projects ?: emptyList()
    val models = store.choices?.models ?: emptyList()

    var project by rememberSaveable { mutableStateOf(projects.firstOrNull()?.id) }
    /** One of the project's repos; null leaves it to MailPilot. */
    var repo by rememberSaveable { mutableStateOf<String?>(null) }
    var kind by rememberSaveable { mutableStateOf(draft.kind) }
    var words by rememberSaveable { mutableStateOf(draft.words) }
    /** A model's key; null is Auto. */
    var model by rememberSaveable { mutableStateOf(draft.model) }
    /** 0 … 4; null is Auto. */
    var effort by rememberSaveable { mutableStateOf(draft.effort) }
    var asked by rememberSaveable { mutableStateOf<String?>(null) }
    val typing = remember { FocusRequester() }
    val focus = LocalFocusManager.current

    val chosenProject = projects.firstOrNull { it.id == project }
    val chosenModel = models.firstOrNull { it.key == model }
    /** Prompts may be sent from this phone: for this run, or for a new one. */
    val allowed = run?.allows("prompt") ?: store.canStart
    val sending = asked?.let { store.pending[it] != null } ?: false
    val answer = asked?.let { store.answers[it] }
    val failure = answer?.takeIf { !it.ok }?.text
    val text = words.trim()
    val canSend = allowed && !sending && text.isNotEmpty() && (run != null || project != null)

    LaunchedEffect(Unit) {
        if (project == null) project = projects.firstOrNull()?.id
        // Straight to the words: the keyboard (and its microphone) comes up by itself on an empty sheet.
        if (words.isEmpty() && allowed) {
            delay(400)
            runCatching { typing.requestFocus() }
        }
    }
    LaunchedEffect(answer) { if (answer?.ok == true) dismiss() }

    fun send() {
        if (!canSend) return
        focus.clearFocus()
        // A model that takes no thinking level gets none.
        val level = if (chosenModel?.thinking == false) null else effort?.let { EFFORT_KEYS[it] }
        if (run != null) {
            asked = store.act("prompt", run, words = text, model = model, effort = level)
        } else {
            val chosen = project ?: return
            asked = store.start(project = chosen, repo = repo, kind = kind, words = text, model = model, effort = level)
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(Theme.bg)
            .verticalScroll(rememberScrollState())
            .padding(Theme.pad)
            .padding(top = 8.dp)
            .navigationBarsPadding()
            .imePadding(),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // The head
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            if (run != null) {
                Orb(run.emoji, run.project ?: run.title, run.hue, StageLook.of(run.stage).color, size = 36f)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    T("Another round", 12f, Theme.muted, weight = W.semibold, lines = 1)
                    T(run.title, 16f, Theme.text, weight = W.semibold, lines = 1)
                }
            } else {
                Box(
                    Modifier.size(36.dp).background(Theme.accent.copy(alpha = 0.16f), RoundedCornerShape(11.dp)),
                    contentAlignment = Alignment.Center,
                ) { SfIcon("sparkles", 16f, Theme.accent) }
                T("New run", 18f, Theme.text, weight = W.semibold, lines = 1, modifier = Modifier.weight(1f))
            }
            Spacer(Modifier.width(4.dp))
            Box(
                Modifier
                    .size(32.dp)
                    .background(Theme.panel, CircleShape)
                    .tap(action = dismiss)
                    .clearAndSetSemantics { contentDescription = "Close"; role = Role.Button; onClick { dismiss(); true } },
                contentAlignment = Alignment.Center,
            ) { SfIcon("xmark", 13f, Theme.muted) }
        }

        // Where a new run goes and what kind of change it is.
        if (run == null) {
            if (projects.isEmpty()) {
                T("No project with a repo yet: link one in MailPilot.", 13f, Theme.muted)
            } else {
                ChipStrip {
                    projects.forEach { choice ->
                        ChoiceChip(
                            choice.name, emoji = if (choice.emoji == "📁") null else choice.emoji, color = Theme.tint(choice.hue),
                            selected = project == choice.id,
                        ) {
                            project = choice.id
                            repo = null
                        }
                    }
                }
            }

            // A project with several repos: MailPilot picks one from the words, unless one is named here.
            if (chosenProject != null && chosenProject.repos.size > 1) {
                ChipStrip {
                    ChoiceChip("Auto", icon = "wand.and.stars", color = Theme.accent, selected = repo == null) { repo = null }
                    chosenProject.repos.forEach { choice ->
                        ChoiceChip(
                            choice.repo.split("/").lastOrNull() ?: choice.repo, icon = "shippingbox", color = Theme.cyan,
                            selected = repo == choice.repo,
                        ) { repo = choice.repo }
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("bug", "feature", "chore").forEach { choice ->
                    ChoiceChip(KindLook.name(choice), icon = KindLook.icon(choice), color = KindLook.color(choice), selected = kind == choice) {
                        kind = choice
                    }
                }
            }
        }

        // The words
        BasicTextField(
            value = words,
            onValueChange = { words = it },
            textStyle = sfStyle(16f, color = Theme.text),
            cursorBrush = SolidColor(Theme.accent),
            modifier = Modifier.fillMaxWidth().focusRequester(typing),
            decorationBox = { field ->
                Box(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 132.dp)
                        .background(Theme.panel, RoundedCornerShape(Theme.radius))
                        .padding(horizontal = 13.dp, vertical = 14.dp),
                ) {
                    if (words.isEmpty()) {
                        T(if (run == null) "What should be built or fixed?" else "What should change?", 16f, Theme.faint)
                    }
                    field()
                }
            },
        )

        Label("Model", chosenModel?.source)
        ChipStrip {
            ChoiceChip("Auto", icon = "wand.and.stars", color = Theme.accent, selected = model == null) { model = null }
            models.forEach { choice ->
                ChoiceChip(choice.label, color = Theme.tint(choice.hue), selected = model == choice.key) { model = choice.key }
            }
        }

        if (chosenModel?.thinking != false) {
            Label("Thinking", effort?.let { EFFORT_NAMES[it] } ?: "Auto")
            EffortBars(effort, Theme.cyan, height = 34f, modifier = Modifier.fillMaxWidth()) { level ->
                // A second tap on the chosen level goes back to Auto.
                effort = if (effort == level) null else level
            }
        }

        failure?.let { SfLabel(it, "exclamationmark.circle.fill", 13f, Theme.amber, weight = W.medium) }

        if (!allowed) {
            SfLabel("Prompts from the phone are off: MailPilot, Glasses, From the phone.", "lock.fill", 13f, Theme.muted)
        }

        // Send
        Row(
            Modifier
                .fillMaxWidth()
                .alpha(if (canSend || sending) 1f else 0.35f)
                .background(Theme.accent, CircleShape)
                .tap(enabled = canSend) { send() }
                .padding(vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (sending) Spinner(Theme.bg) else SfIcon("paperplane.fill", 16f, Theme.bg)
            T(if (sending) "Sending…" else if (run == null) "Start" else "Send", 16f, Theme.bg, weight = W.semibold, lines = 1)
        }
    }
}

/** A row of chips that scrolls sideways, without a bar. */
@Composable
private fun ChipStrip(content: @Composable () -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) { content() }
}

@Composable
private fun Label(name: String, value: String?) {
    Row(
        Modifier.fillMaxWidth().pullUp(8.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        T(name, 12f, Theme.muted, weight = W.semibold, lines = 1)
        Spacer(Modifier.weight(1f))
        if (value != null) T(value, 12f, Theme.cyan, weight = W.medium, lines = 1)
    }
}
