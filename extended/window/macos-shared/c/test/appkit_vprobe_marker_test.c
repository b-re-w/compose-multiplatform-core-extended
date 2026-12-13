// The vertical resize probe's marker search, fed synthetic columns of pixels.
//
// Plain C with no AppKit, so it runs anywhere: cc test/appkit_vprobe_marker_test.c && ./a.out
#include "../appkit_vprobe_marker.h"

#include <stdio.h>

enum { W = 4, H = 400, COL = 2 };
static uint8_t image[W * H * 4];
static int failures;

static void clear(void) {
    for (size_t i = 0; i < sizeof image; i += 4) {
        image[i] = 30;
        image[i + 1] = 30;
        image[i + 2] = 30;
        image[i + 3] = 255;
    }
}

static void magenta(long top, long rows) {
    for (long y = top; y < top + rows; y++) {
        uint8_t *p = image + ((size_t)y * W + COL) * 4;
        p[0] = 255;
        p[1] = 0;
        p[2] = 255;
    }
}

static void expect(const char *what, long side, long top, long bottom) {
    dxc_vprobe_marker m = dxc_vprobe_find_marker(image, W, H, COL, side);
    if (m.top != top || m.bottom != bottom) {
        fprintf(stderr, "FAIL %s: got top=%ld bottom=%ld (runs=%d shortest=%ld), want %ld..%ld\n",
                what, m.top, m.bottom, m.runs, m.shortest, top, bottom);
        failures++;
    } else {
        printf("ok   %s\n", what);
    }
}

int main(void) {
    // Side is lround(16 pt * scale): 16 px at 1x, 32 px at 2x.
    clear(); magenta(4, 2); magenta(136, 32);
    expect("a 1 pt sliver above the square at 2x finds the square", 32, 136, 167);
    clear(); magenta(2, 1); magenta(64, 16);
    expect("a 1 px sliver above the square at 1x finds the square", 16, 64, 79);
    clear(); magenta(4, 2);
    expect("only a sliver: no marker", 32, -1, -1);
    clear(); magenta(64, 16);
    expect("the square at 1x", 16, 64, 79);
    clear(); magenta(128, 32);
    expect("the square at 2x", 32, 128, 159);
    clear(); magenta(128, 31);
    expect("1 px short of the square at 2x: no marker", 32, -1, -1);
    clear(); magenta(64, 15);
    expect("1 px short of the square at 1x: no marker", 16, -1, -1);
    clear(); magenta(H - 32, 32);
    expect("the square touching the image's bottom edge", 32, H - 32, H - 1);
    if (failures) {
        fprintf(stderr, "%d failed\n", failures);
        return 1;
    }
    printf("all passed\n");
    return 0;
}
