/*
 * The error trap of x11_native_views.c, under a virtual display:
 *
 *   cc -Wall -I.. -o x11_native_views_test x11_native_views_test.c ../x11_native_views.c -lX11 -lXext
 *   xvfb-run -a ./x11_native_views_test
 *
 * - An error outside a trap still reaches the handler that was there before.
 * - A BadWindow on a slot's child answers GONE, and the process goes on.
 * - A BadMatch (focus on a child its client unmapped) answers OK: it is transient.
 * - Installing twice keeps one handler, which still chains to the first.
 */
#include <stdio.h>
#include <stdlib.h>

#include "x11_native_views.h"

static int previous_heard;
static int previous_code;

static int previous_handler(Display *display, XErrorEvent *error) {
    (void)display;
    previous_heard++;
    previous_code = error->error_code;
    return 0;
}

static int failures;

static void check(int condition, const char *what) {
    if (!condition) {
        fprintf(stderr, "FAIL: %s\n", what);
        failures++;
    }
}

int main(void) {
    Display *display = XOpenDisplay(NULL);
    if (display == NULL) {
        fprintf(stderr, "no display\n");
        return 2;
    }
    XSetErrorHandler(previous_handler);
    dxc_x11_error_trap_install();
    dxc_x11_error_trap_install();

    Window root = DefaultRootWindow(display);
    Window top = XCreateSimpleWindow(display, root, 0, 0, 300, 200, 0, 0, 0);
    XMapWindow(display, top);
    XSync(display, False);

    int major = 0, minor = 0;
    check(dxc_native_view_shape_version(display, &major, &minor) == 1, "Xvfb has SHAPE");
    check(dxc_native_view_has_input_shape(major, minor), "Xvfb has SHAPE 1.1");
    check(!dxc_native_view_has_input_shape(1, 0), "SHAPE 1.0 has no input shape");
    check(dxc_native_view_has_input_shape(2, 0), "SHAPE 2.0 has it");

    /* Outside a trap, an error goes to the handler that was there before. */
    XUnmapWindow(display, (Window)0x3fffffe);
    XSync(display, False);
    check(previous_heard == 1 && previous_code == BadWindow, "an error outside a trap reaches the previous handler");

    Window child = XCreateSimpleWindow(display, root, 0, 0, 100, 80, 0, 0, 0);
    Window container = None;
    long mask = 0;
    check(dxc_native_view_attach(display, top, child, &container, &mask) == DXC_NATIVE_VIEW_OK, "attach");
    check(container != None, "a container");
    check(dxc_native_view_place(display, top, child, container,
                                DXC_NATIVE_VIEW_MOVE_CONTAINER | DXC_NATIVE_VIEW_MOVE_CHILD,
                                10, 20, 100, 80, 0, 0, 100, 80, NULL, 0) == DXC_NATIVE_VIEW_OK, "place");
    check(dxc_native_view_set_visible(display, top, child, container, 1) == DXC_NATIVE_VIEW_OK, "show");

    /* The child's client unmaps it: focus on it is BadMatch, which is transient. */
    XUnmapWindow(display, child);
    XSync(display, False);
    check(dxc_native_view_focus(display, top, child) == DXC_NATIVE_VIEW_OK, "BadMatch is not gone");
    XMapWindow(display, child);
    XSync(display, False);

    /* The caller destroys its window under the slot: BadWindow on it is gone. */
    XDestroyWindow(display, child);
    XSync(display, False);
    check(dxc_native_view_focus(display, top, child) == DXC_NATIVE_VIEW_GONE, "BadWindow on the child is gone");
    check(dxc_native_view_place(display, top, child, container, DXC_NATIVE_VIEW_MOVE_CHILD,
                                0, 0, 0, 0, 5, 5, 100, 80, NULL, 0) == DXC_NATIVE_VIEW_GONE, "and so is a place");
    check(previous_heard == 1, "no trapped error reached the previous handler");

    check(dxc_native_view_detach(display, top, child, container, mask, 1) == DXC_NATIVE_VIEW_OK, "detach of a gone child");

    /* After the trap, errors chain again. */
    XUnmapWindow(display, (Window)0x3fffffe);
    XSync(display, False);
    check(previous_heard == 2, "errors outside a trap still chain after trapped ones");

    XDestroyWindow(display, top);
    XCloseDisplay(display);
    if (failures == 0) printf("x11_native_views_test: ok\n");
    return failures == 0 ? 0 : 1;
}
