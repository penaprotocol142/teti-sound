package com.audiophile.ldacplayer
import org.robolectric.annotation.GraphicsMode
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.material3.Text
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class V2913Test {
    // Intento: apagar las animaciones del sistema para que Compose llegue a idle.
    @org.junit.Before fun sinAnimaciones() {
        val ctx = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        android.provider.Settings.Global.putFloat(ctx.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        android.provider.Settings.Global.putFloat(ctx.contentResolver, android.provider.Settings.Global.TRANSITION_ANIMATION_SCALE, 0f)
        android.provider.Settings.Global.putFloat(ctx.contentResolver, android.provider.Settings.Global.WINDOW_ANIMATION_SCALE, 0f)
    }
    @get:Rule val rule = createComposeRule()
    private fun shot(name: String) {
        rule.onRoot().fetchSemanticsNode(); println("COMPOSED_OK " + name)
    }
    @Test fun sprites() {
        val st = MascotState()
        rule.mainClock.autoAdvance = false
        rule.setContent {
            Column(Modifier.fillMaxSize().background(Color(0xFF223344))) {
                for (o in 1..3) Row(Modifier.weight(1f)) { for (p in 0..3) Box(Modifier.weight(1f)) { TetiSprite(st, o, p, 90.dp, false, true, MusicGenre.POP, 0.5f) { 0.5f } } }
            }
        }
        rule.mainClock.advanceTimeBy(600)
        shot("sprites")
    }
    @Test fun comic() {
        rule.mainClock.autoAdvance = false
        rule.setContent { TetiComic { } }
        rule.mainClock.advanceTimeBy(600)
        shot("comic1")
        rule.onRoot().performTouchInput { swipeLeft() }
        rule.mainClock.advanceTimeBy(1200)
        shot("comic2")
        rule.onRoot().performTouchInput { swipeLeft() }
        rule.mainClock.advanceTimeBy(1200); rule.onRoot().performTouchInput { swipeLeft() }
        rule.mainClock.advanceTimeBy(1200)
        shot("comic4")
    }
    @Test fun chips() {
        val ctx = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val prefs = ctx.getSharedPreferences("t13", 0)
        rule.mainClock.autoAdvance = false
        rule.setContent { Column(Modifier.fillMaxWidth().padding(8.dp)) { OutfitChips(prefs, 1) { } } }
        rule.mainClock.advanceTimeBy(300)
        shot("chips")
    }
}
