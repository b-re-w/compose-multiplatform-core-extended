#ifndef DXC_WIN32_PROBE_WGC_H
#define DXC_WIN32_PROBE_WGC_H

// Probe instrument (probe/396-timing-10, PROBE_TRIPLE=1, not for merging): Windows.Graphics.Capture
// of the probe window (c/test/win32_probe_wgc.cpp).

#include <stdint.h>
#include <windows.h>

#ifdef __cplusplus
extern "C" {
#endif

/** One captured frame, mapped: BGRA bytes, bytes a row, its content size, SystemRelativeTime in QPC ms. */
typedef void (*probe_wgc_frame_fn)(const uint8_t *bgra, int pitch, int width, int height, double qpc_ms, void *context);

/**
 * Captures [window] until *stop is set, calling [on_frame] for every frame on this thread.
 * 0 when the capture ran, -1 when it could not start (logged).
 */
int probe_wgc_run(void *window, volatile LONG *stop, probe_wgc_frame_fn on_frame, void *context);

#ifdef __cplusplus
}
#endif

#endif
