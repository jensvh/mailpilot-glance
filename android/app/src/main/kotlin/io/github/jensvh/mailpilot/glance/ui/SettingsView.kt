package io.github.jensvh.mailpilot.glance.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import io.github.jensvh.mailpilot.glance.support.AppSettings
import io.github.jensvh.mailpilot.glance.support.Log
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** The ntfy app on Google Play (it has no link of its own to open it with). */
private const val NTFY_APP = "https://play.google.com/store/apps/details?id=io.heckel.ntfy"

/**
 * Pairing, the notifications, the glasses' registration, how it reads and listens, and the log. Each row says what
 * it is with an icon and a word; the longer words sit in a footnote only where they are needed.
 */
@Composable
fun SettingsView(shell: Shell, settings: AppSettings, dismiss: () -> Unit) {
    var showLog by rememberSaveable { mutableStateOf(false) }
    if (showLog) {
        LogView(back = { showLog = false })
        return
    }

    val context = LocalContext.current
    val uri = LocalUriHandler.current
    val scope = rememberCoroutineScope()
    var pasted by rememberSaveable { mutableStateOf("") }
    var confirmUnpair by remember { mutableStateOf(false) }
    var topicCopied by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().background(Theme.bg)) {
        TopBar("Settings", leading = null) {
            GlassButton(label = "Done", action = dismiss) { T("Done", 17f, Theme.accent, weight = W.semibold, lines = 1) }
        }
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(top = 45.dp, bottom = 34.dp)
                .navigationBarsPadding(),
        ) {
            // MailPilot
            Section(footer = "A code works once, for 10 minutes. Everything between this phone and MailPilot is encrypted.") {
                row {
                    Fact("link", linkColor(shell), "MailPilot") {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(8.dp).background(linkColor(shell), CircleShape))
                            T(linkWord(shell), 17f, Theme.muted, lines = 1)
                        }
                    }
                }
                if (shell.paired) {
                    val host = shell.host
                    if (!host.isNullOrEmpty()) {
                        row { Fact("desktopcomputer", Theme.cyan, "Paired with") { T(host, 17f, Theme.muted, lines = 1) } }
                    }
                    shell.deviceShort?.let { id ->
                        row { Fact("iphone", Theme.cyan, "This phone") { T(id, 14f, Theme.muted, design = Design.Mono, lines = 1) } }
                    }
                    row(action = { confirmUnpair = true }) { Name("trash", Theme.red, "Forget this pairing", words = Theme.red) }
                }
                shell.pairingNote?.let { note -> row(inset = 0.dp) { T(note, 13f, Theme.amber) } }
                row(inset = 0.dp) {
                    BasicTextField(
                        value = pasted,
                        onValueChange = { pasted = it },
                        singleLine = true,
                        textStyle = sfStyle(17f, color = Theme.text),
                        cursorBrush = SolidColor(Theme.accent),
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, keyboardType = KeyboardType.Uri),
                        modifier = Modifier.fillMaxWidth(),
                        decorationBox = { field ->
                            Box {
                                if (pasted.isEmpty()) T("Paste a pairing link", 17f, Theme.placeholder, lines = 1)
                                field()
                            }
                        },
                    )
                }
                if (pasted.isNotEmpty()) {
                    row(enabled = !shell.pairingBusy, action = {
                        shell.pair(pasted)
                        pasted = ""
                    }) {
                        Name("qrcode.viewfinder", Theme.accent, if (shell.pairingBusy) "Pairing…" else "Pair with this link", words = Theme.accent)
                    }
                }
            }

            // Notifications
            Section(
                header = "Notifications",
                footer = if (shell.notifyServer == null) {
                    "With this app closed, the ntfy app tells you when an agent waits. In ntfy: +, paste the topic, Subscribe."
                } else {
                    "With this app closed, the ntfy app tells you when an agent waits. In ntfy: +, paste the topic, Use another server, Subscribe."
                },
            ) {
                val topic = shell.notifyTopic
                if (topic != null) {
                    row {
                        Fact("bell.badge.fill", Theme.amber, "Topic") {
                            T("••••••" + topic.takeLast(4), 14f, Theme.muted, design = Design.Mono, lines = 1)
                        }
                    }
                    shell.notifyServer?.let { server ->
                        row { Fact("server.rack", Theme.amber, "Server") { T(server, 17f, Theme.muted, lines = 1) } }
                    }
                    row(action = {
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        clipboard.setPrimaryClip(ClipData.newPlainText("ntfy topic", topic))
                        topicCopied = true
                        scope.launch {
                            delay(2500)
                            topicCopied = false
                        }
                    }) {
                        Name(
                            if (topicCopied) "checkmark" else "doc.on.doc", if (topicCopied) Theme.lime else Theme.accent,
                            if (topicCopied) "Copied" else "Copy the topic", words = Theme.accent,
                        )
                    }
                    row(action = { uri.openUri(NTFY_APP) }) {
                        Name("arrow.up.right.square", Theme.accent, "ntfy on Google Play", words = Theme.accent)
                    }
                } else {
                    row(inset = 0.dp) {
                        T(if (shell.paired) "Off in MailPilot: Glasses, Notifications, Make a topic." else "Pair with MailPilot first.", 13f, Theme.muted)
                    }
                }
            }

            // Glasses
            Section(header = "Glasses", footer = "Registering needs Developer Mode in the Meta AI app: Settings, App Info, tap the version five times.") {
                row {
                    Fact("eyeglasses", Theme.violet, "Meta AI app") {
                        T(if (shell.glassesRegistered) "registered" else shell.glassesRegistration, 17f, Theme.muted, lines = 1)
                    }
                }
                if (shell.glassesInfo.isNotEmpty()) row(inset = 0.dp) { T(shell.glassesInfo, 13f, Theme.muted) }
                if (shell.glassesRegistered) {
                    row(action = { shell.unregisterGlasses() }) { Name("xmark.circle", Theme.red, "Unregister", words = Theme.red) }
                } else {
                    row(action = { shell.registerGlasses() }) { Name("arrow.up.forward.app", Theme.accent, "Register with the Meta AI app", words = Theme.accent) }
                }
                row { ToggleRow("rectangle.on.rectangle", Theme.violet, "Cards on the lens", settings.useLens) { settings.useLens = it } }
                if (shell.glassesStatus.isNotEmpty()) row(inset = 0.dp) { T(shell.glassesStatus, 13f, Theme.muted) }
            }

            // Voice
            Section(
                header = "Voice",
                footer = "Say one of a card's answers, \"later\", \"why\" or \"next\". Your own words are shown back first and go after \"send\".",
            ) {
                row {
                    MenuPicker(
                        "globe", Theme.cyan, "Language",
                        listOf("auto" to "The phone's", "en" to "English", "nl" to "Nederlands"),
                        settings.language,
                    ) { settings.language = it }
                }
                row {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(vertical = 10.dp)) {
                        Name("speedometer", Theme.cyan, "Speaking speed")
                        SpeedSlider(settings.speechRate) { settings.speechRate = it }
                    }
                }
                row { ToggleRow("speaker.wave.2.fill", Theme.cyan, "Read a new card out loud", settings.readCards) { settings.readCards = it } }
                row {
                    MenuPicker(
                        "mic.fill", Theme.cyan, "Listens for an answer",
                        listOf(5 to "5 s", 8 to "8 s", 15 to "15 s", 30 to "30 s"),
                        settings.listenSeconds,
                    ) { settings.listenSeconds = it }
                }
                row { ToggleRow("waveform", Theme.cyan, "Answer over it", settings.bargeIn) { settings.bargeIn = it } }
                val speech = shell.speechHost
                if (speech != null) {
                    row { Fact("server.rack", Theme.cyan, "Speech server") { T(speech, 17f, Theme.muted, lines = 1) } }
                    row(action = { shell.testSpeech() }) { Name("checkmark.circle", Theme.accent, "Test the speech server", words = Theme.accent) }
                    if (shell.speechCheck.isNotEmpty()) row(inset = 0.dp) { T(shell.speechCheck, 13f, Theme.muted) }
                } else {
                    row(inset = 0.dp) { T("No speech server yet: MailPilot sends it on every connect.", 13f, Theme.muted) }
                }
            }

            // Diagnostics
            Section(header = "Diagnostics", footer = "The log holds what the app did and the words it heard. No keys.") {
                row(action = { showLog = true }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f)) { Name("text.alignleft", Theme.muted, "Log") }
                        SfIcon("chevron.right", 13f, Theme.faint)
                    }
                }
                row(action = { shareLog(context) }) { Name("square.and.arrow.up", Theme.accent, "Share the log", words = Theme.accent) }
                row { Fact("info.circle", Theme.muted, "Version") { T(shell.version, 17f, Theme.muted, lines = 1) } }
            }
        }
    }

    if (confirmUnpair) {
        AlertDialog(
            onDismissRequest = { confirmUnpair = false },
            containerColor = Color(0xFF1C1C1F),
            title = { T("Forget the pairing with MailPilot?", 17f, Theme.text, weight = W.semibold) },
            text = { T("Remove this phone in MailPilot too (Glasses, Phones).", 13f, Theme.muted) },
            confirmButton = {
                Box(Modifier.tap {
                    confirmUnpair = false
                    shell.unpair()
                }.padding(12.dp)) { T("Forget", 17f, Theme.red, weight = W.semibold) }
            },
            dismissButton = {
                Box(Modifier.tap { confirmUnpair = false }.padding(12.dp)) { T("Cancel", 17f, Theme.accent) }
            },
        )
    }
}

private fun linkColor(shell: Shell): Color = when (shell.link) {
    Shell.LinkState.Online -> Theme.lime
    Shell.LinkState.Connecting, Shell.LinkState.Silent -> Theme.amber
    Shell.LinkState.Offline -> Theme.red
    Shell.LinkState.Unpaired -> Theme.faint
}

private fun linkWord(shell: Shell): String = when (shell.link) {
    Shell.LinkState.Online -> shell.pingMs?.let { "connected · $it ms" } ?: "connected"
    Shell.LinkState.Connecting -> "connecting"
    Shell.LinkState.Silent -> "no answer"
    Shell.LinkState.Offline -> "offline"
    Shell.LinkState.Unpaired -> "not paired"
}

/** Shares the log file: the provider hands out files/logs/ only. */
private fun shareLog(context: Context) {
    val file = Log.file ?: return
    val uri = runCatching { FileProvider.getUriForFile(context, "${context.packageName}.files", file) }.getOrNull() ?: return
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

// MARK: The Form, drawn by hand

/** The rows of one section, each with where its separator starts. */
private class FormRows {
    class Item(val inset: Dp, val action: (() -> Unit)?, val enabled: Boolean, val content: @Composable () -> Unit)

    val items = mutableListOf<Item>()

    /** A row; `inset` is where the line above the next row starts, measured from the row's own start. */
    fun row(inset: Dp = 34.dp, enabled: Boolean = true, action: (() -> Unit)? = null, content: @Composable () -> Unit) {
        items += Item(inset, action, enabled, content)
    }
}

private val separator = Color(0x99545458)

/** One of the Form's sections: a header over it, a rounded panel of rows, a footnote under it. */
@Composable
private fun ColumnScope.Section(header: String? = null, footer: String? = null, build: FormRows.() -> Unit) {
    val rows = FormRows().apply(build)
    if (header != null) {
        T(header, 17f, Theme.muted, weight = W.semibold, lines = 1, modifier = Modifier.padding(start = 16.dp, top = 18.dp, bottom = 9.dp))
    }
    Column(Modifier.fillMaxWidth().background(Theme.panel, RoundedCornerShape(26.dp))) {
        rows.items.forEachIndexed { index, item ->
            val above = if (index > 0) rows.items[index - 1].inset else null
            Box(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 51.dp)
                    .then(
                        if (item.action != null) {
                            Modifier
                                .alpha(if (item.enabled) 1f else 0.5f)
                                .tap(enabled = item.enabled, action = item.action)
                                .semantics(mergeDescendants = true) { role = Role.Button }
                        } else Modifier,
                    )
                    .drawBehind {
                        if (above != null) {
                            val start = (16.dp + above).toPx()
                            drawRect(separator, topLeft = Offset(start, 0f), size = Size(size.width - start - 16.dp.toPx(), 0.5.dp.toPx()))
                        }
                    }
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                contentAlignment = Alignment.CenterStart,
            ) { item.content() }
        }
    }
    if (footer != null) {
        T(footer, 13f, Theme.muted, modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 7.dp))
    }
}

/** What a row is: a small icon in its colour, then its name. Every row starts the same way, whatever it does. */
@Composable
private fun Name(icon: String, color: Color, text: String, words: Color = Theme.text) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(22.dp), contentAlignment = Alignment.Center) { SfIcon(icon, 14f, color) }
        T(text, 17f, words, lines = 1)
    }
}

/** A fact as a row: what it is, and what it says on the right. */
@Composable
private fun Fact(icon: String, color: Color, text: String, value: @Composable () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Name(icon, color, text)
        Spacer(Modifier.width(8.dp))
        Spacer(Modifier.weight(1f))
        value()
    }
}

@Composable
private fun ToggleRow(icon: String, color: Color, text: String, on: Boolean, set: (Boolean) -> Unit) {
    Row(
        Modifier.tap { set(!on) }.clearAndSetSemantics {
            contentDescription = text
            role = Role.Switch
            stateDescription = if (on) "On" else "Off"
            onClick { set(!on); true }
        },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.weight(1f)) { Name(icon, color, text) }
        Spacer(Modifier.width(8.dp))
        Switch(on)
    }
}

/** iOS's switch: a capsule in the tint when on, grey when off, with a white knob that slides. */
@Composable
private fun Switch(on: Boolean) {
    val knob by animateDpAsState(if (on) 22.dp else 2.dp, spring(dampingRatio = 0.8f, stiffness = 600f), label = "knob")
    Box(
        Modifier
            .size(51.dp, 31.dp)
            .background(if (on) Theme.accent else Color(0x52787880), CircleShape),
    ) {
        Box(
            Modifier
                .offset(x = knob, y = 2.dp)
                .size(27.dp)
                .softShadow(Color.Black.copy(alpha = 0.25f), 4.dp, 2.dp, 14.dp)
                .background(Color.White, CircleShape),
        )
    }
}

/** A menu picker: the name on the left, the choice and ⌃⌄ on the right; a tap opens the choices. */
@Composable
private fun <V> MenuPicker(icon: String, color: Color, text: String, choices: List<Pair<V, String>>, value: V, pick: (V) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val chosen = choices.firstOrNull { it.first == value }?.second ?: ""
    Row(
        Modifier.tap { open = true }.semantics(mergeDescendants = true) { role = Role.DropdownList },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.weight(1f)) { Name(icon, color, text) }
        Spacer(Modifier.width(8.dp))
        Box {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                T(chosen, 17f, Theme.muted, lines = 1)
                SfIcon("chevron.up.chevron.down", 12f, Theme.muted)
            }
            MaterialTheme(colorScheme = darkColorScheme(surface = Color(0xFF252529), surfaceContainer = Color(0xFF252529))) {
                DropdownMenu(expanded = open, onDismissRequest = { open = false }, shape = RoundedCornerShape(14.dp)) {
                    choices.forEach { (key, label) ->
                        DropdownMenuItem(
                            text = { T(label, 17f, Theme.text, lines = 1) },
                            leadingIcon = { Box(Modifier.width(18.dp)) { if (key == value) SfIcon("checkmark", 14f, Theme.text) } },
                            onClick = {
                                open = false
                                pick(key)
                            },
                        )
                    }
                }
            }
        }
    }
}

/** How fast it talks, 0.7 … 1.5 in steps of 0.05: iOS's slider, a thin track filled in the tint and a white knob. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SpeedSlider(value: Double, set: (Double) -> Unit) {
    Slider(
        value = value.toFloat(),
        onValueChange = { set((it / 0.05f).roundToInt() * 0.05) },
        valueRange = 0.7f..1.5f,
        steps = 15,
        modifier = Modifier.fillMaxWidth().height(28.dp),
        colors = SliderDefaults.colors(thumbColor = Color.White),
        thumb = {
            Box(
                Modifier
                    .size(28.dp)
                    .softShadow(Color.Black.copy(alpha = 0.25f), 4.dp, 2.dp, 14.dp)
                    .background(Color.White, CircleShape),
            )
        },
        track = { state ->
            val fraction = (state.value - state.valueRange.start) / (state.valueRange.endInclusive - state.valueRange.start)
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .drawBehind {
                        val r = CornerRadius(size.height / 2)
                        drawRoundRect(Color(0x52787880), cornerRadius = r)
                        drawRoundRect(Theme.accent, size = Size(size.width * fraction, size.height), cornerRadius = r)
                    },
            )
        },
    )
}

/** A navigation bar: its title in the middle, a button on either side. */
@Composable
private fun TopBar(title: String, leading: (@Composable () -> Unit)?, trailing: (@Composable () -> Unit)?) {
    Box(Modifier.fillMaxWidth().padding(top = 16.dp).padding(horizontal = 16.dp).height(42.dp)) {
        T(title, 17f, Theme.text, weight = W.semibold, lines = 1, modifier = Modifier.align(Alignment.Center))
        if (leading != null) Box(Modifier.align(Alignment.CenterStart)) { leading() }
        if (trailing != null) Box(Modifier.align(Alignment.CenterEnd)) { trailing() }
    }
}

/** iOS 26's toolbar button: a glassy capsule, its words or its icon in the tint. */
@Composable
private fun GlassButton(label: String, round: Boolean = false, action: () -> Unit, content: @Composable () -> Unit) {
    Box(
        Modifier
            .height(42.dp)
            .then(if (round) Modifier.width(42.dp) else Modifier)
            .background(Color.White.copy(alpha = 0.07f), CircleShape)
            .border(1.dp, Color.White.copy(alpha = 0.1f), CircleShape)
            .tap(action = action)
            .clearAndSetSemantics { contentDescription = label; role = Role.Button; onClick { action(); true } }
            .padding(horizontal = if (round) 0.dp else 16.dp),
        contentAlignment = Alignment.Center,
    ) { content() }
}

/** The app's last lines, newest first. */
@Composable
private fun LogView(back: () -> Unit) {
    val context = LocalContext.current
    Column(Modifier.fillMaxSize().background(Theme.bg)) {
        TopBar(
            "Log",
            leading = { GlassButton("Settings", round = true, action = back) { SfIcon("chevron.left", 17f, Theme.text) } },
            trailing = { GlassButton("Share", round = true, action = { shareLog(context) }) { SfIcon("square.and.arrow.up", 16f, Theme.text) } },
        )
        val lines = Log.lines.toList().asReversed()
        BoxWithConstraints(Modifier.fillMaxSize()) {
            LazyColumn(
                Modifier.fillMaxSize().navigationBarsPadding(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(12.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                itemsIndexed(lines) { _, line ->
                    T(line, 11f, Theme.muted, design = Design.Mono, modifier = Modifier.fillMaxWidth())
                }
            }
        }
    }
}
