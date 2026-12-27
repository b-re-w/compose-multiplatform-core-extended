/*
 * The window takes an icon whose pixels are more than one X request may carry, and goes on,
 * played against x11_window.c itself. What the server then holds is checked in
 * linux-shared/c/test/x11_icon_test.c.
 *
 * Xlib's own error handler is left in place, so a refused request ends this test and fails it.
 * Needs a display (CI runs it under Xvfb). Exit status 0 means every check passed.
 */
#include "../../c/x11_window.c"

int main(void) {
    struct dxc_native_window w;
    if (dxc_native_window_open("icon", 320, 240, &w) != 0) {
        fprintf(stderr, "FAIL: no window\n");
        return 1;
    }
    const int32_t side = 2048;
    uint8_t *rgba = (uint8_t *)malloc((size_t)side * (size_t)side * 4);
    if (rgba == NULL) return 1;
    memset(rgba, 255, (size_t)side * (size_t)side * 4);
    dxc_native_set_icon(rgba, side, side);
    free(rgba);
    for (int i = 0; i < 10; i++) dxc_native_pump(0.01);
    XSync(dxc_display, False);

    Display *peer = XOpenDisplay(NULL);
    if (peer == NULL) return 1;
    Atom type = None;
    int format = 0;
    unsigned long items = 0, after = 0;
    unsigned char *data = NULL;
    XGetWindowProperty(peer, dxc_window, XInternAtom(peer, "_NET_WM_ICON", False), 0, 2, False,
                       XA_CARDINAL, &type, &format, &items, &after, &data);
    if (data == NULL || items != 2 || ((unsigned long *)data)[0] != 256 || ((unsigned long *)data)[1] != 256) {
        fprintf(stderr, "FAIL: another client does not read an icon of 256 by 256\n");
        return 1;
    }
    XFree(data);
    XCloseDisplay(peer);
    printf("icon: every check passed\n");
    return 0;
}
