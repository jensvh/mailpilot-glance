package io.github.jensvh.mailpilot.glance.demo

import io.github.jensvh.mailpilot.glance.board.BoardStore
import io.github.jensvh.mailpilot.glance.link.Attention
import io.github.jensvh.mailpilot.glance.link.AttentionCard
import io.github.jensvh.mailpilot.glance.link.AttentionCounts
import io.github.jensvh.mailpilot.glance.link.AttentionOption
import io.github.jensvh.mailpilot.glance.link.BoardChoices
import io.github.jensvh.mailpilot.glance.link.BoardModel
import io.github.jensvh.mailpilot.glance.link.BoardProject
import io.github.jensvh.mailpilot.glance.link.BoardProjectRepo
import io.github.jensvh.mailpilot.glance.link.BoardRepo
import io.github.jensvh.mailpilot.glance.link.BoardRun
import io.github.jensvh.mailpilot.glance.link.PlanChange
import io.github.jensvh.mailpilot.glance.link.ReleasePlan
import io.github.jensvh.mailpilot.glance.link.RunBoard
import io.github.jensvh.mailpilot.glance.ui.BoardStart
import io.github.jensvh.mailpilot.glance.ui.Draft
import io.github.jensvh.mailpilot.glance.ui.Route
import io.github.jensvh.mailpilot.glance.ui.Shell
import java.time.Instant

/**
 * Made-up runs, projects and answers, so every screen can be drawn on the build machine without a phone, a pairing
 * or MailPilot: the screenshots it takes are how this app is looked at before it is installed. None of it is real.
 */
object DemoData {
    val screens = listOf("board", "recent", "run", "accept", "card", "release", "compose", "followup", "duty", "pair", "empty", "settings", "legacy")

    private const val ASKING_RUN = "6f1c2d8e-0000-4000-8000-000000000001"
    private const val QUESTION_RUN = "6f1c2d8e-0000-4000-8000-000000000002"
    private const val OPEN_RUN = "6f1c2d8e-0000-4000-8000-000000000005"
    /** A change on dev to test there and accept. */
    private const val ACCEPT_RUN = "6f1c2d8e-0000-4000-8000-000000000009"
    private const val ATLAS = "7a000000-0000-4000-8000-000000000001"

    // The screen to draw

    fun fill(shell: Shell, store: BoardStore, screen: String) {
        shell.version = "0.3.0 (3)"
        shell.host = "STUDIO-PC"
        shell.deviceShort = "a1b2c3d4"
        shell.pingMs = 182
        shell.link = Shell.LinkState.Online
        shell.notifyTopic = "glance-demo-topic-0123456789"
        shell.glassesRegistered = true
        shell.glassesInfo = "Ray-Ban Display · connected"
        shell.speechHost = "stt.example"

        when (screen) {
            "pair" -> {
                shell.link = Shell.LinkState.Unpaired
                shell.host = null
                shell.deviceShort = null
                shell.notifyTopic = null
            }
            "empty" -> {
                store.take(RunBoard(version = "e", acts = listOf("new"), runs = emptyList(), repos = emptyList(), waiting = emptyList()))
                store.take(choices)
            }
            "legacy" -> store.take(
                Attention(
                    version = "l", atDesk = false, inMeeting = false, waiting = 0,
                    counts = AttentionCounts(running = 1, review = 2, failed = 0), cards = listOf(permission, question),
                ),
            )
            "recent" -> {
                // Only what works and what ended: so the folded-away part is on the first screen.
                val all = board
                store.take(
                    RunBoard(
                        version = "recent", acts = all.acts,
                        runs = all.runs.filter { it.lane == "working" || it.lane == "done" || it.lane == "stopped" },
                        repos = listOf(all.repos[1]), waiting = emptyList(),
                    ),
                )
                store.take(choices)
            }
            "duty" -> {
                shell.duty = Shell.Duty.On
                shell.glasses = Shell.GlassesState.Worn
                shell.lens = "Permission"
                shell.voice = "listening"
                shell.heard = "use week numbers"
                store.take(board)
                store.take(choices)
            }
            else -> {
                store.take(board)
                store.take(choices)
            }
        }
    }

    fun start(screen: String): BoardStart = when (screen) {
        "recent" -> BoardStart(recentOpen = true)
        "run" -> BoardStart(opening = Route.Run(OPEN_RUN))
        "accept" -> BoardStart(opening = Route.Run(ACCEPT_RUN))
        "card" -> BoardStart(opening = Route.Run(QUESTION_RUN))
        "release" -> BoardStart(opening = Route.Release("acme/atlas>main"), plan = plan)
        "compose" -> BoardStart(
            opening = Route.Compose(null),
            draft = Draft(words = "Add a filter by supplier on the orders page, next to the date filter.", kind = "feature", model = "sonnet", effort = 2),
        )
        "followup" -> BoardStart(opening = Route.Compose(OPEN_RUN), draft = Draft(words = "Make the three buttons a little larger on small screens."))
        "settings" -> BoardStart(opening = Route.Settings)
        else -> BoardStart()
    }

    // What waits

    val permission: AttentionCard
        get() = AttentionCard(
            id = "ask:req-1", version = "a1b2c3d4", kind = "permission", run = ASKING_RUN,
            headline = "Run the tests?", line = "Atlas import fix · 4:12",
            speak = "The agent wants to run dotnet test, to check its fix, for the Atlas import fix.",
            options = listOf(
                AttentionOption(key = "allow", label = "Allow once", primary = true, words = listOf("allow", "yes")),
                AttentionOption(key = "no", label = "No", primary = false, words = listOf("no")),
            ),
            takesWords = false, until = Instant.now().plusSeconds(252), step = null, steps = null, deskOnly = false,
            since = Instant.now().minusSeconds(48),
        )

    val question: AttentionCard
        get() = AttentionCard(
            id = "q:$QUESTION_RUN:1:0", version = "e5f6a7b8", kind = "question", run = QUESTION_RUN,
            headline = "Which date format?", line = "Question 1 of 2 · Export to Excel",
            speak = "The agent asks, for Export to Excel: which date format should the export use? It suggests ISO 8601.",
            options = listOf(
                AttentionOption(key = "1", label = "ISO 8601", primary = true, words = listOf("iso 8601", "1")),
                AttentionOption(key = "2", label = "dd/MM/yyyy", primary = false, words = listOf("2")),
                AttentionOption(key = "decide", label = "Let it decide", primary = false, words = listOf("let it decide")),
            ),
            takesWords = true, until = null, step = 1, steps = 2, deskOnly = false, since = Instant.now().minusSeconds(600),
        )

    // The board

    val board: RunBoard
        get() = RunBoard(
            version = "demo0000demo", acts = listOf("new"),
            runs = listOf(
                run(ASKING_RUN, "Atlas import fix", "bug", "Atlas", 20, "🧪", "acme/atlas", "you", "asks",
                    branch = "fix/atlas-import", model = "Opus", effort = "high", ago = 48.0, can = listOf("stop")),
                run(QUESTION_RUN, "Export to Excel", "feature", "Borealis", 150, "🌿", "acme/borealis", "you", "questions",
                    branch = "feat/export-excel", model = "Sonnet", effort = "medium", ago = 600.0, can = listOf("prompt")),
                run("6f1c2d8e-0000-4000-8000-000000000003", "Batch import speed-up", "feature", "Atlas", 20, "🧪", "acme/atlas", "working", "coding",
                    branch = "feat/batch-import", model = "Opus", effort = "xhigh", ago = 372.0, can = listOf("stop")),
                run("6f1c2d8e-0000-4000-8000-000000000004", "Rename the lab fields", "chore", "Borealis", 150, "🌿", "acme/borealis", "working", "queued",
                    branch = "chore/rename-lab-fields", model = "Haiku", effort = "low", ago = 95.0, can = listOf("stop")),
                run(OPEN_RUN, "Simplify the home page", "feature", "Atlas", 20, "🧪", "acme/atlas", "review", "pr",
                    branch = "feat/simplify-home", commits = 3, files = 8, plus = 120, minus = 30, pr = 55, tests = true,
                    model = "Sonnet", effort = "high", rounds = 2, ago = 5400.0,
                    note = "Home shows three quick actions instead of seven.", can = listOf("prompt", "merge")),
                run("6f1c2d8e-0000-4000-8000-000000000006", "Dark mode for the charts", "feature", "Borealis", 150, "🌿", "acme/borealis", "review", "conflicts",
                    branch = "feat/dark-charts", commits = 5, files = 12, plus = 340, minus = 88, pr = 57,
                    model = "Opus", effort = "high", ago = 9200.0, can = listOf("prompt", "resolve")),
                run("6f1c2d8e-0000-4000-8000-000000000007", "Supplier filter on orders", "feature", "Cinder", 265, null, "acme/cinder", "review", "draft",
                    branch = "feat/supplier-filter", commits = 2, files = 4, plus = 96, minus = 4, pr = 12, tests = false,
                    model = "Sonnet", effort = "medium", ago = 86_400.0, can = listOf("prompt"), off = listOf("merge")),
                run("6f1c2d8e-0000-4000-8000-000000000008", "The login timeout", "bug", "Atlas", 20, "🧪", "acme/atlas", "dev", "ready",
                    branch = "fix/login-timeout", commits = 1, files = 2, plus = 14, minus = 6, pr = 52, tests = true,
                    model = "Sonnet", effort = "medium", ago = 20_000.0, off = listOf("reject")),
                run(ACCEPT_RUN, "Quick actions on the home page", "feature", "Atlas", 20, "🧪", "acme/atlas", "accept", "accept",
                    branch = "feat/quick-actions", commits = 4, files = 9, plus = 210, minus = 41, pr = 50, tests = true,
                    model = "Opus", effort = "high", ago = 90_000.0, note = "Home shows three quick actions instead of seven.", can = listOf("accept", "reject")),
                run("6f1c2d8e-0000-4000-8000-00000000000d", "Supplier names in the export", "bug", "Atlas", 20, "🧪", "acme/atlas", "accept", "rejected",
                    branch = "fix/export-names", commits = 1, files = 3, plus = 22, minus = 9, pr = 53, tests = true,
                    model = "Sonnet", effort = "medium", ago = 7_200.0, note = "Names with an accent still come out garbled.", can = listOf("accept")),
                run("6f1c2d8e-0000-4000-8000-00000000000a", "Week numbers in the planner", "feature", "Borealis", 150, "🌿", "acme/borealis", "done", "live",
                    branch = "feat/week-numbers", commits = 2, files = 5, plus = 64, minus = 12, pr = 49, tests = true,
                    model = "Sonnet", effort = "medium", ago = 30_000.0),
                run("6f1c2d8e-0000-4000-8000-00000000000b", "Faster search on substances", "feature", "Atlas", 20, "🧪", "acme/atlas", "done", "live",
                    branch = "feat/faster-search", commits = 6, files = 14, plus = 410, minus = 120, pr = 47, tests = true,
                    model = "Opus", effort = "xhigh", ago = 200_000.0),
                run("6f1c2d8e-0000-4000-8000-00000000000c", "Nightly export", "chore", "Cinder", 265, null, "acme/cinder", "stopped", "failed",
                    branch = "chore/nightly-export", model = "Haiku", effort = "low", ago = 40_000.0,
                    note = "The clone failed: repository not found.", can = listOf("retry")),
            ),
            repos = listOf(
                BoardRepo(repo = "acme/atlas", project = "Atlas", hue = 20, emoji = "🧪", from = "dev", to = "main", count = 3, can = true, busy = null, ready = 1),
                BoardRepo(repo = "acme/borealis", project = "Borealis", hue = 150, emoji = "🌿", from = "dev", to = "main", count = 1, can = false, busy = null, ready = 0),
            ),
            waiting = listOf(permission, question),
        )

    val choices: BoardChoices
        get() = BoardChoices(
            version = "demo0001",
            projects = listOf(
                BoardProject(ATLAS, "Atlas", "🧪", 20, listOf(BoardProjectRepo("acme/atlas", "dev"), BoardProjectRepo("acme/atlas-tools", null))),
                BoardProject("7a000000-0000-4000-8000-000000000002", "Borealis", "🌿", 150, listOf(BoardProjectRepo("acme/borealis", "dev"))),
                BoardProject("7a000000-0000-4000-8000-000000000003", "Cinder", null, 265, listOf(BoardProjectRepo("acme/cinder", null))),
            ),
            models = listOf(
                BoardModel("haiku", "Haiku", 1, 160, true, null),
                BoardModel("sonnet", "Sonnet", 2, 200, true, null),
                BoardModel("opus", "Opus", 3, 265, true, null),
                BoardModel("fable", "Fable", 4, 320, true, null),
                BoardModel("m:1", "GPT", 3, 120, false, "Azure · North"),
            ),
            efforts = listOf("low", "medium", "high", "xhigh", "max"),
        )

    val plan: ReleasePlan
        get() = ReleasePlan(
            repo = "acme/atlas", from = "dev", to = "main", ahead = 5,
            subject = "chore(release): quick actions on the home page, the login timeout",
            changes = listOf(
                PlanChange("Quick actions on the home page", 50, "feature"),
                PlanChange("The login timeout", 52, "fix"),
                PlanChange("Bump the linter", null, "other"),
            ),
            more = 0, version = "9f8e7d6c", stays = 2, held = 0,
        )

    /** One run, with everything it doesn't have left out. */
    private fun run(
        id: String, title: String, kind: String, project: String, hue: Int, emoji: String?, repo: String,
        lane: String, stage: String, branch: String, commits: Int? = null, files: Int? = null, plus: Int? = null, minus: Int? = null,
        pr: Int? = null, tests: Boolean? = null, model: String, effort: String, rounds: Int = 1, ago: Double,
        note: String? = null, can: List<String> = emptyList(), off: List<String>? = null,
    ): BoardRun = BoardRun(
        id = id, version = id.takeLast(8), title = title, kind = kind, project = project, hue = hue, emoji = emoji, repo = repo,
        lane = lane, stage = stage, branch = branch, base = "dev", commits = commits, files = files, plus = plus, minus = minus,
        pr = pr, tests = tests, model = model, effort = effort, rounds = rounds, since = System.currentTimeMillis() / 1000.0 - ago,
        note = note, busy = null, can = can, off = off,
    )
}
