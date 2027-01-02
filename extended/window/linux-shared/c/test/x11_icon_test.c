/*
 * The icon an X11 window wears (x11_icon.h), under a virtual display:
 *
 *   cc -Wall -I.. -o x11_icon_test x11_icon_test.c -lX11
 *   xvfb-run -a ./x11_icon_test
 *
 * - A picture larger than a request may be does not end the process, and the server holds it at
 *   256 pixels a side.
 * - A small picture is sent as it is, and one that is not square keeps its shape.
 * - Half clear pixels keep their colour, and clear ones do not darken their neighbours.
 * - Where the server takes only small requests, the icon is made to fit one.
 *
 * Xlib's own error handler is left in place, so a refused request fails this test by ending it.
 */
#include <stdio.h>
#include <string.h>

#include "x11_icon.h"

static int failures;

static void check(int condition, const char *what) {
    if (!condition) {
        fprintf(stderr, "FAIL: %s\n", what);
        failures++;
    }
}

/* A picture whose left half is opaque red and whose right half is opaque blue. */
static uint8_t *halves(int32_t width, int32_t height) {
    uint8_t *rgba = (uint8_t *)calloc((size_t)width * (size_t)height, 4);
    if (rgba == NULL) exit(2);
    for (int32_t y = 0; y < height; y++) {
        for (int32_t x = 0; x < width; x++) {
            uint8_t *pixel = rgba + ((size_t)y * (size_t)width + (size_t)x) * 4;
            pixel[x < width / 2 ? 0 : 2] = 255;
            pixel[3] = 255;
        }
    }
    return rgba;
}

/* The word at [index] of the window's icon as the server holds it, and how many there are. */
static unsigned long held(Display *display, Window window, long index, unsigned long *count) {
    Atom type = None;
    int format = 0;
    unsigned long items = 0, after = 0, word = 0;
    unsigned char *data = NULL;
    XGetWindowProperty(display, window, XInternAtom(display, "_NET_WM_ICON", False), index, 1, False,
                       XA_CARDINAL, &type, &format, &items, &after, &data);
    /* Xlib widens each word to a long and carries its sign, so only the low half is the server's. */
    if (data != NULL && items == 1 && format == 32) word = *(unsigned long *)data & 0xFFFFFFFFul;
    if (data != NULL) XFree(data);
    *count = (unsigned long)index + items + after / 4;
    return word;
}

static void a_picture_past_the_longest_request_is_made_smaller(Display *display, Window window) {
    uint8_t *rgba = halves(2048, 2048);
    check(dxc_x11_set_icon(display, window, rgba, 2048, 2048), "the 2048 pixel picture is taken");
    free(rgba);
    XSync(display, False);
    unsigned long count = 0;
    check(held(display, window, 0, &count) == 256, "it is 256 pixels wide");
    check(held(display, window, 1, &count) == 256, "it is 256 pixels high");
    check(count == 256 * 256 + 2, "the server holds that many pixels and no more");
    check(held(display, window, 2 + 128 * 256, &count) == 0xFFFF0000ul, "the left half is red");
    check(held(display, window, 2 + 128 * 256 + 255, &count) == 0xFF0000FFul, "the right half is blue");
}

static void a_small_picture_is_sent_as_it_is(Display *display, Window window) {
    const uint8_t rgba[8] = {255, 0, 0, 255, 0, 0, 128, 128};
    check(dxc_x11_set_icon(display, window, rgba, 2, 1), "the two pixels are taken");
    XSync(display, False);
    unsigned long count = 0;
    check(held(display, window, 0, &count) == 2, "two wide");
    check(held(display, window, 1, &count) == 1, "one high");
    check(count == 4, "two pixels");
    check(held(display, window, 2, &count) == 0xFFFF0000ul, "red");
    check(held(display, window, 3, &count) == 0x800000FFul, "half clear blue, the colour straight");
}

static void a_picture_keeps_its_shape(void) {
    int32_t wide = 0, high = 0;
    dxc_x11_icon_size(1024, 512, 256, &wide, &high);
    check(wide == 256 && high == 128, "1024 by 512 is sent at 256 by 128");
    dxc_x11_icon_size(4000, 1, 256, &wide, &high);
    check(wide == 256 && high == 1, "a line keeps a pixel of height");
    dxc_x11_icon_size(256, 256, 256, &wide, &high);
    check(wide == 256 && high == 256, "256 pixels stay");
}

static void every_pixel_of_the_picture_counts(void) {
    /* Three pixels drawn as two: the middle one is half of each. */
    const uint8_t row[12] = {255, 255, 255, 255, 0, 0, 0, 255, 255, 255, 255, 255};
    check(dxc_x11_icon_pixel(row, 3, 1, 2, 1, 0, 0) == 0xFFAAAAAAul, "two thirds white, on the left");
    check(dxc_x11_icon_pixel(row, 3, 1, 2, 1, 1, 0) == 0xFFAAAAAAul, "two thirds white, on the right");
    /* A clear pixel beside a white one: half as solid, and as white. */
    const uint8_t edge[8] = {255, 255, 255, 255, 0, 0, 0, 0};
    check(dxc_x11_icon_pixel(edge, 2, 1, 1, 1, 0, 0) == 0x80FFFFFFul, "a clear pixel does not darken its neighbour");
    const uint8_t clear[4] = {0, 0, 0, 0};
    check(dxc_x11_icon_pixel(clear, 1, 1, 1, 1, 0, 0) == 0, "a clear pixel is clear");
}

static void a_server_without_big_requests_gets_one_that_fits(void) {
    check(dxc_x11_icon_side(1024, 1024, 4194303) == 256, "the usual limit takes 256 pixels");
    check(dxc_x11_icon_side(1024, 1024, 65535) == 128, "65,535 words take 128");
    check(dxc_x11_icon_side(1024, 512, 65535) == 256, "a picture half as high still fits at 256");
    check(dxc_x11_icon_side(1024, 1024, 9) == 0, "no room for a pixel, so nothing is sent");
}

int main(void) {
    a_picture_keeps_its_shape();
    every_pixel_of_the_picture_counts();
    a_server_without_big_requests_gets_one_that_fits();

    Display *display = XOpenDisplay(NULL);
    if (display == NULL) {
        fprintf(stderr, "no display\n");
        return 2;
    }
    Window window = XCreateSimpleWindow(display, DefaultRootWindow(display), 0, 0, 100, 100, 0, 0, 0);
    a_picture_past_the_longest_request_is_made_smaller(display, window);
    a_small_picture_is_sent_as_it_is(display, window);
    check(!dxc_x11_set_icon(display, window, NULL, 1, 1), "no picture is refused");
    XDestroyWindow(display, window);
    XCloseDisplay(display);
    if (failures == 0) printf("x11_icon: every check passed\n");
    return failures == 0 ? 0 : 1;
}
