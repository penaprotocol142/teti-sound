package com.audiophile.ldacplayer
import org.robolectric.annotation.GraphicsMode
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.graphics.asAndroidBitmap
import android.content.Context
import android.net.Uri
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class UiTest {
    @get:Rule val rule = createComposeRule()
    private fun shot(skin: Int, name: String) {
        try {
            val bmp = rule.onRoot().captureToImage().asAndroidBitmap()
            java.io.FileOutputStream("/tmp/shots/s${skin}_$name.png").use { bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        } catch (e: Throwable) { println("SHOT_FAIL $skin $name $e") }
    }
    private fun go(skin: Int, seed: Boolean, startTab: Int = 0) {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val prefs = ctx.getSharedPreferences("pulseldac_ultra_prefs", 0)
        prefs.edit().putInt("ui_skin", skin).putInt("start_tab", startTab).apply()
        if (seed) prefs.edit().putInt("lyric_active_color", -256).apply()
        UiPrefs.load(prefs)
        val tr = listOf(
            AudioTrackItem(Uri.parse("content://x/1"), "Cancion Uno", "Artista A", "Album A", "uno.flac", null),
            AudioTrackItem(Uri.parse("content://x/2"), "Cancion Dos", "Artista B", "Album B", "dos.mp3", null),
        )
        rule.mainClock.autoAdvance = false
        rule.setContent {
            UltraStudioScreen(ctx, tr, 0, true, false, 0, 30000L, 200000L, "LDAC", "ok", null,
                ColorThemeStyle.values()[0], AnimatedCoverStyle.values()[0], MusicVisualizerStyle.values()[0], InterfaceLayoutStyle.values()[0],
                true, true, false, prefs, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {})
        }
        rule.mainClock.advanceTimeBy(800)
        shot(skin, "player")
        for (n in listOf("Letras", "Efectos", "Biblioteca", "Ajustes", "Reproductor")) {
            try { rule.onNodeWithText(n).performClick() } catch (e: Throwable) { println("CLICK_FAIL $n") }
            rule.mainClock.advanceTimeBy(500)
            if (n == "Efectos" || n == "Ajustes") shot(skin, n)
        }
        println("UI_OK skin=$skin")
    }
    @Test fun tabsEfectos() = go(0, false, 2)
    @Test fun tabsAjustes() = go(0, false, 4)
    @Test fun tabsBiblioteca() = go(0, false, 3)
    @Test fun tabsLetras() = go(0, false, 1)
    @Test fun tabsAjustesNeumo() = go(2, false, 4)
    @Test fun tabsEfectosCassette() = go(5, false, 2)
    @Test fun s0() = go(0, true)
    @Test fun s1() = go(1, false)
    @Test fun s2() = go(2, false)
    @Test fun s3() = go(3, false)
    @Test fun s4() = go(4, false)
    @Test fun s5() = go(5, false)
    @Test fun s6() = go(6, false)
    @Test fun s7() = go(7, false)
    @Test fun s8() = go(8, false)
    @Test fun s9() = go(9, false)
    @Test fun s10() = go(10, false)
    private fun hub(page: Int) {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val prefs = ctx.getSharedPreferences("pulseldac_ultra_prefs", 0)
        prefs.edit().putInt("hub_page", page).putBoolean("peq_on", true).putInt("auto_mode", 1).apply()
        rule.mainClock.autoAdvance = false
        rule.setContent { SoundHub(DspState(true, true, 1f, 0f, 0f, 0f, List(5) { 0f }, "Plano"), prefs) }
        rule.mainClock.advanceTimeBy(800)
        shot(0, "hub$page")
        println("HUB_OK $page")
    }
    @Test fun hub0() = hub(0)
    @Test fun hub1() = hub(1)
    @Test fun hub2() = hub(2)
    @Test fun hub3() = hub(3)
    @Test fun hub4() = hub(4)
    @Test fun hub5() = hub(5)
    @Test fun sheet() {
        val tr = AudioTrackItem(Uri.parse("content://x/1"), "Cancion Uno", "Artista A", "Album A", "uno.flac", null)
        rule.mainClock.autoAdvance = false
        rule.setContent { TrackInfoSheet(tr) {} }
        rule.mainClock.advanceTimeBy(800)
        shot(0, "sheet")
        rule.onNodeWithText("Calidad de sonido y pista").assertExists()
        rule.onNodeWithText("Compartir").assertExists()
    }
    @Test fun restore290Backup() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val prefs = ctx.getSharedPreferences("bk_test", 0)
        val js = "{\"teti_backup\":1,\"app\":\"29.0\",\"prefs\":{\"peq_on\":{\"t\":\"b\",\"v\":true},\"peq_3_g\":{\"t\":\"f\",\"v\":4.5},\"hires_float\":{\"t\":\"b\",\"v\":false},\"auto_mode\":{\"t\":\"i\",\"v\":2},\"ui_skin\":{\"t\":\"i\",\"v\":5}}}"
        val n = Extras.restore(prefs, js)
        org.junit.Assert.assertEquals(5, n)
        org.junit.Assert.assertTrue(sB(prefs, "peq_on", false))
        org.junit.Assert.assertEquals(4.5f, sF(prefs, "peq_3_g", 0f), 0.001f)
        org.junit.Assert.assertFalse(sB(prefs, "hires_float", true))
        org.junit.Assert.assertEquals(2, sI(prefs, "auto_mode", 0))
        val rt = Extras.backupJson(prefs)
        val p2 = ctx.getSharedPreferences("bk_test2", 0)
        org.junit.Assert.assertEquals(5, Extras.restore(p2, rt))
    }
}
