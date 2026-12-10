/*
 * Copyright 2026 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package androidx.compose.foundation.gestures

import androidx.compose.foundation.InternalFoundationApi
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.requireDensity
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * How far [event], a [PointerEventType.Scroll] event, scrolls a scrollable of size [bounds] at
 * this node, in pixels. It is exactly the delta that scrollable hands its nested scroll for the
 * same event. It is not projected to an axis and not reversed: a wheel turned towards the reader
 * gives a negative y, which a default vertical scrollable takes as a scroll forward.
 *
 * Returns [Offset.Zero] for any other event type.
 */
@InternalFoundationApi
fun CompositionLocalConsumerModifierNode.mouseWheelScrollDelta(
    event: PointerEvent,
    bounds: IntSize,
): Offset {
    if (event.type != PointerEventType.Scroll) return Offset.Zero
    return with(platformScrollConfig()) {
        with(requireDensity()) { calculateMouseWheelScroll(event, bounds) }
    }
}

/**
 * Follows a run of mouse wheel events by the rule a scrollable uses to end a wheel scroll, so the
 * caller hears "the wheel scroll stopped" at the moment a scrollable would.
 *
 * @param node the node the wheel events arrive at. It provides the scroll config, the density and
 *   the coroutine scope.
 * @param dispatch applies a delta the way the caller does (for example through its own nested
 *   scroll dispatcher) and returns the part that was consumed. A frame of the animation that is not
 *   consumed in full cancels the animation, as in a scrollable. By default every delta is consumed.
 */
@InternalFoundationApi
class MouseWheelScrollRun(
    private val node: CompositionLocalConsumerModifierNode,
    private val dispatch: (Offset) -> Offset = { it },
) {
    private val channel = Channel<MouseWheelScrollDelta>(capacity = Channel.UNLIMITED)
    private var receivingJob: Job? = null
    private var scrollConfig: ScrollConfig? = null
    private var stopSignal: CompletableDeferred<Unit>? = null

    /** True while a run is in progress. Snapshot state. */
    var isRunning: Boolean by mutableStateOf(false)
        private set

    /**
     * Feeds one Scroll event of the run, with the delta the caller dispatches for it. Any other
     * event type is ignored, as is any event while the node is detached.
     */
    fun onWheel(event: PointerEvent, delta: Offset) {
        if (event.type != PointerEventType.Scroll) return
        val modifierNode = node.node
        if (!modifierNode.isAttached) return
        // A scrollable takes its config once, on its first wheel event.
        val config = scrollConfig ?: node.platformScrollConfig().also { scrollConfig = it }
        channel.trySend(
            MouseWheelScrollDelta(
                value = delta,
                timeMillis = event.changes.firstOrNull()?.uptimeMillis ?: 0L,
                shouldApplyImmediately =
                    !config.isSmoothScrollingEnabled || config.isPreciseWheelScroll(event),
            )
        )
        if (receivingJob == null) {
            receivingJob = modifierNode.coroutineScope.launch {
                try {
                    while (coroutineContext.isActive) {
                        val first = channel.receive()
                        val density = node.requireDensity()
                        val threshold = with(density) { MouseWheelAnimationThreshold.toPx() }
                        val speed = with(density) { MouseWheelAnimationSpeed.toPx() }
                        followRun(first, threshold, speed)
                    }
                } finally {
                    receivingJob = null
                }
            }
        }
    }

    private suspend fun followRun(first: MouseWheelScrollDelta, threshold: Float, speed: Float) =
        with(TwoDimensionalScrollValueAdapter) {
            runMouseWheelScroll(
                firstDelta = first,
                channel = channel,
                threshold = threshold,
                speed = speed,
                trackVelocity = {},
                scroll = { block ->
                    val signal = CompletableDeferred<Unit>()
                    stopSignal = signal
                    isRunning = true
                    try {
                        block { delta -> dispatch(delta.toOffset()).toScrollValue() }
                    } finally {
                        isRunning = false
                        stopSignal = null
                        signal.complete(Unit)
                    }
                },
            )
        }

    /** Returns when the current run stops. Returns at once when no run is in progress. */
    suspend fun awaitStop() {
        if (!isRunning) return
        stopSignal?.await()
    }
}
