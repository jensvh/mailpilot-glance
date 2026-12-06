package io.github.jensvh.mailpilot.glance.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/**
 * The first screen of a phone that isn't paired yet: three steps as pictures, and a field for the pairing link when
 * the camera isn't at hand.
 */
@Composable
fun PairView(shell: Shell) {
    var pasted by rememberSaveable { mutableStateOf("") }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .safeDrawingPadding()
            .imePadding()
            .padding(horizontal = 24.dp)
            .padding(bottom = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        Box(Modifier.padding(top = 40.dp)) { OrbitArt(size = 170f) }

        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            T("Pair with MailPilot", 24f, Theme.text, weight = W.bold, design = Design.Rounded)
            T("Your agents' runs, at a glance.", 15f, Theme.muted)
        }

        Column(
            Modifier
                .fillMaxWidth()
                .background(Theme.panel, RoundedCornerShape(Theme.radius))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Step(1, "desktopcomputer", "In MailPilot: Glasses, Pair a phone")
            Step(2, "qrcode.viewfinder", "Scan the code with the camera")
            Step(3, "checkmark.seal.fill", "This app opens, paired")
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            BasicTextField(
                value = pasted,
                onValueChange = { pasted = it },
                singleLine = true,
                textStyle = sfStyle(15f, color = Theme.text),
                cursorBrush = SolidColor(Theme.accent),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, keyboardType = KeyboardType.Uri),
                modifier = Modifier.fillMaxWidth(),
                decorationBox = { field ->
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .background(Theme.panel, RoundedCornerShape(Theme.radiusSmall))
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                    ) {
                        if (pasted.isEmpty()) T("Or paste the pairing link", 15f, Theme.placeholder, lines = 1)
                        field()
                    }
                },
            )
            if (pasted.isNotEmpty() || shell.pairingBusy) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .background(Theme.accent, CircleShape)
                        .tap(enabled = !shell.pairingBusy) {
                            shell.pair(pasted)
                            pasted = ""
                        }
                        .padding(vertical = 13.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (shell.pairingBusy) Spinner(Theme.bg)
                    T(if (shell.pairingBusy) "Pairing…" else "Pair", 16f, Theme.bg, weight = W.semibold, lines = 1)
                }
            }
            shell.pairingNote?.let { note ->
                T(note, 13f, Theme.amber, align = TextAlign.Center)
            }
        }

        SfLabel("Encrypted with a key only this phone and MailPilot have", "lock.fill", 12f, Theme.faint)
    }
}

@Composable
private fun Step(number: Int, icon: String, text: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(36.dp).background(Theme.accent.copy(alpha = 0.16f), RoundedCornerShape(11.dp)),
            contentAlignment = Alignment.Center,
        ) { SfIcon(icon, 16f, Theme.accent) }
        T(text, 15f, Theme.text, weight = W.medium, modifier = Modifier.weight(1f))
        Spacer(Modifier.size(0.dp))
        T("$number", 13f, Theme.faint, weight = W.semibold, design = Design.Rounded)
    }
}
