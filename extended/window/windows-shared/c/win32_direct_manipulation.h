#ifndef DXC_WIN32_DIRECT_MANIPULATION_H
#define DXC_WIN32_DIRECT_MANIPULATION_H

// A plain C ABI onto DirectManipulation, for win32_window.c to read a precision touchpad's
// two-finger scroll as a pan with a lift (#401, docs/trackpad-pan.md, "Windows:
// DirectManipulation"). Everything that names a DirectManipulation type lives in
// win32_direct_manipulation.cpp, built as C++ without exceptions or RTTI, as win32_dcomp.cpp is;
// what a status change or a content update becomes is win32_pan.h's.
//
// One dxc_dm per window: a manager, its update manager, a viewport on the window and the
// handler that hears it. Once a touchpad contact is handed to the viewport (dxc_dm_set_contact),
// Windows stops synthesizing WM_MOUSEWHEEL for it.

#include <windows.h>
#include <stdint.h>

#ifdef __cplusplus
extern "C" {
#endif

typedef struct dxc_dm dxc_dm;

/** Hears one pan record (DXC_PAN_START, DXC_PAN_MOVE or DXC_PAN_END) with its offset. */
typedef void (*dxc_dm_record)(void *context, int32_t kind, float x, float y);

/**
 * Sets DirectManipulation up on [window], whose client area is [width] x [height] pixels, in
 * Chromium's order. The calls run on the window's thread, which is already an OLE apartment.
 * Pan records go to [record] with [context], from inside dxc_dm_update and dxc_dm_set_contact.
 * Answers NULL where any step failed, after releasing what was made, with the failing call in
 * [failed_call] and its HRESULT in [failed_hr]. DirectManipulation is on every supported
 * Windows, so that is an error, which the window logs; the touchpad then stays SCROLL.
 */
dxc_dm *dxc_dm_create(HWND window, int32_t width, int32_t height, dxc_dm_record record, void *context,
                      const char **failed_call, long *failed_hr);

/**
 * Test-only seam: the next dxc_dm_create fails at the step named [call] (as it would name it in
 * failed_call) with [hr], having made the steps before it. Used by win32_shared_test.c only.
 */
void dxc_dm_fail_next_for_test(const char *call, long hr);

/** The client area is now [width] x [height] pixels: the viewport is stopped and resized. */
void dxc_dm_resize(dxc_dm *dm, int32_t width, int32_t height);

/** DM_POINTERHITTEST for a touchpad's pointer [pointer_id]: hands it to the viewport, then updates once. */
void dxc_dm_set_contact(dxc_dm *dm, UINT32 pointer_id);

/** Moves the viewport on one frame (IDirectManipulationUpdateManager::Update); the handler runs inside. */
void dxc_dm_update(dxc_dm *dm);

/** Non-zero between the interaction's begin and its end: the window updates every turn and waits no longer than a frame. */
int dxc_dm_live(const dxc_dm *dm);

/** Releases everything dxc_dm_create made. */
void dxc_dm_release(dxc_dm *dm);

#ifdef __cplusplus
}
#endif

#endif
