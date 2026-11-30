import SwiftUI
import KotlinModules

// The key window an app in the foreground has; the tests start once it is on screen.
@main
struct WebViewTestHost: App {
    var body: some Scene {
        WindowGroup {
            Text("AppleWebViewIosTest").onAppear {
                DispatchQueue.main.async { exit(RunnerKt.runAppleWebViewIosTests()) }
            }
        }
    }
}
