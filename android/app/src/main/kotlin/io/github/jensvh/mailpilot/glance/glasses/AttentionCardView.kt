package io.github.jensvh.mailpilot.glance.glasses

import com.meta.wearable.dat.display.views.ActionRole
import com.meta.wearable.dat.display.views.Alignment
import com.meta.wearable.dat.display.views.ButtonGroupAlignment
import com.meta.wearable.dat.display.views.ButtonStyle
import com.meta.wearable.dat.display.views.Direction
import com.meta.wearable.dat.display.views.FlexBoxScope
import com.meta.wearable.dat.display.views.IconName
import com.meta.wearable.dat.display.views.IconStyle
import com.meta.wearable.dat.display.views.TextColor
import com.meta.wearable.dat.display.views.TextStyle
import io.github.jensvh.mailpilot.glance.link.AttentionCard
import io.github.jensvh.mailpilot.glance.link.AttentionOption
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** What a pinch on the lens sends back to the app. */
object LensTap {
    const val OPTION_PREFIX = "option:"
    const val SEND = "send"
    const val AGAIN = "again"
    const val CANCEL = "cancel"

    fun option(key: String) = OPTION_PREFIX + key
}

/**
 * The card on the lens. The lens is 600×600 and read with one eye, so a card is: what kind of wait it is (and when it
 * goes on hold), one headline, one line, and at most three buttons with the recommended one first and in focus.
 * MailPilot clamps the words; this only draws.
 *
 * The toolkit has two text colours and no accent colour, so the kind is carried by its icon, and a desk-only card by
 * a warning sign.
 */
object AttentionCardView {
    fun card(card: AttentionCard, more: Int, onTap: (String) -> Unit): LensView = {
        flexBox(direction = Direction.COLUMN, gap = 14, alignment = Alignment.START, crossAlignment = Alignment.START) {
            headLine(card, more)
            text(card.headline, style = TextStyle.HEADING, color = TextColor.PRIMARY)
            text(card.line, style = TextStyle.BODY, color = TextColor.SECONDARY)
            if (card.deskOnly) {
                text("Only the desk can say yes to this.", style = TextStyle.META, color = TextColor.SECONDARY)
            } else if (card.takesWords) {
                text("Or say your own answer.", style = TextStyle.META, color = TextColor.SECONDARY)
            }
            buttons(card.options.take(3), onTap)
        }
    }

    /** Your own words, before they go: Send, Again, or Cancel. */
    fun heard(words: String, card: AttentionCard, onTap: (String) -> Unit): LensView = {
        flexBox(direction = Direction.COLUMN, gap = 14, alignment = Alignment.START, crossAlignment = Alignment.START) {
            flexBox(direction = Direction.ROW, gap = 10, alignment = Alignment.START, crossAlignment = Alignment.CENTER) {
                icon(IconName.SPEECH_BUBBLE, style = IconStyle.OUTLINE)
                text("Heard · ${card.headline}", style = TextStyle.META, color = TextColor.SECONDARY)
            }
            text("“$words”", style = TextStyle.HEADING, color = TextColor.PRIMARY)
            buttonGroup(alignment = ButtonGroupAlignment.START) {
                button("Send", style = ButtonStyle.PRIMARY, iconName = IconName.CHECKMARK, onClick = { onTap(LensTap.SEND) }, actionRole = ActionRole.PRIMARY)
                button("Again", style = ButtonStyle.SECONDARY, iconName = IconName.SPEECH_BUBBLE, onClick = { onTap(LensTap.AGAIN) })
                button("Cancel", style = ButtonStyle.OUTLINE, iconName = IconName.X, onClick = { onTap(LensTap.CANCEL) })
            }
        }
    }

    /** What came of an answer, for a moment. */
    fun note(text: String, ok: Boolean): LensView = {
        flexBox(direction = Direction.ROW, gap = 12, alignment = Alignment.START, crossAlignment = Alignment.CENTER) {
            icon(if (ok) IconName.CHECKMARK_CIRCLE else IconName.EXCLAMATION_CIRCLE, style = IconStyle.OUTLINE)
            text(text, style = TextStyle.HEADING, color = TextColor.PRIMARY)
        }
    }

    // Pieces

    /** "🔒 Permission · on hold at 14:32 · +2". */
    private fun FlexBoxScope.headLine(card: AttentionCard, more: Int) {
        val meta = mutableListOf(label(card))
        card.until?.let { meta += "on hold at ${CLOCK.format(it.atZone(ZoneId.systemDefault()))}" }
        if (more > 0) meta += "+$more"
        val words = meta.joinToString(" · ")
        flexBox(direction = Direction.ROW, gap = 10, alignment = Alignment.START, crossAlignment = Alignment.CENTER) {
            icon(if (card.deskOnly) IconName.EXCLAMATION_TRIANGLE else icon(card.kind), style = IconStyle.OUTLINE)
            text(words, style = TextStyle.META, color = TextColor.SECONDARY)
        }
    }

    private fun FlexBoxScope.buttons(options: List<AttentionOption>, onTap: (String) -> Unit) {
        buttonGroup(alignment = ButtonGroupAlignment.START) {
            for ((index, option) in options.withIndex()) {
                val id = LensTap.option(option.key)
                if (index == 0) {
                    button(option.label, style = ButtonStyle.PRIMARY, onClick = { onTap(id) }, actionRole = ActionRole.PRIMARY)
                } else {
                    button(option.label, style = ButtonStyle.SECONDARY, onClick = { onTap(id) })
                }
            }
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

    fun icon(kind: String): IconName = when (kind) {
        "permission" -> IconName.PADLOCK_CLOSED
        "question" -> IconName.SPEECH_BUBBLE
        "outline" -> IconName.THREE_HORIZONTAL_LINES
        "restart" -> IconName.CLOCK
        "signedOut" -> IconName.EXCLAMATION_TRIANGLE
        else -> IconName.MAGIC_WAND
    }

    private val CLOCK: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
}
