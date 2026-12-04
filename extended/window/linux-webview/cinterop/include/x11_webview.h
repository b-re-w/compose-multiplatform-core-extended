#ifndef DXC_X11_WEBVIEW_H
#define DXC_X11_WEBVIEW_H

// The surface of `x11_webview.c`: the OS webview host on Linux, WebKitGTK 4.1 in a GtkPlug
// (extended/window/docs/webview-host.md §6.3). The same contract as Windows' `win32_webview.h`,
// function for function and event for event, so one Kotlin layer reads both
// (common's NativeWebViewHost); the two declarations are compared by the workflow. Plus the
// two calls a Linux window loop makes to run GTK on its own thread: dxc_webview_pump and
// dxc_webview_poll_fds.
//
// GTK 3, WebKitGTK 4.1, libsoup 3 and GLib are opened with dlopen at the first
// dxc_webview_available or dxc_webview_create, so an application that shows no web content
// needs none of them installed, and dxc_webview_available says which is missing.
//
// A webview is a GtkPlug holding a WebKitWebView. The plug's X window is the handle handed to
// the window's native view slots (LinuxNativeViews), which reparent it; the plug follows the
// size the slot gives its window, and focus reaches it through XEmbed.
//
// Threads: every call except dxc_webview_respond and dxc_webview_fail is made on the thread
// that pumps the window, which is GTK's thread, and every callback comes on it, from
// dxc_webview_pump. dxc_webview_respond and dxc_webview_fail may be called from any thread.

#include <stddef.h>
#include <stdint.h>

#ifdef __cplusplus
extern "C" {
#endif

typedef struct dxc_webview dxc_webview;

enum {
    DXC_WEBVIEW_READY = 1,
    DXC_WEBVIEW_FAILED = 2,
    DXC_WEBVIEW_NEW_WINDOW = 3,
    DXC_WEBVIEW_LOAD_FINISHED = 4,
    DXC_WEBVIEW_TITLE_CHANGED = 5,
    DXC_WEBVIEW_BRIDGE = 6,
    DXC_WEBVIEW_FOCUS_LEAVING = 7,
    DXC_WEBVIEW_PROCESS_GONE = 8,
    DXC_WEBVIEW_RESOURCE = 9,
    DXC_WEBVIEW_RESOURCE_CANCELLED = 10,
    DXC_WEBVIEW_SCRIPT_RESULT = 11,
    DXC_WEBVIEW_RESOURCE_DONE = 12,
};

typedef struct dxc_webview_event {
    int32_t kind;
    int32_t success;
    int64_t id;
    int64_t handle;
    const char *url;
    const char *text;
    const char *method;
    const char *headers;
    const uint8_t *body;
    int64_t body_length;
} dxc_webview_event;

typedef struct dxc_webview_callbacks {
    void *user;
    void (*event)(void *user, const dxc_webview_event *event);
    int32_t (*navigation_starting)(void *user, const char *url, int32_t main_frame, int32_t user_initiated);
} dxc_webview_callbacks;

typedef struct dxc_webview_config {
    // The website data folder (cookies, storage, cache). NULL: nothing is kept after the view.
    const char *profile_directory;
    const char *const *schemes;
    int32_t scheme_count;
    const char *const *scripts;
    int32_t script_count;
    int32_t dev_tools;
    const char *user_agent_suffix;
    // Windows' Fixed Version WebView2 runtime (win32_webview.h); WebKitGTK is the system's, so
    // this is ignored here.
    const char *runtime_directory;
} dxc_webview_config;

int32_t dxc_webview_available(char *text, int32_t capacity);
// `parent` is the X window the view goes into (the slot container's top-level), for XEmbed.
dxc_webview *dxc_webview_create(int64_t parent, const dxc_webview_config *config,
                                const dxc_webview_callbacks *callbacks);
void dxc_webview_navigate(dxc_webview *view, const char *url);
void dxc_webview_load_html(dxc_webview *view, const char *html, const char *base_url);
void dxc_webview_reload(dxc_webview *view);
void dxc_webview_stop(dxc_webview *view);
void dxc_webview_go_back(dxc_webview *view);
void dxc_webview_go_forward(dxc_webview *view);
int32_t dxc_webview_source(dxc_webview *view, char *text, int32_t capacity);
void dxc_webview_evaluate(dxc_webview *view, const char *script, int64_t id);
void dxc_webview_set_zoom(dxc_webview *view, double factor);
void dxc_webview_focus(dxc_webview *view, int32_t direction);
void dxc_webview_respond(dxc_webview *view, int64_t id, int32_t status, const char *headers,
                         const uint8_t *body, int64_t body_length);
void dxc_webview_fail(dxc_webview *view, int64_t id);
void dxc_webview_destroy(dxc_webview *view);

// Runs what GTK has ready (its X connection, WebKit's processes, answers posted from other
// threads) and returns; never waits. The window loop calls it every turn while a view lives.
void dxc_webview_pump(void);

// The file descriptors GTK waits on, for the window loop to wait on beside its own X
// connection, and in `*timeout` the longest it may wait in milliseconds (-1: no limit).
// Answers how many it wrote, at most `capacity`; 0 while GTK is not open.
int32_t dxc_webview_poll_fds(int32_t *fds, int32_t capacity, int32_t *timeout);

#ifdef __cplusplus
}
#endif

#endif
