package io.github.jensvh.mailpilot.glance.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.jensvh.mailpilot.glance.board.BoardStore
import io.github.jensvh.mailpilot.glance.link.AttentionCard
import io.github.jensvh.mailpilot.glance.link.BoardRepo
import io.github.jensvh.mailpilot.glance.link.BoardRun

/**
 * One run on the board: its project's square with a ring in the colour of what it is at, its name, and one line of
 * facts that depends on its lane. What it needs most is one tap away on the right: yes or no to a permission
 * question, or the merge.
 */
@Composable
fun RunRow(shell: Shell, store: BoardStore, run: BoardRun, open: () -> Unit) {
    /** An answer went from this row: until the board changes, it isn't asked twice. */
    var answered by rememberSaveable(run.id) { mutableStateOf<String?>(null) }
    val look = StageLook.of(run.stage)
    val card = store.cards(run).firstOrNull()

    Row(
        Modifier
            .fillMaxWidth()
            .rowSurface()
            .tap(action = open)
            .semantics(mergeDescendants = true) { role = Role.Button },
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Orb(run.emoji, run.project ?: run.title, run.hue, look.color, live = run.lane == "working" && run.stage != "queued")
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            T(run.title, 15f, Theme.text, weight = W.semibold, lines = 1)
            RunMeta(run, look, card)
        }
        Spacer(Modifier.width(6.dp))
        // What it needs most
        when {
            run.busy != null || store.isBusy(run.id) || (answered != null && answered == card?.version) ->
                Box(Modifier.size(38.dp), contentAlignment = Alignment.Center) { Spinner(Theme.muted) }
            card != null && card.kind == "permission" && !card.deskOnly &&
                card.options.any { it.key == "allow" } && card.options.any { it.key == "no" } -> {
                val yes = card.options.first { it.key == "allow" }
                val no = card.options.first { it.key == "no" }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    IconButton("xmark", Theme.muted, label = no.label) {
                        answered = card.version
                        shell.answer(card, no.key)
                    }
                    IconButton("checkmark", Theme.amber, label = yes.label, filled = true) {
                        answered = card.version
                        shell.answer(card, yes.key)
                    }
                }
            }
            run.lane == "review" && (run.allows("merge") || run.isOff("merge")) ->
                IconButton("arrow.triangle.merge", Theme.violet, label = "Merge into ${run.base ?: "dev"}", locked = run.isOff("merge"), action = open)
            else -> SfIcon("chevron.right", 12f, Theme.faint)
        }
    }
}

/** The line under the name. */
@Composable
private fun RunMeta(run: BoardRun, look: StageLook, card: AttentionCard?) {
    val base = if (run.lane == "you") Theme.amber else Theme.muted
    val now = LocalNow.current
    @Composable
    fun word(text: String, color: Color = base) = T(text, 12f, color, weight = W.medium, lines = 1)

    @Composable
    fun icon(name: String, color: Color = base, size: Float = 12f) = SfIcon(name, size, color)

    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        when (run.lane) {
            "you" -> {
                icon(card?.let(CardLook::icon) ?: look.icon)
                word(card?.headline ?: look.label)
            }
            "working" -> {
                StepDots(total = 4, done = StageLook.working(run.stage), color = look.color)
                word(look.label, look.color)
                word("· ${run.model}")
                Ago.short(run.since, now)?.let { word("· $it") }
            }
            "review" -> {
                icon(look.icon, look.color)
                val pr = run.pr
                if (pr != null) {
                    word("#$pr")
                    if (run.stage != "pr") word(look.label, look.color)
                } else {
                    word(look.label, look.color)
                }
                run.plus?.let { word("+$it", Theme.lime) }
                run.minus?.let { word("−$it", Theme.red) }
                run.tests?.let { tests -> icon(if (tests) "checkmark" else "xmark", if (tests) Theme.lime else Theme.red, 10f) }
            }
            else -> {
                icon(look.icon, look.color)
                word(look.label, look.color)
                run.pr?.let { word("· #$it") }
                Ago.short(run.since, now)?.let { word("· $it") }
            }
        }
    }
}

/** A repo whose dev holds merged work that isn't on main yet: one release brings it all, so it is one row. */
@Composable
fun ReleaseRow(store: BoardStore, repo: BoardRepo, open: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .rowSurface()
            .tap(action = open)
            .semantics(mergeDescendants = true) { role = Role.Button },
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Orb(repo.emoji, repo.project ?: repo.repoName, repo.hue, Theme.lime)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            T(repo.repoName, 15f, Theme.text, weight = W.semibold, lines = 1)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                T(repo.from, 12f, Theme.muted, weight = W.medium, lines = 1)
                SfIcon("arrow.right", 10f, Theme.muted)
                T(repo.to, 12f, Theme.muted, weight = W.medium, lines = 1)
                StepDots(total = minOf(repo.count, 8), done = minOf(repo.ready ?: repo.count, 8), color = Theme.lime)
                val ready = repo.ready
                val words = if (ready != null) {
                    if (repo.count > ready) "$ready ready · ${repo.count - ready} to test" else "$ready ready"
                } else {
                    if (repo.count == 1) "1 change" else "${repo.count} changes"
                }
                T(words, 12f, Theme.muted, weight = W.medium, lines = 1)
            }
        }
        Spacer(Modifier.width(6.dp))
        if (repo.busy != null || store.isBusy(repo.id)) {
            Box(Modifier.size(38.dp), contentAlignment = Alignment.Center) { Spinner(Theme.muted) }
        } else {
            IconButton("paperplane.fill", Theme.lime, label = "Release to ${repo.to}", locked = !repo.can, action = open)
        }
    }
}

/**
 * Something that waits and belongs to no run on the board: an expired sign-in, or a card from a MailPilot that
 * sends no board yet.
 */
@Composable
fun CardRow(card: AttentionCard, open: () -> Unit) {
    val color = if (card.deskOnly) Theme.red else Theme.amber
    Row(
        Modifier
            .fillMaxWidth()
            .rowSurface()
            .tap(action = open)
            .semantics(mergeDescendants = true) { role = Role.Button },
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(40.dp).background(color.copy(alpha = 0.16f), RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center,
        ) { SfIcon(CardLook.icon(card), 17f, color) }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            T(card.headline, 15f, Theme.text, weight = W.semibold, lines = 1)
            T(card.line, 12f, Theme.muted, weight = W.medium, lines = 1)
        }
        Spacer(Modifier.width(6.dp))
        SfIcon("chevron.right", 12f, Theme.faint)
    }
}
