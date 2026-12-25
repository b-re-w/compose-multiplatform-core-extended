#ifndef DXC_WIN32_ICON_H
#define DXC_WIN32_ICON_H

#include <math.h>
#include <stdint.h>
#include <string.h>

// The picture of a window's icon, at the sizes Windows asks for.
//
// An application gives its icon in one size, often 1024 pixels. Windows draws a window's
// icon at two sizes that depend on the DPI (SM_CXICON for the task bar and Alt+Tab,
// SM_CXSMICON for the caption) and expects the window to hold one of each. Scaling the
// picture here, by area, also keeps thin lines that a shrink by nearest pixel loses.
//
// Kept apart from the window because it is arithmetic, and it compiles without Windows.

// What a window keeps of its icon, to make the two sizes again when its DPI changes: 256
// pixels, the largest an icon of Windows has.
#define DXC_ICON_KEPT 256

/**
 * Draws the [width] x [height] picture [from] into the [side] x [side] square [to], as large as
 * fits and centred, with nothing around it. Both are rows of red, green, blue and alpha with the
 * colour multiplied by the alpha, so averaging does not pull a dark edge in from clear pixels.
 */
static inline void dxc_icon_fit(const uint8_t *from, int32_t width, int32_t height, uint8_t *to,
                                int32_t side) {
    memset(to, 0, (size_t)side * (size_t)side * 4);
    int32_t longest = width > height ? width : height;
    int32_t wide = (int32_t)(((int64_t)width * side + longest / 2) / longest);
    int32_t high = (int32_t)(((int64_t)height * side + longest / 2) / longest);
    if (wide < 1) wide = 1;
    if (high < 1) high = 1;
    int32_t left = (side - wide) / 2, top = (side - high) / 2;
    double step_x = (double)width / wide, step_y = (double)height / high;
    for (int32_t y = 0; y < high; y++) {
        double y0 = y * step_y, y1 = (y + 1) * step_y;
        for (int32_t x = 0; x < wide; x++) {
            double x0 = x * step_x, x1 = (x + 1) * step_x;
            double sum[4] = {0, 0, 0, 0}, area = 0;
            for (int32_t sy = (int32_t)y0; sy < height && sy < y1; sy++) {
                double part_y = fmin(y1, sy + 1.0) - fmax(y0, sy);
                for (int32_t sx = (int32_t)x0; sx < width && sx < x1; sx++) {
                    double part = part_y * (fmin(x1, sx + 1.0) - fmax(x0, sx));
                    const uint8_t *pixel = from + ((size_t)sy * (size_t)width + (size_t)sx) * 4;
                    for (int channel = 0; channel < 4; channel++) sum[channel] += part * pixel[channel];
                    area += part;
                }
            }
            uint8_t *out = to + ((size_t)(top + y) * (size_t)side + (size_t)(left + x)) * 4;
            for (int channel = 0; channel < 4; channel++) out[channel] = (uint8_t)(sum[channel] / area + 0.5);
        }
    }
}

/** One premultiplied RGBA pixel as an icon holds it: blue, green, red, alpha, the colour straight. */
static inline void dxc_icon_pixel(const uint8_t *rgba, uint8_t *bgra) {
    uint32_t a = rgba[3];
    for (int channel = 0; channel < 3; channel++) {
        uint32_t value = rgba[channel];
        if (a != 0 && a != 255) value = (value * 255 + a / 2) / a;
        bgra[2 - channel] = (uint8_t)(value > 255 ? 255 : value);
    }
    bgra[3] = (uint8_t)a;
}

#endif
