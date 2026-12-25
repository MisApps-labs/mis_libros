// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 ferlagod
// Mis Libros — https://github.com/MisApps-labs/mis_libros

package com.ferlagod.mislibros.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ferlagod.mislibros.data.stats.Count
import com.ferlagod.mislibros.ui.theme.chartColor

// Gráficas hechas con cajas normales de Compose: para barras no hace falta ninguna librería.
// Cada barra lleva su número al lado, así que no hay que adivinar nada mirando un eje.

/** Lo que lee TalkBack («Terror: 4») y, si [onClick] no es null, que se pueda pulsar. */
private fun Modifier.bar(item: Count, onClick: (() -> Unit)?): Modifier =
    (if (onClick == null) this else clip(RoundedCornerShape(8.dp)).clickable(onClick = onClick)).clearAndSetSemantics {
        contentDescription = "${item.label}: ${item.count}"
        if (onClick != null) { role = Role.Button; onClick { onClick(); true } }
    }

/** Columnas, para lo que va en orden: los meses o los años. */
@Composable
fun ColumnChart(data: List<Count>, modifier: Modifier = Modifier, height: Dp = 132.dp, onClick: ((Int) -> Unit)? = null) {
    val max = data.maxOfOrNull { it.count }?.coerceAtLeast(1) ?: 1
    val color = chartColor
    Column(modifier) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            data.forEachIndexed { i, item ->
                Column(
                    // Toda la altura responde al dedo: acertar en una columna baja sería difícil.
                    Modifier.weight(1f).heightIn(min = if (onClick == null) 0.dp else height + 20.dp).bar(item, onClick?.takeIf { item.count > 0 }?.let { { it(i) } }),
                    verticalArrangement = Arrangement.Bottom,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    // Los ceros no llevan número: la columna vacía ya lo dice.
                    if (item.count > 0) Text(item.count.toString(), style = MaterialTheme.typography.labelSmall)
                    Spacer(Modifier.height(2.dp))
                    Box(
                        Modifier.widthIn(max = 24.dp).fillMaxWidth(0.72f).height(height * (item.count.toFloat() / max))
                            .background(color, RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp))
                    )
                }
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outline)
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            data.forEach {
                // Ya se ha leído arriba junto con su número.
                Text(
                    it.label.take(if (data.size > 8) 1 else 4), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center, maxLines = 1, modifier = Modifier.weight(1f).clearAndSetSemantics { }
                )
            }
        }
    }
}

/** Barras horizontales, para lo que lleva nombre: géneros, autores o sagas. */
@Composable
fun BarList(data: List<Count>, modifier: Modifier = Modifier, labelWidth: Dp = 116.dp, onClick: ((Int) -> Unit)? = null) {
    val max = data.maxOfOrNull { it.count }?.coerceAtLeast(1) ?: 1
    val color = chartColor
    // Si se puede tocar, la fila es más alta para el dedo y ya separa por sí sola.
    Column(modifier, verticalArrangement = Arrangement.spacedBy(if (onClick == null) 8.dp else 0.dp)) {
        data.forEachIndexed { i, item ->
            Row(
                Modifier.fillMaxWidth().heightIn(min = if (onClick == null) 0.dp else 44.dp).bar(item, onClick?.takeIf { item.count > 0 }?.let { { it(i) } }),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(item.label, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.width(labelWidth).padding(end = 8.dp))
                BoxWithConstraints(Modifier.weight(1f)) {
                    // Se reserva sitio a la derecha para que el número de la barra más larga quepa.
                    val room = maxWidth - 32.dp
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.width(room * (item.count.toFloat() / max)).height(16.dp).background(color, RoundedCornerShape(topEnd = 4.dp, bottomEnd = 4.dp)))
                        Text(item.count.toString(), style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(start = 6.dp))
                    }
                }
            }
        }
    }
}
