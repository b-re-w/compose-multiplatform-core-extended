package org.thisisthepy.compose.window

/**
 * Marks what the window modules share among themselves and do not promise to anyone else, such
 * as [NativeViewSlots]. It is public only because the platform layers are separate modules; it
 * can change in any release.
 */
@RequiresOptIn(
    message = "Shared by the window modules among themselves; not a stable API.",
    level = RequiresOptIn.Level.ERROR,
)
@Retention(AnnotationRetention.BINARY)
@Target(
    AnnotationTarget.CLASS,
    AnnotationTarget.FUNCTION,
    AnnotationTarget.PROPERTY,
    AnnotationTarget.CONSTRUCTOR,
    AnnotationTarget.TYPEALIAS,
)
annotation class InternalWindowApi
