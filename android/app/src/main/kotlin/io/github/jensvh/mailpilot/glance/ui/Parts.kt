package io.github.jensvh.mailpilot.glance.ui

import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

// The small pieces every screen is built from. Each one shows a state as a shape, an icon or a colour first, and
// takes plain values, so it draws the same in the app and on the build machine.

/** A tap without a ripple: SwiftUI's plain button style. */
fun Modifier.tap(enabled: Boolean = true, action: () -> Unit): Modifier =
    clickable(interactionSource = null, indication = null, enabled = enabled, onClick = action)

/** SwiftUI's `Label`: an icon, then its words. */
@Composable
fun SfLabel(
    text: String,
    icon: String,
    size: Float,
    color: Color,
    modifier: Modifier = Modifier,
    weight: FontWeight = W.regular,
    iconColor: Color = color,
    lines: Int = Int.MAX_VALUE,
    align: Alignment.Vertical = Alignment.Top,
) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = align) {
        Box(Modifier.height((size * 1.2f).dp), contentAlignment = Alignment.Center) { SfIcon(icon, size, iconColor) }
        T(text, size, color, weight = weight, lines = lines)
    }
}

/** iOS's spinner, as Android's: small, in the colour it is tinted. */
@Composable
fun Spinner(color: Color, size: Dp = 20.dp) {
    CircularProgressIndicator(modifier = Modifier.size(size), color = color, strokeWidth = 2.dp, trackColor = Color.Transparent)
}

/**
 * A thing's identity: a rounded square in its hue, holding its emoji or its first letters. With a ring in the colour
 * of what it is at; a piece of the ring travels round it while it works.
 */
@Composable
fun Orb(emoji: String?, name: String?, hue: Int, ring: Color?, live: Boolean = false, size: Float = 40f) {
    val corner = size * 0.3f
    val around = run {
        // About how long the ring is: a square's four sides, less what its round corners cut off.
        val side = size + 7
        val c = corner + 3
        4 * side - (8 - 2 * PI.toFloat()) * c
    }
    val phase = if (ring != null && live) {
        val transition = rememberInfiniteTransition(label = "ring")
        transition.animateFloat(
            initialValue = 0f, targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(2200, easing = LinearEasing), RepeatMode.Restart),
            label = "phase",
        ).value
    } else 0f

    Box(
        Modifier
            .size(size.dp)
            .clearAndSetSemantics {}
            .drawWithContent {
                drawContent()
                if (ring == null) return@drawWithContent
                val out = 3.5.dp.toPx()
                val width = 2.dp.toPx()
                val r = (corner + 3).dp.toPx()
                val rect = RoundRect(-out, -out, this.size.width + out, this.size.height + out, CornerRadius(r))
                val path = Path().apply { addRoundRect(rect) }
                if (live) {
                    drawPath(path, ring.copy(alpha = ring.alpha * 0.25f), style = Stroke(width))
                    val total = around.dp.toPx()
                    drawPath(
                        path, ring,
                        style = Stroke(
                            width, cap = StrokeCap.Round,
                            // SwiftUI's phase runs 0 → −around: the dash travels forward along the path.
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(total * 0.28f, total * 0.72f), total * (1 - phase)),
                        ),
                    )
                } else {
                    drawPath(path, ring, style = Stroke(width))
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(size.dp).background(Theme.fill(hue), RoundedCornerShape(corner.dp)))
        if (!emoji.isNullOrEmpty() && emoji != "📁") {
            T(emoji, size * 0.46f, Theme.text, lines = 1)
        } else {
            T(initials(name), size * 0.34f, Theme.tint(hue), weight = W.semibold, design = Design.Rounded, lines = 1)
        }
    }
}

private fun initials(name: String?): String {
    val words = (name ?: "").split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }
    if (words.size >= 2) return (words[0].take(1) + words[1].take(1)).uppercase()
    return (words.firstOrNull() ?: "·").take(2).uppercase()
}

/** A small status: an icon and a word or two, in the colour of what it says. */
@Composable
fun Pill(text: String, icon: String?, color: Color, filled: Boolean = false) {
    val fg = if (filled) Theme.bg else color
    Row(
        Modifier
            .background(if (filled) color else color.copy(alpha = 0.16f), CircleShape)
            .padding(horizontal = 9.dp, vertical = 5.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) SfIcon(icon, 11f, fg)
        T(text, 12f, fg, weight = W.semibold, lines = 1)
    }
}

/** One of the counts at the top: an icon and a number in its lane's colour. A tap shows only that lane. */
@Composable
fun RowScope.CountChip(look: LaneLook, count: Int, selected: Boolean, action: () -> Unit) {
    val fg = if (count > 0) look.color else Theme.faint
    val shape = RoundedCornerShape(Theme.radiusSmall)
    Row(
        Modifier
            .weight(1f)
            .background(if (count > 0) look.color.copy(alpha = if (selected) 0.30f else 0.13f) else Theme.panel, shape)
            .then(if (selected) Modifier.border(1.5.dp, look.color, shape) else Modifier)
            .tap(action = action)
            .semantics(mergeDescendants = true) {}
            .clearAndSetSemantics { contentDescription = "${look.name}: $count"; role = Role.Button; this.selected = selected }
            .padding(vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SfIcon(look.icon, 13f, fg)
        T("$count", 16f, fg, weight = W.semibold, design = Design.Rounded, digits = true, lines = 1)
    }
}

/** Progress as dots: how many of them are behind it. */
@Composable
fun StepDots(total: Int, done: Int, color: Color) {
    Row(Modifier.clearAndSetSemantics {}, horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        repeat(total) { index ->
            Box(Modifier.size(6.dp).background(if (index < done) color else Theme.line, CircleShape))
        }
    }
}

/** A code run's way from code to main: six steps joined by a line, with where it is now. "accept" is the test on dev. */
@Composable
fun Track(stage: String, modifier: Modifier = Modifier) {
    val steps = listOf("code", "test", "PR", "dev", "accept", "main")
    val at = StageLook.step(stage)
    val color = StageLook.of(stage).color

    fun reached(index: Int): Boolean {
        at ?: return false
        return index <= at.done - 1 || (index == at.done && at.active)
    }

    fun isNow(index: Int): Boolean {
        at ?: return false
        return if (at.active) index == at.done else index == at.done - 1 && at.done == steps.size
    }

    Column(
        modifier.clearAndSetSemantics { contentDescription = StageLook.of(stage).label },
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            steps.indices.forEach { index ->
                if (index > 0) {
                    Box(Modifier.weight(1f).height(2.dp).background(if (reached(index)) Theme.lime.copy(alpha = 0.7f) else Theme.line))
                }
                when {
                    at != null && index < at.done -> Box(Modifier.size(10.dp).background(Theme.lime, CircleShape))
                    at != null && at.active && index == at.done -> Box(
                        Modifier
                            .size(12.dp)
                            .drawWithContent {
                                drawContent()
                                // The ring round the step it is at: 4 wide, centred 1 outside the dot.
                                drawCircle(color.copy(alpha = 0.3f), radius = size.minDimension / 2 + 1.dp.toPx(), style = Stroke(4.dp.toPx()))
                            }
                            .background(color, CircleShape),
                    )
                    else -> Box(Modifier.size(10.dp).background(Theme.line, CircleShape))
                }
            }
        }
        Row(Modifier.fillMaxWidth()) {
            steps.forEachIndexed { index, step ->
                T(
                    step, 11f, if (isNow(index)) color else Theme.faint,
                    modifier = Modifier.weight(1f),
                    weight = if (isNow(index)) W.semibold else W.regular,
                    lines = 1,
                    align = when (index) {
                        0 -> TextAlign.Start
                        steps.size - 1 -> TextAlign.End
                        else -> TextAlign.Center
                    },
                )
            }
        }
    }
}

/** The thinking level as five rising bars. With an action it is the picker; without, it only shows the level. */
@Composable
fun EffortBars(level: Int?, color: Color = Theme.cyan, height: Float = 16f, modifier: Modifier = Modifier, pick: ((Int) -> Unit)? = null) {
    Row(
        modifier.height(height.dp),
        horizontalArrangement = Arrangement.spacedBy(if (pick == null) 3.dp else 8.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        repeat(5) { index ->
            val on = level?.let { index <= it } ?: false
            val bar = Modifier
                .height((height * (0.4f + 0.15f * index)).dp)
                .background(if (on) color else Theme.line, RoundedCornerShape(if (pick == null) 1.5.dp else 4.dp))
            if (pick != null) {
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .tap { pick(index) }
                        .clearAndSetSemantics { contentDescription = EFFORT_NAMES[index]; role = Role.Button; selected = level == index },
                    contentAlignment = Alignment.BottomCenter,
                ) { Box(bar.fillMaxWidth()) }
            } else {
                Box(bar.width(4.dp))
            }
        }
    }
}

val EFFORT_NAMES = listOf("Low", "Medium", "High", "Extra high", "Max")
val EFFORT_KEYS = listOf("low", "medium", "high", "xhigh", "max")

/** A choice among a few: a word, maybe an icon, in a hue when it has one. The chosen one is outlined. */
@Composable
fun ChoiceChip(
    text: String,
    icon: String? = null,
    emoji: String? = null,
    color: Color = Theme.accent,
    selected: Boolean,
    action: () -> Unit,
) {
    val fg = if (selected) color else Theme.muted
    Row(
        Modifier
            .background(if (selected) color.copy(alpha = 0.18f) else Theme.panel, CircleShape)
            .then(if (selected) Modifier.border(1.5.dp, color, CircleShape) else Modifier)
            .tap(action = action)
            .semantics { this.selected = selected; role = Role.Button }
            .padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (!emoji.isNullOrEmpty()) T(emoji, 13f, Theme.text, lines = 1)
        if (icon != null) SfIcon(icon, 12f, fg)
        T(text, 14f, fg, weight = W.medium, lines = 1)
    }
}

/** A round button that is only an icon: the quick action on a row. */
@Composable
fun IconButton(
    icon: String,
    color: Color,
    label: String,
    filled: Boolean = false,
    /** Shown, but switched off in MailPilot. */
    locked: Boolean = false,
    size: Float = 38f,
    modifier: Modifier = Modifier,
    action: () -> Unit,
) {
    Box(
        modifier
            .size(size.dp)
            .background(if (locked) Theme.panel else if (filled) color else color.copy(alpha = 0.16f), CircleShape)
            .tap(action = action)
            .clearAndSetSemantics {
                contentDescription = if (locked) "$label, switched off in MailPilot" else label
                role = Role.Button
                onClick { action(); true }
            },
        contentAlignment = Alignment.Center,
    ) {
        SfIcon(if (locked) "lock.fill" else icon, size * 0.42f, if (locked) Theme.faint else if (filled) Theme.bg else color)
    }
}

/** A fact as a tile: a number or a mark, with one word under it. */
@Composable
fun RowScope.FactTile(label: String, value: @Composable () -> Unit) {
    Column(
        Modifier
            .weight(1f)
            .fillMaxHeight()
            .background(Theme.panel, RoundedCornerShape(Theme.radiusSmall))
            .padding(vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically),
    ) {
        value()
        T(label, 11f, Theme.muted, lines = 1)
    }
}

/** The value of a fact tile: a number in the rounded face. */
@Composable
fun FactValue(text: AnnotatedString, color: Color = Theme.text) {
    T(text, 16f, color, weight = W.semibold, design = Design.Rounded, digits = true, lines = 1)
}

/** A slide instead of a tap, for what can't be taken back: the knob has to travel to the end. */
@Composable
fun SlideToConfirm(label: String, icon: String, color: Color, action: () -> Unit) {
    val knob = 50.dp
    val inset = 4.dp
    val density = LocalDensity.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val offset = remember { Animatable(0f) }
    var done by remember { mutableStateOf(false) }

    fun finish() {
        done = true
        view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
        action()
    }

    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .height(knob + inset * 2)
            .clearAndSetSemantics {
                contentDescription = label
                role = Role.Button
                onClick { if (!done) finish(); true }
            },
    ) {
        val travel = with(density) { max(0f, (maxWidth - knob - inset * 2).toPx()) }
        val px = with(density) { offset.value.toDp() }
        Box(Modifier.matchParentSize().background(color.copy(alpha = 0.16f), CircleShape))
        Box(Modifier.width(px + knob + inset * 2).fillMaxHeight().background(color.copy(alpha = 0.22f), CircleShape))
        Row(
            Modifier
                .matchParentSize()
                .padding(start = knob)
                .alpha(if (travel > 0) 1 - offset.value / travel else 1f),
            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            T(label, 15f, color, weight = W.semibold, lines = 1)
            SfIcon("chevron.right.2", 12f, color.copy(alpha = 0.6f))
        }
        Box(
            Modifier
                .align(Alignment.CenterStart)
                .offset { IntOffset((inset.toPx() + offset.value).roundToInt(), 0) }
                .size(knob)
                .background(color, CircleShape)
                .pointerInput(travel) {
                    var dragged = 0f
                    detectHorizontalDragGestures(
                        onDragStart = { dragged = 0f },
                        onDragEnd = {
                            if (done) return@detectHorizontalDragGestures
                            if (travel > 0 && offset.value >= travel * 0.9f) {
                                scope.launch { offset.snapTo(travel) }
                                finish()
                            } else {
                                // response 0.3 s, damping 0.8: stiffness (2π / 0.3)².
                                scope.launch { offset.animateTo(0f, spring(dampingRatio = 0.8f, stiffness = 438.6f)) }
                            }
                        },
                        onDragCancel = { if (!done) scope.launch { offset.animateTo(0f, spring(0.8f, 438.6f)) } },
                    ) { change, amount ->
                        if (done) return@detectHorizontalDragGestures
                        change.consume()
                        dragged += amount
                        scope.launch { offset.snapTo(min(max(0f, dragged), travel)) }
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            SfIcon(if (done) "checkmark" else icon, 20f, Theme.bg)
        }
    }
}

/** What just happened, for a moment, at the bottom of the screen. */
@Composable
fun ToastView(text: String, ok: Boolean, modifier: Modifier = Modifier) {
    Row(
        modifier
            .padding(horizontal = 20.dp)
            .softShadow(Color.Black.copy(alpha = 0.4f), radius = 16.dp, y = 6.dp, corner = 100.dp)
            .background(Theme.toastBg, CircleShape)
            .border(1.dp, Theme.line, CircleShape)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SfIcon(if (ok) "checkmark.circle.fill" else "exclamationmark.circle.fill", 17f, if (ok) Theme.lime else Theme.amber)
        T(text, 14f, Theme.text, weight = W.medium, lines = 3)
    }
}

/** The drawing for quiet moments: a small planet with its satellites on their orbits. No words in it. */
@Composable
fun OrbitArt(size: Float = 150f, color: Color = Theme.violet) {
    Canvas(Modifier.size(size.dp).clearAndSetSemantics {}) {
        val s = size.dp.toPx()
        val c = center
        drawCircle(
            Brush.radialGradient(
                0f to color.copy(alpha = 0.22f),
                (2.dp.toPx() / (s * 0.5f)) to color.copy(alpha = 0.22f),
                1f to Color.Transparent,
                center = c, radius = s * 0.5f,
            ),
            radius = s * 0.5f,
        )
        val one = 1.dp.toPx()
        rotate(-18f, c) {
            val w = s * 0.92f
            val h = s * 0.36f
            drawOval(Theme.line, topLeft = Offset(c.x - w / 2, c.y - h / 2), size = Size(w, h), style = Stroke(one))
        }
        rotate(24f, c) {
            val w = s * 0.66f
            val h = s * 0.62f
            drawOval(Theme.line, topLeft = Offset(c.x - w / 2, c.y - h / 2), size = Size(w, h), style = Stroke(one))
        }
        val planet = s * 0.13f
        drawCircle(
            Brush.linearGradient(listOf(Theme.violet, Theme.cyan), start = Offset(c.x - planet, c.y - planet), end = Offset(c.x + planet, c.y + planet)),
            radius = planet, center = c,
        )
        drawCircle(Theme.amber, radius = 4.5.dp.toPx(), center = Offset(c.x + s * 0.40f, c.y - s * 0.10f))
        drawCircle(Theme.lime, radius = 3.5.dp.toPx(), center = Offset(c.x - s * 0.24f, c.y + s * 0.22f))
        drawCircle(Theme.cyan, radius = 3.dp.toPx(), center = Offset(c.x - s * 0.36f, c.y - s * 0.18f))
    }
}

/** A section's name over its rows: small, in its lane's colour, with its count. */
@Composable
fun LaneHeader(look: LaneLook, count: Int? = null, trailing: String? = null, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().padding(top = 14.dp, bottom = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SfIcon(look.icon, 11f, look.color)
        T(look.name, 12f, look.color, weight = W.semibold, lines = 1)
        if (count != null) T("$count", 12f, look.color.copy(alpha = 0.6f), weight = W.semibold, lines = 1)
        Spacer(Modifier.weight(1f))
        if (trailing != null) T(trailing, 12f, Theme.faint, lines = 1)
    }
}

/** A row's own surface: the quiet panel everything in a list sits on. */
fun Modifier.rowSurface(): Modifier =
    background(Theme.panel, RoundedCornerShape(Theme.radius)).padding(horizontal = 12.dp, vertical = 11.dp)
