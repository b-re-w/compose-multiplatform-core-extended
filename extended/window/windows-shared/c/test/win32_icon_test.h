// The checks of win32_icon.h: included by win32_shared_test.c, which defines CHECK and counts
// failures, and compilable without Windows.
#include <stdlib.h>
#include "win32_icon.h"

static void fr53_icon_keeps_its_colours_at_every_size(void) {
    // The left half opaque red, the right half blue at half alpha, as an application's 1024 pixels.
    const int32_t large = 1024;
    uint8_t *from = (uint8_t *)malloc((size_t)large * large * 4);
    CHECK(from != NULL);
    if (from == NULL) return;
    for (int32_t y = 0; y < large; y++) {
        for (int32_t x = 0; x < large; x++) {
            uint8_t *pixel = from + ((size_t)y * large + x) * 4;
            int red = x < large / 2;
            pixel[0] = red ? 255 : 0; pixel[1] = 0; pixel[2] = red ? 0 : 128; pixel[3] = red ? 255 : 128;
        }
    }
    const int32_t sides[] = {16, 20, 32, 40, 48, 256};
    for (size_t index = 0; index < sizeof sides / sizeof sides[0]; index++) {
        int32_t side = sides[index];
        uint8_t *to = (uint8_t *)malloc((size_t)side * side * 4);
        CHECK(to != NULL);
        if (to == NULL) break;
        dxc_icon_fit(from, large, large, to, side);
        for (int32_t y = 0; y < side; y++) {
            uint8_t first[4], last[4];
            dxc_icon_pixel(to + (size_t)y * side * 4, first);
            dxc_icon_pixel(to + ((size_t)y * side + side - 1) * 4, last);
            CHECK(first[0] == 0 && first[1] == 0 && first[2] == 255 && first[3] == 255);
            CHECK(last[0] == 255 && last[1] == 0 && last[2] == 0 && last[3] == 128);
        }
        free(to);
    }
    free(from);
}

static void fr53_icon_that_is_not_square_is_centred(void) {
    uint8_t from[4 * 2 * 4];
    memset(from, 255, sizeof from);
    uint8_t to[4 * 4 * 4];
    dxc_icon_fit(from, 4, 2, to, 4);
    for (int32_t x = 0; x < 4; x++) {
        CHECK(to[x * 4 + 3] == 0);
        CHECK(to[(4 + x) * 4 + 3] == 255);
        CHECK(to[(8 + x) * 4 + 3] == 255);
        CHECK(to[(12 + x) * 4 + 3] == 0);
    }
}

static void fr53_icon_of_one_pixel_fills_its_square(void) {
    const uint8_t from[4] = {10, 20, 30, 255};
    uint8_t to[16 * 16 * 4];
    dxc_icon_fit(from, 1, 1, to, 16);
    for (int32_t index = 0; index < 16 * 16; index++) CHECK(memcmp(to + index * 4, from, 4) == 0);
}
