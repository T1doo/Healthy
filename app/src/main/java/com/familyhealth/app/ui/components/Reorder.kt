package com.familyhealth.app.ui.components

import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.launch

/**
 * A column whose rows can be reordered: long-press a row, it lifts with a soft shadow and a
 * buzz, then follows the finger while the others slide out of its way. Letting go drops it
 * into place and reports the new order once, through [onReorder].
 *
 * Rows keep their own taps; a tap that ends a drag is swallowed (see [ReorderScope.justDropped]).
 */
@Composable
fun <T> ReorderColumn(
    items: List<T>,
    key: (T) -> Any,
    onReorder: (List<T>) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    row: @Composable ReorderScope.(item: T, lifted: Boolean) -> Unit,
) {
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val order = remember { mutableStateListOf<T>() }
    var dragging by remember { mutableStateOf<Any?>(null) }
    // Follow the data whenever nobody is dragging (a check-in, an item switched off, a sync).
    if (dragging == null && order.toList() != items) {
        order.clear(); order.addAll(items)
    }
    val heights = remember { mutableStateMapOf<Any, Int>() }
    val shifts = remember { mutableMapOf<Any, Animatable<Float, *>>() }
    var offset by remember { mutableFloatStateOf(0f) }
    val drop = remember { Animatable(0f) }
    var droppedAt by remember { mutableStateOf(0L) }
    val latestOnReorder by rememberUpdatedState(onReorder)
    val reorderScope = remember { ReorderScope { System.currentTimeMillis() - droppedAt < 400 } }

    fun shiftOf(k: Any) = shifts.getOrPut(k) { Animatable(0f) }

    fun finish() {
        val k = dragging ?: return
        val start = offset
        scope.launch {
            drop.snapTo(start)
            offset = 0f
            drop.animateTo(0f, spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMediumLow))
            if (dragging == k) dragging = null
        }
        droppedAt = System.currentTimeMillis()
        if (order.map(key) != items.map(key)) {
            view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
            latestOnReorder(order.toList())
        }
    }

    Column(modifier) {
        order.forEach { item ->
            val k = key(item)
            key(k) {
                val lifted = dragging == k
                val lift by animateFloatAsState(if (lifted) 1f else 0f, spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMedium), label = "lift")
                val shift = remember(k) { shiftOf(k) }
                Column(
                    Modifier
                        .fillMaxWidth()
                        .zIndex(if (lifted || lift > 0.01f) 1f else 0f)
                        .onSizeChanged { heights[k] = it.height }
                        .graphicsLayer {
                            translationY = if (lifted) offset + drop.value else shift.value
                            val s = 1f + 0.03f * lift
                            scaleX = s; scaleY = s
                        }
                        .shadow((10 * lift).dp, RoundedCornerShape(14.dp), clip = false, ambientColor = Color(0x33000000), spotColor = Color(0x44000000))
                        .then(
                            if (!enabled) Modifier else Modifier.pointerInput(k) {
                                detectDragGesturesAfterLongPress(
                                    onDragStart = {
                                        scope.launch { drop.snapTo(0f) }
                                        offset = 0f
                                        dragging = k
                                        view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                                    },
                                    onDrag = { change, amount ->
                                        change.consume()
                                        offset += amount.y
                                        val i = order.indexOfFirst { key(it) == k }
                                        if (i < 0) return@detectDragGesturesAfterLongPress
                                        val myH = heights[k] ?: 0
                                        // Passed half of the row below / above: trade places with it.
                                        if (offset > 0 && i < order.lastIndex) {
                                            val nk = key(order[i + 1]); val nh = heights[nk] ?: 0
                                            if (offset > nh / 2f) {
                                                order.add(i + 1, order.removeAt(i))
                                                offset -= nh
                                                scope.launch { shiftOf(nk).snapTo(myH.toFloat()); shiftOf(nk).animateTo(0f, spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow)) }
                                                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                            }
                                        } else if (offset < 0 && i > 0) {
                                            val pk = key(order[i - 1]); val ph = heights[pk] ?: 0
                                            if (-offset > ph / 2f) {
                                                order.add(i - 1, order.removeAt(i))
                                                offset += ph
                                                scope.launch { shiftOf(pk).snapTo(-myH.toFloat()); shiftOf(pk).animateTo(0f, spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow)) }
                                                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                            }
                                        }
                                        // Do not leave the list: hold the row at either end.
                                        val first = order.firstOrNull()?.let(key) == k
                                        val last = order.lastOrNull()?.let(key) == k
                                        if (first && offset < 0) offset = maxOf(offset, -myH * 0.35f)
                                        if (last && offset > 0) offset = minOf(offset, myH * 0.35f)
                                    },
                                    onDragEnd = { finish() },
                                    onDragCancel = { finish() },
                                )
                            },
                        ),
                ) {
                    reorderScope.row(item, lifted)
                }
            }
        }
    }
}

/** What a row can ask while inside [ReorderColumn]. */
class ReorderScope(private val dropped: () -> Boolean) {
    /** True just after a drag ended, so the row can ignore the tap that let go of it. */
    fun justDropped(): Boolean = dropped()
}
