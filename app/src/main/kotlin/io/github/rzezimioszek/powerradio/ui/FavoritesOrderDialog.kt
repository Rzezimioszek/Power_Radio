package io.github.rzezimioszek.powerradio.ui

import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import io.github.rzezimioszek.powerradio.core.model.Station
import io.github.rzezimioszek.powerradio.core.ui.StationLogo
import io.github.rzezimioszek.powerradio.core.ui.focusHighlight
import kotlinx.coroutines.launch
import java.text.Collator
import java.util.Locale
import kotlin.math.abs
import io.github.rzezimioszek.powerradio.core.ui.R as UiR

private val RowHeight = 56.dp

/**
 * Kolejność ulubionych: na telefonie przeciąganie za uchwyt, na TV strzałki obsługiwane pilotem.
 * Ta sama kolejność obowiązuje w Android Auto oraz dla „następna/poprzednia stacja”.
 */
@Composable
internal fun FavoritesOrderDialog(stations: List<Station>, isTv: Boolean, onConfirm: (List<String>) -> Unit, onDismiss: () -> Unit) {
    var order by remember { mutableStateOf(stations) }
    var draggedId by remember { mutableStateOf<String?>(null) }
    var dragOffset by remember { mutableFloatStateOf(0f) }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val rowPx = with(LocalDensity.current) { RowHeight.toPx() }

    fun move(id: String, by: Int): Boolean {
        val from = order.indexOfFirst { it.id == id }
        val to = from + by
        if (from < 0 || to !in order.indices) return false
        // Bez tego lista „przykleja się” do przesuwanego pierwszego widocznego wiersza.
        listState.requestScrollToItem(listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset)
        order = order.toMutableList().apply { add(to, removeAt(from)) }
        // Wiersz doszedł do krawędzi okna: przewijamy listę razem z nim.
        val visible = listState.layoutInfo.visibleItemsInfo
        if (visible.isNotEmpty() && (to <= visible.first().index || to >= visible.last().index)) {
            scope.launch { listState.scrollToItem((listState.firstVisibleItemIndex + by).coerceAtLeast(0)) }
        }
        return true
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Kolejność ulubionych") },
        text = {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (isTv) "Przesuwaj stacje strzałkami." else "Przeciągnij stację za uchwyt.",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = {
                        val collator = Collator.getInstance(Locale.forLanguageTag("pl"))
                        order = order.sortedWith { a, b -> collator.compare(a.name, b.name) }
                    }) { Text("Ułóż A–Z") }
                }
                Spacer(Modifier.height(8.dp))
                LazyColumn(Modifier.heightIn(max = 440.dp).weight(1f, fill = false), state = listState) {
                    itemsIndexed(order, key = { _, station -> station.id }) { index, station ->
                        val dragged = station.id == draggedId
                        Row(
                            Modifier
                                .then(if (dragged) Modifier.zIndex(1f) else Modifier.animateItem())
                                .graphicsLayer { if (dragged) translationY = dragOffset }
                                .fillMaxWidth()
                                .height(RowHeight)
                                .semantics(mergeDescendants = !isTv) {
                                    customActions = listOf(
                                        CustomAccessibilityAction("Przesuń wyżej") { move(station.id, -1) },
                                        CustomAccessibilityAction("Przesuń niżej") { move(station.id, 1) },
                                    )
                                },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            StationLogo(station, size = 36.dp)
                            Spacer(Modifier.width(12.dp))
                            Text(station.name, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                            if (isTv) {
                                // Zawsze aktywne: wyłączony przycisk zgubiłby fokus pilota na końcu listy.
                                IconButton(onClick = { move(station.id, -1) }, modifier = Modifier.focusHighlight()) {
                                    Icon(painterResource(UiR.drawable.ic_arrow_up), contentDescription = "Przesuń wyżej: ${station.name}")
                                }
                                IconButton(onClick = { move(station.id, 1) }, modifier = Modifier.focusHighlight()) {
                                    Icon(painterResource(UiR.drawable.ic_arrow_down), contentDescription = "Przesuń niżej: ${station.name}")
                                }
                            } else {
                                val currentMove by rememberUpdatedState(::move)
                                Icon(
                                    painterResource(UiR.drawable.ic_drag_handle),
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier
                                        .pointerInput(station.id) {
                                            detectVerticalDragGestures(
                                                onDragStart = { draggedId = station.id; dragOffset = 0f },
                                                onDragEnd = { draggedId = null },
                                                onDragCancel = { draggedId = null },
                                            ) { change, amount ->
                                                change.consume()
                                                dragOffset += amount
                                                if (abs(dragOffset) > rowPx / 2) {
                                                    val step = if (dragOffset > 0) 1 else -1
                                                    dragOffset = if (currentMove(station.id, step)) dragOffset - step * rowPx else step * rowPx / 2
                                                }
                                            }
                                        }
                                        .padding(12.dp),
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onConfirm(order.map { it.id })
                onDismiss()
            }) { Text("Zapisz") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Anuluj") } },
    )
}
