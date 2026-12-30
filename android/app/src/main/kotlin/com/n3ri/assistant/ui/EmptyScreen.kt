package com.n3ri.assistant.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.n3ri.assistant.R

/** Placeholder until the spec has approval. It shows only that fonts and colors load. */
@Composable
fun EmptyScreen() {
    val field = FIELD_COLORS.first().day
    val ink = textOn(field)
    Column(Modifier.fillMaxSize().background(field).safeDrawingPadding().padding(18.dp)) {
        BasicText(stringResource(R.string.app_name), style = Heading.copy(color = ink, fontSize = 56.sp))
        BasicText(
            stringResource(R.string.empty_state),
            Modifier.padding(top = 12.dp),
            style = Body.copy(color = ink),
        )
    }
}
