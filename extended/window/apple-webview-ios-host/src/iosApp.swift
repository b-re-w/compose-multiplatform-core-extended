import SwiftUI

// The key window an app in the foreground has; the tests start once it is on screen.
@main
struct WebViewTestHost: App {
    var body: some Scene {
        WindowGroup {
            Text("AppleWebViewIosTest").onAppear {
                DispatchQueue.main.async { exit(appleWebViewIosRunTests()) }
            }
        }
    }
}

// The Kotlin entry point as a C symbol (Runner.kt, @CName), linked directly: the framework's
// Objective-C header is not imported, as clang cannot read all of common's API in it.
@_silgen_name("apple_webview_ios_run_tests")
func appleWebViewIosRunTests() -> Int32
