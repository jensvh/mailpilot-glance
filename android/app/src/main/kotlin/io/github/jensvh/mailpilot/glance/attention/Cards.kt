package io.github.jensvh.mailpilot.glance.attention

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.jensvh.mailpilot.glance.link.Attention
import io.github.jensvh.mailpilot.glance.link.AttentionCard
import io.github.jensvh.mailpilot.glance.support.Main

/** The cards as MailPilot last sent them, which one is on show, and what you said that waits for Send. Draws nothing
 *  and sends nothing itself. Main thread only. */
class Cards {
    /** MailPilot's whole list, as it came. */
    var attention by mutableStateOf<Attention?>(null)
        private set
    /** The id of the card on show; the first card when that one is gone. */
    var showingId by mutableStateOf<String?>(null)
        private set
    /** Your own words for the card on show, waiting for Send. */
    var heard by mutableStateOf<String?>(null)
        private set
    /** What came of the last answer, for a moment: "Allowed once". */
    var note by mutableStateOf<Note?>(null)
        private set

    data class Note(val text: String, val ok: Boolean)

    /** Card versions already announced: a card is new when its version wasn't seen, so a question that went on hold
     *  (a new version of the same card) is announced again. */
    private var announced: Set<String> = emptySet()

    val cards: List<AttentionCard> get() = attention?.cards ?: emptyList()

    val card: AttentionCard? get() = cards.firstOrNull { it.id == showingId } ?: cards.firstOrNull()

    /** "+2": how many more wait behind the one on show. */
    val more: Int get() = maxOf(0, cards.size - 1)

    /** Takes MailPilot's new list. Returns the cards that are new since the last one (to announce), in order. */
    fun take(next: Attention): List<AttentionCard> {
        attention = next
        showingId?.let { id -> if (next.cards.none { it.id == id }) showingId = null }
        // A card that changed under your words (answered at the desk, gone on hold) doesn't keep them.
        if (heard != null) {
            val id = showingId ?: next.cards.firstOrNull()?.id
            if (id != null && next.cards.firstOrNull { it.id == id }?.takesWords != true) heard = null
        }
        val fresh = next.cards.filter { it.version !in announced }
        // Kept small: only what is still on the list matters.
        announced = next.cards.map { it.version }.toSet()
        // A new card that is more urgent than the one on show takes its place, unless you're answering that one.
        val first = next.cards.firstOrNull()
        if (first != null && fresh.any { it.id == first.id } && heard == null) showingId = first.id
        return fresh
    }

    /** The most urgent card: what a tapped notification was about. */
    fun showFirst() {
        if (showingId == null || heard != null) return
        showingId = null
    }

    /** The next card, round the list. */
    fun showNext() {
        val current = card ?: return
        if (cards.size <= 1) return
        val at = cards.indexOfFirst { it.id == current.id }
        if (at < 0) return
        showingId = cards[(at + 1) % cards.size].id
        heard = null
    }

    fun hear(words: String) { heard = words }

    fun dropHeard() { heard = null }

    fun done(text: String, ok: Boolean) {
        note = Note(text, ok)
        Main.after(4.0) { if (note?.text == text) note = null }
    }

    fun clear() {
        attention = null
        showingId = null
        heard = null
        note = null
        announced = emptySet()
    }
}
