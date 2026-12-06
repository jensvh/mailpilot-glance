package io.github.jensvh.mailpilot.glance.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import io.github.jensvh.mailpilot.glance.link.AttentionCard
import java.time.Duration
import java.time.Instant
import kotlinx.coroutines.delay

/**
 * Something an agent waits on, with its answers: the question in full, its options as buttons with the recommended
 * one filled, and a field for your own words where it takes them. Only its own options are ever sent; a yes to what
 * only the desk may allow isn't among them.
 */
@Composable
fun CardPanel(shell: Shell, card: AttentionCard, modifier: Modifier = Modifier) {
    var typed by rememberSaveable(card.id) { mutableStateOf("") }
    /** The version of the card an answer went for: its buttons rest until the card changes or goes. */
    var sent by remember(card.id) { mutableStateOf<String?>(null) }
    val focus = LocalFocusManager.current

    val color = if (card.deskOnly) Theme.red else Theme.amber
    // "Later" only keeps a card off the glasses; on the phone's own screen it would change nothing.
    val options = card.options.filter { it.key != "later" }.take(3)
    val waiting = sent == card.version

    LaunchedEffect(card.version) { if (sent != card.version) sent = null }

    val shape = RoundedCornerShape(Theme.radius)
    Column(
        modifier
            .fillMaxWidth()
            .background(color.copy(alpha = 0.08f), shape)
            .border(1.dp, color.copy(alpha = 0.28f), shape)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            SfIcon(CardLook.icon(card), 12f, color)
            T(CardLook.label(card), 12f, color, weight = W.semibold, lines = 1)
            card.until?.let { until ->
                T("· on hold in", 12f, color, weight = W.semibold, lines = 1)
                Countdown(until) { T(it, 12f, color, weight = W.semibold, digits = true, lines = 1) }
            }
            Spacer(Modifier.weight(1f))
            if (waiting) Spinner(color, 16.dp)
        }

        T(card.headline, 19f, Theme.text, weight = W.semibold)
        T(card.speak, 14f, Theme.muted)

        if (card.deskOnly) {
            SfLabel("Only the desk can say yes", "desktopcomputer", 12f, Theme.red, weight = W.medium)
        }

        if (options.isNotEmpty()) {
            // SwiftUI's ViewThatFits: side by side when their words fit, else one under the other.
            RowOrColumn(spacing = 8) {
                options.forEachIndexed { index, option ->
                    Box(
                        Modifier
                            .alpha(if (waiting) 0.5f else 1f)
                            .background(if (index == 0) color else Theme.panelStrong, RoundedCornerShape(Theme.radiusSmall))
                            .tap {
                                if (waiting) return@tap
                                // Never a yes from here to what only the desk may allow; MailPilot refuses it too.
                                if (card.deskOnly && option.key == "allow") return@tap
                                sent = card.version
                                shell.answer(card, option.key)
                            }
                            .padding(vertical = 11.dp, horizontal = 10.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        T(option.label, 15f, if (index == 0) Theme.bg else Theme.text, weight = W.semibold, lines = 1)
                    }
                }
            }
        }

        if (card.takesWords) {
            val words = typed.trim()
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
                BasicTextField(
                    value = typed,
                    onValueChange = { typed = it },
                    textStyle = sfStyle(15f, color = Theme.text),
                    cursorBrush = SolidColor(Theme.accent),
                    minLines = 1,
                    maxLines = 4,
                    modifier = Modifier.weight(1f),
                    decorationBox = { field ->
                        Box(
                            Modifier
                                .background(Theme.panelStrong, RoundedCornerShape(Theme.radiusSmall))
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                        ) {
                            if (typed.isEmpty()) T("Your own answer", 15f, Theme.placeholder, lines = 1)
                            field()
                        }
                    },
                )
                IconButton(
                    "arrow.up", color, label = "Send your answer", filled = true, size = 40f,
                    modifier = Modifier.alpha(if (words.isEmpty()) 0.35f else 1f),
                ) {
                    if (words.isEmpty() || waiting) return@IconButton
                    sent = card.version
                    focus.clearFocus()
                    shell.answerWords(card, words)
                    typed = ""
                }
            }
        }

        if (shell.onDuty) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Bordered("Talk", "mic.fill") { shell.talk() }
                Bordered("On the lens", "eyeglasses") { shell.showOnLens() }
            }
        }
    }
}

/** `.buttonStyle(.bordered)` tinted muted: a capsule of the tint, faint, with the words in it. */
@Composable
private fun Bordered(text: String, icon: String, action: () -> Unit) {
    Box(
        Modifier
            .background(Theme.muted.copy(alpha = 0.15f), CircleShape)
            .tap(action = action)
            .padding(horizontal = 12.dp, vertical = 7.dp),
    ) {
        SfLabel(text, icon, 13f, Theme.muted, weight = W.medium, align = Alignment.CenterVertically)
    }
}

/** `Text(until, style: .timer)`: the time left, counting down each second, "4:12". */
@Composable
fun Countdown(until: Instant, content: @Composable (String) -> Unit) {
    var now by remember { mutableStateOf(Instant.now()) }
    LaunchedEffect(until) {
        while (true) {
            now = Instant.now()
            delay(1000 - (System.currentTimeMillis() % 1000))
        }
    }
    val left = maxOf(0L, Duration.between(now, until).seconds)
    val hours = left / 3600
    val minutes = (left % 3600) / 60
    val seconds = left % 60
    content(if (hours > 0) "%d:%02d:%02d".format(hours, minutes, seconds) else "%d:%02d".format(minutes, seconds))
}

/** Its children side by side in equal widths when every one fits at its own width; otherwise one under the other. */
@Composable
fun RowOrColumn(spacing: Int, content: @Composable () -> Unit) {
    Layout(content) { measurables, constraints ->
        val gap = spacing.dp.roundToPx()
        val width = constraints.maxWidth
        val ideal = measurables.sumOf { it.maxIntrinsicWidth(Constraints.Infinity) } + gap * (measurables.size - 1)
        if (ideal <= width) {
            val each = (width - gap * (measurables.size - 1)) / measurables.size
            val height = measurables.maxOf { it.minIntrinsicHeight(each) }
            val placeables = measurables.map { it.measure(Constraints.fixed(each, height)) }
            layout(width, height) {
                var x = 0
                placeables.forEach { it.place(x, 0); x += each + gap }
            }
        } else {
            val placeables = measurables.map { it.measure(Constraints(minWidth = width, maxWidth = width)) }
            val height = placeables.sumOf { it.height } + gap * (placeables.size - 1)
            layout(width, height) {
                var y = 0
                placeables.forEach { it.place(0, y); y += it.height + gap }
            }
        }
    }
}
