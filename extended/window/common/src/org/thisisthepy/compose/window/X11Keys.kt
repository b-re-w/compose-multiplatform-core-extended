package org.thisisthepy.compose.window

// What an X11 server calls a key and a modifier, turned into the numbering the shared reader
// (`composeKey`) understands. The numbering is AppKit's: letters and digits by where they sit
// on a board, special keys by name.
//
// One table for both X11 windows. The window that links the native image hands the keysym
// over untouched, and the Kotlin/Native window reads it from Xlib; both then ask here, so a
// key can no longer mean one thing on one path and another on the other. Plain integers
// rather than Xlib's constants, because this file is compiled for the native image and for
// Kotlin/Native and only the second has the X11 headers. The values are the ones in
// `keysymdef.h` and `X.h`, and the test names the ones that matter.

/** A key with no meaning of its own. Zero is the A key in this numbering, so it cannot be zero. */
const val NO_KEY = -1

/**
 * Whether the key is Shift and Delete alone, which cuts on every X11 desktop. The shared
 * reader has no such shortcut, so the window reports it as control and X.
 */
fun x11IsShiftDelete(keysym: Long, state: Int): Boolean =
    keysym == XK_DELETE &&
        (state and (X11_SHIFT_MASK or X11_CONTROL_MASK or X11_MOD1_MASK or X11_MOD4_MASK)) == X11_SHIFT_MASK

/**
 * Whether the keysym is one of the number pad's (`XK_KP_Space` to `XK_KP_Equal`). Which of a
 * pad key's two keysyms is meant depends on Num Lock and Shift, so a window that looked the
 * key up without them asks the server's tables again with them.
 */
fun x11IsKeypad(keysym: Long): Boolean = keysym in 0xFF80L..0xFFBDL

/** The key number for an X11 keysym, or [NO_KEY] where the key only types a character. */
fun x11KeyNumber(keysym: Long): Int {
    if (keysym in XK_LOWER_A..XK_LOWER_Z) return APPKIT_LETTERS[(keysym - XK_LOWER_A).toInt()]
    if (keysym in XK_UPPER_A..XK_UPPER_Z) return APPKIT_LETTERS[(keysym - XK_UPPER_A).toInt()]
    if (keysym in XK_ZERO..XK_NINE) return APPKIT_DIGITS[(keysym - XK_ZERO).toInt()]
    if (keysym in XK_F1..XK_F12) return APPKIT_FUNCTION_KEYS[(keysym - XK_F1).toInt()]
    if (keysym in XK_KP_ZERO..XK_KP_NINE) return APPKIT_KEYPAD_DIGITS[(keysym - XK_KP_ZERO).toInt()]
    return when (keysym) {
        XK_RETURN -> 0x24
        XK_TAB, XK_ISO_LEFT_TAB -> 0x30
        XK_SPACE -> 0x31
        XK_BACKSPACE -> 0x33
        XK_ESCAPE -> 0x35
        // Each with its second keysym, which the number pad's keys have while Num Lock is off.
        XK_DELETE, 0xFF9FL -> 0x75
        XK_INSERT, 0xFF9EL -> 0x72
        XK_LEFT, 0xFF96L -> 0x7B
        XK_RIGHT, 0xFF98L -> 0x7C
        XK_DOWN, 0xFF99L -> 0x7D
        XK_UP, 0xFF97L -> 0x7E
        XK_HOME, 0xFF95L -> 0x73
        XK_END, 0xFF9CL -> 0x77
        XK_PRIOR, 0xFF9AL -> 0x74
        XK_NEXT, 0xFF9BL -> 0x79
        XK_KP_ENTER -> AppKitKeypad.ENTER
        0xFFAAL -> AppKitKeypad.MULTIPLY
        0xFFABL -> AppKitKeypad.ADD
        0xFFACL -> AppKitKeypad.COMMA // XK_KP_Separator
        0xFFADL -> AppKitKeypad.SUBTRACT
        0xFFAEL -> AppKitKeypad.DECIMAL
        0xFFAFL -> AppKitKeypad.DIVIDE
        0xFFBDL -> AppKitKeypad.EQUALS
        0xFF7FL -> AppKitKeypad.NUM_LOCK
        XK_CAPS_LOCK -> 0x39
        // The punctuation keys, whose keysyms are the characters they type unshifted.
        0x3BL -> 0x29 // ;
        0x3DL -> 0x18 // =
        0x2CL -> 0x2B // ,
        0x2DL -> 0x1B // -
        0x2EL -> 0x2F // .
        0x2FL -> 0x2C // /
        0x60L -> 0x32 // `
        0x5BL -> 0x21 // [
        0x5CL -> 0x2A // \
        0x5DL -> 0x1E // ]
        0x27L -> 0x27 // '
        // The key beside the right Control on a PC board, which asks for the context menu.
        XK_MENU -> 0x6E
        // The modifiers, so one pressed alone reaches the scene as a key (fork #337). Meta is
        // what some layouts call the Alt keys; Super lands on Command, as its bit does.
        XK_SHIFT_L -> ModifierKeys.SHIFT
        XK_SHIFT_R -> ModifierKeys.RIGHT_SHIFT
        XK_CONTROL_L -> ModifierKeys.CONTROL
        XK_CONTROL_R -> ModifierKeys.RIGHT_CONTROL
        XK_ALT_L, XK_META_L -> ModifierKeys.OPTION
        XK_ALT_R, XK_META_R -> ModifierKeys.RIGHT_OPTION
        XK_SUPER_L -> ModifierKeys.COMMAND
        XK_SUPER_R -> ModifierKeys.RIGHT_COMMAND
        else -> NO_KEY
    }
}

/**
 * What the X11 window's records become for the scene.
 *
 * The window records what the server and the input method said as it was said: a key as a
 * keysym, a state word and the text it typed, and the preedit callbacks as they came. The two
 * windows on X11 then turn that into events with the same code, `keyEventsFor` and [ImeSession],
 * so the key and the composition mean the same on the native image and on Kotlin/Native.
 *
 * [resetInput] ends the input method's composition and answers what it kept. It is asked when
 * a button goes down while something is being composed, because a click ends the composition
 * and keeps what was typed, which is what the other desktops' input methods do.
 */
class X11Events(private val resetInput: () -> String) {
    private val pending = ArrayList<WindowEvent>()
    private val ime = ImeSession { pending += it }

    fun heard(raw: WindowEvent): List<WindowEvent> {
        pending.clear()
        when (raw.kind) {
            WindowEvent.KEY_DOWN, WindowEvent.KEY_UP -> pending += keyEventsFor(
                press = raw.kind == WindowEvent.KEY_DOWN,
                state = raw.modifiers,
                keysym = raw.keyCode.toLong() and 0xFFFFFFFFL,
                text = raw.text,
            )
            WindowEvent.PREEDIT_START -> ime.preeditStart()
            WindowEvent.PREEDIT_DRAW -> ime.preeditDraw(
                first = raw.keyCode,
                length = raw.codePoint,
                text = raw.text,
                caret = raw.x.toInt(),
            )
            WindowEvent.PREEDIT_DONE -> ime.preeditDone()
            else -> {
                if (raw.kind == WindowEvent.POINTER_DOWN && ime.composing) {
                    val kept = resetInput()
                    if (kept.isNotEmpty()) ime.commit(kept) else ime.preeditDone()
                }
                pending += raw.copy(modifiers = x11Modifiers(raw.modifiers))
            }
        }
        return ArrayList(pending)
    }

    /**
     * Makes the input method let go of what it is composing and produces no event, for a
     * field that has kept the text already ([WindowPlatform.endComposition]). The run is
     * forgotten before the method is reset, so a callback it makes from inside the reset to
     * say it is done finds nothing to end, and what it kept is not committed a second time.
     */
    fun endComposition() {
        if (!ime.composing) return
        ime.discard()
        resetInput()
    }
}

/**
 * The four modifier bits the shared reader uses, which are the ones an NSEvent carries, from
 * the state word an X11 event carries. Super is the key a Linux desktop puts where macOS puts
 * Command, so it lands in Command's bit.
 */
fun x11Modifiers(state: Int): Int =
    (if (state and X11_SHIFT_MASK != 0) 1 shl 17 else 0) or
        (if (state and X11_CONTROL_MASK != 0) 1 shl 18 else 0) or
        (if (state and X11_MOD1_MASK != 0) 1 shl 19 else 0) or
        (if (state and X11_MOD4_MASK != 0) 1 shl 20 else 0)

/** Whether the state word says a command is being typed rather than text: control, alt or super. */
fun x11IsShortcut(state: Int): Boolean =
    state and (X11_CONTROL_MASK or X11_MOD1_MASK or X11_MOD4_MASK) != 0

const val X11_SHIFT_MASK = 1 shl 0
const val X11_CONTROL_MASK = 1 shl 2
const val X11_MOD1_MASK = 1 shl 3
const val X11_MOD4_MASK = 1 shl 6

private const val XK_LOWER_A = 0x61L
private const val XK_LOWER_Z = 0x7AL
private const val XK_UPPER_A = 0x41L
private const val XK_UPPER_Z = 0x5AL
private const val XK_ZERO = 0x30L
private const val XK_NINE = 0x39L
private const val XK_SPACE = 0x20L
private const val XK_BACKSPACE = 0xFF08L
private const val XK_TAB = 0xFF09L
private const val XK_RETURN = 0xFF0DL
private const val XK_ESCAPE = 0xFF1BL
private const val XK_HOME = 0xFF50L
private const val XK_LEFT = 0xFF51L
private const val XK_UP = 0xFF52L
private const val XK_RIGHT = 0xFF53L
private const val XK_DOWN = 0xFF54L
private const val XK_PRIOR = 0xFF55L
private const val XK_NEXT = 0xFF56L
private const val XK_END = 0xFF57L
private const val XK_KP_ENTER = 0xFF8DL
private const val XK_KP_ZERO = 0xFFB0L
private const val XK_KP_NINE = 0xFFB9L
private const val XK_CAPS_LOCK = 0xFFE5L
private const val XK_DELETE = 0xFFFFL
private const val XK_INSERT = 0xFF63L
private const val XK_ISO_LEFT_TAB = 0xFE20L
private const val XK_MENU = 0xFF67L
private const val XK_SHIFT_L = 0xFFE1L
private const val XK_SHIFT_R = 0xFFE2L
private const val XK_CONTROL_L = 0xFFE3L
private const val XK_CONTROL_R = 0xFFE4L
private const val XK_META_L = 0xFFE7L
private const val XK_META_R = 0xFFE8L
private const val XK_ALT_L = 0xFFE9L
private const val XK_ALT_R = 0xFFEAL
private const val XK_SUPER_L = 0xFFEBL
private const val XK_SUPER_R = 0xFFECL
private const val XK_F1 = 0xFFBEL
private const val XK_F12 = 0xFFC9L

// a to z, then 0 to 9, each as the board numbers them.
// AppKit's key codes for A to Z in alphabetical order, 0 to 9, and F1 to F12: the shared
// numbering of the letters, which X11Keys and Win32Keys both reach by position.
internal val APPKIT_LETTERS = intArrayOf(
    0x00, 0x0B, 0x08, 0x02, 0x0E, 0x03, 0x05, 0x04, 0x22, 0x26, 0x28, 0x25, 0x2E,
    0x2D, 0x1F, 0x23, 0x0C, 0x0F, 0x01, 0x11, 0x20, 0x09, 0x0D, 0x07, 0x10, 0x06,
)
internal val APPKIT_DIGITS = intArrayOf(0x1D, 0x12, 0x13, 0x14, 0x15, 0x17, 0x16, 0x1A, 0x1C, 0x19)

/** The number pad's digits, 0 to 9 (kVK_ANSI_Keypad0 to 9). */
internal val APPKIT_KEYPAD_DIGITS = intArrayOf(0x52, 0x53, 0x54, 0x55, 0x56, 0x57, 0x58, 0x59, 0x5B, 0x5C)

/** The number pad's other keys, as AppKit numbers them (Carbon's Events.h). */
internal object AppKitKeypad {
    const val DECIMAL = 0x41
    const val MULTIPLY = 0x43
    const val ADD = 0x45

    /** Apple's pad has Clear where a PC's has Num Lock. */
    const val NUM_LOCK = 0x47
    const val DIVIDE = 0x4B
    const val ENTER = 0x4C
    const val SUBTRACT = 0x4E
    const val EQUALS = 0x51

    /** The JIS pad's comma. */
    const val COMMA = 0x5F
}

// F1 to F12. The keysyms run in order and the board's numbers do not.
internal val APPKIT_FUNCTION_KEYS = intArrayOf(
    0x7A, 0x78, 0x63, 0x76, 0x60, 0x61, 0x62, 0x64, 0x65, 0x6D, 0x67, 0x6F,
)
