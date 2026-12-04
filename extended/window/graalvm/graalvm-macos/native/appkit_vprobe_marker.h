// Finds the vertical resize probe's magenta marker square in one column of an RGBA image.
//
// Plain C with no AppKit, so appkit_vprobe_marker_test.c can feed it synthetic pixels.
// VerticalResizeProbe.kt (the Kotlin/Native path) carries the same rule; keep them in step.
#ifndef DXC_APPKIT_VPROBE_MARKER_H
#define DXC_APPKIT_VPROBE_MARKER_H

#include <stddef.h>
#include <stdint.h>
#include <stdlib.h>

static int dxc_vprobe_is(const uint8_t *p, int r, int g, int b) {
    return abs(p[0] - r) < 48 && abs(p[1] - g) < 48 && abs(p[2] - b) < 48;
}

typedef struct {
    long top;      // first row of the square, or -1 if no run qualified
    long bottom;   // last row of the square, or -1
    int runs;      // magenta runs seen in the column, qualifying or not
    long shortest; // shortest run seen, in pixels, or -1 if there was none
} dxc_vprobe_marker;

/**
 * Scans [column] of an RGBA image top to bottom for the magenta square, [side] pixels tall.
 * Still the old rule: the first run of magenta, whatever its height.
 */
static dxc_vprobe_marker dxc_vprobe_find_marker(const uint8_t *rgba, size_t width, size_t height,
                                                long column, long side) {
    (void)side;
    dxc_vprobe_marker m = {-1, -1, 0, -1};
    if (column < 0 || column >= (long)width) return m;
    for (long y = 0; y < (long)height; y++) {
        const uint8_t *p = rgba + ((size_t)y * width + (size_t)column) * 4;
        if (dxc_vprobe_is(p, 255, 0, 255)) {
            if (m.top < 0) m.top = y;
            m.bottom = y;
        } else if (m.top >= 0) {
            break;
        }
    }
    if (m.top >= 0) {
        m.runs = 1;
        m.shortest = m.bottom - m.top + 1;
    }
    return m;
}

#endif
