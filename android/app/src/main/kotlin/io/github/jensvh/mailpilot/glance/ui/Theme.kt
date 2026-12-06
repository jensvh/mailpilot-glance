package io.github.jensvh.mailpilot.glance.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.jensvh.mailpilot.glance.R
import io.github.jensvh.mailpilot.glance.link.AttentionCard
import io.github.jensvh.mailpilot.glance.link.BoardRepo
import io.github.jensvh.mailpilot.glance.link.BoardRun
import java.time.Instant
import java.util.Locale

/**
 * The app's look in one place: dark and calm, with colour only where it means something. The same meanings as
 * MailPilot at the desk: lime is done or live, amber waits on you, cyan works, violet is the agents' own, red failed.
 * A project keeps its own hue on its square.
 */
object Theme {
    // Surfaces
    val bg = Color(0.043f, 0.047f, 0.063f) // #0B0C10
    val panel = Color.White.copy(alpha = 0.055f) // #FFFFFF0E
    val panelStrong = Color.White.copy(alpha = 0.09f)
    val line = Color.White.copy(alpha = 0.09f)

    // Text
    val text = Color(0.925f, 0.925f, 0.94f) // #ECECF0
    val muted = Color(0.62f, 0.63f, 0.69f) // #9EA1B0
    val faint = Color(0.42f, 0.43f, 0.49f) // #6B6E7D

    // Meanings
    val amber = Color(0.96f, 0.75f, 0.36f) // #F5BF5C
    val cyan = Color(0.37f, 0.80f, 0.95f) // #5ECCF2
    val violet = Color(0.66f, 0.60f, 0.98f) // #A899FA
    val lime = Color(0.62f, 0.89f, 0.45f) // #9EE373
    val red = Color(0.96f, 0.47f, 0.48f) // #F5787A
    val pink = Color(0.96f, 0.52f, 0.75f) // #F585BF
    val accent = violet

    /** The toast's own ground. */
    val toastBg = Color(0.11f, 0.115f, 0.14f)

    /** An iOS text field's placeholder: the system's tertiary label in the dark. */
    val placeholder = Color(0x4DEBEBF5)

    // Shape
    val radius: Dp = 14.dp
    val radiusSmall: Dp = 10.dp
    val pad: Dp = 16.dp

    /** A colour from hue, saturation and lightness, as the desk's style sheet writes them. */
    fun hsl(hue: Double, saturation: Double, lightness: Double, alpha: Double = 1.0): Color {
        val s = saturation / 100
        val l = lightness / 100
        val v = l + s * minOf(l, 1 - l)
        val sv = if (v == 0.0) 0.0 else 2 * (1 - l / v)
        var h = hue % 360
        if (h < 0) h += 360
        return Color.hsv(h.toFloat(), sv.toFloat().coerceIn(0f, 1f), v.toFloat().coerceIn(0f, 1f), alpha.toFloat())
    }

    /** The colour of something in a hue: a project's letters, a chip's words. */
    fun tint(hue: Int): Color = hsl(hue.toDouble(), 72.0, 78.0)

    /** The quiet fill behind it. */
    fun fill(hue: Int): Color = hsl(hue.toDouble(), 52.0, 52.0, 0.24)
}

// MARK: Type

/** SF's three designs: the system's own face, the rounded one (Nunito here) and the monospaced one. */
enum class Design { Default, Rounded, Mono }

@OptIn(ExperimentalTextApi::class)
private fun nunito(weight: Int) = Font(
    R.font.nunito,
    weight = FontWeight(weight),
    variationSettings = FontVariation.Settings(FontVariation.weight(weight)),
)

val RoundedFamily = FontFamily(nunito(400), nunito(500), nunito(600), nunito(700), nunito(800))

object W {
    val regular = FontWeight.Normal
    val medium = FontWeight.Medium
    val semibold = FontWeight.SemiBold
    val bold = FontWeight.Bold
}

/** `.font(.system(size:weight:design:))` as a text style: points become sp, the line as tight as SF's. */
fun sfStyle(
    size: Float,
    weight: FontWeight = W.regular,
    design: Design = Design.Default,
    color: Color = Color.Unspecified,
    digits: Boolean = false,
): TextStyle = TextStyle(
    color = color,
    fontSize = size.sp,
    fontWeight = weight,
    fontFamily = when (design) {
        Design.Default -> FontFamily.Default
        Design.Rounded -> RoundedFamily
        Design.Mono -> FontFamily.Monospace
    },
    lineHeight = (size * 1.2f).sp,
    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
    fontFeatureSettings = if (digits) "tnum" else null,
)

/** A text as SwiftUI writes one: a size in points, a weight, a design, a colour. */
@Composable
fun T(
    text: String,
    size: Float,
    color: Color,
    modifier: Modifier = Modifier,
    weight: FontWeight = W.regular,
    design: Design = Design.Default,
    lines: Int = Int.MAX_VALUE,
    align: TextAlign? = null,
    digits: Boolean = false,
    overflow: TextOverflow = TextOverflow.Ellipsis,
) {
    Text(
        text = text,
        modifier = modifier,
        style = sfStyle(size, weight, design, color, digits),
        maxLines = lines,
        softWrap = lines != 1,
        overflow = overflow,
        textAlign = align ?: TextAlign.Unspecified,
    )
}

@Composable
fun T(
    text: AnnotatedString,
    size: Float,
    color: Color,
    modifier: Modifier = Modifier,
    weight: FontWeight = W.regular,
    design: Design = Design.Default,
    lines: Int = Int.MAX_VALUE,
    digits: Boolean = false,
) {
    Text(
        text = text,
        modifier = modifier,
        style = sfStyle(size, weight, design, color, digits),
        maxLines = lines,
        softWrap = lines != 1,
        overflow = TextOverflow.Ellipsis,
    )
}

/** The time the screens read for their "6m"s: moved on every half minute by the board. */
val LocalNow = compositionLocalOf<Instant> { Instant.now() }

// MARK: Small modifiers

/** SwiftUI's `.shadow(color:radius:y:)` under a rounded shape: a soft, blurred shadow, not an elevation. */
fun Modifier.softShadow(color: Color, radius: Dp, y: Dp, corner: Dp): Modifier = drawBehind {
    drawIntoCanvas { canvas ->
        val paint = Paint()
        val frame = paint.asFrameworkPaint()
        frame.color = android.graphics.Color.TRANSPARENT
        frame.isAntiAlias = true
        frame.setShadowLayer(radius.toPx(), 0f, y.toPx(), color.toArgb())
        // The shadow alone: the shape itself is drawn in the ground's colour by the caller.
        frame.color = color.copy(alpha = 0.01f).toArgb()
        val r = corner.toPx()
        canvas.drawRoundRect(0f, 0f, size.width, size.height, r, r, paint)
    }
}

/** A negative padding at the bottom: `.padding(.bottom, -8)`. */
fun Modifier.pullUp(by: Dp): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints)
    val cut = by.roundToPx()
    layout(placeable.width, maxOf(0, placeable.height - cut)) { placeable.place(0, 0) }
}

/** A stroke round a rounded rectangle, centred on its edge as SwiftUI's `.stroke` draws it. */
fun Modifier.roundStroke(color: Color, width: Dp, corner: Dp): Modifier = drawBehind {
    val w = width.toPx()
    drawRoundRect(
        color = color,
        topLeft = Offset(w / 2, w / 2),
        size = Size(size.width - w, size.height - w),
        cornerRadius = CornerRadius(corner.toPx() - w / 2),
        style = androidx.compose.ui.graphics.drawscope.Stroke(w),
    )
}

/** Nothing: a box that only takes up room. */
@Composable
fun Gap(modifier: Modifier) = Box(modifier)

// MARK: Looks

/** How a lane shows: its name, its icon and its colour. */
data class LaneLook(val key: String, val name: String, val icon: String, val color: Color) {
    companion object {
        val you = LaneLook("you", "Needs you", "bell.badge.fill", Theme.amber)
        val working = LaneLook("working", "Working", "bolt.fill", Theme.cyan)
        val review = LaneLook("review", "Review", "arrow.triangle.pull", Theme.violet)
        val accept = LaneLook("accept", "Test on dev", "testtube.2", Theme.amber)
        val dev = LaneLook("dev", "Ready", "checkmark.seal.fill", Theme.lime)
        val recent = LaneLook("recent", "Recent", "clock", Theme.muted)

        /** The five that count: a chip each at the top. */
        val chips = listOf(you, working, review, accept, dev)

        fun of(lane: String): LaneLook = when (lane) {
            "you" -> you
            "working" -> working
            "review" -> review
            "accept" -> accept
            "dev" -> dev
            else -> recent
        }
    }
}

/** How a stage shows: a word or two, an icon, a colour. A stage this build doesn't know still shows, as its own word. */
data class StageLook(val label: String, val icon: String, val color: Color) {
    /** Where a code run is on its way from code to main: how many of the six steps are behind it, and whether the
     *  next one is under way. */
    data class Step(val done: Int, val active: Boolean)

    companion object {
        fun of(stage: String): StageLook = when (stage) {
            "queued" -> StageLook("Queued", "clock", Theme.muted)
            "preparing" -> StageLook("Preparing", "arrow.down.circle", Theme.cyan)
            "coding" -> StageLook("Coding", "chevron.left.forwardslash.chevron.right", Theme.cyan)
            "testing" -> StageLook("Testing", "checklist", Theme.cyan)
            "publishing" -> StageLook("Opening PR", "arrow.up.circle", Theme.cyan)
            "resuming" -> StageLook("Resuming", "play.circle", Theme.cyan)
            "asks" -> StageLook("Asks permission", "lock.fill", Theme.amber)
            "questions" -> StageLook("Has questions", "text.bubble.fill", Theme.amber)
            "outline" -> StageLook("Outline ready", "list.bullet", Theme.amber)
            "hold" -> StageLook("On hold", "pause.circle.fill", Theme.amber)
            "branch" -> StageLook("Branch ready", "arrow.triangle.branch", Theme.violet)
            "result" -> StageLook("Result ready", "doc.text.fill", Theme.violet)
            "pr" -> StageLook("PR open", "arrow.triangle.pull", Theme.violet)
            "draft" -> StageLook("Draft PR", "pencil.circle", Theme.violet)
            "conflicts" -> StageLook("Conflicts", "exclamationmark.triangle.fill", Theme.amber)
            "accept" -> StageLook("Test on dev", "testtube.2", Theme.amber)
            "rejected" -> StageLook("Rejected", "xmark.circle.fill", Theme.red)
            "fixing" -> StageLook("Being fixed", "wrench.and.screwdriver.fill", Theme.violet)
            "ready" -> StageLook("Accepted", "checkmark.seal.fill", Theme.lime)
            "withdrawn" -> StageLook("Taken out", "arrow.uturn.backward.circle", Theme.muted)
            "dev" -> StageLook("In dev", "arrow.triangle.merge", Theme.lime)
            "merged" -> StageLook("Merged", "arrow.triangle.merge", Theme.lime)
            "live" -> StageLook("Live", "checkmark.seal.fill", Theme.lime)
            "done" -> StageLook("Done", "checkmark.circle.fill", Theme.lime)
            "nochange" -> StageLook("No change", "minus.circle", Theme.muted)
            "failed" -> StageLook("Failed", "xmark.octagon.fill", Theme.red)
            "stopped" -> StageLook("Stopped", "stop.circle", Theme.muted)
            "closed" -> StageLook("PR closed", "xmark.circle", Theme.muted)
            else -> StageLook(capitalized(stage), "circle.dotted", Theme.muted)
        }

        /** Null for what left the way (failed, stopped) and for a job. */
        fun step(stage: String): Step? = when (stage) {
            "queued", "preparing", "coding", "resuming", "asks", "questions", "outline", "hold" -> Step(0, true)
            "testing" -> Step(1, true)
            "publishing" -> Step(2, true)
            "branch" -> Step(2, false)
            "pr", "draft", "conflicts" -> Step(2, true)
            "dev", "accept", "fixing" -> Step(4, true)
            "rejected" -> Step(4, false)
            "ready" -> Step(5, true)
            "merged" -> Step(4, false)
            "live" -> Step(6, false)
            else -> null
        }

        /** The four steps while the agent works, for the dots on a row: 0 queued … 3 opening the pull request. */
        fun working(stage: String): Int = when (stage) {
            "preparing" -> 1
            "coding", "resuming" -> 2
            "testing" -> 3
            "publishing" -> 4
            else -> 0
        }
    }
}

/** A kind of change, as an icon. */
object KindLook {
    fun icon(kind: String): String = when (kind) {
        "bug", "fix" -> "ladybug.fill"
        "feature" -> "sparkles"
        "chore", "other", "dependencies" -> "wrench.and.screwdriver.fill"
        "job" -> "wand.and.stars"
        else -> "circle"
    }

    fun name(kind: String): String = when (kind) {
        "bug" -> "Bug"
        "feature" -> "Feature"
        "chore" -> "Chore"
        "job" -> "Job"
        else -> capitalized(kind)
    }

    fun color(kind: String): Color = when (kind) {
        "bug", "fix" -> Theme.red
        "feature" -> Theme.violet
        "chore", "other", "dependencies" -> Theme.amber
        else -> Theme.cyan
    }
}

/** How a card that waits shows: its kind as a word and an icon. */
object CardLook {
    fun icon(card: AttentionCard): String {
        if (card.deskOnly) return "desktopcomputer"
        return when (card.kind) {
            "permission" -> "lock.fill"
            "question" -> "text.bubble.fill"
            "outline" -> "list.bullet"
            "restart" -> "clock.arrow.circlepath"
            "signedOut" -> "key.fill"
            else -> "wand.and.stars"
        }
    }

    fun label(card: AttentionCard): String = when (card.kind) {
        "permission" -> "Permission"
        "question" -> {
            val step = card.step
            val steps = card.steps
            if (step != null && steps != null && steps > 1) "Question $step of $steps" else "Question"
        }
        "outline" -> "Outline"
        "restart" -> "Stuck"
        "signedOut" -> "Sign-in"
        else -> "The agent waits"
    }
}

/** Short words for when: "now", "4m", "3h", "2d". */
object Ago {
    fun short(since: Double?, now: Instant = Instant.now()): String? {
        since ?: return null
        val seconds = maxOf(0.0, now.toEpochMilli() / 1000.0 - since)
        if (seconds < 60) return "now"
        if (seconds < 3600) return "${(seconds / 60).toInt()}m"
        if (seconds < 86_400) return "${(seconds / 3600).toInt()}h"
        return "${(seconds / 86_400).toInt()}d"
    }
}

/** Swift's `.capitalized`: every word with a capital, the rest small. */
fun capitalized(text: String): String =
    text.split(" ").joinToString(" ") { word ->
        word.lowercase(Locale.ROOT).replaceFirstChar { it.titlecase(Locale.ROOT) }
    }

/** The repo's own name, without its owner. */
val BoardRun.repoName: String? get() = repo?.let { it.split("/").lastOrNull() ?: it }

/** Its pull request on GitHub. */
val BoardRun.pullRequestLink: String?
    get() {
        val repo = repo ?: return null
        val pr = pr ?: return null
        return "https://github.com/$repo/pull/$pr"
    }

/** 0 … 4: where the thinking level sits among the five. */
val BoardRun.effortLevel: Int
    get() = listOf("low", "medium", "high", "xhigh", "max").indexOf(effort).let { if (it < 0) 1 else it }

fun BoardRun.allows(act: String): Boolean = can.contains(act)

/** It would, but that is switched off in MailPilot. */
fun BoardRun.isOff(act: String): Boolean = off?.contains(act) ?: false

val BoardRepo.repoName: String get() = repo.split("/").lastOrNull() ?: repo
