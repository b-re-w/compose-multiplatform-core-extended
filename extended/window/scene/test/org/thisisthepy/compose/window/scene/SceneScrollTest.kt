@file:OptIn(androidx.compose.ui.InternalComposeUiApi::class, androidx.compose.ui.ExperimentalComposeUiApi::class)

package org.thisisthepy.compose.window.scene

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asComposeCanvas
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.scene.CanvasLayersComposeScene
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.jetbrains.skia.Surface
import org.thisisthepy.compose.window.WindowEvent

/**
 * A scroll reaches the scene where the pointer is.
 *
 * The window records a scroll's travel in the fields a pointer event keeps its place in, so the
 * scene has to remember the place. It used to send every scroll to the top left corner, and the
 * scene hit-tests a scroll at its position: only what lay under the corner could scroll, which
 * in most windows is nothing that scrolls at all.
 */
class SceneScrollTest {

    private class Heard(val position: Offset, val travel: Offset)

    /** One target in the top left corner and one at (60, 60), each 30 pixels square. */
    private fun withTargets(body: (send: (WindowEvent) -> Unit, corner: List<Heard>, far: List<Heard>) -> Unit) {
        val corner = ArrayList<Heard>()
        val far = ArrayList<Heard>()
        val pointer = ScenePointer()
        val recomposer = sceneTestRecomposer()
        val scene = CanvasLayersComposeScene(
            density = Density(1f),
            size = IntSize(100, 100),
            frameRecomposer = recomposer,
        )
        fun Modifier.scrolls(into: MutableList<Heard>) = pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    if (event.type == PointerEventType.Scroll) {
                        val change = event.changes.first()
                        into += Heard(change.position, change.scrollDelta)
                    }
                }
            }
        }
        try {
            scene.setContent {
                Box(Modifier.size(30.dp).scrolls(corner))
                Box(Modifier.offset { IntOffset(60, 60) }.size(30.dp).scrolls(far))
            }
            scene.renderFrame(recomposer, Surface.makeRasterN32Premul(100, 100).canvas.asComposeCanvas(), 0L)
            body({ scene.receive(it, pointer) }, corner, far)
        } finally {
            scene.close()
            recomposer.close()
        }
    }

    private fun event(kind: Int, x: Float, y: Float) = WindowEvent(kind, x, y, 0, 0, 0, 0, "")

    @Test
    fun a_scroll_after_a_move_reaches_what_is_under_the_pointer() = withTargets { send, corner, far ->
        send(event(WindowEvent.POINTER_MOVE, 70f, 75f))
        send(event(WindowEvent.SCROLL, 0f, 3f))
        assertEquals(1, far.size, "the target under the pointer heard the scroll")
        assertEquals(Offset(10f, 15f), far[0].position, "at the pointer, in the target's own space")
        assertEquals(Offset(0f, 3f), far[0].travel, "with the travel the window sent")
        assertEquals(0, corner.size, "the target in the corner heard nothing")
    }

    @Test
    fun a_scroll_follows_the_last_press_release_or_enter_too() = withTargets { send, corner, far ->
        send(event(WindowEvent.POINTER_DOWN, 65f, 65f))
        send(event(WindowEvent.POINTER_UP, 66f, 66f))
        send(event(WindowEvent.SCROLL, 0f, -1f))
        assertEquals(listOf(Offset(6f, 6f)), far.map { it.position }, "at the release")
        send(event(WindowEvent.POINTER_EXIT, 10f, 10f))
        send(event(WindowEvent.POINTER_ENTER, 10f, 10f))
        send(event(WindowEvent.SCROLL, 0f, -1f))
        assertEquals(listOf(Offset(10f, 10f)), corner.map { it.position }, "at the enter")
        assertEquals(1, far.size, "and not at the far target again")
    }

    @Test
    fun a_scroll_before_the_window_said_where_the_pointer_is_goes_to_the_corner() = withTargets { send, corner, far ->
        send(event(WindowEvent.SCROLL, 0f, 1f))
        assertEquals(listOf(Offset.Zero), corner.map { it.position })
        assertEquals(0, far.size)
    }

    /**
     * The anchor of the direction on every platform the scene runs on: WindowEvent.SCROLL with
     * a positive y asks for what is below, so a verticalScroll column's position grows, and a
     * negative y brings it back. Each platform's scroll config in foundation answers it (the
     * desktop ones under the JVM, the macOS, Linux and Windows ones under Kotlin/Native), so a
     * config with the wrong sign fails here on that platform.
     */
    @Test
    fun a_scroll_asking_for_what_is_below_moves_a_column_forward_and_back() {
        val state = ScrollState(0)
        val recomposer = sceneTestRecomposer()
        val scene = CanvasLayersComposeScene(
            density = Density(1f),
            size = IntSize(100, 100),
            frameRecomposer = recomposer,
        )
        val canvas = Surface.makeRasterN32Premul(100, 100).canvas.asComposeCanvas()
        var time = 0L
        fun frames() = repeat(60) { scene.renderFrame(recomposer, canvas, time); time += 16_000_000L }
        val pointer = ScenePointer()
        try {
            scene.setContent {
                Column(Modifier.size(100.dp).verticalScroll(state)) {
                    Box(Modifier.size(100.dp, 4000.dp))
                }
            }
            frames()
            scene.receive(event(WindowEvent.POINTER_MOVE, 50f, 50f), pointer)
            scene.receive(event(WindowEvent.SCROLL, 0f, 3f), pointer)
            frames()
            val down = state.value
            assertTrue(down > 0, "three lines asking for what is below move the column forward, it is at $down")
            scene.receive(event(WindowEvent.SCROLL, 0f, -1f), pointer)
            frames()
            assertTrue(state.value in 1 until down, "a line asking for what is above moves it back, from $down to ${state.value}")
        } finally {
            scene.close()
            recomposer.close()
        }
    }

    /**
     * A column 100 pixels square over content 4000 tall, with the pointer over it, and a scene
     * clock both the frames and the records are timed on: every record comes 16 ms after the one
     * before (#401). Compose's fling after a lift is measured from those times.
     */
    private class Panned(
        val state: ScrollState,
        val send: (kind: Int, x: Float, y: Float) -> Unit,
        val frames: (count: Int) -> Unit,
    )

    private fun withPannedColumn(
        start: Int = 0,
        around: Modifier = Modifier,
        body: (Panned) -> Unit,
    ) {
        val state = ScrollState(start)
        val recomposer = sceneTestRecomposer()
        val scene = CanvasLayersComposeScene(
            density = Density(1f),
            size = IntSize(100, 100),
            frameRecomposer = recomposer,
        )
        val canvas = Surface.makeRasterN32Premul(100, 100).canvas.asComposeCanvas()
        var nanos = 0L
        fun frames(count: Int) = repeat(count) { scene.renderFrame(recomposer, canvas, nanos); nanos += 16_000_000L }
        val pointer = ScenePointer()
        try {
            scene.setContent {
                Column(around.size(100.dp).verticalScroll(state)) {
                    Box(Modifier.size(100.dp, 4000.dp))
                }
            }
            frames(60)
            scene.receive(event(WindowEvent.POINTER_MOVE, 50f, 50f), pointer, timeMillis = nanos / 1_000_000)
            val send = { kind: Int, x: Float, y: Float ->
                scene.receive(event(kind, x, y), pointer, timeMillis = nanos / 1_000_000)
                frames(1)
            }
            body(Panned(state, send, ::frames))
        } finally {
            scene.close()
            recomposer.close()
        }
    }

    @Test
    fun a_pan_asking_for_what_is_below_moves_a_column_with_the_fingers_and_flings_on_the_lift() =
        withPannedColumn { p ->
            p.send(WindowEvent.PAN_START, 0f, 0f)
            repeat(3) { p.send(WindowEvent.PAN_MOVE, 0f, 40f) }
            assertEquals(120, p.state.value, "three moves of 40 pixels")
            p.send(WindowEvent.PAN_END, 0f, 0f)
            p.frames(60)
            assertTrue(p.state.value > 120, "the lift flings the column on, it is at ${p.state.value}")
        }

    @Test
    fun a_pan_asking_for_what_is_above_moves_a_column_back_and_flings_on_the_lift() =
        withPannedColumn(start = 200) { p ->
            p.send(WindowEvent.PAN_START, 0f, 0f)
            repeat(3) { p.send(WindowEvent.PAN_MOVE, 0f, -40f) }
            assertEquals(80, p.state.value, "three moves of 40 pixels back from 200")
            p.send(WindowEvent.PAN_END, 0f, 0f)
            p.frames(60)
            assertTrue(p.state.value < 80, "the lift flings the column on back, it is at ${p.state.value}")
        }

    @Test
    fun a_pan_reaches_compose_as_pan_start_move_and_end_at_the_pointer() {
        val heard = ArrayList<Triple<PointerEventType, Offset, Offset>>()
        val recomposer = sceneTestRecomposer()
        val scene = CanvasLayersComposeScene(
            density = Density(1f),
            size = IntSize(100, 100),
            frameRecomposer = recomposer,
        )
        val pointer = ScenePointer()
        try {
            scene.setContent {
                Box(
                    Modifier.size(100.dp).pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                val change = event.changes.first()
                                heard += Triple(event.type, change.position, change.panOffset)
                            }
                        }
                    },
                )
            }
            scene.renderFrame(recomposer, Surface.makeRasterN32Premul(100, 100).canvas.asComposeCanvas(), 0L)
            scene.receive(event(WindowEvent.POINTER_MOVE, 30f, 70f), pointer, timeMillis = 0L)
            heard.clear()
            scene.receive(event(WindowEvent.PAN_START, 0f, 0f), pointer, timeMillis = 16L)
            scene.receive(event(WindowEvent.PAN_MOVE, 0f, 40f), pointer, timeMillis = 32L)
            scene.receive(event(WindowEvent.PAN_END, 0f, 0f), pointer, timeMillis = 48L)
            assertEquals(
                listOf(PointerEventType.PanStart, PointerEventType.PanMove, PointerEventType.PanEnd),
                heard.map { it.first },
            )
            assertEquals(listOf(Offset(30f, 70f), Offset(30f, 70f), Offset(30f, 70f)), heard.map { it.second }, "at the pointer")
            assertEquals(Offset(0f, 40f), heard[1].third, "the move's offset is the record's")
        } finally {
            scene.close()
            recomposer.close()
        }
    }

    /**
     * An edge pull reaches nested scroll, as the fork's foundation does for a trackpad since
     * #378 (option A of docs/trackpad-pan.md): the column at 0 stays, the connection above it is
     * offered the pull, and the lift is a fling.
     */
    @Test
    fun a_pan_past_the_top_reaches_nested_scroll_and_its_lift_is_a_fling() {
        val postScroll = ArrayList<Offset>()
        var preFlings = 0
        val connection = object : NestedScrollConnection {
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (available != Offset.Zero) postScroll += available
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                preFlings++
                return Velocity.Zero
            }
        }
        withPannedColumn(around = Modifier.nestedScroll(connection)) { p ->
            p.send(WindowEvent.PAN_START, 0f, 0f)
            p.send(WindowEvent.PAN_MOVE, 0f, -40f)
            p.send(WindowEvent.PAN_END, 0f, 0f)
            p.frames(10)
            assertEquals(0, p.state.value)
            assertEquals(listOf(Offset(0f, 40f)), postScroll)
            assertEquals(1, preFlings)
        }
    }

    @Test
    fun a_lone_pan_move_scrolls_through_the_start_the_scene_makes_up() = withPannedColumn { p ->
        p.send(WindowEvent.PAN_MOVE, 0f, 40f)
        assertEquals(40, p.state.value)
        p.send(WindowEvent.PAN_END, 0f, 0f)
    }

    @Test
    fun a_pan_start_with_no_end_before_it_flings_the_first_gesture() = withPannedColumn { p ->
        p.send(WindowEvent.PAN_START, 0f, 0f)
        repeat(3) { p.send(WindowEvent.PAN_MOVE, 0f, 40f) }
        p.send(WindowEvent.PAN_START, 0f, 0f)
        p.frames(60)
        assertTrue(p.state.value > 120, "the second start ended the first gesture with its fling, at ${p.state.value}")
        p.send(WindowEvent.PAN_END, 0f, 0f)
    }
}
