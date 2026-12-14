package com.audiophile.ldacplayer

import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Composer
import androidx.compose.runtime.currentComposer
import androidx.compose.ui.Modifier

@Suppress("UNCHECKED_CAST")
@Composable
fun ThemeL(art: Bitmap?, theme: ColorThemeStyle, integrate: Boolean, content: @Composable () -> Unit) {
    LegacyBridge.theme(art, theme, integrate, content as Any, currentComposer)
}

@Composable
fun CoverL(art: Bitmap?, title: String, style: AnimatedCoverStyle, playing: Boolean, e: RhythmEnergy, m: Modifier) {
    LegacyBridge.cover(art, title, style, playing, e, m, currentComposer)
}

@Composable
fun VizL(style: MusicVisualizerStyle, playing: Boolean, e: RhythmEnergy, m: Modifier) {
    LegacyBridge.viz(style, playing, e, m, currentComposer)
}
