/*
 * Native view slots in an X11 window: the X requests, once, for both X11 windows.
 *
 * The Kotlin/Native window (native/linux) reaches these through cinterop (its x11.def compiles
 * x11_native_views.c into the klib). The GraalVM window (graalvm/graalvm-linux) compiles the same
 * file into its image and calls it with @CFunction. What a slot is asked for, and when, is
 * common's NativeViewSlots; this file only talks to the server (docs/linux-native-views.md).
 *
 * Every entry point takes the display and the top-level window whose slot it is, and runs its
 * requests inside the error trap below, so an error on a window the caller destroyed never ends
 * the process. Linking needs -lX11 and -lXext: the SHAPE calls are libXext's.
 */
#ifndef DXC_X11_NATIVE_VIEWS_H
#define DXC_X11_NATIVE_VIEWS_H

#include <X11/Xlib.h>

/* What an entry point that names a slot's windows answers. */
#define DXC_NATIVE_VIEW_OK 0
/* A BadWindow named the slot's child or container: the caller destroyed its window. The slot
   does nothing more until it is detached. A BadMatch (focus refused to a window its own client
   has just unmapped) is transient and answers OK. */
#define DXC_NATIVE_VIEW_GONE 1
/* The request sequence failed; nothing was attached. */
#define DXC_NATIVE_VIEW_FAILED (-1)

/* dxc_native_view_place's flags: which of the three it does. */
#define DXC_NATIVE_VIEW_MOVE_CONTAINER 1
#define DXC_NATIVE_VIEW_MOVE_CHILD 2
#define DXC_NATIVE_VIEW_SET_SHAPE 4

/* dxc_native_view_focus_owner's answers. */
#define DXC_NATIVE_VIEW_FOCUS_OUTSIDE 0
#define DXC_NATIVE_VIEW_FOCUS_SCENE 1
#define DXC_NATIVE_VIEW_FOCUS_WINDOW 2

/*
 * Installs the process's one X error handler, once; later calls do nothing. Errors heard outside
 * a trap go to the handler that was there before, as they always did. Every entry point below
 * installs it too, so calling this when a connection opens only makes it the first.
 */
void dxc_x11_error_trap_install(void);

/*
 * Asks the server for its SHAPE version. Answers 1 with *major and *minor set, or 0 where the
 * server has no SHAPE.
 */
int dxc_native_view_shape_version(Display *display, int *major, int *minor);

/* Whether SHAPE major.minor has the input shape native views need (1.1 or later). */
int dxc_native_view_has_input_shape(int major, int minor);

/*
 * Puts child in a new container window, a child of window, unmapped, and maps child inside it.
 * Selects FocusChangeMask on child beside this client's own mask, which *child_mask gets so
 * detach can give it back. Answers OK with *container set, or FAILED after any error, with no
 * container left behind.
 */
int dxc_native_view_attach(Display *display, Window window, Window child, Window *container, long *child_mask);

/*
 * Places a slot. With MOVE_CONTAINER the container goes to bounds (top-level pixels); with
 * MOVE_CHILD the child goes to child_x, child_y and child_width x child_height inside it; with
 * SET_SHAPE the container's bounding and input shapes become rects (x, y, width, height, four
 * ints each, container coordinates, rect_count of them). rects NULL clears the shapes, so the
 * whole container shows; rects non-NULL with rect_count 0 empties them, so nothing shows and
 * the container takes no pointer. A caller with an empty shape must pass a non-NULL rects.
 * One request per shape kind, so no shape in between is ever shown.
 */
int dxc_native_view_place(
    Display *display, Window window, Window child, Window container, int flags,
    int x, int y, int width, int height,
    int child_x, int child_y, int child_width, int child_height,
    const int *rects, int rect_count);

/* Maps or unmaps the container. */
int dxc_native_view_set_visible(Display *display, Window window, Window child, Window container, int visible);

/* Gives child the input focus (RevertToParent). */
int dxc_native_view_focus(Display *display, Window window, Window child);

/* Gives window, the top level, the input focus. */
int dxc_native_view_focus_scene(Display *display, Window window);

/*
 * Takes a slot out: unless child_gone, unmaps child, gives it back child_mask and reparents it to
 * the root, unmapped, for the caller still owns it; then destroys the container.
 */
int dxc_native_view_detach(Display *display, Window window, Window child, Window container, long child_mask, int child_gone);

/* Stacks the containers, top first. Only their order among themselves matters. */
int dxc_native_view_restack(Display *display, Window window, const Window *containers, int count);

/*
 * Where the server's input focus is: OUTSIDE (no window, PointerRoot, or not under window),
 * SCENE (window itself), or WINDOW with *found set to the first of slot_windows (the slots'
 * children and containers, count of them) met walking up from the focus window. *focused gets
 * the focus window itself.
 */
int dxc_native_view_focus_owner(Display *display, Window window, const Window *slot_windows, int count, Window *found, Window *focused);

#endif
