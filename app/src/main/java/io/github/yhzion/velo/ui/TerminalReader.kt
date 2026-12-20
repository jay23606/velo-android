package io.github.yhzion.velo.ui

import android.graphics.Typeface
import android.widget.TextView
import androidx.compose.foundation.AndroidExternalSurface
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import io.github.yhzion.velo.HostConnection
import io.github.yhzion.velo.ui.theme.DialogSurface
import io.github.yhzion.velo.ui.theme.ProvideHaptics
import io.github.yhzion.velo.ui.theme.VeloTheme
import io.github.yhzion.velo.ui.theme.glass
import io.github.yhzion.velo.ui.theme.rounded

/** A selectable snapshot of one pane. Replacing the text resets Android's reading cursor. */
@Composable
internal fun TerminalReader(conn: HostConnection, block: String, label: String, onClose: () -> Unit) {
    Dialog(onDismissRequest = onClose) {
        val context = LocalContext.current
        val snapshot = remember(conn, block) { TerminalReaderSnapshot { conn.viewportText(block) } }
        val body = remember(context, snapshot) {
            TextView(context).apply {
                typeface = Typeface.MONOSPACE
                setTextIsSelectable(true)
                text = snapshot.text
            }
        }
        // This window has haptics of its own: the setting gates them here too (#309).
        ProvideHaptics {
            DialogSurface(
                title = label,
                confirmText = "Done", onConfirm = onClose,
                cancelText = "Refresh", onCancel = { if (snapshot.refresh()) body.text = snapshot.text },
            ) {
                val color = VeloTheme.surface.text.toArgb()
                AndroidView(factory = { body }, update = { it.setTextColor(color) }, modifier = Modifier.fillMaxWidth())
            }
        }
    }
}

/** A live read-only stream. Its surface's lifetime owns the subscription, including on backgrounding. */
@Composable
internal fun MinimizedTerminalView(conn: HostConnection, block: String, label: String, onClose: () -> Unit, onRestore: () -> Unit) {
    Dialog(onDismissRequest = onClose) {
        ProvideHaptics {
            DialogSurface(title = label, confirmText = "Done", onConfirm = onClose,
                cancelText = "Restore on All Devices", onCancel = onRestore) {
                val height = (LocalConfiguration.current.screenHeightDp * 0.48f).dp
                val unavailable by remember(conn, block) { derivedStateOf { conn.steady.blocks[block]?.unavailableReason } }
                val reason = unavailable
                if (reason == null) {
                    AndroidExternalSurface(Modifier.fillMaxWidth().height(height)) {
                        onSurface { surface, width, height ->
                            conn.preview(block, surface, width, height, minimized = true)
                            surface.onChanged { w, h -> conn.preview(block, surface, w, h, minimized = true) }
                            surface.onDestroyed { conn.preview(block, null, 0, 0, minimized = true) }
                        }
                    }
                } else {
                    val sizes = VeloTheme.sizes
                    Box(Modifier.fillMaxWidth().height(height).background(VeloTheme.colors.scrim).testTag("minimized-unavailable"),
                        contentAlignment = Alignment.Center) {
                        Text(paneUnavailableText(reason),
                            Modifier.padding(sizes.overlayMargin).widthIn(max = 360.dp).glass(rounded(VeloTheme.radii.card))
                                .padding(horizontal = sizes.rowPadding, vertical = sizes.menuPadding)
                                .semantics { liveRegion = LiveRegionMode.Polite },
                            color = VeloTheme.surface.onGlass, style = VeloTheme.type.body, textAlign = TextAlign.Center,
                            maxLines = 4, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}
