package com.audiophile.ldacplayer

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp

/** Texto de una linea que se encoge solo hasta caber completo (para el nombre de la marca con cualquier tamano de interfaz). */
@Composable
fun AutoFitText(text: String, style: TextStyle, color: Color, modifier: Modifier = Modifier, fontWeight: FontWeight? = null) {
    var scale by remember(text, style) { mutableFloatStateOf(1f) }
    val base = if (style.fontSize == TextUnit.Unspecified) 14.sp else style.fontSize
    Text(text, modifier = modifier, color = color, fontWeight = fontWeight, maxLines = 1, softWrap = false,
        style = style.copy(fontSize = base * scale),
        onTextLayout = { r -> if (r.didOverflowWidth && scale > 0.3f) scale *= 0.9f })
}
