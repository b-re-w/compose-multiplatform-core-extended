/*
 * Native view slots in the GraalVM X11 window, the part that is this window's: how its pump hears
 * a slot's windows (docs/graalvm-linux-native-views.md). The X requests themselves are
 * linux-shared's x11_native_views.c, tested in linux-shared/c/test; here they are only called the
 * way the Kotlin side calls them, and what the Kotlin side does with the answers is
 * X11NativeViewsTest's. The cases are named as the Kotlin/Native window's LinuxNativeViewSlotTest
 * ones they match, so the two lists can be compared.
 *
 * The caller's windows are made on a second connection, as another client's are.
 *
 * Needs a display (CI runs it under Xvfb). Exit status 0 means every check passed.
 */
#include "../../c/x11_window.c"
#include "x11_native_views.h"

#include <X11/keysym.h>
#include <time.h>

static int failures;

#define CHECK(condition, message) \
    do { if (!(condition)) { fprintf(stderr, "FAIL: %s: %s\n", current, message); failures++; } } while (0)

static const char *current = "";
static Display *other;

static double now_seconds(void) {
    struct timespec t;
    clock_gettime(CLOCK_MONOTONIC, &t);
    return (double)t.tv_sec + (double)t.tv_nsec / 1e9;
}

/* Pumps until the focus may have moved, or a second passes. Answers whether it may have. */
static int pump_until_focus_dirty(void) {
    double until = now_seconds() + 1.0;
    while (now_seconds() < until) {
        dxc_native_pump(0.02);
        if (dxc_native_take_focus_dirty()) return 1;
    }
    return 0;
}

static void drain(void) {
    for (int i = 0; i < 20; i++) dxc_native_pump(0.01);
    dxc_native_take_focus_dirty();
    struct dxc_event record;
    while (dxc_native_poll_event(&record)) {}
}

/* What the Kotlin side does on a dirty focus: ask the server, and tell the C what it said. */
static int read_focus(const Window *slot_windows, int count, Window *found) {
    Window focused = None;
    int answer = dxc_native_view_focus_owner(dxc_display, dxc_window, slot_windows, count, found, &focused);
    dxc_native_set_focus(answer != DXC_NATIVE_VIEW_FOCUS_OUTSIDE, answer == DXC_NATIVE_VIEW_FOCUS_WINDOW);
    return answer;
}

static Window caller_window(void) {
    Window child = XCreateSimpleWindow(other, DefaultRootWindow(other), 0, 0, 200, 120, 0, 0, 0);
    XSync(other, False);
    return child;
}

static void make_key(void) {
    XSetInputFocus(dxc_display, dxc_window, RevertToParent, CurrentTime);
    XSync(dxc_display, False);
    pump_until_focus_dirty();
    Window found = None;
    read_focus(NULL, 0, &found);
    drain();
}

static int count_kind(int kind) {
    int count = 0;
    struct dxc_event record;
    while (dxc_native_poll_event(&record)) {
        if (record.kind == kind) count++;
    }
    return count;
}

static void focus_moving_to_an_inferior_does_not_unfocus_the_window(void) {
    current = __func__;
    make_key();
    CHECK(dxc_native_window_focused() == 1, "the window is key once the server says so");
    XEvent event;
    memset(&event, 0, sizeof event);
    event.xfocus.type = FocusOut;
    event.xfocus.window = dxc_window;
    event.xfocus.mode = NotifyNormal;
    event.xfocus.detail = NotifyInferior;
    XSendEvent(dxc_display, dxc_window, False, FocusChangeMask, &event);
    XFlush(dxc_display);
    CHECK(pump_until_focus_dirty(), "the focus event says the focus may have moved");
    CHECK(dxc_native_window_focused() == 1, "an event alone does not unfocus the window");
    Window found = None;
    CHECK(read_focus(NULL, 0, &found) == DXC_NATIVE_VIEW_FOCUS_SCENE, "the server still has it on the window");
    CHECK(dxc_native_window_focused() == 1, "still key");

    /* A grab's focus events are not the focus moving. */
    event.xfocus.mode = NotifyGrab;
    XSendEvent(dxc_display, dxc_window, False, FocusChangeMask, &event);
    XFlush(dxc_display);
    CHECK(!pump_until_focus_dirty(), "a grab does not make the focus dirty");
}

static void focus_is_reported_as_the_server_moves_it(void) {
    current = __func__;
    make_key();
    Window child = caller_window();
    Window container = None;
    long mask = 0;
    CHECK(dxc_native_view_attach(dxc_display, dxc_window, child, &container, &mask) == DXC_NATIVE_VIEW_OK, "attached");
    dxc_native_view_place(dxc_display, dxc_window, child, container,
                          DXC_NATIVE_VIEW_MOVE_CONTAINER | DXC_NATIVE_VIEW_MOVE_CHILD,
                          10, 20, 200, 120, 0, 0, 200, 120, NULL, 0);
    dxc_native_view_set_visible(dxc_display, dxc_window, child, container, 1);
    XSync(dxc_display, False);
    drain();
    Window slot_windows[2] = { child, container };

    dxc_native_view_focus(dxc_display, dxc_window, child);
    CHECK(pump_until_focus_dirty(), "the slot's focus in was heard");
    Window found = None;
    CHECK(read_focus(slot_windows, 2, &found) == DXC_NATIVE_VIEW_FOCUS_WINDOW && found == child, "the slot has it");
    CHECK(dxc_native_window_focused() == 1, "the window is still key with the focus in a slot");

    dxc_native_view_focus_scene(dxc_display, dxc_window);
    CHECK(pump_until_focus_dirty(), "the focus back on the scene was heard");
    CHECK(read_focus(slot_windows, 2, &found) == DXC_NATIVE_VIEW_FOCUS_SCENE, "the scene has it");

    dxc_native_view_detach(dxc_display, dxc_window, child, container, mask, 0);
    XDestroyWindow(other, child);
    XSync(other, False);
    drain();
}

static void a_key_that_reaches_the_top_level_while_a_slot_has_the_focus_is_the_slots(void) {
    current = __func__;
    make_key();
    XEvent event;
    memset(&event, 0, sizeof event);
    event.xkey.type = KeyPress;
    event.xkey.window = dxc_window;
    event.xkey.root = DefaultRootWindow(dxc_display);
    event.xkey.keycode = XKeysymToKeycode(dxc_display, XK_a);
    event.xkey.same_screen = True;

    dxc_native_set_focus(1, 1);
    XSendEvent(dxc_display, dxc_window, False, KeyPressMask, &event);
    XFlush(dxc_display);
    for (int i = 0; i < 20; i++) dxc_native_pump(0.01);
    CHECK(count_kind(DXC_EVENT_KEY_DOWN) == 0, "a key that came up from the view is not the scene's");

    dxc_native_set_focus(1, 0);
    XSendEvent(dxc_display, dxc_window, False, KeyPressMask, &event);
    XFlush(dxc_display);
    for (int i = 0; i < 20; i++) dxc_native_pump(0.01);
    CHECK(count_kind(DXC_EVENT_KEY_DOWN) == 1, "the scene hears its own key");
}

static void the_child_keeps_its_size_when_the_clip_cuts_it_and_when_it_scrolls(void) {
    current = __func__;
    drain();
    Window child = caller_window();
    Window container = None;
    long mask = 0;
    dxc_native_view_attach(dxc_display, dxc_window, child, &container, &mask);
    dxc_native_view_set_visible(dxc_display, dxc_window, child, container, 1);
    int64_t serial = dxc_resize_serial;
    int width = dxc_width;
    int height = dxc_height;
    /* Clipped to 80 x 60 and scrolled: the child moves inside the container, and both hear it. */
    dxc_native_view_place(dxc_display, dxc_window, child, container,
                          DXC_NATIVE_VIEW_MOVE_CONTAINER | DXC_NATIVE_VIEW_MOVE_CHILD,
                          10, 20, 80, 60, -30, -15, 200, 120, NULL, 0);
    XSync(dxc_display, False);
    drain();
    XWindowAttributes attributes;
    XGetWindowAttributes(other, child, &attributes);
    CHECK(attributes.width == 200 && attributes.height == 120, "the child keeps its size");
    CHECK(attributes.x == -30 && attributes.y == -15, "the child scrolled inside its container");
    CHECK(dxc_resize_serial == serial && dxc_width == width && dxc_height == height,
          "a slot's window moving is not the window's own size");
    CHECK(!dxc_native_window_closed(), "and does not close it");
    dxc_native_view_detach(dxc_display, dxc_window, child, container, mask, 0);
    XDestroyWindow(other, child);
    XSync(other, False);
    drain();
}

static void a_destroyed_child_marks_only_its_slot_gone_and_the_process_lives(void) {
    current = __func__;
    make_key();
    Window first = caller_window();
    Window second = caller_window();
    Window first_container = None, second_container = None;
    long first_mask = 0, second_mask = 0;
    dxc_native_view_attach(dxc_display, dxc_window, first, &first_container, &first_mask);
    dxc_native_view_attach(dxc_display, dxc_window, second, &second_container, &second_mask);
    dxc_native_view_set_visible(dxc_display, dxc_window, first, first_container, 1);
    dxc_native_view_set_visible(dxc_display, dxc_window, second, second_container, 1);
    dxc_native_view_focus(dxc_display, dxc_window, first);
    XSync(dxc_display, False);
    drain();

    XDestroyWindow(other, first);
    XSync(other, False);
    CHECK(pump_until_focus_dirty(), "the child's destruction says the focus may have moved");
    CHECK(!dxc_native_window_closed(), "a child destroyed is not the window closed");
    int flags = DXC_NATIVE_VIEW_MOVE_CONTAINER | DXC_NATIVE_VIEW_MOVE_CHILD;
    CHECK(dxc_native_view_place(dxc_display, dxc_window, first, first_container, flags,
                                0, 0, 50, 50, 0, 0, 50, 50, NULL, 0) == DXC_NATIVE_VIEW_GONE, "its slot is gone");
    CHECK(dxc_native_view_focus(dxc_display, dxc_window, first) == DXC_NATIVE_VIEW_GONE, "focus on it is gone too");
    CHECK(dxc_native_view_place(dxc_display, dxc_window, second, second_container, flags,
                                60, 0, 50, 50, 0, 0, 50, 50, NULL, 0) == DXC_NATIVE_VIEW_OK, "the other slot works");
    Window slot_windows[4] = { first, first_container, second, second_container };
    Window found = None;
    CHECK(read_focus(slot_windows, 4, &found) != DXC_NATIVE_VIEW_FOCUS_OUTSIDE, "the window keeps the focus");
    dxc_native_view_detach(dxc_display, dxc_window, first, first_container, first_mask, 1);
    CHECK(dxc_native_view_detach(dxc_display, dxc_window, second, second_container, second_mask, 0) == DXC_NATIVE_VIEW_OK,
          "the other slot detaches");
    XDestroyWindow(other, second);
    XSync(other, False);
    drain();
    CHECK(!dxc_native_window_closed(), "still open");
}

int main(void) {
    struct dxc_native_window w;
    if (dxc_native_window_open("native views", 400, 300, &w) != 0) {
        fprintf(stderr, "FAIL: no window\n");
        return 1;
    }
    other = XOpenDisplay(NULL);
    if (other == NULL) {
        fprintf(stderr, "FAIL: no second connection\n");
        return 1;
    }
    dxc_x11_error_trap_install();
    drain();

    focus_moving_to_an_inferior_does_not_unfocus_the_window();
    focus_is_reported_as_the_server_moves_it();
    a_key_that_reaches_the_top_level_while_a_slot_has_the_focus_is_the_slots();
    the_child_keeps_its_size_when_the_clip_cuts_it_and_when_it_scrolls();
    a_destroyed_child_marks_only_its_slot_gone_and_the_process_lives();

    if (failures == 0) printf("native views: all passed\n");
    return failures == 0 ? 0 : 1;
}
