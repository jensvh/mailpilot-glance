package io.github.jensvh.mailpilot.glance.attention

import io.github.jensvh.mailpilot.glance.link.AttentionCard
import io.github.jensvh.mailpilot.glance.link.AttentionOption
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Test

/** What a heard sentence does on a card: the fixed rules of Answer.kt. A port of the Swift app's tools/answer. */
class AnswerTest {
    private val failures = mutableListOf<String>()

    private fun check(got: Answer, expected: Answer, what: String) {
        if (got == expected) println("ok    $what") else {
            failures += what
            println("FAIL  $what: got $got, expected $expected")
        }
    }

    private val permission = AttentionCard(
        id = "ask:req-1", version = "a1b2c3d4", kind = "permission", run = null,
        headline = "List outdated packages?", line = "Atlas import fix", speak = "The agent wants to run dotnet list.",
        options = listOf(
            AttentionOption(key = "allow", label = "Allow once", primary = true, words = listOf("allow", "allow it", "allow once", "yes", "ja", "oui")),
            AttentionOption(key = "no", label = "No", primary = false, words = listOf("no", "nee", "non")),
        ),
        takesWords = false, until = null, step = null, steps = null, deskOnly = false, since = Instant.now(),
    )
    private val question = AttentionCard(
        id = "q:1:1:0", version = "e5f6a7b8", kind = "question", run = null,
        headline = "Which date format?", line = "Question 1 of 2 · Atlas export", speak = "Which date format?",
        options = listOf(
            AttentionOption(key = "1", label = "ISO 8601", primary = true, words = listOf("iso 8601", "1")),
            AttentionOption(key = "2", label = "dd/MM/yyyy", primary = false, words = listOf("dd/mm/yyyy", "2")),
            AttentionOption(key = "decide", label = "Let it decide", primary = false, words = listOf("let it decide", "you decide", "beslis zelf")),
        ),
        takesWords = true, until = null, step = 1, steps = 2, deskOnly = false, since = Instant.now(),
    )

    @Test
    fun theFixedRules() {
        // A permission question: only its own words say yes.
        check(Answer.of("Yes.", permission), Answer.Option("allow"), "“Yes.” allows")
        check(Answer.of("uh, allow it please", permission), Answer.Option("allow"), "fillers around it don't matter")
        check(Answer.of("Ja", permission), Answer.Option("allow"), "Dutch")
        check(Answer.of("no", permission), Answer.Option("no"), "“no” refuses")
        check(Answer.of("yes but only once and not the tests", permission), Answer.Unknown, "a longer sentence is never a yes")
        check(Answer.of("okay", permission), Answer.Unknown, "“okay” is not one of its words")
        check(Answer.of("sure go ahead", permission), Answer.Unknown, "a permission question takes no own words")
        check(Answer.of("later", permission), Answer.Later, "later")
        check(Answer.of("why?", permission), Answer.Read, "why reads it again")
        check(Answer.of("next", permission), Answer.Next, "next")

        // The agent's question: its answers, its number, or own words.
        check(Answer.of("ISO 8601", question), Answer.Option("1"), "an answer by its label")
        check(Answer.of("one", question), Answer.Words("one"), "a number in words is own words (MailPilot sends digits)")
        check(Answer.of("2", question), Answer.Option("2"), "an answer by its number")
        check(Answer.of("you decide", question), Answer.Option("decide"), "let it decide")
        check(Answer.of("week numbers", question), Answer.Words("week numbers"), "own words, to show back")
        check(Answer.of("   ", question), Answer.Unknown, "nothing")

        // While "Heard: …" waits for Send.
        check(Answer.of("send it", question, heardUp = true), Answer.Send, "send")
        check(Answer.of("yes", question, heardUp = true), Answer.Send, "yes sends what was heard")
        check(Answer.of("again", question, heardUp = true), Answer.Again, "again")
        check(Answer.of("cancel", question, heardUp = true), Answer.Cancel, "cancel")
        check(Answer.of("week numbers please", question, heardUp = true), Answer.Words("week numbers please"), "said again in full")

        // No card.
        check(Answer.of("yes", null), Answer.Unknown, "no card, no answer")

        println(if (failures.isEmpty()) "All checks passed." else "${failures.size} check(s) failed.")
        assertEquals("failed checks", emptyList<String>(), failures)
    }
}
