package io.github.jensvh.mailpilot.glance.link

import java.time.Instant
import java.time.OffsetDateTime
import java.util.Base64
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

// What MailPilot and this app say to each other: version 1 of MailPilot's link, the part about what
// the agents wait on and the board of runs. MailPilot owns all of it: after every change it sends the
// whole list, and this app only draws it and sends back what you answered.
//
// Only the JVM and kotlinx-serialization here: the unit tests open messages sealed by MailPilot's own
// code (tools/interop/vectors.json) with this file and Envelope.kt.

object LensWire {
    const val VERSION = 1
    /** What this app says it can in its hello: the agents' cards and the board of runs, and no walk. */
    val can = listOf("attention", "board")

    /** Reads what MailPilot sends: fields this app doesn't know are skipped. */
    val json = Json { ignoreUnknownKeys = true; explicitNulls = false }
}

/** MailPilot writes times as ISO 8601, with or without fractions of a second. */
object IsoInstant : KSerializer<Instant> {
    override val descriptor = PrimitiveSerialDescriptor("IsoInstant", PrimitiveKind.STRING)
    override fun deserialize(decoder: Decoder): Instant {
        val text = decoder.decodeString()
        return runCatching { Instant.parse(text) }.getOrElse { OffsetDateTime.parse(text).toInstant() }
    }
    override fun serialize(encoder: Encoder, value: Instant) = encoder.encodeString(value.toString())
}

// MARK: - MailPilot -> phone

/** What the agents wait on, for this phone now. Sent whole after the hello and after every change. */
@Serializable
data class Attention(
    val version: String,
    /** You're at the desk: the desk has it, so only an escalated permission question is here. */
    val atDesk: Boolean,
    /** An Outlook meeting is on: only permission questions are here. */
    val inMeeting: Boolean,
    /** What else waits on you, not shown here. */
    val waiting: Int,
    val counts: AttentionCounts,
    /** Most urgent first. The first is the one on show. */
    val cards: List<AttentionCard>,
)

@Serializable
data class AttentionCounts(val running: Int, val review: Int, val failed: Int)

/** One thing an agent can't go on without, worded by MailPilot for a glance. */
@Serializable
data class AttentionCard(
    val id: String,
    /** Sent back with an answer: an answer to a card that changed since is refused. */
    val version: String,
    /** "permission", "question", "outline", "restart" or "signedOut". Kept as a string, so a new kind still draws. */
    val kind: String,
    val run: String? = null,
    /** At most 40 characters. */
    val headline: String,
    /** At most 60 characters. */
    val line: String,
    /** One or two sentences, for when the lens isn't looked at. */
    val speak: String,
    /** At most three; the first is the recommended one, the one a pinch takes. */
    val options: List<AttentionOption>,
    /** Own words are taken too: shown back with Send before they go. */
    val takesWords: Boolean,
    /** When a live permission question goes on hold. */
    @Serializable(with = IsoInstant::class) val until: Instant? = null,
    val step: Int? = null,
    val steps: Int? = null,
    /** Shown, but only the desk can say yes. */
    val deskOnly: Boolean,
    @Serializable(with = IsoInstant::class) val since: Instant,
) {
    val isPermission: Boolean get() = kind == "permission"
}

@Serializable
data class AttentionOption(
    val key: String,
    val label: String,
    val primary: Boolean,
    /** What may be said for it ("allow", "yes", "ja"). */
    val words: List<String>,
)

/** What came of an answer: "Allowed once", or why it was refused. */
@Serializable
data class AttentionDone(val id: String, val text: String, val ok: Boolean)

/** A piece of speech, with its language when it is known ("en", "nl"). */
data class LensSay(val text: String, val lang: String? = null)

@Serializable
data class LensPaired(
    val device: String,
    val key: String,
    val relay: String,
    val speechUrl: String? = null,
    val speechKey: String? = null,
    val host: String? = null,
)

@Serializable
data class LensConfig(
    val relay: String? = null,
    val speechUrl: String? = null,
    val speechKey: String? = null,
    /** The ntfy server the phone's notifications come through, and the topic to subscribe to in the ntfy app. Both
     *  missing while MailPilot's notifications are off or not set up. */
    val notifyServer: String? = null,
    val notifyTopic: String? = null,
)

// MARK: - The board of runs

/** Every run worth a look, as MailPilot decided it: which lane it sits in, what it is at, its git facts and what can
 *  be done to it now. Sent whole while this app is on the screen; the app draws it and holds no rules of its own. */
@Serializable
data class RunBoard(
    val version: String,
    /** What can be asked of the board itself: "new" when runs may be started from the phone. */
    val acts: List<String>,
    /** In the order to show them: by lane, most pressing first. */
    val runs: List<BoardRun>,
    /** Repos whose dev holds merged work that isn't on main yet: one release brings it all. */
    val repos: List<BoardRepo>,
    /** Everything that waits on you, also what MailPilot would keep at the desk: the board is something you open. */
    val waiting: List<AttentionCard>,
)

@Serializable
data class BoardRun(
    val id: String,
    /** Sent back with an action: one on a run that changed since it was drawn is refused. */
    val version: String,
    val title: String,
    /** "bug", "feature", "chore" or "job". */
    val kind: String,
    val project: String? = null,
    val hue: Int,
    val emoji: String? = null,
    /** "owner/name"; none for a job. */
    val repo: String? = null,
    /** "you", "working", "review", "accept" (to test on dev), "dev" (accepted, ready for main), "done" or "stopped". */
    val lane: String,
    /** One word for what it is at ("coding", "pr", "conflicts", …): an icon and a colour here. */
    val stage: String,
    val branch: String? = null,
    val base: String? = null,
    val commits: Int? = null,
    val files: Int? = null,
    val plus: Int? = null,
    val minus: Int? = null,
    /** Its pull request's number. */
    val pr: Int? = null,
    val tests: Boolean? = null,
    val model: String,
    val effort: String,
    val rounds: Int,
    /** When it came to where it is now, in seconds since 1970. */
    val since: Double? = null,
    val note: String? = null,
    /** An action asked from a phone is under way: "merging". */
    val busy: String? = null,
    /** What can be done to it now: "prompt", "publish", "merge", "resolve", "stop", "retry", "accept", "reject". */
    val can: List<String>,
    /** What it would allow, but is switched off in MailPilot. */
    val off: List<String>? = null,
)

@Serializable
data class BoardRepo(
    val repo: String,
    val project: String? = null,
    val hue: Int,
    val emoji: String? = null,
    val from: String,
    val to: String,
    val count: Int,
    /** A release can be asked from here: something is accepted, and it isn't switched off in MailPilot. */
    val can: Boolean,
    val busy: String? = null,
    /** How many of the changes on dev are accepted: what a release takes. None from a MailPilot before Acceptance. */
    val ready: Int? = null,
) {
    val id: String get() = "$repo>$to"
}

/** What a prompt can choose from: the projects with a repo, the models that can run, the thinking levels. */
@Serializable
data class BoardChoices(
    val version: String,
    val projects: List<BoardProject>,
    val models: List<BoardModel>,
    val efforts: List<String>,
)

@Serializable
data class BoardProject(
    val id: String,
    val name: String,
    val emoji: String? = null,
    val hue: Int,
    val repos: List<BoardProjectRepo>,
)

@Serializable
data class BoardProjectRepo(val repo: String, val base: String? = null)

@Serializable
data class BoardModel(
    val key: String,
    val label: String,
    /** 1 lightest … 4 strongest. */
    val tier: Int,
    val hue: Int,
    /** It takes a thinking level. */
    val thinking: Boolean,
    /** The connection it runs on; none for the Claude account's own. */
    val source: String? = null,
) {
    val id: String get() = key
}

/** What came of something asked of a run: "Merged into dev", or why it was refused. */
@Serializable
data class RunDone(
    /** The id this app gave its ask. */
    val id: String,
    val ok: Boolean,
    val text: String,
    val run: String? = null,
    /** What a release would bring, in answer to "plan". */
    val plan: ReleasePlan? = null,
)

/** What a release of a repo would bring to main right now: the facts to confirm before it is asked for. */
@Serializable
data class ReleasePlan(
    val repo: String,
    val from: String,
    val to: String,
    /** How many commits dev holds that main doesn't. */
    val ahead: Int,
    val subject: String,
    val changes: List<PlanChange>,
    /** Changes beyond the ones listed. */
    val more: Int,
    /** Sent back with the release: it is refused when dev, main or an acceptance changed since. */
    val version: String,
    /** Changes on dev that stay there: not accepted yet, rejected, or waiting for one of those. */
    val stays: Int? = null,
    /** Of those, accepted ones that can't go without a change that stays. */
    val held: Int? = null,
)

@Serializable
data class PlanChange(
    val title: String,
    val n: Int? = null,
    /** "feature", "fix", "dependencies" or "other". */
    val kind: String,
)

sealed interface LensDown {
    data class AttentionNow(val attention: Attention) : LensDown
    data class Done(val done: AttentionDone) : LensDown
    data class Pong(val n: Int) : LensDown
    data class Paired(val paired: LensPaired) : LensDown
    data class Config(val config: LensConfig) : LensDown
    data class Board(val board: RunBoard) : LensDown
    data class Choices(val choices: BoardChoices) : LensDown
    data class RunAnswer(val done: RunDone) : LensDown

    companion object {
        /** A message from MailPilot; null when it isn't one this app knows (the old walk's messages included). */
        fun read(text: String): LensDown? {
            val json = LensWire.json
            val obj = runCatching { json.parseToJsonElement(text).jsonObject }.getOrNull() ?: return null
            val t = (obj["t"] as? JsonPrimitive)?.takeIf { it.isString }?.content ?: return null
            val v = obj["v"]?.let { (it as? JsonPrimitive)?.intOrNull ?: return null }
            if ((v ?: LensWire.VERSION) != LensWire.VERSION) return null
            return runCatching {
                when (t) {
                    "attention" -> AttentionNow(json.decodeFromJsonElement<Attention>(obj.getValue("attention")))
                    "attention-done" -> Done(json.decodeFromJsonElement<AttentionDone>(obj))
                    "pong" -> Pong(obj.getValue("n").jsonPrimitive.content.toInt())
                    "paired" -> Paired(json.decodeFromJsonElement<LensPaired>(obj))
                    "config" -> Config(json.decodeFromJsonElement<LensConfig>(obj))
                    "board" -> Board(json.decodeFromJsonElement<RunBoard>(obj.getValue("board")))
                    "choices" -> Choices(json.decodeFromJsonElement<BoardChoices>(obj.getValue("choices")))
                    "run-done" -> RunAnswer(json.decodeFromJsonElement<RunDone>(obj))
                    else -> null
                }
            }.getOrNull()
        }
    }
}

// MARK: - phone -> MailPilot

sealed interface LensUp {
    /** The phone connected (again). It says what it can: the agents' cards and the board, no walk. */
    data class Hello(val device: String, val app: String?, val language: String?) : LensUp
    data class Ping(val n: Int) : LensUp
    /** Asks to be paired; sealed with the pairing code's secret. */
    data class Pair(val name: String, val app: String?) : LensUp
    /** A pinch on an option (`option` is its key), or own words where the card takes them. */
    data class Act(val id: String, val option: String?, val words: String?, val version: String) : LensUp
    /** "Later": off the glasses until the card changes. Answers nothing. */
    data class Later(val id: String) : LensUp
    /** The card was on the lens. */
    data class Seen(val id: String) : LensUp
    /** Whether this phone shows what waits right now (on duty, or the app in front): while it does, MailPilot sends no
     *  notification. `board` says the app is on the screen, so the board of runs is drawn: only then does MailPilot
     *  send it, and `boardV` and `choicesV` say which ones the app holds, so what it has isn't sent again. */
    data class Watching(
        val on: Boolean,
        val board: Boolean? = null,
        val boardV: String? = null,
        val choicesV: String? = null,
    ) : LensUp
    /** Something asked of a run, a repo or the board: `action` is "new", "prompt", "publish", "merge", "resolve",
     *  "retry", "stop", "plan" or "release". `id` is this app's own; the answer comes back under it. */
    data class RunAct(
        val id: String,
        val action: String,
        val run: String? = null,
        val repo: String? = null,
        val version: String? = null,
        val words: String? = null,
        val model: String? = null,
        val effort: String? = null,
        val project: String? = null,
        val kind: String? = null,
    ) : LensUp

    val messageKind: String
        get() = when (this) {
            is Hello -> "hello"
            is Ping -> "ping"
            is Pair -> "pair"
            is Act -> "attention-act"
            is Later -> "attention-later"
            is Seen -> "attention-seen"
            is Watching -> "watch"
            is RunAct -> "run-act"
        }

    private fun fields(): Map<String, JsonElement> {
        val out = HashMap<String, JsonElement>()
        out["v"] = JsonPrimitive(LensWire.VERSION)
        fun put(name: String, value: String?) { if (value != null) out[name] = JsonPrimitive(value) }
        when (this) {
            is Hello -> {
                put("device", device); put("app", app); put("language", language)
                // MailPilot writes this field always; the walk's "fresh" means nothing without a walk.
                out["fresh"] = JsonPrimitive(false)
                out["can"] = JsonArray(LensWire.can.map { JsonPrimitive(it) })
            }
            is Ping -> out["n"] = JsonPrimitive(n)
            is Pair -> { put("name", name); put("app", app) }
            is Act -> { put("id", id); put("option", option); put("words", words); put("version", version) }
            is Later -> put("id", id)
            is Seen -> put("id", id)
            is Watching -> {
                out["on"] = JsonPrimitive(on)
                if (board != null) out["board"] = JsonPrimitive(board)
                put("boardV", boardV); put("choicesV", choicesV)
            }
            is RunAct -> {
                put("id", id); put("action", action); put("run", run); put("repo", repo); put("version", version)
                put("words", words); put("model", model); put("effort", effort); put("project", project); put("kind", kind)
            }
        }
        return out
    }

    /** The message as JSON, its kind ("t") first and the rest in key order. */
    fun json(): String {
        val ordered = LinkedHashMap<String, JsonElement>()
        ordered["t"] = JsonPrimitive(messageKind)
        for ((k, v) in fields().toSortedMap()) ordered[k] = v
        return JsonObject(ordered).toString()
    }
}

// MARK: - The pairing code

/** What a pairing code holds: mailpilotglance://pair?p=<pairing>&s=<secret>&r=<relay address>. */
data class LensInvite(val pairing: String, val secret: ByteArray, val relay: String) {
    override fun equals(other: Any?): Boolean =
        other is LensInvite && pairing == other.pairing && secret.contentEquals(other.secret) && relay == other.relay
    override fun hashCode(): Int = pairing.hashCode() * 31 + relay.hashCode()

    companion object {
        const val SCHEME = "mailpilotglance"

        fun parse(link: String): LensInvite? {
            val text = link.trim()
            val colon = text.indexOf("://")
            if (colon < 0) return null
            // A code from before Glance (mailpilotlens://) holds the same.
            val scheme = text.substring(0, colon).lowercase()
            if (scheme != SCHEME && scheme != "mailpilotlens") return null
            val rest = text.substring(colon + 3)
            val hostEnd = rest.indexOfAny(charArrayOf('/', '?', '#')).let { if (it < 0) rest.length else it }
            if (rest.substring(0, hostEnd).lowercase() != "pair") return null
            val query = rest.substringAfter('?', "").substringBefore('#')
            val values = HashMap<String, String>()
            for (item in query.split('&')) {
                if (item.isEmpty()) continue
                val name = decodeQuery(item.substringBefore('='))
                values[name] = decodeQuery(item.substringAfter('=', ""))
            }
            val pairing = values["p"]?.takeIf { it.isNotEmpty() } ?: return null
            val secret = values["s"]?.let(Base64Url::decode)?.takeIf { it.size == LensEnvelope.KEY_BYTES } ?: return null
            val address = values["r"]?.let(Base64Url::decode)?.let { String(it, Charsets.UTF_8) } ?: return null
            val relayScheme = address.substringBefore("://", "").lowercase()
            if ((relayScheme != "wss" && relayScheme != "ws") || address.length <= relayScheme.length + 3) return null
            return LensInvite(pairing, secret, address)
        }

        private fun decodeQuery(text: String): String =
            runCatching { java.net.URLDecoder.decode(text.replace("+", "%2B"), "UTF-8") }.getOrDefault(text)
    }
}

object Base64Url {
    fun decode(text: String): ByteArray? {
        var s = text.replace('-', '+').replace('_', '/')
        while (s.length % 4 != 0) s += "="
        return runCatching { Base64.getDecoder().decode(s) }.getOrNull()
    }
}

object LensGroups {
    fun up(device: String) = "up-$device"
    fun down(device: String) = "down-$device"
    fun pairUp(pairing: String) = "pair-up-$pairing"
    fun pairDown(pairing: String) = "pair-down-$pairing"
}
