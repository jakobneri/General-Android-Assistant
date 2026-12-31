package com.n3ri.assistant.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.n3ri.assistant.R

/** Values of the Design Language. The table in the spec, section "Design values", is the source. */
class FieldColors(val day: Color, val evening: Color)

val FIELD_COLORS = listOf(
    FieldColors(day = Color(0xFFF7BCCB), evening = Color(0xFF9B3A57)),
    FieldColors(day = Color(0xFFB79FFF), evening = Color(0xFF5A3FB4)),
    FieldColors(day = Color(0xFF1FA97C), evening = Color(0xFF0B6549)),
    FieldColors(day = Color(0xFFFF5A36), evening = Color(0xFFA32D12)),
    FieldColors(day = Color(0xFFB4C3D0), evening = Color(0xFF33485A)),
)

/** The point is dark on day colors and light on evening colors. */
val POINT_COLOR = FieldColors(day = Color(0xFF0A0A0A), evening = Color(0xFFF4F1EA))

/** Black or white, whichever has the higher contrast on [field]. */
fun textOn(field: Color): Color {
    val luminance = field.luminance()
    val onBlack = (luminance + 0.05f) / 0.05f
    val onWhite = 1.05f / (luminance + 0.05f)
    return if (onBlack >= onWhite) Color.Black else Color.White
}

val Heading = TextStyle(
    fontFamily = FontFamily(Font(R.font.heros, FontWeight.Bold)),
    fontWeight = FontWeight.Bold,
    letterSpacing = (-0.036).em,
    lineHeight = 1.em,
)

@OptIn(ExperimentalTextApi::class)
val Body = TextStyle(
    fontFamily = FontFamily(
        Font(R.font.atkinson, FontWeight.Medium, variationSettings = FontVariation.Settings(FontVariation.weight(500))),
    ),
    fontWeight = FontWeight.Medium,
    fontSize = 17.sp,
    lineHeight = 1.5.em,
)
