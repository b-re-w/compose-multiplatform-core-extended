#ifndef DXC_WIN32_PAN_H
#define DXC_WIN32_PAN_H

// A precision touchpad's two-finger scroll as a trackpad pan (#401, docs/trackpad-pan.md,
// "Windows: DirectManipulation"): what a DirectManipulation viewport's status changes and
// content updates become, as plain C so the test reaches it without a touchpad and without
// the SDK's COM headers. win32_direct_manipulation.cpp feeds it; win32_window.c pushes what it
// answers.

#include <stdint.h>

// common's WindowEvent.PAN_START, PAN_MOVE and PAN_END. win32_window.c asserts its enum against
// these, win32_shared_test.c the header's, and Win32RecordsTest.kt the header's against common.
#define DXC_PAN_START 25
#define DXC_PAN_MOVE 26
#define DXC_PAN_END 27

// DIRECTMANIPULATION_STATUS, as directmanipulation.h numbers it. win32_direct_manipulation.cpp
// asserts each one against the SDK's.
#define DXC_DM_BUILDING 0
#define DXC_DM_ENABLED 1
#define DXC_DM_DISABLED 2
#define DXC_DM_RUNNING 3
#define DXC_DM_INERTIA 4
#define DXC_DM_READY 5
#define DXC_DM_SUSPENDED 6

/** One viewport's pan: whether the fingers are down, and the content's translation last seen. */
struct dxc_pan {
    int32_t running;
    float last_x;
    float last_y;
};

/**
 * The viewport's status went from [previous] to [current]: writes the kinds to send into
 * [kinds] and answers how many (0 or 1). RUNNING starts a pan, from whatever status, unless one
 * is running; any other status ends a running one (INERTIA is the lift, READY, ENABLED,
 * DISABLED and SUSPENDED end it too). [previous] is the viewport's own word for where it was;
 * the pan's own [running] decides, so a status heard twice starts or ends once.
 */
static inline int32_t dxc_pan_status(struct dxc_pan *pan, int32_t previous, int32_t current, int32_t kinds[2]) {
    (void)previous;
    if (current == DXC_DM_RUNNING) {
        if (pan->running) return 0;
        pan->running = 1;
        pan->last_x = 0.0f;
        pan->last_y = 0.0f;
        kinds[0] = DXC_PAN_START;
        return 1;
    }
    if (!pan->running) return 0;
    pan->running = 0;
    kinds[0] = DXC_PAN_END;
    return 1;
}

/**
 * The content's translation is now [tx], [ty] in client pixels (GetContentTransform's
 * xform[4], xform[5]): answers DXC_PAN_MOVE with this step's offset in [x], [y], or 0 when no
 * pan is running (inertia, or the reset after READY) or the content did not move. The content
 * follows the fingers, and a pan's offset is the opposite, the sign of SCROLL: content moving
 * up asks for what is below.
 */
static inline int32_t dxc_pan_content(struct dxc_pan *pan, float tx, float ty, float *x, float *y) {
    if (!pan->running) return 0;
    float step_x = -(tx - pan->last_x);
    float step_y = -(ty - pan->last_y);
    pan->last_x = tx;
    pan->last_y = ty;
    if (step_x == 0.0f && step_y == 0.0f) return 0;
    // + 0.0f: a step of -0 on an axis that did not move reads as 0.
    *x = step_x + 0.0f;
    *y = step_y + 0.0f;
    return DXC_PAN_MOVE;
}

#endif
