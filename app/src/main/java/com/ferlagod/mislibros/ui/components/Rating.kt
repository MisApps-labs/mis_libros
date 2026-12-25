// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 ferlagod
// Mis Libros — https://github.com/MisApps-labs/mis_libros

package com.ferlagod.mislibros.ui.components

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.StarHalf
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ferlagod.mislibros.R
import com.ferlagod.mislibros.data.export.BookLists
import com.ferlagod.mislibros.ui.theme.starColor
import kotlin.math.ceil
import kotlin.math.roundToInt

/** Cinco estrellas (llena, media o vacía) para enseñar una puntuación. */
@Composable
fun RatingStars(rating: Double, modifier: Modifier = Modifier, starSize: Dp = 16.dp) {
    // Para TalkBack las cinco son una sola cosa: sin esto leería cinco iconos o ninguno.
    val description = stringResource(R.string.de_5_estrellas, BookLists.ratingText(rating))
    Row(modifier.clearAndSetSemantics { contentDescription = description }, verticalAlignment = Alignment.CenterVertically) {
        for (i in 1..5) StarIcon(rating, i, starSize)
    }
}

@Composable
private fun StarIcon(rating: Double, i: Int, size: Dp) = Icon(
    imageVector = when {
        rating >= i -> Icons.Rounded.Star
        rating >= i - 0.5 -> Icons.AutoMirrored.Rounded.StarHalf
        else -> Icons.Rounded.StarBorder
    },
    contentDescription = null,
    tint = starColor,
    modifier = Modifier.size(size)
)

/**
 * Estrellas para puntuar: se toca o se desliza el dedo. La mitad izquierda de cada estrella es
 * medio punto. null = sin puntuar.
 */
@Composable
fun RatingInput(rating: Double?, onChange: (Double?) -> Unit, modifier: Modifier = Modifier) {
    val current by rememberUpdatedState(onChange)
    val label = stringResource(R.string.puntuacion)
    val state = if (rating == null) stringResource(R.string.sin_puntuar) else stringResource(R.string.de_5_estrellas, BookLists.ratingText(rating))
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier
                .pointerInput(Unit) {
                    fun pick(x: Float) = current((ceil(x / size.width * 10) / 2.0).coerceIn(0.5, 5.0))
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        down.consume()
                        pick(down.position.x)
                        horizontalDrag(down.id) { it.consume(); pick(it.position.x) }
                    }
                }
                .clearAndSetSemantics {
                    contentDescription = label
                    stateDescription = state
                    // Con TalkBack se cambia deslizando arriba y abajo, como cualquier barra.
                    progressBarRangeInfo = ProgressBarRangeInfo((rating ?: 0.0).toFloat(), 0f..5f, 9)
                    setProgress { v ->
                        val half = (v * 2).roundToInt() / 2.0
                        current(half.takeIf { it > 0 })
                        true
                    }
                }
        ) { for (i in 1..5) StarIcon(rating ?: 0.0, i, 44.dp) }
        Spacer(Modifier.width(12.dp))
        if (rating == null) {
            Text(stringResource(R.string.sin_puntuar), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            TextButton(onClick = { onChange(null) }) { Text(stringResource(R.string.remove)) }
        }
    }
}
