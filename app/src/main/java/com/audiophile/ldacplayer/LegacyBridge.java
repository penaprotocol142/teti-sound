package com.audiophile.ldacplayer;

import android.graphics.Bitmap;
import androidx.compose.runtime.Composer;
import androidx.compose.ui.Modifier;
import kotlin.Unit;
import kotlin.jvm.functions.Function2;

/** Llama a los composables originales de la 26.0 con su firma real (con Composer). */
public final class LegacyBridge {
    private LegacyBridge() {}

    public static void theme(Bitmap art, ColorThemeStyle theme, boolean integrate, Object content, Composer c) {
        @SuppressWarnings("unchecked") Function2<Composer, Integer, Unit> f = (Function2<Composer, Integer, Unit>) content;
        StudioVisualsEngineKt.UltraStudioTheme(art, theme, integrate, f, c, 0);
    }

    public static void cover(Bitmap art, String title, AnimatedCoverStyle style, boolean playing, RhythmEnergy e, Modifier m, Composer c) {
        StudioVisualsEngineKt.AnimatedCoverArt(art, title, style, playing, e, m, c, 0, 0);
    }

    public static void viz(MusicVisualizerStyle style, boolean playing, RhythmEnergy e, Modifier m, Composer c) {
        StudioVisualsEngineKt.MusicVisualizerCanvas(style, playing, e, m, c, 0, 0);
    }

    public static void rhythm(float b, float m, float t) {
        DspBridge.INSTANCE.updateRhythmEnergy(b, m, t);
    }

    public static DspAudioProcessor proc() {
        return DspBridge.INSTANCE.getProcessor();
    }
}
