#ifndef DXC_WIN32_WEBVIEW_H
#define DXC_WIN32_WEBVIEW_H

// The surface of `c/win32_webview.cpp`: the OS webview host on Windows, WebView2
// (extended/window/docs/webview-host.md §6.2). One header for both consumers: the GraalVM path
// reaches these by symbol name from its `@CFunction` wrapper, the Kotlin/Native path runs
// cinterop over this file (`../win32_webview.def`). Nothing here includes `windows.h` or
// `WebView2.h`, so cinterop and any C compiler can read it.
//
// A webview is a child window of its own (the "host"), made against a parent HWND and handed
// to the window's native view slots (dxc_native_view_attach) as a view. The WebView2
// controller fills the host's client area and follows its size.
//
// Threads: every call except dxc_webview_respond and dxc_webview_fail is made on the thread
// that pumps the parent window, and every callback comes on that thread, from WebView2's
// events, which the message loop dispatches. dxc_webview_respond and dxc_webview_fail may be
// called from any thread: they copy the answer and post it to the host window.

#include <stddef.h>
#include <stdint.h>

#ifdef __cplusplus
extern "C" {
#endif

typedef struct dxc_webview dxc_webview;

enum {
    // The view is ready: `handle` is the host HWND. Everything else waits for this.
    DXC_WEBVIEW_READY = 1,
    // Creation failed: `text` is why. The view is unusable; destroy it.
    DXC_WEBVIEW_FAILED = 2,
    // A page asked for a new window; `url` is its target. Nothing opens.
    DXC_WEBVIEW_NEW_WINDOW = 3,
    // A navigation ended: `url`, `success` 1 or 0.
    DXC_WEBVIEW_LOAD_FINISHED = 4,
    DXC_WEBVIEW_TITLE_CHANGED = 5,
    // The page's bridge script posted `text` (WebViewBridge's tagged string), from a page at
    // `url` in the main frame.
    DXC_WEBVIEW_BRIDGE = 6,
    // Tab left the view (MoveFocusRequested): `success` 1 for next, 0 for previous.
    DXC_WEBVIEW_FOCUS_LEAVING = 7,
    // The browser or renderer process ended: `text` is the kind.
    DXC_WEBVIEW_PROCESS_GONE = 8,
    // A custom-scheme request, answered with dxc_webview_respond or dxc_webview_fail under
    // `id`: `url`, `method`, `headers` ("Name: value" lines joined by "\n"), `body` of
    // `body_length` bytes (NULL for none).
    DXC_WEBVIEW_RESOURCE = 9,
    // The request `id` will not be answered any more: the main frame navigated on, or the view
    // is going. A later answer under `id` is dropped.
    DXC_WEBVIEW_RESOURCE_CANCELLED = 10,
    // The result of dxc_webview_evaluate `id`: `success` 1 with the JSON in `text`, or 0 with
    // the error in `text`.
    DXC_WEBVIEW_SCRIPT_RESULT = 11,
    // The answer to request `id` reached the page; nothing more comes for it.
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

// What the caller is asked and told. `user` comes back in every call. The strings of an event
// live until the call returns.
typedef struct dxc_webview_callbacks {
    void *user;
    void (*event)(void *user, const dxc_webview_event *event);
    // Asked before every navigation; 1 lets it go on, 0 cancels it.
    int32_t (*navigation_starting)(void *user, const char *url, int32_t main_frame, int32_t user_initiated);
} dxc_webview_callbacks;

typedef struct dxc_webview_config {
    // The WebView2 user data folder (cookies, storage, cache). NULL: a folder of this process
    // under %TEMP%, removed by nothing; WebView2 always needs one.
    const char *profile_directory;
    // Custom schemes answered through DXC_WEBVIEW_RESOURCE, by name without the colon.
    const char *const *schemes;
    int32_t scheme_count;
    // Scripts run at document start in every page, in order (the bridge script first).
    const char *const *scripts;
    int32_t script_count;
    int32_t dev_tools;
    // Appended to the default user agent after a space; NULL for none.
    const char *user_agent_suffix;
    // The folder of a Fixed Version WebView2 runtime (browserExecutableFolder); NULL for the
    // installed Evergreen one. A folder without a runtime fails creation later, through
    // DXC_WEBVIEW_FAILED, never inside dxc_webview_create.
    const char *runtime_directory;
} dxc_webview_config;

// Whether a WebView2 runtime is installed: 1 with its version in `text`, or 0 with why not.
// `text` takes at most `capacity` bytes, ending in a zero.
int32_t dxc_webview_available(char *text, int32_t capacity);

// Starts making a webview in `parent` (an HWND). The config and its strings are copied. The
// view reports DXC_WEBVIEW_READY or DXC_WEBVIEW_FAILED later, never from inside this call.
// NULL only when out of memory or `parent` is not a window.
dxc_webview *dxc_webview_create(int64_t parent, const dxc_webview_config *config,
                                const dxc_webview_callbacks *callbacks);

void dxc_webview_navigate(dxc_webview *view, const char *url);
void dxc_webview_load_html(dxc_webview *view, const char *html, const char *base_url);
void dxc_webview_reload(dxc_webview *view);
void dxc_webview_stop(dxc_webview *view);
void dxc_webview_go_back(dxc_webview *view);
void dxc_webview_go_forward(dxc_webview *view);
// The URL of the main frame's document, copied into `text`; 0 when there is none yet.
int32_t dxc_webview_source(dxc_webview *view, char *text, int32_t capacity);
// Runs `script` in the main frame; the answer is DXC_WEBVIEW_SCRIPT_RESULT `id`. An `id` of 0
// asks for no answer.
void dxc_webview_evaluate(dxc_webview *view, const char *script, int64_t id);
void dxc_webview_set_zoom(dxc_webview *view, double factor);
// Keyboard focus into the page: 0 programmatic, 1 its first element, 2 its last.
void dxc_webview_focus(dxc_webview *view, int32_t direction);

// Answers the custom-scheme request `id`. From any thread; once; dropped after
// DXC_WEBVIEW_RESOURCE_CANCELLED or once the view is destroyed. `headers` as in the event.
void dxc_webview_respond(dxc_webview *view, int64_t id, int32_t status, const char *headers,
                         const uint8_t *body, int64_t body_length);
void dxc_webview_fail(dxc_webview *view, int64_t id);

// Takes the view down: every request still waiting is cancelled (and reported), the
// controller is closed and the host window destroyed. The caller detached the host from the
// native view slots first. No callback comes after this returns.
void dxc_webview_destroy(dxc_webview *view);

#ifdef __cplusplus
}
#endif

#endif
