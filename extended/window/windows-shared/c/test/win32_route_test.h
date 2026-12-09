// Tests of win32_route.h, the route of the window's frames during a size change (#319). Pure
// C: included by win32_shared_test.c, which defines CHECK and counts failures, and compilable
// with any C compiler, Windows or not.
#ifndef DXC_WIN32_ROUTE_TEST_H
#define DXC_WIN32_ROUTE_TEST_H

#include "../win32_route.h"

// Restored 624x472 -> maximised 1024x720 -> restored: the handoff before the rectangle, every
// frame of the change into the redirection surface, back to the visual once it holds the size.
static void route_maximise_and_restore(void) {
    struct dxc_route route = {0};
    CHECK(dxc_route_sink_now(&route) == DXC_ROUTE_COMPOSITION);
    CHECK(dxc_route_settled(&route, 624, 472) == DXC_ROUTE_NOTHING);
    CHECK(dxc_route_size_change(&route, 624, 472, 1024, 720) == DXC_ROUTE_TO_REDIRECTION);
    CHECK(dxc_route_copy_wanted(624, 472));
    dxc_route_on_redirection(&route, 624, 472);
    CHECK(dxc_route_sink_now(&route) == DXC_ROUTE_REDIRECTION);
    // The redirection surface holds the old size: not settled at the new one yet.
    CHECK(dxc_route_settled(&route, 1024, 720) == DXC_ROUTE_NOTHING);
    // A second change in the same size change asks for no second handoff.
    CHECK(dxc_route_size_change(&route, 624, 472, 1024, 720) == DXC_ROUTE_NOTHING);
    dxc_route_painted(&route, 1024, 720);
    CHECK(dxc_route_settled(&route, 1024, 720) == DXC_ROUTE_TO_COMPOSITION);
    dxc_route_on_composition(&route);
    CHECK(dxc_route_sink_now(&route) == DXC_ROUTE_COMPOSITION);
    // Restore: the same both ways.
    CHECK(dxc_route_size_change(&route, 1024, 720, 624, 472) == DXC_ROUTE_TO_REDIRECTION);
    dxc_route_on_redirection(&route, 1024, 720);
    CHECK(dxc_route_settled(&route, 624, 472) == DXC_ROUTE_NOTHING);
    dxc_route_painted(&route, 624, 472);
    CHECK(dxc_route_settled(&route, 624, 472) == DXC_ROUTE_TO_COMPOSITION);
}

// Snap to the left half (496x712) and back: one handoff each way, whatever the two sides do.
static void route_snap_and_back(void) {
    struct dxc_route route = {0};
    CHECK(dxc_route_size_change(&route, 624, 472, 496, 712) == DXC_ROUTE_TO_REDIRECTION);
    dxc_route_on_redirection(&route, 624, 472);
    dxc_route_painted(&route, 496, 712);
    CHECK(dxc_route_settled(&route, 496, 712) == DXC_ROUTE_TO_COMPOSITION);
    dxc_route_on_composition(&route);
    CHECK(dxc_route_size_change(&route, 496, 712, 624, 472) == DXC_ROUTE_TO_REDIRECTION);
    dxc_route_on_redirection(&route, 496, 712);
    dxc_route_painted(&route, 624, 472);
    CHECK(dxc_route_settled(&route, 624, 472) == DXC_ROUTE_TO_COMPOSITION);
}

// A drag: one handoff at its first step, every step painted, no return until the drag ends.
static void route_drag(void) {
    struct dxc_route route = {0};
    dxc_route_drag(&route, 1);
    CHECK(dxc_route_size_change(&route, 624, 472, 640, 472) == DXC_ROUTE_TO_REDIRECTION);
    dxc_route_on_redirection(&route, 624, 472);
    dxc_route_painted(&route, 640, 472);
    CHECK(dxc_route_settled(&route, 640, 472) == DXC_ROUTE_NOTHING);
    CHECK(dxc_route_size_change(&route, 640, 472, 700, 472) == DXC_ROUTE_NOTHING);
    dxc_route_painted(&route, 700, 472);
    dxc_route_drag(&route, 0);
    CHECK(dxc_route_settled(&route, 700, 472) == DXC_ROUTE_TO_COMPOSITION);
}

// The size moved on after the last frame painted: no return until a frame of it is painted.
static void route_settles_only_at_the_painted_size(void) {
    struct dxc_route route = {0};
    dxc_route_on_redirection(&route, 624, 472);
    dxc_route_painted(&route, 1024, 720);
    CHECK(dxc_route_settled(&route, 1000, 720) == DXC_ROUTE_NOTHING);
    CHECK(dxc_route_settled(&route, 0, 0) == DXC_ROUTE_NOTHING);
    // Painting is only counted on the redirection surface.
    struct dxc_route rest = {0};
    dxc_route_painted(&rest, 800, 600);
    CHECK(rest.painted_width == 0 && rest.painted_height == 0);
    CHECK(dxc_route_size_change(&rest, 800, 600, 800, 600) == DXC_ROUTE_NOTHING);
}

// Restored from minimised: the window has no picture to paint first (0 x 0), the handoff still
// takes the visual off, and the return waits for a frame of the restored size.
static void route_from_minimised(void) {
    struct dxc_route route = {0};
    CHECK(dxc_route_size_change(&route, 0, 0, 624, 472) == DXC_ROUTE_TO_REDIRECTION);
    CHECK(!dxc_route_copy_wanted(0, 0));
    dxc_route_on_redirection(&route, 0, 0);
    CHECK(route.painted_width == 0 && route.painted_height == 0);
    CHECK(dxc_route_settled(&route, 624, 472) == DXC_ROUTE_NOTHING);
    dxc_route_painted(&route, 624, 472);
    CHECK(dxc_route_settled(&route, 624, 472) == DXC_ROUTE_TO_COMPOSITION);
}

// Outside a drag the frame of the new size is written into the composition surface in
// WM_NCCALCSIZE, so the visual comes back right after WM_SIZE with nothing left to write; DWM
// shows user32's copy of the old picture in the new rectangle when that commit misses its first
// composition of it (run 48211093663). Only while it is still the latest frame.
static void route_writes_ahead(void) {
    struct dxc_route route = {0};
    // At rest frames go to the visual: nothing to write ahead.
    CHECK(dxc_route_ahead(&route) == DXC_ROUTE_NOTHING);
    CHECK(dxc_route_size_change(&route, 1024, 720, 624, 472) == DXC_ROUTE_TO_REDIRECTION);
    dxc_route_on_redirection(&route, 1024, 720);
    // The frame of the new size, drawn in WM_NCCALCSIZE, goes into the composition surface
    // there, and WM_SIZE copies the same frame into the redirection surface.
    dxc_route_drew(&route);
    CHECK(dxc_route_ahead(&route) == DXC_ROUTE_WRITE_AHEAD);
    dxc_route_written(&route, 624, 472);
    dxc_route_painted(&route, 624, 472);
    CHECK(dxc_route_settled(&route, 624, 472) == DXC_ROUTE_TO_COMPOSITION);
    CHECK(dxc_route_written_ahead(&route, 624, 472));
    dxc_route_on_composition(&route);
    CHECK(!dxc_route_written_ahead(&route, 624, 472));
    // A frame drawn after the one written ahead is the latest: that one is written.
    CHECK(dxc_route_size_change(&route, 624, 472, 496, 712) == DXC_ROUTE_TO_REDIRECTION);
    dxc_route_on_redirection(&route, 624, 472);
    CHECK(!dxc_route_written_ahead(&route, 624, 472));
    dxc_route_drew(&route);
    dxc_route_written(&route, 496, 712);
    dxc_route_drew(&route);
    dxc_route_painted(&route, 496, 712);
    CHECK(dxc_route_settled(&route, 496, 712) == DXC_ROUTE_TO_COMPOSITION);
    CHECK(!dxc_route_written_ahead(&route, 496, 712));
    dxc_route_on_composition(&route);
    // The window took another size than the one written ahead.
    CHECK(dxc_route_size_change(&route, 496, 712, 500, 712) == DXC_ROUTE_TO_REDIRECTION);
    dxc_route_on_redirection(&route, 496, 712);
    dxc_route_drew(&route);
    dxc_route_written(&route, 520, 712);
    dxc_route_painted(&route, 500, 712);
    CHECK(dxc_route_settled(&route, 500, 712) == DXC_ROUTE_TO_COMPOSITION);
    CHECK(!dxc_route_written_ahead(&route, 500, 712));
    dxc_route_on_composition(&route);
    // A drag writes nothing ahead: its steps stay in the redirection surface until it ends.
    dxc_route_drag(&route, 1);
    CHECK(dxc_route_size_change(&route, 500, 712, 520, 712) == DXC_ROUTE_TO_REDIRECTION);
    dxc_route_on_redirection(&route, 500, 712);
    dxc_route_drew(&route);
    CHECK(dxc_route_ahead(&route) == DXC_ROUTE_NOTHING);
}

// Outside a drag the visual comes back in WM_NCCALCSIZE with the frame written ahead, before the
// window takes the size; WM_SIZE then has nothing to copy for that size. Where nothing was written
// ahead, the visual comes back in WM_SIZE once that frame is painted (run 48230774346).
static void route_back_ahead(void) {
    struct dxc_route route = {0};
    CHECK(dxc_route_size_change(&route, 1024, 720, 624, 472) == DXC_ROUTE_TO_REDIRECTION);
    dxc_route_on_redirection(&route, 1024, 720);
    dxc_route_drew(&route);
    CHECK(dxc_route_ahead(&route) == DXC_ROUTE_WRITE_AHEAD);
    dxc_route_written(&route, 624, 472);
    dxc_route_back_ahead(&route, 624, 472);
    CHECK(dxc_route_sink_now(&route) == DXC_ROUTE_COMPOSITION);
    // WM_SIZE of that size: its frame is painted beneath the visual, nothing drawn, once
    // (run 48233676984: DWM composed the rectangle before the commit and showed the redirection
    // surface).
    CHECK(dxc_route_on_size(&route, 624, 472) == DXC_ROUTE_PAINT_BENEATH);
    CHECK(dxc_route_on_size(&route, 624, 472) == DXC_ROUTE_DRAW);
    // The window took another size than the one brought back ahead: that size is drawn as at rest.
    CHECK(dxc_route_size_change(&route, 624, 472, 496, 712) == DXC_ROUTE_TO_REDIRECTION);
    dxc_route_on_redirection(&route, 624, 472);
    dxc_route_drew(&route);
    dxc_route_written(&route, 496, 712);
    dxc_route_back_ahead(&route, 496, 712);
    CHECK(dxc_route_on_size(&route, 500, 712) == DXC_ROUTE_DRAW);
    // A handoff to the redirection surface forgets a frame brought back ahead and not yet sized.
    dxc_route_back_ahead(&route, 520, 712);
    CHECK(dxc_route_size_change(&route, 500, 712, 520, 712) == DXC_ROUTE_TO_REDIRECTION);
    dxc_route_on_redirection(&route, 500, 712);
    dxc_route_on_composition(&route);
    CHECK(dxc_route_on_size(&route, 520, 712) == DXC_ROUTE_DRAW);
    // Restored from minimised: nothing drawn ahead; the visual comes back in WM_SIZE once the
    // frame of the restored size is painted.
    struct dxc_route restored = {0};
    CHECK(dxc_route_size_change(&restored, 0, 0, 624, 472) == DXC_ROUTE_TO_REDIRECTION);
    dxc_route_on_redirection(&restored, 0, 0);
    CHECK(dxc_route_on_size(&restored, 624, 472) == DXC_ROUTE_DRAW);
    dxc_route_painted(&restored, 624, 472);
    CHECK(dxc_route_settled(&restored, 624, 472) == DXC_ROUTE_TO_COMPOSITION);
    // A drag brings nothing back ahead.
    struct dxc_route drag = {0};
    dxc_route_drag(&drag, 1);
    CHECK(dxc_route_size_change(&drag, 624, 472, 640, 472) == DXC_ROUTE_TO_REDIRECTION);
    dxc_route_on_redirection(&drag, 624, 472);
    dxc_route_drew(&drag);
    CHECK(dxc_route_ahead(&drag) == DXC_ROUTE_NOTHING);
}

static void route_tests(void) {
    route_maximise_and_restore();
    route_snap_and_back();
    route_drag();
    route_settles_only_at_the_painted_size();
    route_from_minimised();
    route_writes_ahead();
    route_back_ahead();
}

#endif
