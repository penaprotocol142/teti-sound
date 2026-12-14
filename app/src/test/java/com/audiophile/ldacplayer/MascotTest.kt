package com.audiophile.ldacplayer

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MascotTest {
    @Test fun snapAllRestsAtOpen() {
        val st = MascotState(); st.updateHour(12)
        runBlocking { st.lidR.snapTo(0.06f); st.look.snapTo(1f); st.mouthO.snapTo(1f); st.snapAll() }
        assertEquals(1f, st.lidR.value, 0.001f); assertEquals(0f, st.look.value, 0.001f); assertEquals(0f, st.mouthO.value, 0.001f)
    }
    @Test fun hourAdjustsLidsAndSmile() {
        assertEquals(1f, mascotLid(12), 0f); assertTrue(mascotLid(1) < 0.8f); assertTrue(mascotLid(23) < 0.8f)
        assertEquals(0f, mascotSmile(10), 0f); assertTrue(mascotSmile(20) > 0f)
        val st = MascotState(); st.updateHour(2); assertEquals(mascotLid(2), st.open(), 0f)
        st.sleepy = true; assertEquals(0.45f, st.open(), 0f)
    }
    @Test fun prefsLoadAndSizeIsClamped() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val prefs = ctx.getSharedPreferences("pulseldac_ultra_prefs", 0)
        prefs.edit().putBoolean("mascot_on", false).putBoolean("mascot_anim", false).putFloat("mascot_size", 500f).apply()
        MascotUi.load(prefs)
        assertFalse(MascotUi.on); assertFalse(MascotUi.anim); assertEquals(80f, MascotUi.sizeDp, 0f)
        prefs.edit().clear().apply(); MascotUi.load(prefs)
        assertTrue(MascotUi.on); assertTrue(MascotUi.anim); assertEquals(40f, MascotUi.sizeDp, 0f)
    }
    @Test fun fireOnlyWhenAnimOn() {
        MascotUi.anim = false; val n = MascotUi.evt.n; MascotUi.fire(ME.HAPPY); assertEquals(n, MascotUi.evt.n)
        MascotUi.anim = true; MascotUi.fire(ME.HAPPY); assertEquals(n + 1, MascotUi.evt.n); assertEquals(ME.HAPPY, MascotUi.evt.kind)
    }
    @Test fun shareNamesAreSafe() {
        assertEquals("a_b_c.flac", ShareFile.safeName("a/b:c.flac", "audio/flac"))
        assertEquals("audio", ShareFile.safeName("  ", null))
        assertTrue(ShareFile.safeName("x".repeat(300) + ".mp3", null).length <= 120)
    }
}
