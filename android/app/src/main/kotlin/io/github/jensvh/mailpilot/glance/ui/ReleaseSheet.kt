package io.github.jensvh.mailpilot.glance.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.jensvh.mailpilot.glance.board.BoardStore
import io.github.jensvh.mailpilot.glance.link.BoardRepo
import io.github.jensvh.mailpilot.glance.link.ReleasePlan

/**
 * A release of a repo: everything on dev goes to main, so the sheet first asks MailPilot what dev holds right now
 * and lists it. Only then is there a slide, and it releases exactly what was listed: when dev moved since, MailPilot
 * and GitHub both refuse.
 */
@Composable
fun ReleaseSheet(store: BoardStore, opened: BoardRepo, preset: ReleasePlan? = null, dismiss: () -> Unit) {
    var planAsk by rememberSaveable { mutableStateOf<String?>(null) }
    var releaseAsk by rememberSaveable { mutableStateOf<String?>(null) }

    // The repo as it was when the sheet opened; the board's own copy is drawn while it is still there.
    val repo = store.repos.firstOrNull { it.id == opened.id } ?: opened
    val planAnswer = planAsk?.let { store.answers[it] }
    val plan = preset ?: planAnswer?.plan
    val releaseAnswer = releaseAsk?.let { store.answers[it] }
    val releasing = repo.busy != null || (releaseAsk?.let { store.pending[it] != null } ?: false)

    LaunchedEffect(Unit) {
        if (preset == null && repo.can && planAsk == null) planAsk = store.plan(repo)
    }
    LaunchedEffect(releaseAnswer) { if (releaseAnswer?.ok == true) dismiss() }

    /** Why it didn't go, with a way to look again: what dev holds may simply have changed. */
    @Composable
    fun problem(text: String) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SfLabel(text, "exclamationmark.circle.fill", 14f, Theme.amber, weight = W.medium)
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(Theme.panelStrong, RoundedCornerShape(Theme.radiusSmall))
                    .tap {
                        releaseAsk = null
                        planAsk = store.plan(repo)
                    }
                    .padding(vertical = 12.dp),
                horizontalArrangement = Arrangement.Center,
            ) {
                SfLabel("Look again", "arrow.clockwise", 14f, Theme.text, weight = W.semibold, align = Alignment.CenterVertically)
            }
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(Theme.bg)
            .verticalScroll(rememberScrollState())
            .padding(Theme.pad)
            .padding(top = 8.dp)
            .navigationBarsPadding(),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // The head
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Orb(repo.emoji, repo.project ?: repo.repoName, repo.hue, Theme.lime, size = 46f)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                T(repo.repoName, 18f, Theme.text, weight = W.semibold, lines = 1)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    T(repo.from, 14f, Theme.lime, weight = W.medium, design = Design.Mono, lines = 1)
                    SfIcon("arrow.right", 11f, Theme.lime)
                    T(repo.to, 14f, Theme.lime, weight = W.medium, design = Design.Mono, lines = 1)
                }
            }
            Spacer(Modifier.width(4.dp))
            Pill("Release", "paperplane.fill", Theme.lime)
        }

        when {
            !repo.can -> SfLabel("Releasing from the phone is off: MailPilot, Glasses, From the phone.", "lock.fill", 13f, Theme.muted)
            plan != null -> {
                Changes(plan)
                // Confirm
                val failed = releaseAnswer?.takeIf { !it.ok }
                when {
                    releasing -> Row(
                        Modifier.fillMaxWidth().padding(vertical = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Spinner(Theme.muted)
                        T("Releasing to ${plan.to}…", 14f, Theme.muted, weight = W.medium)
                    }
                    failed != null -> problem(failed.text)
                    else -> SlideToConfirm("Slide to release to ${plan.to}", "paperplane.fill", Theme.lime) {
                        releaseAsk = store.release(repo, plan)
                    }
                }
            }
            planAnswer != null && !planAnswer.ok -> problem(planAnswer.text)
            else -> Row(
                Modifier.fillMaxWidth().padding(vertical = 28.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Spinner(Theme.muted)
                T("Looking at what ${repo.from} brings…", 14f, Theme.muted, weight = W.medium)
            }
        }
    }
}

/** What goes live: each change with its kind and its pull request, then how many commits that is. */
@Composable
private fun Changes(plan: ReleasePlan) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(Theme.panel, RoundedCornerShape(Theme.radius))
            .padding(horizontal = 14.dp, vertical = 6.dp),
    ) {
        plan.changes.forEachIndexed { index, change ->
            Row(
                Modifier.padding(vertical = 9.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.width(20.dp), contentAlignment = Alignment.Center) {
                    SfIcon(KindLook.icon(change.kind), 13f, KindLook.color(change.kind))
                }
                T(change.title, 14f, Theme.text, lines = 2, modifier = Modifier.weight(1f))
                change.n?.let { T("#$it", 12f, Theme.muted, weight = W.medium, lines = 1) }
            }
            if (index < plan.changes.size - 1) {
                Box(Modifier.fillMaxWidth().height(1.dp).background(Theme.line))
            }
        }
        if (plan.more > 0) {
            T("and ${plan.more} more", 13f, Theme.muted, modifier = Modifier.padding(top = 8.dp))
        }
        val stays = plan.stays ?: 0
        Row(
            Modifier.padding(top = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SfIcon("point.3.connected.trianglepath.dotted", 12f, Theme.faint)
            T(if (plan.ahead == 1) "1 commit" else "${plan.ahead} commits", 12f, Theme.faint, weight = W.medium, lines = 1)
            T(if (stays > 0) "· only what was accepted" else "· everything on ${plan.from}", 12f, Theme.faint, weight = W.medium, lines = 1)
        }
        if (stays > 0) {
            Row(
                Modifier.padding(top = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SfIcon("testtube.2", 12f, Theme.amber)
                T(if (stays == 1) "1 stays on ${plan.from}" else "$stays stay on ${plan.from}", 12f, Theme.amber, weight = W.medium, lines = 1)
                val held = plan.held
                if (held != null && held > 0) T("· $held wait for another", 12f, Theme.amber, weight = W.medium, lines = 1)
            }
        }
    }
}
