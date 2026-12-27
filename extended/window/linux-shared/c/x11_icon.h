/*
 * A window's icon on X11, once, for both X11 windows: the _NET_WM_ICON property that task bars
 * and window switchers read.
 *
 * The property is the whole picture, a word a pixel, held by the server for every window that
 * wears it. So it is sent at most DXC_X11_ICON_SIDE pixels a side, which is as large as a task
 * bar or a switcher draws one. It is also one request: an X server refuses a request longer than
 * it said it takes, and Xlib's own answer to that is to end the process. A picture of 2048 by
 * 2048 is past the usual 4,194,303 words, and one of 256 by 256 is past the 65,535 of a server
 * without big requests, so the size is held to what the server takes as well.
 *
 * A header alone, with nothing to link beyond libX11: x11_window.c and native/linux's x11.def
 * both include it.
 */
#ifndef DXC_X11_ICON_H
#define DXC_X11_ICON_H

#include <stdint.h>
#include <stdlib.h>

#include <X11/Xatom.h>
#include <X11/Xlib.h>

#define DXC_X11_ICON_SIDE 256

/* The words of a ChangeProperty request before its data (six, and one more when the request is a
   big one), and the width and the height that lead the icon. */
#define DXC_X11_ICON_OVERHEAD (7 + 2)

/*
 * The size [width] by [height] is sent at when no side may be longer than [side]: as it is where
 * it fits, and otherwise with its longer side at [side] and its shape kept.
 */
static inline void dxc_x11_icon_size(int32_t width, int32_t height, int32_t side, int32_t *wide,
                                     int32_t *high) {
    int32_t longest = width > height ? width : height;
    *wide = width;
    *high = height;
    if (longest <= side) return;
    *wide = (int32_t)(((int64_t)width * side + longest / 2) / longest);
    *high = (int32_t)(((int64_t)height * side + longest / 2) / longest);
    if (*wide < 1) *wide = 1;
    if (*high < 1) *high = 1;
}

/*
 * One pixel of [rgba] drawn at [wide] by [high], which are no larger than the picture: the mean
 * of the area under it, as the icon holds it (alpha in the top byte, the colour straight).
 *
 * The mean is taken of colours multiplied by their alpha, so clear pixels do not pull a dark
 * edge in. Whole numbers: each source pixel weighs the area it shares with this one, counted in
 * steps of 1/[wide] by 1/[high] of a source pixel, and the weights add up to [width] * [height].
 */
static inline unsigned long dxc_x11_icon_pixel(const uint8_t *rgba, int32_t width, int32_t height,
                                               int32_t wide, int32_t high, int32_t x, int32_t y) {
    int64_t left = (int64_t)x * width, right = left + width;
    int64_t top = (int64_t)y * height, bottom = top + height;
    uint64_t sum[4] = {0, 0, 0, 0};
    for (int64_t sy = top / high; sy * high < bottom; sy++) {
        int64_t from_y = sy * high > top ? sy * high : top;
        int64_t to_y = (sy + 1) * high < bottom ? (sy + 1) * high : bottom;
        for (int64_t sx = left / wide; sx * wide < right; sx++) {
            int64_t from_x = sx * wide > left ? sx * wide : left;
            int64_t to_x = (sx + 1) * wide < right ? (sx + 1) * wide : right;
            uint64_t weight = (uint64_t)(to_x - from_x) * (uint64_t)(to_y - from_y);
            const uint8_t *pixel = rgba + ((size_t)sy * (size_t)width + (size_t)sx) * 4;
            for (int channel = 0; channel < 4; channel++) sum[channel] += weight * pixel[channel];
        }
    }
    uint64_t area = (uint64_t)width * (uint64_t)height;
    unsigned long alpha = (unsigned long)((sum[3] + area / 2) / area);
    unsigned long icon = alpha << 24;
    if (alpha == 0) return 0;
    for (int channel = 0; channel < 3; channel++) {
        uint64_t colour = (sum[channel] * 255 + sum[3] / 2) / sum[3];
        icon |= (unsigned long)(colour > 255 ? 255 : colour) << (16 - 8 * channel);
    }
    return icon;
}

/* The longest side of an icon a request of [words] words has room for, of a [width] by [height]
   picture, or 0 where not even one pixel fits. */
static inline int32_t dxc_x11_icon_side(int32_t width, int32_t height, long words) {
    for (int32_t side = DXC_X11_ICON_SIDE; side > 0; side /= 2) {
        int32_t wide, high;
        dxc_x11_icon_size(width, height, side, &wide, &high);
        if ((int64_t)wide * high + DXC_X11_ICON_OVERHEAD <= words) return side;
    }
    return 0;
}

/*
 * Gives [window] the icon [rgba]: [width] by [height] pixels, eight bits each of red, green,
 * blue and alpha, the colour already multiplied by the alpha, row after row with no padding.
 * Answers 1, or 0 where nothing was sent.
 */
static inline int dxc_x11_set_icon(Display *display, Window window, const uint8_t *rgba,
                                   int32_t width, int32_t height) {
    if (display == NULL || window == None || rgba == NULL || width <= 0 || height <= 0) return 0;
    /* Zero where the server takes no big requests. */
    long words = XExtendedMaxRequestSize(display);
    if (words == 0) words = XMaxRequestSize(display);
    int32_t side = dxc_x11_icon_side(width, height, words);
    if (side == 0) return 0;
    int32_t wide, high;
    dxc_x11_icon_size(width, height, side, &wide, &high);
    /* Xlib takes the 32 bit words of a property as longs, whatever a long is. */
    unsigned long *data = (unsigned long *)malloc(((size_t)wide * (size_t)high + 2) * sizeof *data);
    if (data == NULL) return 0;
    data[0] = (unsigned long)wide;
    data[1] = (unsigned long)high;
    size_t at = 2;
    for (int32_t y = 0; y < high; y++) {
        for (int32_t x = 0; x < wide; x++) {
            data[at++] = dxc_x11_icon_pixel(rgba, width, height, wide, high, x, y);
        }
    }
    XChangeProperty(display, window, XInternAtom(display, "_NET_WM_ICON", False), XA_CARDINAL, 32,
                    PropModeReplace, (const unsigned char *)data, (int)at);
    free(data);
    XFlush(display);
    return 1;
}

#endif
