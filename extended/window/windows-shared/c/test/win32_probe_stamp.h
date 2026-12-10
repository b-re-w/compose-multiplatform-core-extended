#ifndef DXC_WIN32_PROBE_STAMP_H
#define DXC_WIN32_PROBE_STAMP_H

#include <stddef.h>
#include <stdint.h>

// Probe instrument (probe/396-timing-10, PROBE_TRIPLE=1, not for merging): a frame stamp and the
// picture judge shared by the three sources of the triple capture (desktop duplication,
// Windows.Graphics.Capture, the UTM recording read by c/test/vm-align.py, which mirrors this).
//
// Stamp: 18 blocks of PROBE_STAMP_BLOCK px in a row, PROBE_STAMP_X/Y px into the client area:
// a yellow block, 16 bit blocks (most significant first, white one, black zero) and a cyan
// block. The value is the probe's draw sequence number (mod 65536). At 16 px a block it is
// 288x16 px, 4 px blocks after scaling 1280 -> 320.
//
// Judge of one frame, from its pixels only: find the stamp (its block pitch P gives the scale),
// then on the row 3P below the stamp's top, from the stamp's left, the run of the picture's grey
// to the right, and on the column P/2 into the stamp's first block the run of grey down. The
// picture is intact when each run ends in the magenta strip and what follows the strip is not
// more picture (grey) or black for longer than a border. A cut picture (old picture in a smaller
// rectangle) has no strip at the end of the run; a padded one (old picture in a larger
// rectangle) has grey or black after its strip.

#define PROBE_STAMP_BLOCK 16
#define PROBE_STAMP_X 8
#define PROBE_STAMP_Y 8
#define PROBE_STAMP_BITS 16
#define PROBE_STAMP_BLOCKS (PROBE_STAMP_BITS + 2)
#define PROBE_STAMP_YELLOW 0xFFFFFF00u
#define PROBE_STAMP_CYAN 0xFF00FFFFu

static void probe_stamp_box(uint8_t *pixels, int32_t row_bytes, int32_t width, int32_t height, int32_t left,
                            int32_t top, int32_t size, uint32_t color) {
    for (int32_t y = top; y < top + size && y < height; y++) {
        uint32_t *row = (uint32_t *)(pixels + (size_t)y * (size_t)row_bytes);
        for (int32_t x = left; x < left + size && x < width; x++) row[x] = color;
    }
}

/** Draws the stamp of [value] into a BGRA frame (nothing when the frame is too small). */
static void probe_stamp_draw(uint8_t *pixels, int32_t row_bytes, int32_t width, int32_t height, unsigned value) {
    if (width < PROBE_STAMP_X + PROBE_STAMP_BLOCKS * PROBE_STAMP_BLOCK + 16 ||
        height < PROBE_STAMP_Y + 5 * PROBE_STAMP_BLOCK)
        return;
    int32_t x = PROBE_STAMP_X, b = PROBE_STAMP_BLOCK;
    probe_stamp_box(pixels, row_bytes, width, height, x, PROBE_STAMP_Y, b, PROBE_STAMP_YELLOW);
    for (int bit = 0; bit < PROBE_STAMP_BITS; bit++) {
        int one = (value >> (PROBE_STAMP_BITS - 1 - bit)) & 1;
        probe_stamp_box(pixels, row_bytes, width, height, x + (1 + bit) * b, PROBE_STAMP_Y, b,
                        one ? 0xFFFFFFFFu : 0xFF000000u);
    }
    probe_stamp_box(pixels, row_bytes, width, height, x + (PROBE_STAMP_BLOCKS - 1) * b, PROBE_STAMP_Y, b,
                    PROBE_STAMP_CYAN);
}

static int probe_px_yellow(const uint8_t *p) { return p[2] > 170 && p[1] > 170 && p[0] < 100; }
static int probe_px_cyan(const uint8_t *p) { return p[2] < 100 && p[1] > 170 && p[0] > 170; }
static int probe_px_magenta(const uint8_t *p) { return p[2] > 150 && p[0] > 150 && p[1] < 110; }
static int probe_px_grey(const uint8_t *p) {
    int b = p[0], g = p[1], r = p[2];
    return r > 0x50 - 36 && r < 0x50 + 36 && g > 0x50 - 36 && g < 0x50 + 36 && b > 0x50 - 36 && b < 0x50 + 36;
}
static int probe_px_black(const uint8_t *p) { return p[0] < 40 && p[1] < 40 && p[2] < 40; }

struct probe_stamp_found {
    int found;
    unsigned value;
    int32_t x, y, pitch;
};

/** Looks for the stamp in a BGRA image (every row, the first yellow run that is a stamp). */
static struct probe_stamp_found probe_stamp_find(const uint8_t *bits, int32_t pitch_bytes, int32_t width,
                                                 int32_t height) {
    struct probe_stamp_found none = {0, 0, 0, 0, 0};
    for (int32_t y = 0; y < height; y++) {
        const uint8_t *row = bits + (size_t)y * (size_t)pitch_bytes;
        for (int32_t x = 0; x < width; x++) {
            if (!probe_px_yellow(row + (size_t)x * 4)) continue;
            int32_t run = 0;
            while (x + run < width && probe_px_yellow(row + (size_t)(x + run) * 4)) run++;
            if (run < 2) { x += run; continue; }
            int32_t p = run;
            int32_t cy = y + p / 2;
            if (cy >= height) return none;
            const uint8_t *mid = bits + (size_t)cy * (size_t)pitch_bytes;
            int32_t cx = x + (PROBE_STAMP_BLOCKS - 1) * p + p / 2;
            if (cx >= width || !probe_px_cyan(mid + (size_t)cx * 4)) { x += run; continue; }
            unsigned value = 0;
            for (int bit = 0; bit < PROBE_STAMP_BITS; bit++) {
                const uint8_t *q = mid + (size_t)(x + (1 + bit) * p + p / 2) * 4;
                int level = (q[0] + q[1] + q[2]) / 3;
                value = (value << 1) | (level > 128 ? 1u : 0u);
            }
            struct probe_stamp_found found = {1, value, x, y, p};
            return found;
        }
    }
    return none;
}

/*
 * One direction of the intact judge: from (x, y) stepping (dx, dy), the grey run, then the
 * strip, then what follows. 1 intact, 0 cut (no strip), -1 padded (picture or black after it).
 */
static int probe_stamp_edge(const uint8_t *bits, int32_t pitch_bytes, int32_t width, int32_t height, int32_t x,
                            int32_t y, int dx, int dy, int32_t scale_px) {
#define PROBE_AT(px, py) (bits + (size_t)(py) * (size_t)pitch_bytes + (size_t)(px) * 4)
    while (x >= 0 && y >= 0 && x < width && y < height && probe_px_grey(PROBE_AT(x, y))) { x += dx; y += dy; }
    int32_t look = scale_px * 2 + 2, strip = 0;
    for (int32_t i = 0; i < look && x >= 0 && y >= 0 && x < width && y < height; i++) {
        if (probe_px_magenta(PROBE_AT(x, y))) { strip = 1; break; }
        x += dx; y += dy;
    }
    if (!strip) return 0;
    while (x >= 0 && y >= 0 && x < width && y < height && probe_px_magenta(PROBE_AT(x, y))) { x += dx; y += dy; }
    int32_t more = 0, border = scale_px * 2 + 2;
    while (x >= 0 && y >= 0 && x < width && y < height &&
           (probe_px_grey(PROBE_AT(x, y)) || probe_px_black(PROBE_AT(x, y)))) {
        more++;
        x += dx; y += dy;
    }
#undef PROBE_AT
    return more > border ? -1 : 1;
}

/** Verdicts of the intact judge. */
enum { PROBE_PICTURE_NONE, PROBE_PICTURE_INTACT, PROBE_PICTURE_CUT, PROBE_PICTURE_PADDED };
static const char *const probe_picture_names[] = {"no-stamp", "intact", "cut", "padded"};

static int probe_stamp_judge(const uint8_t *bits, int32_t pitch_bytes, int32_t width, int32_t height,
                             struct probe_stamp_found *stamp) {
    *stamp = probe_stamp_find(bits, pitch_bytes, width, height);
    if (!stamp->found) return PROBE_PICTURE_NONE;
    int32_t p = stamp->pitch, scale = p / 4 > 1 ? p / 4 : 1;
    int right = probe_stamp_edge(bits, pitch_bytes, width, height, stamp->x, stamp->y + 3 * p, 1, 0, scale);
    int bottom = probe_stamp_edge(bits, pitch_bytes, width, height, stamp->x + p / 2, stamp->y + 2 * p, 0, 1, scale);
    if (right == 0 || bottom == 0) return PROBE_PICTURE_CUT;
    if (right < 0 || bottom < 0) return PROBE_PICTURE_PADDED;
    return PROBE_PICTURE_INTACT;
}

#endif
