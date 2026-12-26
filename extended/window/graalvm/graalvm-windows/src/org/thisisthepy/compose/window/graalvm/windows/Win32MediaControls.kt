package org.thisisthepy.compose.window.graalvm.windows

import org.graalvm.nativeimage.StackValue
import org.graalvm.nativeimage.c.function.CFunction
import org.graalvm.nativeimage.c.function.CFunctionPointer
import org.graalvm.nativeimage.c.type.CCharPointer
import org.graalvm.nativeimage.c.type.CLongPointer
import org.graalvm.nativeimage.c.type.CTypeConversion
import org.thisisthepy.compose.window.InternalWindowApi

// The media transport controls of the shared C (windows-shared/c/win32_media_controls.c,
// dxc_media_controls_*), the same the Kotlin/Native side calls through cinterop. See
// windows-shared's README, "Media transport controls".

@CFunction("dxc_media_controls_set_wake")
private external fun mediaControlsSetWake(wake: CFunctionPointer?)

@CFunction("dxc_media_controls_start")
private external fun mediaControlsStart(): Int

@CFunction("dxc_media_controls_update")
private external fun mediaControlsUpdate(
    title: CCharPointer?,
    playing: Int,
    positionMs: Long,
    durationMs: Long,
    rate: Double,
)

@CFunction("dxc_media_controls_clear")
private external fun mediaControlsClear()

@CFunction("dxc_media_controls_next_event")
private external fun mediaControlsNextEvent(value: CLongPointer?): Int

/**
 * The window's system media transport controls: the media keys and the Now Playing flyout.
 * Every call but [setWake] belongs on the UI thread.
 */
@InternalWindowApi
object Win32MediaControls {
    /** A press: play. */
    const val PLAY = 1
    /** A press: pause. */
    const val PAUSE = 2
    /** A press: toggle. Windows sends none; kept so the numbers match the other desktops. */
    const val TOGGLE = 3
    /** A press: seek to the value, in milliseconds. */
    const val SEEK = 4
    /** A press: skip by the value, in milliseconds, negative backwards. */
    const val SKIP = 5

    /**
     * The C function the controls call, from any thread, when a press arrives, so the
     * application draws the frame that drains it; a @CEntryPoint literal. Null stops the calls.
     */
    fun setWake(wake: CFunctionPointer?) = mediaControlsSetWake(wake)

    /** Attaches to the shown window. False while there is none, or no controls; try again later. */
    fun start(): Boolean = mediaControlsStart() != 0

    /** What plays now. A [durationMs] of 0 or less is a stream that cannot be sought. */
    fun update(title: String, playing: Boolean, positionMs: Long, durationMs: Long, rate: Double) {
        CTypeConversion.toCString(title).use { text ->
            mediaControlsUpdate(text.get(), if (playing) 1 else 0, positionMs, durationMs, rate)
        }
    }

    /** Turns the controls off and clears the flyout. */
    fun clear() = mediaControlsClear()

    /** Hands every waiting press, oldest first, to [onPress] as its kind and value. */
    fun drain(onPress: (kind: Int, value: Long) -> Unit) {
        val value = StackValue.get(CLongPointer::class.java)
        while (true) {
            value.write(0L)
            val kind = mediaControlsNextEvent(value)
            if (kind == 0) return
            onPress(kind, value.read())
        }
    }
}
