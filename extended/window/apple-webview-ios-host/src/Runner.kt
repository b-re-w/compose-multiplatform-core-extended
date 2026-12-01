package org.thisisthepy.compose.window.apple.webview

import kotlin.experimental.ExperimentalNativeApi
import platform.Foundation.NSProcessInfo

/**
 * Runs each test of [AppleWebViewIosTest] on a fresh instance, as kotlin.test does, and closes
 * it after (its @AfterTest). Prints a line per test and `AppleWebViewIosTest: <n> passed, <m>
 * failed`, which the workflow reads; returns the exit status.
 *
 * A C symbol the app links by name, so Swift never imports the framework's Objective-C
 * header: that header carries all of `common`'s API, and clang cannot read it (a constant
 * named HELP, 46568305625).
 */
@OptIn(ExperimentalNativeApi::class)
@CName("apple_webview_ios_run_tests")
fun runAppleWebViewIosTests(): Int {
    // Which simulator the app runs in, to read against the one the workflow booted.
    println("simulator: ${NSProcessInfo.processInfo.environment["SIMULATOR_UDID"]}")
    val tests: List<Pair<String, AppleWebViewIosTest.() -> Unit>> = listOf(
        "the_handle_is_a_uiview_and_a_page_answers_scripts_as_json" to { the_handle_is_a_uiview_and_a_page_answers_scripts_as_json() },
        "messages_go_both_ways_through_the_shim" to { messages_go_both_ways_through_the_shim() },
        "a_custom_scheme_is_answered_later_from_another_thread" to { a_custom_scheme_is_answered_later_from_another_thread() },
    )
    var failed = 0
    for ((name, test) in tests) {
        val instance = AppleWebViewIosTest()
        val result = runCatching { instance.test() }
        runCatching { instance.close() }
        result.onSuccess { println("PASSED $name") }.onFailure {
            failed++
            println("FAILED $name: $it")
            it.printStackTrace()
        }
    }
    println("AppleWebViewIosTest: ${tests.size - failed} passed, $failed failed")
    return if (failed == 0) 0 else 1
}
