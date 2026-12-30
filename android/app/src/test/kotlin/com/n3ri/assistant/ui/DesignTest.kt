package com.n3ri.assistant.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertTrue
import org.junit.Test

class DesignTest {
    /** NFR-007: text on a color field has a contrast of 4.5:1 or more. */
    @Test
    fun textOnEachFieldIsReadable() {
        for (field in FIELD_COLORS.flatMap { listOf(it.day, it.evening) }) {
            assertTrue("contrast on $field", contrast(field, textOn(field)) >= 4.5f)
        }
    }

    private fun contrast(a: Color, b: Color): Float {
        val (light, dark) = listOf(a.luminance(), b.luminance()).sortedDescending()
        return (light + 0.05f) / (dark + 0.05f)
    }
}
