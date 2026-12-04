/*
 * The X11 pump's reach into GLib's default main context (#358, docs/x11-glib-pump.md).
 *
 * GLib is not linked: it is found with dlopen(RTLD_NOLOAD), so it is used only when the process
 * has loaded it already (WebKitGTK does). No system header is included here, so cinterop makes
 * Kotlin of these declarations alone; descriptor arrays are `struct pollfd` passed as void *.
 */
#ifndef DXC_GLIB_PUMP_H
#define DXC_GLIB_PUMP_H

/* 1 when GLib is loaded in the process and its calls are resolved. Retried until it is, then cached. */
int dxc_glib_available(void);

/*
 * The first half of one iteration: acquire, prepare, query. Returns how many descriptors GLib
 * wants watched, or -1 when GLib is absent or another thread owns the context (then nothing is
 * held and dxc_glib_end does nothing). *timeout is GLib's timeout: 0 when a source is ready,
 * -1 for none. On success the caller copies the descriptors with dxc_glib_fds and must call
 * dxc_glib_end once.
 */
int dxc_glib_begin(int *timeout);

/* Copies the descriptors of the last dxc_glib_begin into `out`, an array of struct pollfd. */
void dxc_glib_fds(void *out);

/* After the poll: copies revents back from `in`, the entries dxc_glib_fds filled. */
void dxc_glib_polled(const void *in);

/*
 * The second half: checks, dispatches when `dispatch` is non-zero, releases. Returns 1 when it
 * dispatched. Does nothing when dxc_glib_begin holds nothing.
 */
int dxc_glib_end(int dispatch);

/* For GlibPumpTest only: load GLib, add sources that count their runs, hold the context elsewhere. */
int dxc_glib_test_load(void);
void dxc_glib_test_timeout(unsigned int millis, void (*hook)(void));
void dxc_glib_test_fd(int fd);
int dxc_glib_test_count(void);
void dxc_glib_test_reset(void);
int dxc_glib_test_hold_start(void);
void dxc_glib_test_hold_stop(void);

#endif
