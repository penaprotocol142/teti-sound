package com.audiophile.ldacplayer

import android.app.Activity
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.KeyEvent
import android.widget.RemoteViews

object MediaKeys {
    fun intent(ctx: Context, code: Int): Intent =
        Intent(Intent.ACTION_MEDIA_BUTTON).setComponent(ComponentName(ctx, PlaybackService::class.java)).putExtra(Intent.EXTRA_KEY_EVENT, KeyEvent(KeyEvent.ACTION_DOWN, code))
    fun send(ctx: Context, code: Int) {
        try { ctx.startForegroundService(intent(ctx, code)) } catch (t: Throwable) { AppLog.e("MediaKeys.send", t) }
    }
}

class TetiWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, mgr: AppWidgetManager, ids: IntArray) { for (id in ids) mgr.updateAppWidget(id, build(context)) }
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == "com.penaprotocol.tetisound.FAV") { toggleFav(context); refresh(context) } else super.onReceive(context, intent)
    }
    companion object {
        fun toggleFav(ctx: Context) {
            try {
                val p = ctx.getSharedPreferences("pulseldac_ultra_prefs", 0)
                val u = sS(p, "w_uri", ""); if (u.isBlank()) return
                val cur = (p.getStringSet("fav_uris", emptySet()) ?: emptySet()).toMutableSet()
                if (!cur.remove(u)) cur.add(u)
                p.edit().putStringSet("fav_uris", cur).apply()
            } catch (t: Throwable) { }
        }
        /** Color de la caratula para el fondo (solo Android 12+; antes queda el fondo oscuro). */
        private fun tint(ctx: Context, v: RemoteViews, p: android.content.SharedPreferences) {
            try {
                val c = p.getInt("w_color", 0)
                if (android.os.Build.VERSION.SDK_INT >= 31 && c != 0) {
                    val hsv = FloatArray(3); android.graphics.Color.colorToHSV(c, hsv); hsv[2] = (hsv[2] * 0.45f).coerceAtMost(0.45f); hsv[1] = hsv[1].coerceAtMost(0.8f)
                    v.setColorStateList(R.id.w_root, "setBackgroundTintList", android.content.res.ColorStateList.valueOf(android.graphics.Color.HSVToColor(235, hsv)))
                }
                val f = java.io.File(ctx.cacheDir, "w_art.png")
                if (f.exists()) v.setImageViewBitmap(R.id.w_art, android.graphics.BitmapFactory.decodeFile(f.path)) else v.setImageViewResource(R.id.w_art, R.mipmap.ic_launcher)
            } catch (t: Throwable) { }
        }
        fun controls(ctx: Context, v: RemoteViews, p: android.content.SharedPreferences) {
            v.setImageViewResource(R.id.w_play, if (sB(p, "w_playing", false)) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play)
            val fl = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            v.setOnClickPendingIntent(R.id.w_prev, PendingIntent.getForegroundService(ctx, 1, MediaKeys.intent(ctx, KeyEvent.KEYCODE_MEDIA_PREVIOUS), fl))
            v.setOnClickPendingIntent(R.id.w_play, PendingIntent.getForegroundService(ctx, 2, MediaKeys.intent(ctx, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE), fl))
            v.setOnClickPendingIntent(R.id.w_next, PendingIntent.getForegroundService(ctx, 3, MediaKeys.intent(ctx, KeyEvent.KEYCODE_MEDIA_NEXT), fl))
            val open = ctx.packageManager.getLaunchIntentForPackage(ctx.packageName)
            if (open != null) v.setOnClickPendingIntent(R.id.w_open, PendingIntent.getActivity(ctx, 4, open, fl))
            tint(ctx, v, p)
        }
        fun build2(ctx: Context): RemoteViews {
            val p = ctx.getSharedPreferences("pulseldac_ultra_prefs", 0)
            val v = RemoteViews(ctx.packageName, R.layout.widget_teti2)
            v.setTextViewText(R.id.w_title, sS(p, "w_title", "").ifBlank { "Teti Sound" })
            v.setTextViewText(R.id.w_artist, sS(p, "w_artist", ""))
            val u = sS(p, "w_uri", "")
            val isFav = u.isNotBlank() && (p.getStringSet("fav_uris", emptySet()) ?: emptySet()).contains(u)
            v.setImageViewResource(R.id.w_fav, if (isFav) R.drawable.ic_heart_on else R.drawable.ic_heart_off)
            v.setOnClickPendingIntent(R.id.w_fav, PendingIntent.getBroadcast(ctx, 5, Intent(ctx, TetiWidget::class.java).setAction("com.penaprotocol.tetisound.FAV"), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
            controls(ctx, v, p)
            return v
        }
        fun build(ctx: Context): RemoteViews {
            val p = ctx.getSharedPreferences("pulseldac_ultra_prefs", 0)
            val v = RemoteViews(ctx.packageName, R.layout.widget_teti)
            val t = sS(p, "w_title", "").ifBlank { "Teti Sound" }
            v.setTextViewText(R.id.w_title, t)
            v.setTextViewText(R.id.w_artist, sS(p, "w_artist", ""))
            controls(ctx, v, p)
            return v
        }
        fun refresh(ctx: Context) {
            try {
                val m = AppWidgetManager.getInstance(ctx)
                val ids = m.getAppWidgetIds(ComponentName(ctx, TetiWidget::class.java))
                for (id in ids) m.updateAppWidget(id, build(ctx))
                for (id in m.getAppWidgetIds(ComponentName(ctx, TetiWidget2::class.java))) m.updateAppWidget(id, build2(ctx))
            } catch (t: Throwable) { }
        }
    }
}

/** Atajos de pulsacion larga del icono: Play/Pausa, Efectos, Biblioteca. */
class ShortcutActivity : Activity() {
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val a = intent?.getStringExtra("a")
        val prefs = getSharedPreferences("pulseldac_ultra_prefs", 0)
        when (a) {
            "pp" -> MediaKeys.send(this, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
            "fx" -> { prefs.edit().putInt("launch_tab", 2).apply(); startMain() }
            "lib" -> { prefs.edit().putInt("launch_tab", 3).apply(); startMain() }
        }
        finish()
    }
    private fun startMain() {
        val i = packageManager.getLaunchIntentForPackage(packageName)
        if (i != null) startActivity(i)
    }
}

class TetiWidget2 : AppWidgetProvider() {
    override fun onUpdate(context: Context, mgr: AppWidgetManager, ids: IntArray) { for (id in ids) mgr.updateAppWidget(id, TetiWidget.build2(context)) }
}
