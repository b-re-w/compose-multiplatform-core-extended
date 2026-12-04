// Finds the vertical resize probe's magenta marker square in one column of an RGBA image.
//
// Plain C with no AppKit, so test/appkit_vprobe_marker_test.c can feed it synthetic pixels.
// The one implementation of the rule: the GraalVM probe (appkit_vresize_probe.h) includes it,
// and the Kotlin/Native probe (VerticalResizeProbe.kt) calls it through native/macos/cinterop/vprobe.def.
#ifndef DXC_APPKIT_VPROBE_MARKER_H
#define DXC_APPKIT_VPROBE_MARKER_H

#include <stddef.h>
#include <stdint.h>
#include <stdlib.h>

static inline int dxc_vprobe_is(const uint8_t *p, int r, int g, int b) {
    return abs(p[0] - r) < 48 && abs(p[1] - g) < 48 && abs(p[2] - b) < 48;
}

typedef struct {
    long top;      // first row of the square, or -1 if no run qualified
    long bottom;   // last row of the square, or -1
    int runs;      // magenta runs seen in the column, qualifying or not
    long shortest; // shortest run seen, in pixels, or -1 if there was none
} dxc_vprobe_marker;

/**
 * Scans [column] of an RGBA image top to bottom for the magenta square, [side] pixels tall
 * (lround(16 pt * scale)), and returns the first run at least that tall. Shorter runs, such
 * as a sliver of a step caught part-way on the screen, are skipped (compose-rust#1175): they
 * are not the square, and the stamp read below one decodes to garbage. A taller run is
 * accepted, as before.
 */
static inline dxc_vprobe_marker dxc_vprobe_find_marker(const uint8_t *rgba, size_t width, size_t height,
                                                       long column, long side) {
    dxc_vprobe_marker m = {-1, -1, 0, -1};
    if (column < 0 || column >= (long)width) return m;
    long start = -1;
    for (long y = 0; y <= (long)height; y++) {
        int hit = y < (long)height &&
                  dxc_vprobe_is(rgba + ((size_t)y * width + (size_t)column) * 4, 255, 0, 255);
        if (hit) {
            if (start < 0) start = y;
            continue;
        }
        if (start < 0) continue;
        long run = y - start;
        m.runs++;
        if (m.shortest < 0 || run < m.shortest) m.shortest = run;
        if (m.top < 0 && run >= side) {
            m.top = start;
            m.bottom = y - 1;
        }
        start = -1;
    }
    return m;
}

#endif
