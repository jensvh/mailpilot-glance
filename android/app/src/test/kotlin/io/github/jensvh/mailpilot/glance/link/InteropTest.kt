package io.github.jensvh.mailpilot.glance.link

import java.io.File
import java.util.Base64
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Opens messages that MailPilot's own code sealed (tools/interop/vectors.json, made with a made-up key)
 * and reads them the way the app does. If this passes, the phone and MailPilot derive the same keys and
 * agree on every field name. A line-for-line port of the Swift app's tools/interop/main.swift.
 */
class InteropTest {
    private val failures = mutableListOf<String>()

    private fun check(ok: Boolean, what: String) {
        println((if (ok) "ok    " else "FAIL  ") + what)
        if (!ok) failures += what
    }

    private fun obj(json: String): JsonObject? = runCatching { LensWire.json.parseToJsonElement(json).jsonObject }.getOrNull()

    private fun ms(instant: java.time.Instant?): Long? = instant?.toEpochMilli()

    @Test
    fun theVectorsOpenAndRead() {
        val path = System.getProperty("glance.vectors") ?: "../../tools/interop/vectors.json"
        val root = LensWire.json.parseToJsonElement(File(path).readText()).jsonObject
        val device = root.getValue("device").jsonPrimitive.content
        val key = Base64.getDecoder().decode(root.getValue("key").jsonPrimitive.content)
        val items = root.getValue("items").jsonArray.map { it.jsonObject }
        val envelope = LensEnvelope.of(device, key)!!

        // The phone's own messages, as this app writes them: they must mean the same as MailPilot's, in the file's order.
        val mine: Map<String, List<LensUp>> = mapOf(
            "hello" to listOf(LensUp.Hello(device = "abc123", app = "0.1.0 (1)", language = "nl")),
            "ping" to listOf(LensUp.Ping(7)),
            "pair" to listOf(LensUp.Pair(name = "iPhone", app = "0.1.0 (1)")),
            "attention-act" to listOf(
                LensUp.Act(id = "ask:req-1", option = "allow", words = null, version = "a1b2c3d4"),
                LensUp.Act(id = "q:6f1c2d8e-0000-4000-8000-000000000002:1:0", option = null, words = "week numbers", version = "e5f6a7b8"),
            ),
            "attention-later" to listOf(LensUp.Later(id = "ask:req-1")),
            "attention-seen" to listOf(LensUp.Seen(id = "ask:req-1")),
            "watch" to listOf(
                LensUp.Watching(true), LensUp.Watching(false),
                LensUp.Watching(true, board = true, boardV = "abcdef012345", choicesV = "c0ffee01"),
            ),
            "run-act" to listOf(
                LensUp.RunAct(id = "r-1", action = "merge", run = "6f1c2d8e-0000-4000-8000-000000000003", version = "4e5f6a7b"),
                LensUp.RunAct(id = "r-4", action = "prompt", run = "6f1c2d8e-0000-4000-8000-000000000003", words = "Make the buttons larger.", model = "opus", effort = "high"),
                LensUp.RunAct(id = "r-5", action = "new", words = "Add a filter by supplier.", project = "7a000000-0000-4000-8000-000000000001", kind = "feature"),
                LensUp.RunAct(id = "r-3", action = "plan", repo = "acme/app"),
                LensUp.RunAct(id = "r-6", action = "release", repo = "acme/app", version = "9f8e7d6c"),
                LensUp.RunAct(id = "r-7", action = "accept", run = "6f1c2d8e-0000-4000-8000-000000000004", version = "1a2b3c4d"),
                LensUp.RunAct(id = "r-8", action = "accept", run = "6f1c2d8e-0000-4000-8000-000000000006", version = "9c0d1e2f", words = "undo"),
                LensUp.RunAct(id = "r-9", action = "reject", run = "6f1c2d8e-0000-4000-8000-000000000004", version = "1a2b3c4d", words = "The buttons overlap on a phone."),
            ),
        )
        val boards = mutableListOf<RunBoard>()
        val choices = mutableListOf<BoardChoices>()
        val runDones = mutableListOf<RunDone>()
        val configs = mutableListOf<LensConfig>()
        val used = HashMap<String, Int>()
        val kinds = HashSet<String>()
        val attentions = mutableListOf<Attention>()
        val dones = mutableListOf<AttentionDone>()

        for (item in items) {
            val way = (item["direction"] as? JsonPrimitive)?.content
            val direction = LensDirection.entries.firstOrNull { it.word == way }
            val plain = (item["plain"] as? JsonPrimitive)?.content
            val sealedText = (item["sealedText"] as? JsonPrimitive)?.content
            if (direction == null || plain == null || sealedText == null) {
                check(false, "an item in the file is incomplete"); continue
            }
            val kind = (obj(plain)?.get("t") as? JsonPrimitive)?.content ?: "?"
            kinds += "$way $kind"

            // 1. It opens with this app's keys, and says what MailPilot wrote.
            val opened = envelope.open(direction, sealedText)
            check(opened?.message == plain, "$way $kind: opens")

            // 2. It doesn't open as a message for the other way, or for another device.
            val other = if (direction == LensDirection.Up) LensDirection.Down else LensDirection.Up
            check(envelope.open(other, sealedText) == null, "$way $kind: does not open the other way round")
            check(LensEnvelope.of("someone-else", key)?.open(direction, sealedText) == null, "$way $kind: does not open for another device")

            if (direction == LensDirection.Down) {
                // 3. The app reads it.
                when (val down = LensDown.read(plain)) {
                    is LensDown.AttentionNow -> attentions += down.attention
                    is LensDown.Done -> dones += down.done
                    is LensDown.Pong -> check(down.n == 9, "down pong: its number")
                    is LensDown.Paired -> {
                        val paired = down.paired
                        check(paired.device == "abc123" && Base64.getDecoder().decode(paired.key).contentEquals(key) && paired.host == "PC", "down paired: device, key, host")
                        check(paired.relay == "wss://relay.example/client/hubs/mailpilot?access_token=x" && paired.speechUrl == "https://stt.example" && paired.speechKey == "made-up-speech-key", "down paired: addresses")
                    }
                    is LensDown.Config -> {
                        val config = down.config
                        configs += config
                        check(config.relay == "wss://relay.example/client/hubs/mailpilot?access_token=y" && config.speechUrl == "https://stt.example" && config.speechKey == "made-up-speech-key", "down config: addresses")
                    }
                    is LensDown.Board -> boards += down.board
                    is LensDown.Choices -> choices += down.choices
                    is LensDown.RunAnswer -> runDones += down.done
                    null -> check(false, "down $kind: the app can't read it")
                }
            } else {
                // 4. What this app would send for the same thing means the same, and survives its own seal.
                val index = used[kind] ?: 0
                used[kind] = index + 1
                val list = mine[kind]
                if (list == null || index >= list.size) {
                    check(false, "up $kind: this check has no message of that kind"); continue
                }
                val text = list[index].json()
                check(obj(text) == obj(plain), "up $kind: the app writes the same message")
                check(text.startsWith("{\"t\":\"$kind\""), "up $kind: its kind comes first")
                val again = envelope.seal(LensDirection.Up, text, 1_795_000_000_100)?.let { envelope.open(LensDirection.Up, it) }
                check(again?.message == text && again.at == 1_795_000_000_100, "up $kind: sealed and opened again")
            }
        }

        // What the agents wait on, field by field.
        check(attentions.size == 2, "down attention: both read")
        attentions.firstOrNull()?.let { full ->
            check(full.version == "0123456789ab" && !full.atDesk && full.inMeeting && full.waiting == 3, "down attention: its own fields")
            check(full.counts == AttentionCounts(running = 1, review = 2, failed = 0), "down attention: counts")
            check(full.cards.size == 2, "down attention: two cards")
            if (full.cards.size == 2) {
                val ask = full.cards[0]
                check(ask.id == "ask:req-1" && ask.version == "a1b2c3d4" && ask.kind == "permission" && ask.isPermission, "card: id, version, kind")
                check(ask.run == "6f1c2d8e-0000-4000-8000-000000000001", "card: run")
                check(ask.headline == "List outdated packages?" && ask.line == "Atlas import fix · 4:12", "card: headline, line")
                check(ask.speak.startsWith("The agent wants to run dotnet list"), "card: speak")
                check(ask.options.map { it.key } == listOf("allow", "no") && ask.options[0].primary && !ask.options[1].primary, "card: options, the first recommended")
                check(ask.options[0].label == "Allow once" && ask.options[0].words == listOf("allow", "yes", "ja"), "card: an option's label and words")
                check(!ask.takesWords && !ask.deskOnly && ask.step == null && ask.steps == null, "card: words, desk, steps")
                check(ms(ask.until) == 1_795_000_300_000, "card: until")
                check(ms(ask.since) == 1_794_999_960_000, "card: since")
                val question = full.cards[1]
                check(question.kind == "question" && question.takesWords && question.step == 1 && question.steps == 2 && question.until == null, "question card: words, steps, no clock")
                // A time with fractions of a second reads too.
                check(ms(question.since) == 1_794_999_000_123, "question card: since, with milliseconds")
            }
        }
        if (attentions.size == 2) {
            val empty = attentions[1]
            check(empty.atDesk && empty.cards.isEmpty() && empty.waiting == 0, "down attention: an empty one")
        }
        check(
            dones == listOf(
                AttentionDone(id = "ask:req-1", text = "Allowed once", ok = true),
                AttentionDone(id = "ask:req-1", text = "The agent isn't waiting on this any more.", ok = false),
            ),
            "down attention-done: both read",
        )

        // The notifications' address: missing while they are off in MailPilot, there when they are on.
        check(configs.size == 2, "down config: both read")
        if (configs.size == 2) {
            check(configs[0].notifyServer == null && configs[0].notifyTopic == null, "down config: no notifications")
            check(configs[1].notifyServer == "https://ntfy.sh" && configs[1].notifyTopic == "glance-test-topic-0123456789", "down config: the notifications' server and topic")
        }

        // The board of runs, field by field.
        check(boards.size == 3, "down board: all three read")
        boards.firstOrNull()?.let { board ->
            check(board.version == "abcdef012345" && board.acts == listOf("new"), "board: version, what can be asked of it")
            check(board.runs.size == 2 && board.repos.size == 1 && board.waiting.size == 1, "board: two runs, a repo, a card")
            if (board.runs.size == 2) {
                val asking = board.runs[0]
                check(asking.id == "6f1c2d8e-0000-4000-8000-000000000001" && asking.version == "0a1b2c3d" && asking.title == "Atlas import fix" && asking.kind == "bug", "run: id, version, title, kind")
                check(asking.project == "Atlas" && asking.hue == 20 && asking.emoji == "🧪" && asking.repo == "acme/app", "run: project, hue, emoji, repo")
                check(asking.lane == "you" && asking.stage == "asks" && asking.can == listOf("stop") && asking.off == null, "run: lane, stage, what it allows")
                check(asking.branch == "fix/atlas-import" && asking.base == "dev" && asking.commits == null && asking.pr == null && asking.tests == null, "run: nothing committed yet")
                check(asking.model == "Opus" && asking.effort == "high" && asking.rounds == 1 && asking.since == 1_794_999_960.0 && asking.note == null && asking.busy == null, "run: model, thinking, since")
                val open = board.runs[1]
                check(open.lane == "review" && open.stage == "pr" && open.pr == 55, "open run: lane, stage, pull request")
                check(open.commits == 3 && open.files == 8 && open.plus == 120 && open.minus == 30 && open.tests == true, "open run: commits, files, lines, tests")
                check(open.note == "Home shows three quick actions instead of seven." && open.busy == "merging", "open run: note, busy")
                check(open.can == listOf("prompt") && open.off == listOf("merge"), "open run: merging is switched off")
            }
            board.repos.firstOrNull()?.let { repo ->
                check(repo.repo == "acme/app" && repo.project == "Atlas" && repo.from == "dev" && repo.to == "main" && repo.count == 3 && repo.can && repo.busy == null, "repo: a release is due")
            }
            check(board.waiting.firstOrNull()?.id == "ask:req-1" && board.waiting.firstOrNull()?.options?.size == 2, "board: the card that waits")
        }
        if (boards.size == 3) {
            check(boards[1].runs.isEmpty() && boards[1].acts.isEmpty() && boards[1].waiting.isEmpty(), "down board: an empty one")
            // Acceptance: to test on dev, rejected with what is wrong, accepted and ready; the release takes the ready one.
            val accept = boards[2]
            check(accept.runs.map { it.lane } == listOf("accept", "accept", "dev") && accept.runs.map { it.stage } == listOf("accept", "rejected", "ready"), "acceptance board: lanes and stages")
            if (accept.runs.size == 3) {
                check(accept.runs[0].can == listOf("accept", "reject") && accept.runs[1].can == listOf("accept") && accept.runs[2].can.isEmpty() && accept.runs[2].off == listOf("reject"), "acceptance board: what each allows")
                check(accept.runs[1].note == "It still logs you out after a minute.", "acceptance board: what is wrong")
            }
            check(accept.repos.firstOrNull()?.count == 3 && accept.repos.firstOrNull()?.ready == 1 && accept.repos.firstOrNull()?.can == true, "acceptance board: three on dev, one ready")
        }
        val older = runCatching {
            LensWire.json.decodeFromString(BoardRepo.serializer(), """{"repo":"acme/app","hue":20,"from":"dev","to":"main","count":3,"can":true}""")
        }.getOrNull()
        check(older != null && older.ready == null, "repo: no ready count from a MailPilot before Acceptance")

        check(choices.size == 1, "down choices: read")
        choices.firstOrNull()?.let { some ->
            check(some.version == "c0ffee01" && some.efforts == listOf("low", "medium", "high", "xhigh", "max"), "choices: version, thinking levels")
            check(some.projects.size == 1 && some.projects[0].id == "7a000000-0000-4000-8000-000000000001" && some.projects[0].name == "Atlas", "choices: the project")
            check(some.projects[0].repos.map { it.repo } == listOf("acme/app", "acme/web") && some.projects[0].repos[0].base == "dev" && some.projects[0].repos[1].base == null, "choices: its repos")
            check(some.models.map { it.key } == listOf("sonnet", "m:3f2a") && some.models[0].thinking && some.models[0].source == null, "choices: the account's model")
            check(some.models.size == 2 && !some.models[1].thinking && some.models[1].source == "Azure · North" && some.models[1].tier == 3, "choices: a model of your own")
        }

        check(runDones.size == 4, "down run-done: all read")
        if (runDones.size == 4) {
            runDones[3].plan?.let { selective ->
                check(selective.ahead == 1 && selective.stays == 2 && selective.held == 1 && selective.version == "2b3c4d5e", "plan: what goes, what stays, what is held")
                check(selective.changes == listOf(PlanChange(title = "Week numbers in the planner", n = 58, kind = "feature")), "plan: only what was accepted")
            }
            check(runDones[0] == RunDone(id = "r-1", ok = true, text = "Merged into dev", run = "6f1c2d8e-0000-4000-8000-000000000003", plan = null), "run-done: merged")
            check(!runDones[1].ok && runDones[1].text == "It changed since you looked. Look again." && runDones[1].run == null, "run-done: refused")
            val plan = runDones[2].plan
            if (plan != null) {
                check(plan.repo == "acme/app" && plan.from == "dev" && plan.to == "main" && plan.ahead == 4 && plan.more == 2 && plan.version == "9f8e7d6c", "plan: branches, counts, version")
                check(plan.subject == "chore(release): simplify the home page, the login timeout", "plan: what the merge commit will say")
                check(plan.changes == listOf(PlanChange(title = "feat: simplify the home page", n = 55, kind = "feature"), PlanChange(title = "chore: bump the linter", n = null, kind = "other")), "plan: its changes")
            } else {
                check(false, "run-done: the plan")
            }
        }

        for (expected in listOf(
            "down attention", "down attention-done", "down pong", "down paired", "down config", "down board", "down choices", "down run-done",
            "up hello", "up ping", "up pair", "up attention-act", "up attention-later", "up attention-seen", "up watch", "up run-act",
        )) check(expected in kinds, "the file holds a $expected")

        // The old walk's messages are not read: this app takes no walk.
        check(LensDown.read("{\"t\":\"state\",\"state\":{\"rev\":1,\"sid\":\"s\"},\"v\":1}") == null, "a walk's state is not read")

        // A message that was changed on the way doesn't open.
        (items.firstOrNull()?.get("sealedText") as? JsonPrimitive)?.content?.let { first ->
            val sealed = obj(first)!!
            val changed = JsonObject(sealed + ("n" to JsonPrimitive(1_795_000_000_999)))
            check(envelope.open(LensDirection.Down, changed) == null, "a changed time doesn't open")
        }

        // The clock: newer than the last one, and close to now.
        var time = 1_000_000L
        val clock = LensClock { time }
        check(clock.next() == 1_000_000L && clock.next() == 1_000_001L, "the clock never gives the same time twice")
        check(clock.accept(1_000_010) && !clock.accept(1_000_010) && !clock.accept(1_000_005), "a message is taken once, and not an older one after it")
        check(!clock.accept(1_000_000 + LensClock.WINDOW_MS + 1), "a message from too far ahead is refused")
        time += 10 * 60 * 1000
        check(!clock.accept(1_000_020), "a message from long ago is refused")

        // The pairing code: Glance's own, and an older one from before Glance.
        val relay = "wss://relay.example/client/hubs/mailpilot?access_token=abc"
        fun base64Url(data: ByteArray) = Base64.getUrlEncoder().withoutPadding().encodeToString(data)
        val invite = LensInvite.parse("mailpilotglance://pair?p=p1a2b3&s=${base64Url(key)}&r=${base64Url(relay.toByteArray())}")
        check(invite?.pairing == "p1a2b3" && invite.secret.contentEquals(key) && invite.relay == relay, "the pairing code is read")
        check(LensInvite.parse("mailpilotlens://pair?p=p1a2b3&s=${base64Url(key)}&r=${base64Url(relay.toByteArray())}") != null, "an older pairing code is read")
        check(LensInvite.parse("mailpilotglance://pair?p=p1&s=AAAA&r=${base64Url(relay.toByteArray())}") == null, "a pairing code with a short secret is refused")
        check(LensInvite.parse("https://example.com/pair?p=1") == null, "another link is not a pairing code")

        println(if (failures.isEmpty()) "All checks passed." else "${failures.size} check(s) failed.")
        assertEquals("failed checks", emptyList<String>(), failures)
    }
}
