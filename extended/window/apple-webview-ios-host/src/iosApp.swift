import SwiftUI
import KotlinModules

// The key window an app in the foreground has; the tests start once it is on screen.
//
// From a run-loop timer, not a main-queue block: the web view delivers onReady and its other
// callbacks on the main queue, which is serial, so a test running inside a main-queue block
// would pump the run loop without the queue ever draining (fork-train-24, 46611677710: every
// test timed out waiting for onReady).
@main
struct WebViewTestHost: App {
    var body: some Scene {
        WindowGroup {
            Text("AppleWebViewIosTest").onAppear {
                Timer.scheduledTimer(withTimeInterval: 0, repeats: false) { _ in
                    exit(RunnerKt.runAppleWebViewIosTests())
                }
            }
        }
    }
}
