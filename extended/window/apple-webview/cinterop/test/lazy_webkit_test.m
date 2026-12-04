// WebKit is loaded only when a webview is made (#384, compose-rust #1127 NFR-2).
//
// A process of its own, so nothing has made a host before it looks: Kotlin's test runner orders
// its tests as it likes. extended-window-macos.yml builds it with apple_webview.m and no
// -framework WebKit, checks with otool -L that the binary names no WebKit, and runs it:
//
//   clang -fobjc-arc -Iapple-webview/cinterop/include -o build/native/lazy_webkit_test \
//     apple-webview/cinterop/test/lazy_webkit_test.m build/native/apple_webview.o \
//     -framework Foundation -framework AppKit -framework CoreGraphics
//
// 1. Linked and running, with no host: no WebKit among the dyld images.
// 2. The first host loads it, and the host works: ready, its handle a WKWebView, a page loads.

#import <Foundation/Foundation.h>
#import <AppKit/AppKit.h>
#include <mach-o/dyld.h>
#include <string.h>

#include "dxc_webview.h"

static BOOL webkit_loaded(void) {
    for (uint32_t i = 0; i < _dyld_image_count(); i++) {
        const char *name = _dyld_get_image_name(i);
        if (name != NULL && strstr(name, "/WebKit.framework/") != NULL) return YES;
    }
    return NO;
}

static int failures;

static void check(BOOL ok, const char *what) {
    printf("%s: %s\n", ok ? "ok" : "FAILED", what);
    if (!ok) failures++;
}

static int64_t ready_handle;
static int loaded;

static void on_event(void *user, const dxc_webview_event *event) {
    (void)user;
    if (event->kind == DXC_WEBVIEW_READY) ready_handle = event->handle;
    if (event->kind == DXC_WEBVIEW_LOAD_FINISHED && event->success) loaded = 1;
    if (event->kind == DXC_WEBVIEW_FAILED) printf("failed: %s\n", event->text ? event->text : "");
}

static int32_t on_navigation(void *user, int64_t tag, const char *url, int32_t main_frame, int32_t user_initiated) {
    (void)user, (void)tag, (void)url, (void)main_frame, (void)user_initiated;
    return 1;
}

static BOOL pump_until(int *flag_or_null, int64_t *handle_or_null) {
    NSDate *deadline = [NSDate dateWithTimeIntervalSinceNow:20];
    while ([deadline timeIntervalSinceNow] > 0) {
        if (flag_or_null != NULL && *flag_or_null) return YES;
        if (handle_or_null != NULL && *handle_or_null != 0) return YES;
        [NSRunLoop.currentRunLoop runMode:NSDefaultRunLoopMode beforeDate:[NSDate dateWithTimeIntervalSinceNow:0.02]];
    }
    return NO;
}

int main(void) {
    @autoreleasepool {
        [NSApplication sharedApplication];
        check(!webkit_loaded(), "no WebKit image before any host");
        check(NSClassFromString(@"WKWebView") == nil, "no WKWebView class before any host");

        char text[256];
        check(dxc_webview_available(text, sizeof text) == 1, "available, without loading WebKit");
        check(!webkit_loaded(), "still no WebKit image after the availability check");

        dxc_webview_callbacks callbacks;
        memset(&callbacks, 0, sizeof callbacks);
        callbacks.event = on_event;
        callbacks.navigation_starting = on_navigation;
        dxc_webview_config config;
        memset(&config, 0, sizeof config);
        dxc_webview *view = dxc_webview_create(0, &config, &callbacks);
        check(view != NULL, "the first host is made");
        check(webkit_loaded(), "WebKit is among the images after the first host");
        if (view != NULL) {
            check(pump_until(NULL, &ready_handle), "the host is ready");
            Class webViewClass = NSClassFromString(@"WKWebView");
            check(webViewClass != nil &&
                      [(__bridge id)(void *)(intptr_t)ready_handle isKindOfClass:webViewClass],
                  "the handle is a WKWebView");
            dxc_webview_load_html(view, "<!doctype html><title>t</title>", "https://example.invalid/");
            check(pump_until(&loaded, NULL), "a page loads");
            dxc_webview *second = dxc_webview_create(0, &config, &callbacks);
            check(second != NULL, "a second host is made from the loaded WebKit");
            dxc_webview_destroy(second);
            dxc_webview_destroy(view);
        }
    }
    printf("%s\n", failures == 0 ? "lazy_webkit_test: passed" : "lazy_webkit_test: FAILED");
    return failures == 0 ? 0 : 1;
}
