package io.github.jensvh.mailpilot.glance.board

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.jensvh.mailpilot.glance.link.Attention
import io.github.jensvh.mailpilot.glance.link.AttentionCard
import io.github.jensvh.mailpilot.glance.link.BoardChoices
import io.github.jensvh.mailpilot.glance.link.BoardRepo
import io.github.jensvh.mailpilot.glance.link.BoardRun
import io.github.jensvh.mailpilot.glance.link.LensUp
import io.github.jensvh.mailpilot.glance.link.ReleasePlan
import io.github.jensvh.mailpilot.glance.link.RunBoard
import io.github.jensvh.mailpilot.glance.link.RunDone
import io.github.jensvh.mailpilot.glance.support.Main
import java.time.Instant

/**
 * The board of runs as MailPilot last sent it, what a prompt can choose from, and what this phone asked and is still
 * waiting on. It decides nothing about a run: lanes, stages and what a run allows all come from MailPilot. It knows
 * nothing of the link either: what it asks goes out through `send`, set by whoever owns the link. Main thread only.
 */
class BoardStore {
    /** The whole board, as it came. Null until MailPilot sent one (an older MailPilot never does). */
    var board by mutableStateOf<RunBoard?>(null)
        private set
    var choices by mutableStateOf<BoardChoices?>(null)
        private set
    /** What waits on you as an older MailPilot sends it: only the cards, no runs. */
    var legacy by mutableStateOf<Attention?>(null)
        private set
    /** The asks MailPilot hasn't answered yet, by their id. */
    val pending = mutableStateMapOf<String, Ask>()
    /** The answers that came, by the ask's id; kept a while for the sheet that asked. */
    val answers = mutableStateMapOf<String, RunDone>()
    /** What just happened, for a moment: "Merged into dev". */
    var toast by mutableStateOf<Toast?>(null)
        private set

    /** Sends a message to MailPilot; false when not connected. */
    var send: (LensUp) -> Boolean = { false }

    data class Ask(
        val action: String,
        /** The run or the repo it is about. */
        val about: String?,
        val at: Instant,
    )

    data class Toast(val text: String, val ok: Boolean, val at: Instant)

    private var number = 0

    // What MailPilot says

    fun take(next: RunBoard) { board = next }

    fun take(next: BoardChoices) { choices = next }

    fun take(next: Attention) { legacy = next }

    fun take(done: RunDone) {
        val ask = pending.remove(done.id) ?: return
        answers[done.id] = done
        // A plan is read on its own sheet; everything else says what came of it.
        if (ask.action != "plan" && done.text.isNotEmpty()) say(done.text, done.ok)
        forget(done.id, after = 120.0)
    }

    /** Unpaired, or paired with another MailPilot: nothing of the old one stays. */
    fun clear() {
        board = null
        choices = null
        legacy = null
        pending.clear()
        answers.clear()
        toast = null
    }

    // What is on it

    val runs: List<BoardRun> get() = board?.runs ?: emptyList()

    val repos: List<BoardRepo> get() = board?.repos ?: emptyList()

    /** Everything that waits on you: the board's when there is one, else what an older MailPilot sent. */
    val waiting: List<AttentionCard> get() = board?.waiting ?: legacy?.cards ?: emptyList()

    /** Runs may be started from this phone. */
    val canStart: Boolean get() = board?.acts?.contains("new") ?: false

    fun runs(lane: String): List<BoardRun> = runs.filter { it.lane == lane }

    fun cards(run: BoardRun): List<AttentionCard> = waiting.filter { it.run == run.id }

    /** Cards that belong to no run on the board: an expired sign-in, or everything an older MailPilot sends. */
    val looseCards: List<AttentionCard>
        get() {
            val ids = runs.map { it.id }.toSet()
            return waiting.filter { card -> card.run?.let { it !in ids } ?: true }
        }

    fun run(id: String?): BoardRun? = id?.let { wanted -> runs.firstOrNull { it.id == wanted } }

    /** Something is being done to this run or repo: asked here and not answered yet. */
    fun isBusy(about: String): Boolean = pending.values.any { it.about == about }

    // Asking

    /** Asks something of a run. Returns the ask's id: its answer comes under it in `answers`. */
    fun act(action: String, run: BoardRun, words: String? = null, model: String? = null, effort: String? = null): String =
        ask(action, about = run.id) { id ->
            LensUp.RunAct(id = id, action = action, run = run.id, version = run.version, words = words, model = model, effort = effort)
        }

    /** Starts a run from a sentence in a project. */
    fun start(project: String, repo: String?, kind: String, words: String, model: String?, effort: String?): String =
        ask("new", about = null) { id ->
            LensUp.RunAct(id = id, action = "new", repo = repo, words = words, model = model, effort = effort, project = project, kind = kind)
        }

    /** Asks what a release of this repo would bring. */
    fun plan(repo: BoardRepo): String =
        ask("plan", about = null) { id -> LensUp.RunAct(id = id, action = "plan", repo = repo.repo) }

    /** Releases a repo: only what the plan showed. */
    fun release(repo: BoardRepo, plan: ReleasePlan): String =
        ask("release", about = repo.id) { id -> LensUp.RunAct(id = id, action = "release", repo = repo.repo, version = plan.version) }

    private fun ask(action: String, about: String?, message: (String) -> LensUp): String {
        number += 1
        val id = "g${System.currentTimeMillis() / 1000}-$number"
        if (!send(message(id))) {
            answers[id] = RunDone(id = id, ok = false, text = "Not connected to MailPilot.")
            if (action != "plan") say("Not connected to MailPilot.", ok = false)
            forget(id, after = 120.0)
            return id
        }
        pending[id] = Ask(action, about, Instant.now())
        Main.after(PATIENCE) { gaveUp(id) }
        return id
    }

    /** No answer came: the phone stops waiting. MailPilot may still be at it; the board will say. */
    private fun gaveUp(id: String) {
        val ask = pending.remove(id) ?: return
        val text = "No answer from MailPilot yet. It may still be working: the board will say."
        answers[id] = RunDone(id = id, ok = false, text = text)
        if (ask.action != "plan") say(text, ok = false)
        forget(id, after = 120.0)
    }

    private fun forget(id: String, after: Double) {
        Main.after(after) { answers.remove(id) }
    }

    // Saying what happened

    fun say(text: String, ok: Boolean) {
        val shown = Toast(text, ok, Instant.now())
        toast = shown
        Main.after(4.0) { if (toast == shown) toast = null }
    }

    companion object {
        /** How long an ask may go unanswered before the phone says so. A merge or a release takes GitHub a while. */
        const val PATIENCE = 90.0
    }
}
