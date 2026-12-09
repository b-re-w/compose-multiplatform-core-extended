#ifndef DXC_WIN32_ROUTE_H
#define DXC_WIN32_ROUTE_H

#include <stdint.h>

// Where the window's frames go, and when they change place (#319).
//
// At rest every frame goes to the DirectComposition visual. A size change (an edge drag, a
// maximise, a restore, a snap, a change of DPI) gets no resize token outside the size-move
// loop, so a commit and the window's rectangle reach DWM as two changes and land a
// composition apart. The window's GDI redirection surface is resized by DWM together with the
// window, and a frame copied into it before WM_SIZE returns lands with the new rectangle. So
// for the length of a size change the frames are painted into the redirection surface, and the
// visual is taken off the window; once the size has settled, the visual comes back with a frame
// of the size the redirection surface holds.
//
// A paint into the redirection surface does not bring the new rectangle onto the screen by
// itself: DWM composes the new rectangle at its first composition after the window took it,
// with what user32 copied of the old picture (a shrink shows the old picture cut and the new
// area see-through), unless the commit that puts the visual back with the new frame has reached
// it first. A commit with nothing in it sends DWM nothing. So outside a drag the frame of the
// new size is written into the composition surface ahead, in WM_NCCALCSIZE, while the window
// still shows the old size and the visual is off, and right after WM_SIZE the visual comes back
// with it in a commit that has nothing else to wait for. Run 48211093663, both runners, 552
// size changes timed against DWM's compositions: with the visual's commit before DWM's first
// composition after the new rectangle, 2 of 47 showed a wrong frame; with it after, 295 of 505.
// Writing the frame into the composition surface was what held the commit back (it waits for a
// composition or two: a median 14 ms on windows-2025, 29 ms on windows-2022).
//
// Both handoffs show the same picture at the same size on either side, so a composition that
// falls between the two changes of a handoff shows nothing wrong:
// - to the redirection surface, before the window takes a new size: the picture at the size
//   the window still has is painted into the redirection surface first, then the visual is
//   taken off and DWM has composed that, then the window takes the size;
// - back to the visual, when the size has settled (outside a drag; after the drag ends): only
//   once the redirection surface holds a frame of the window's size, and the visual is put
//   back in the same commit as a frame of that size, the one written ahead when there is one.
//
// Pure arithmetic on a few numbers, so it compiles and is tested anywhere; what the answers lead
// to (a copy, a commit, a wait) is the window's.

enum dxc_route_sink {
    DXC_ROUTE_COMPOSITION = 0,
    DXC_ROUTE_REDIRECTION = 1,
};

enum dxc_route_step {
    DXC_ROUTE_NOTHING = 0,
    // Paint the picture at the window's present size into the redirection surface (when it
    // has one: not while minimised), take the visual off, wait until DWM has composed that.
    DXC_ROUTE_TO_REDIRECTION = 1,
    // Put the visual back, in the commit of a frame of the window's size.
    DXC_ROUTE_TO_COMPOSITION = 2,
    // Commit the composition tree as it is, so DWM takes what was just painted into the
    // redirection surface.
    DXC_ROUTE_COMMIT = 3,
};

struct dxc_route {
    int sink;
    // The size of the picture last painted into the redirection surface, 0 x 0 for none.
    int32_t painted_width;
    int32_t painted_height;
    // Between WM_ENTERSIZEMOVE and WM_EXITSIZEMOVE.
    int dragging;
};

/**
 * WM_NCCALCSIZE (or WM_WINDOWPOSCHANGING) with the client size the window has and the one it is
 * about to take. A different size while frames go to the visual asks for the handoff to the
 * redirection surface, before the window takes it; anything else asks for nothing.
 */
static int dxc_route_size_change(const struct dxc_route *route, int32_t now_width, int32_t now_height,
                                 int32_t new_width, int32_t new_height) {
    if (new_width == now_width && new_height == now_height) return DXC_ROUTE_NOTHING;
    return route->sink == DXC_ROUTE_COMPOSITION ? DXC_ROUTE_TO_REDIRECTION : DXC_ROUTE_NOTHING;
}

/** Whether the handoff to the redirection surface paints the present picture first. */
static int dxc_route_copy_wanted(int32_t now_width, int32_t now_height) {
    return now_width > 0 && now_height > 0;
}

/** The handoff to the redirection surface is done, with the picture at [width] x [height]. */
static void dxc_route_on_redirection(struct dxc_route *route, int32_t width, int32_t height) {
    route->sink = DXC_ROUTE_REDIRECTION;
    route->painted_width = dxc_route_copy_wanted(width, height) ? width : 0;
    route->painted_height = dxc_route_copy_wanted(width, height) ? height : 0;
}

/**
 * A frame of [width] x [height] was painted into the redirection surface (WM_SIZE). While frames
 * go there, asks for the commit that puts it on the screen.
 */
static int dxc_route_painted(struct dxc_route *route, int32_t width, int32_t height) {
    if (route->sink != DXC_ROUTE_REDIRECTION) return DXC_ROUTE_NOTHING;
    route->painted_width = width;
    route->painted_height = height;
    return DXC_ROUTE_COMMIT;
}

/** Where a frame drawn now goes. */
static int dxc_route_sink_now(const struct dxc_route *route) {
    return route->sink;
}

/**
 * The size may have settled (a posted message after WM_SIZE outside a drag, or
 * WM_EXITSIZEMOVE), with the window's client size now. Back to the visual only when no drag
 * is on and the redirection surface holds a frame of exactly that size.
 */
static int dxc_route_settled(const struct dxc_route *route, int32_t client_width, int32_t client_height) {
    if (route->sink != DXC_ROUTE_REDIRECTION || route->dragging) return DXC_ROUTE_NOTHING;
    if (client_width <= 0 || client_height <= 0) return DXC_ROUTE_NOTHING;
    if (route->painted_width != client_width || route->painted_height != client_height) return DXC_ROUTE_NOTHING;
    return DXC_ROUTE_TO_COMPOSITION;
}

/** The visual is back, in the commit of a frame of the settled size. */
static void dxc_route_on_composition(struct dxc_route *route) {
    route->sink = DXC_ROUTE_COMPOSITION;
}

static void dxc_route_drag(struct dxc_route *route, int dragging) {
    route->dragging = dragging != 0;
}

#endif
