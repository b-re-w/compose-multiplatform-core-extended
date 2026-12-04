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
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.PointerInputModifierNode
import androidx.compose.ui.unit.IntSize
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope

/**
 * Records what [mouseWheelScrollDelta] answers for every pointer event that reaches its layout, and
 * feeds the Scroll events to a [MouseWheelScrollRun]. Put it before the scrollable it stands in
 * for, on the same layout, so it has the same bounds.
 */
@OptIn(InternalFoundationApi::class)
internal class MouseWheelProbe(
    /** The 1D axis the fed delta is projected to, as a 1D scrollable does. Null feeds it whole. */
    val orientation: Orientation? = Orientation.Vertical,
    val dispatch: (Offset) -> Offset = { it },
) {
    val deltas = mutableListOf<Offset>()
    val events = mutableListOf<Pair<PointerEvent, IntSize>>()
    var run: MouseWheelScrollRun? = null
        private set

    var scope: CoroutineScope? = null
        private set

    /** The delta of the last Scroll event. Later synthetic events (a Move) answer zero. */
    val lastDelta: Offset
        get() = deltas[events.indexOfLast { it.first.type == PointerEventType.Scroll }]

    internal fun attach(node: MouseWheelProbeNode) {
        run = MouseWheelScrollRun(node, dispatch)
        scope = node.coroutineScope
    }

    internal fun onEvent(node: MouseWheelProbeNode, event: PointerEvent, bounds: IntSize) {
        val delta = node.mouseWheelScrollDelta(event, bounds)
        deltas += delta
        events += event to bounds
        if (event.type == PointerEventType.Scroll) {
            run!!.onWheel(event, project(delta, orientation))
        }
    }
}

/** The 1D rule of OneDimensionalScrollValueAdapter.toScrollValue, as a caller would copy it. */
internal fun project(delta: Offset, orientation: Orientation?): Offset {
    if (orientation == null) return delta
    val isVertical = orientation == Orientation.Vertical
    val value =
        if (abs(delta.y) >= abs(delta.x)) {
            if (isVertical) delta.y else 0f
        } else {
            if (!isVertical) delta.x else 0f
        }
    return if (isVertical) Offset(0f, value) else Offset(value, 0f)
}

internal fun Modifier.mouseWheelProbe(probe: MouseWheelProbe): Modifier =
    this then MouseWheelProbeElement(probe)

private class MouseWheelProbeElement(val probe: MouseWheelProbe) :
    ModifierNodeElement<MouseWheelProbeNode>() {
    override fun create() = MouseWheelProbeNode(probe)

    override fun update(node: MouseWheelProbeNode) {}

    override fun equals(other: Any?) = other is MouseWheelProbeElement && other.probe === probe

    override fun hashCode() = probe.hashCode()
}

internal class MouseWheelProbeNode(private val probe: MouseWheelProbe) :
    Modifier.Node(), CompositionLocalConsumerModifierNode, PointerInputModifierNode {

    override fun onAttach() {
        probe.attach(this)
    }

    override fun onPointerEvent(
        pointerEvent: PointerEvent,
        pass: PointerEventPass,
        bounds: IntSize,
    ) {
        if (pass == PointerEventPass.Initial) probe.onEvent(this, pointerEvent, bounds)
    }

    override fun onCancelPointerInput() {}
}
