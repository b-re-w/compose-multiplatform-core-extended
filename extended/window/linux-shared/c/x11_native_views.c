/*
 * Native view slots in an X11 window, for both X11 windows. See x11_native_views.h and
 * docs/linux-native-views.md.
 *
 * Everything here runs on the thread that pumps the display, as the windows do.
 */
#include "x11_native_views.h"

#include <stdlib.h>

#include <X11/Xutil.h>
#include <X11/extensions/shape.h>

/* ---- The error trap ---------------------------------------------------------------------- */

/*
 * Xlib's default error handler exits on the first error, and a native view is a window of the
 * caller's, which the caller may destroy at any moment. Requests that may fail run between
 * trap_begin and trap_end, which hear their errors instead. Xlib has one handler for the whole
 * process, so it is installed once and every error outside a trap goes on to the one before.
 */

#define TRAP_CAPACITY 32

static int trap_installed;
static XErrorHandler trap_previous;
static int trap_active;
static int trap_count;
static unsigned char trap_codes[TRAP_CAPACITY];
static XID trap_resources[TRAP_CAPACITY];

static int trap_handler(Display *display, XErrorEvent *error) {
    if (!trap_active || error == NULL) return trap_previous != NULL ? trap_previous(display, error) : 0;
    if (trap_count < TRAP_CAPACITY) {
        trap_codes[trap_count] = error->error_code;
        trap_resources[trap_count] = error->resourceid;
    }
    trap_count++;
    return 0;
}

void dxc_x11_error_trap_install(void) {
    if (trap_installed) return;
    trap_installed = 1;
    trap_previous = XSetErrorHandler(trap_handler);
}

/* The queue is synced first, so an error of an earlier request is not taken for one of these. */
static void trap_begin(Display *display) {
    dxc_x11_error_trap_install();
    XSync(display, False);
    trap_count = 0;
    trap_active = 1;
}

/* Synced again, so every error of the trapped requests has arrived. Answers how many there were. */
static int trap_end(Display *display) {
    XSync(display, False);
    trap_active = 0;
    return trap_count;
}

/* GONE when a BadWindow named one of the slot's windows; every other error is transient. */
static int trap_end_slot(Display *display, Window child, Window container) {
    int count = trap_end(display);
    if (count > TRAP_CAPACITY) count = TRAP_CAPACITY;
    for (int i = 0; i < count; i++) {
        if (trap_codes[i] != BadWindow) continue;
        if ((child != None && trap_resources[i] == child) || (container != None && trap_resources[i] == container)) {
            return DXC_NATIVE_VIEW_GONE;
        }
    }
    return DXC_NATIVE_VIEW_OK;
}

/* ---- SHAPE ------------------------------------------------------------------------------- */

int dxc_native_view_shape_version(Display *display, int *major, int *minor) {
    int event_base = 0, error_base = 0;
    if (!XShapeQueryExtension(display, &event_base, &error_base)) return 0;
    if (!XShapeQueryVersion(display, major, minor)) return 0;
    return 1;
}

int dxc_native_view_has_input_shape(int major, int minor) {
    return major > 1 || (major == 1 && minor >= 1);
}

/* ---- Slots ------------------------------------------------------------------------------- */

int dxc_native_view_attach(Display *display, Window window, Window child, Window *container, long *child_mask) {
    *container = None;
    *child_mask = 0;
    if (window == None || child == None) return DXC_NATIVE_VIEW_FAILED;
    Window made = None;
    trap_begin(display);
    XWindowAttributes attributes;
    if (XGetWindowAttributes(display, child, &attributes)) {
        XSetWindowAttributes settings;
        /* No background, so the server paints nothing of its own where the view has not drawn. */
        settings.background_pixmap = None;
        settings.event_mask = SubstructureNotifyMask;
        made = XCreateWindow(display, window, 0, 0, 1, 1, 0, CopyFromParent, InputOutput,
                             CopyFromParent, CWBackPixmap | CWEventMask, &settings);
        *child_mask = attributes.your_event_mask;
        /* The focus is read from the server, and this is how a move into the view is heard. */
        XSelectInput(display, child, attributes.your_event_mask | FocusChangeMask);
        XUnmapWindow(display, child);
        XReparentWindow(display, child, made, 0, 0);
        /* Shown when the container is. */
        XMapWindow(display, child);
    }
    int errors = trap_end(display);
    if (made == None || errors > 0) {
        if (made != None) {
            trap_begin(display);
            XDestroyWindow(display, made);
            trap_end(display);
        }
        *child_mask = 0;
        return DXC_NATIVE_VIEW_FAILED;
    }
    *container = made;
    return DXC_NATIVE_VIEW_OK;
}

static void set_shape(Display *display, Window container, const int *rects, int rect_count) {
    static const int kinds[2] = { ShapeBounding, ShapeInput };
    XRectangle stack[32];
    XRectangle *list = stack;
    int capacity = rect_count > 0 ? rect_count : 1;
    if (rects != NULL && capacity > (int)(sizeof stack / sizeof stack[0])) {
        list = (XRectangle *)malloc(sizeof(XRectangle) * (unsigned)capacity);
        if (list == NULL) return;
    }
    if (rects != NULL) {
        for (int i = 0; i < rect_count; i++) {
            list[i].x = (short)rects[i * 4];
            list[i].y = (short)rects[i * 4 + 1];
            list[i].width = (unsigned short)rects[i * 4 + 2];
            list[i].height = (unsigned short)rects[i * 4 + 3];
        }
    }
    for (int k = 0; k < 2; k++) {
        if (rects == NULL) {
            XShapeCombineMask(display, container, kinds[k], 0, 0, None, ShapeSet);
        } else {
            XShapeCombineRectangles(display, container, kinds[k], 0, 0, list, rect_count, ShapeSet, Unsorted);
        }
    }
    if (list != stack) free(list);
}

int dxc_native_view_place(
    Display *display, Window window, Window child, Window container, int flags,
    int x, int y, int width, int height,
    int child_x, int child_y, int child_width, int child_height,
    const int *rects, int rect_count) {
    (void)window;
    trap_begin(display);
    /* A window of no size is an X error: an empty region only hides the slot. */
    if ((flags & DXC_NATIVE_VIEW_MOVE_CONTAINER) && width > 0 && height > 0) {
        XMoveResizeWindow(display, container, x, y, (unsigned)width, (unsigned)height);
    }
    if ((flags & DXC_NATIVE_VIEW_MOVE_CHILD) && child_width > 0 && child_height > 0) {
        XMoveResizeWindow(display, child, child_x, child_y, (unsigned)child_width, (unsigned)child_height);
    }
    if (flags & DXC_NATIVE_VIEW_SET_SHAPE) set_shape(display, container, rects, rect_count);
    return trap_end_slot(display, child, container);
}

int dxc_native_view_set_visible(Display *display, Window window, Window child, Window container, int visible) {
    (void)window;
    trap_begin(display);
    if (visible) XMapWindow(display, container); else XUnmapWindow(display, container);
    return trap_end_slot(display, child, container);
}

int dxc_native_view_focus(Display *display, Window window, Window child) {
    (void)window;
    trap_begin(display);
    XSetInputFocus(display, child, RevertToParent, CurrentTime);
    return trap_end_slot(display, child, None);
}

int dxc_native_view_focus_scene(Display *display, Window window) {
    if (window == None) return DXC_NATIVE_VIEW_OK;
    trap_begin(display);
    XSetInputFocus(display, window, RevertToParent, CurrentTime);
    trap_end(display);
    return DXC_NATIVE_VIEW_OK;
}

int dxc_native_view_detach(Display *display, Window window, Window child, Window container, long child_mask, int child_gone) {
    (void)window;
    trap_begin(display);
    if (!child_gone) {
        XUnmapWindow(display, child);
        XSelectInput(display, child, child_mask);
        /* Back to the root, unmapped: the caller still owns its window and destroys it. */
        XReparentWindow(display, child, DefaultRootWindow(display), 0, 0);
    }
    XDestroyWindow(display, container);
    return trap_end_slot(display, child, container);
}

int dxc_native_view_restack(Display *display, Window window, const Window *containers, int count) {
    (void)window;
    if (count < 2) return DXC_NATIVE_VIEW_OK;
    trap_begin(display);
    XRestackWindows(display, (Window *)containers, count);
    trap_end(display);
    return DXC_NATIVE_VIEW_OK;
}

/* The parent of at, or None at the root or for a window that is gone. */
static Window parent_of(Display *display, Window at) {
    Window root = None, parent = None, *children = NULL;
    unsigned int count = 0;
    trap_begin(display);
    Status known = XQueryTree(display, at, &root, &parent, &children, &count);
    int errors = trap_end(display);
    if (children != NULL) XFree(children);
    if (!known || errors > 0 || at == root) return None;
    return parent;
}

int dxc_native_view_focus_owner(Display *display, Window window, const Window *slot_windows, int count, Window *found, Window *focused) {
    *found = None;
    *focused = None;
    if (window == None) return DXC_NATIVE_VIEW_FOCUS_OUTSIDE;
    Window focus = None;
    int revert = 0;
    XGetInputFocus(display, &focus, &revert);
    *focused = focus;
    /* None, or PointerRoot: the keyboard follows the pointer, and no window was given it. */
    if (focus == None || focus == PointerRoot) return DXC_NATIVE_VIEW_FOCUS_OUTSIDE;
    for (Window at = focus; at != None; at = parent_of(display, at)) {
        if (at == window) return DXC_NATIVE_VIEW_FOCUS_SCENE;
        for (int i = 0; i < count; i++) {
            if (slot_windows[i] == at) {
                *found = at;
                return DXC_NATIVE_VIEW_FOCUS_WINDOW;
            }
        }
    }
    return DXC_NATIVE_VIEW_FOCUS_OUTSIDE;
}
