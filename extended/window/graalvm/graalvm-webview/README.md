# graalvm-webview

The OS webview host for the native image (`org.thisisthepy.compose.window:graalvm-webview`):
`GraalWebViewHost(parentHandle)`, common's `NativeWebViewHost` over the webview C every system's
module carries (`dxc_webview.h`), called by name with `@CFunction`. The C calls back through two
`@CEntryPoint`s, entered on the isolate thread the view was made on (`user`), and says which view
with the tag it was given.

The functions have the same names on every system, so this one module serves all three; which C
an image links is the application's build, as it is for the window. An application that shows no
web content does not depend on this module, and its image links none of it.

## What an image links, by system

| System | Compile | Link |
|---|---|---|
| Windows | `windows-webview/c/win32_webview.cpp` with MSVC (`cl /c /std:c++17 /GR- /EHs-c-`, the WebView2 SDK's headers from `windows-webview/fetch-webview2-sdk.sh`) | the object, `WebView2LoaderStatic.lib`, `user32 gdi32 ole32 oleaut32 shlwapi advapi32` |
| macOS | `apple-webview/cinterop/include/apple_webview.m` with `clang -c -fobjc-arc` | the object, `-framework AppKit -framework CoreGraphics` (WebKit is opened with `dlopen` by the first host, #384) |
| Linux | `linux-webview/cinterop/include/x11_webview.c` with `cc -c -fPIC` | the object, `-ldl -lpthread`; GTK, WebKitGTK and libsoup are opened with `dlopen` |

## The loop

On Linux the window loop runs GTK on its thread: while a view lives it waits on
`GraalWebViewHost.pollDescriptors()` beside its X connection and calls `pump()` every turn. On
Windows and macOS both do nothing; the system's loop runs the webview.

## Tests

`check-layout.py` compares the struct offsets `WebViewLayout` uses with the static assertions in
`dxc_webview.h`, which every backend's compiler checks. `WebViewLayoutTest` reads events the way
the image does. `.github/workflows/extended-window-graalvm-webview.yml` runs both, checks that
every function the image calls is in the contract, and builds the module. The C behind it is each
backend module's, proven by its own probe.
