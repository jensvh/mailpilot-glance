package io.github.jensvh.mailpilot.glance.ui

import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.CallMerge
import androidx.compose.material.icons.automirrored.rounded.CallSplit
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.automirrored.rounded.FormatAlignLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.StopCircle
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AltRoute
import androidx.compose.material.icons.rounded.ArrowCircleDown
import androidx.compose.material.icons.rounded.ArrowCircleUp
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CheckCircleOutline
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.DesktopWindows
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.FilterNone
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.HighlightOff
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.KeyboardDoubleArrowRight
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.NorthEast
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PauseCircle
import androidx.compose.material.icons.rounded.PhoneIphone
import androidx.compose.material.icons.rounded.PlayCircleOutline
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RemoveCircleOutline
import androidx.compose.material.icons.rounded.Dangerous
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.TripOrigin
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp

/**
 * The SF Symbols the iPhone app names, as Material icons: filled where the symbol is `.fill`, outlined where it isn't.
 * The names stay SF's, so every screen reads as its Swift original.
 */
fun sf(name: String): ImageVector = when (name) {
    "arrow.clockwise" -> Icons.Rounded.Refresh
    "arrow.down.circle" -> Icons.Rounded.ArrowCircleDown
    "arrow.right" -> Icons.AutoMirrored.Rounded.ArrowForward
    "arrow.triangle.branch" -> Icons.AutoMirrored.Rounded.CallSplit
    "arrow.triangle.merge" -> Icons.AutoMirrored.Rounded.CallMerge
    "arrow.triangle.pull" -> Icons.Rounded.AltRoute
    "arrow.up" -> Icons.Rounded.ArrowUpward
    "arrow.up.circle" -> Icons.Rounded.ArrowCircleUp
    "arrow.up.forward.app" -> Icons.AutoMirrored.Rounded.OpenInNew
    "arrow.up.right" -> Icons.Rounded.NorthEast
    "arrow.up.right.square" -> Icons.AutoMirrored.Rounded.OpenInNew
    "arrow.uturn.backward.circle" -> Icons.AutoMirrored.Rounded.Undo
    "bell.badge.fill" -> Icons.Rounded.NotificationsActive
    "bolt.fill" -> Icons.Rounded.Bolt
    "checklist" -> Icons.Rounded.Checklist
    "checkmark" -> Icons.Rounded.Check
    "checkmark.circle" -> Icons.Rounded.CheckCircleOutline
    "checkmark.circle.fill" -> Icons.Rounded.CheckCircle
    "checkmark.seal.fill" -> Icons.Rounded.Verified
    "chevron.left" -> Icons.AutoMirrored.Rounded.KeyboardArrowLeft
    "chevron.left.forwardslash.chevron.right" -> Icons.Rounded.Code
    "chevron.right" -> Icons.Rounded.ChevronRight
    "chevron.right.2" -> Icons.Rounded.KeyboardDoubleArrowRight
    "chevron.up.chevron.down" -> Icons.Rounded.UnfoldMore
    "circle" -> Icons.Rounded.RadioButtonUnchecked
    "circle.dotted" -> Icons.Rounded.TripOrigin
    "clock" -> Icons.Rounded.Schedule
    "clock.arrow.circlepath" -> Icons.Rounded.History
    "cpu" -> Icons.Rounded.Memory
    "desktopcomputer" -> Icons.Rounded.DesktopWindows
    "doc.on.doc" -> Icons.Rounded.ContentCopy
    "doc.text.fill" -> Icons.Rounded.Description
    "exclamationmark.circle.fill" -> Icons.Rounded.Error
    "exclamationmark.triangle.fill" -> Icons.Rounded.Warning
    "eyeglasses" -> Icons.Rounded.Visibility
    "gearshape.fill" -> Icons.Rounded.Settings
    "globe" -> Icons.Rounded.Language
    "info.circle" -> Icons.Outlined.Info
    "iphone" -> Icons.Rounded.PhoneIphone
    "key.fill" -> Icons.Rounded.Key
    "ladybug.fill" -> Icons.Rounded.BugReport
    "link" -> Icons.Rounded.Link
    "list.bullet" -> Icons.AutoMirrored.Rounded.List
    "lock.fill" -> Icons.Rounded.Lock
    "mic.fill" -> Icons.Rounded.Mic
    "minus.circle" -> Icons.Rounded.RemoveCircleOutline
    "paperplane.fill" -> Icons.AutoMirrored.Rounded.Send
    "pause.circle.fill" -> Icons.Rounded.PauseCircle
    "pencil.circle" -> Icons.Rounded.Edit
    "play.circle" -> Icons.Rounded.PlayCircleOutline
    "plus" -> Icons.Rounded.Add
    "point.3.connected.trianglepath.dotted" -> Icons.Rounded.Hub
    "qrcode.viewfinder" -> Icons.Rounded.QrCodeScanner
    "rectangle.on.rectangle" -> Icons.Rounded.FilterNone
    "server.rack" -> Icons.Rounded.Dns
    "shippingbox" -> Icons.Outlined.Inventory2
    "sparkles" -> Icons.Rounded.AutoAwesome
    "speaker.wave.2.fill" -> Icons.AutoMirrored.Rounded.VolumeUp
    "speedometer" -> Icons.Rounded.Speed
    "square.and.arrow.up" -> Icons.Rounded.IosShare
    "square.and.pencil" -> Icons.Outlined.EditNote
    "stop.circle" -> Icons.Outlined.StopCircle
    "stop.fill" -> Icons.Rounded.Stop
    "testtube.2" -> Icons.Rounded.Science
    "text.alignleft" -> Icons.AutoMirrored.Rounded.FormatAlignLeft
    "text.bubble.fill" -> Icons.AutoMirrored.Rounded.Chat
    "trash" -> Icons.Outlined.Delete
    "wand.and.stars" -> Icons.Rounded.AutoFixHigh
    "waveform" -> Icons.Rounded.GraphicEq
    "wrench.and.screwdriver.fill" -> Icons.Rounded.Build
    "xmark" -> Icons.Rounded.Close
    "xmark.circle" -> Icons.Rounded.HighlightOff
    "xmark.circle.fill" -> Icons.Rounded.Cancel
    "xmark.octagon.fill" -> Icons.Rounded.Dangerous
    else -> Icons.Rounded.RadioButtonUnchecked
}

/**
 * `Image(systemName:)` in a `.font(.system(size:))`: an SF symbol is about as tall as the font's capitals and a bit
 * wider; a Material icon draws in the middle 20 of its 24, so the box is a fifth larger than the point size.
 */
@Composable
fun SfIcon(name: String, size: Float, color: Color, modifier: Modifier = Modifier) {
    // Material's chevrons sit small in their square; SF's fill the line.
    val scale = if (name.startsWith("chevron.right") || name == "chevron.left") 1.7f else 1.2f
    Icon(sf(name), contentDescription = null, tint = color, modifier = modifier.size((size * scale).dp))
}
