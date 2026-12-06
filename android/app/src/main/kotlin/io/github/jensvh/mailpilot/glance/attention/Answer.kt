package io.github.jensvh.mailpilot.glance.attention

import io.github.jensvh.mailpilot.glance.link.AttentionCard

/**
 * What a heard sentence means for the card on show. Fixed rules only: an option is taken when the whole
 * sentence is one of its own words (MailPilot sends them with the card), never by a guess. Anything
 * else, on a card that takes words, is your own answer, shown back before it goes.
 */
sealed interface Answer {
    /** One of the card's options, by its key. */
    data class Option(val key: String) : Answer
    /** Off the glasses until the card changes. */
    data object Later : Answer
    /** Read the card out loud again. */
    data object Read : Answer
    /** The next card, when more than one waits. */
    data object Next : Answer
    /** Your own words for a card that takes them: shown back as "Heard: …" first. */
    data class Words(val text: String) : Answer
    /** While "Heard: …" is up: send it, say it again, or drop it. */
    data object Send : Answer
    data object Again : Answer
    data object Cancel : Answer
    /** Not understood: nothing happens. */
    data object Unknown : Answer

    companion object {
        val laterWords = setOf("later", "not now", "snooze", "straks", "niet nu", "later graag", "plus tard", "pas maintenant")
        val readWords = setOf("why", "read it", "read", "repeat", "say again", "what", "waarom", "lees", "lees voor", "herhaal", "wat", "pourquoi", "répète", "repete")
        val nextWords = setOf("next", "next one", "volgende", "suivant")
        val sendWords = setOf("send", "send it", "yes send", "yes", "ok", "okay", "verstuur", "verstuur het", "stuur", "ja", "envoie", "oui")
        val againWords = setOf("again", "no", "redo", "opnieuw", "nee", "nog eens", "encore", "non")
        val cancelWords = setOf("cancel", "stop", "never mind", "annuleer", "laat maar", "annule")
        /** Said around an answer, and not part of it. */
        val fillers = setOf("uh", "um", "uhm", "euh", "eh", "please", "graag", "alsjeblieft", "alstublieft", "svp")

        /** What `heard` means for `card`. `heardUp`: "Heard: …" is on show, waiting for Send. */
        fun of(heard: String, card: AttentionCard?, heardUp: Boolean = false): Answer {
            val said = normal(heard)
            if (said.isEmpty()) return Unknown
            if (heardUp) {
                if (said in sendWords) return Send
                if (said in againWords) return Again
                if (said in cancelWords) return Cancel
                // Said again in full: it takes the place of what was heard.
                return Words(heard.trim())
            }
            if (card == null) return Unknown

            // An option's own words win over everything: "no" on a permission card is its "No".
            val matches = card.options.filter { option ->
                option.words.any { normal(it) == said } || normal(option.label) == said
            }
            if (matches.size == 1) return Option(matches[0].key)
            if (matches.size > 1) return Unknown

            if (said in laterWords) return Later
            if (said in readWords) return Read
            if (said in nextWords) return Next
            if (card.takesWords && said !in cancelWords) return Words(heard.trim())
            return Unknown
        }

        /** Lower case, no punctuation, single spaces, without the filler words around it. */
        fun normal(text: String): String {
            val lowered = text.lowercase()
            val kept = StringBuilder()
            var i = 0
            while (i < lowered.length) {
                val cp = lowered.codePointAt(i)
                if (alphanumeric(cp)) kept.appendCodePoint(cp) else kept.append(' ')
                i += Character.charCount(cp)
            }
            val words = kept.split(' ').filter { it.isNotEmpty() }.toMutableList()
            while (words.isNotEmpty() && words.first() in fillers) words.removeAt(0)
            while (words.isNotEmpty() && words.last() in fillers) words.removeAt(words.size - 1)
            return words.joinToString(" ")
        }

        /** Letters, marks and numbers: what Foundation's CharacterSet.alphanumerics holds. */
        private fun alphanumeric(cp: Int): Boolean = when (Character.getType(cp).toByte()) {
            Character.UPPERCASE_LETTER, Character.LOWERCASE_LETTER, Character.TITLECASE_LETTER,
            Character.MODIFIER_LETTER, Character.OTHER_LETTER,
            Character.NON_SPACING_MARK, Character.ENCLOSING_MARK, Character.COMBINING_SPACING_MARK,
            Character.DECIMAL_DIGIT_NUMBER, Character.LETTER_NUMBER, Character.OTHER_NUMBER -> true
            else -> false
        }
    }
}
