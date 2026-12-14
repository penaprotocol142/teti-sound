package com.audiophile.ldacplayer

/** Variante publica: SIN descargas (ningun codigo de descarga). */
object DlHook {
    const val available = false
    const val dl = ""
    const val dlList = ""
    const val tour = ""
    const val legal = "Esta versión no guarda audio. "
    @androidx.compose.runtime.Composable
    fun remember(): (List<OTrack>) -> Unit = { }
}
