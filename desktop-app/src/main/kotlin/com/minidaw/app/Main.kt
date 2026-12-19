package com.minidaw.app

import android.content.Context
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.input.key.*
import androidx.compose.ui.platform.Configuration
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState

/** Точка входа TreeDAW Desktop (Compose Multiplatform): окно 1440x900, нативная библиотека libminidaw (-Djava.library.path), состояние в ~/.treedaw. */
fun main() {
    installVideoFrameDecoder()
    application {
        val ui = remember { UiState(Context()) }
        LaunchedEffect(Unit) { ui.start(true); ui.startAutosave(); ui.resumeInput() }
        val shutdown = {
            runCatching { ui.autosave() }; runCatching { ui.browserStopPreview() }; runCatching { ui.midi.stop() }; runCatching { Native.nativeStop() }
        }
        Window(onCloseRequest = { shutdown(); exitApplication() }, title = "TreeDAW", state = rememberWindowState(size = DpSize(1440.dp, 900.dp)),
            onKeyEvent = { e ->
                // onKeyEvent: срабатывает, только если текстовое поле не забрало клавишу (в редакторах Space и Ctrl+Z остаются их)
                if (e.type != KeyEventType.KeyDown) false
                else if (e.isCtrlPressed || e.isMetaPressed) when (e.key) {
                    Key.Z -> { if (e.isShiftPressed) ui.redo() else ui.undo(); true }
                    Key.Y -> { ui.redo(); true }
                    Key.F -> { ui.showBrowser = true; true }
                    else -> false
                } else when (e.key) {
                    Key.Spacebar -> { ui.togglePlay(); true }
                    Key.F1 -> { Help.on = !Help.on; true }
                    Key.Escape -> if (ui.hud.full) { ui.hud.full = false; true } else false
                    else -> false
                }
            }) {
            BoxWithConstraints {
                CompositionLocalProvider(LocalConfiguration provides Configuration(maxWidth.value.toInt(), maxHeight.value.toInt())) { TreeTheme { Root(ui) } }
            }
        }
    }
}

/** Видео-дорожка: кадр из PNG-байтов (ffmpeg) -> ImageBitmap через Skia (JVM Compose Desktop). */
private fun installVideoFrameDecoder() {
    videoFrameDecoder = { bytes -> runCatching { org.jetbrains.skia.Image.makeFromEncoded(bytes).toComposeImageBitmap() }.getOrNull() }
}
