#!/usr/bin/env bash
# Installs the probe app on the device adb sees, starts it, and waits for its verdict in logcat:
# "webview probe: ok" passes, "webview probe: N failed" or no verdict in 180 s fails. Every
# "webview probe:" line is printed. Run from extended/window after the app is built.
set -euo pipefail

apk="$(find build -path '*android-webview-probe*' -name '*.apk' ! -name '*unsigned*' | head -1)"
[[ -n "$apk" ]] || { echo "run-probe.sh: no probe APK under build/; build android-webview-probe first" >&2; exit 1; }
package=org.thisisthepy.compose.window.android.webview.probe

adb install -r "$apk"
adb logcat -c
adb shell am start -n "$package/.ProbeActivity"

for _ in $(seq 1 180); do
    lines="$(adb logcat -d -s DxcWebViewProbe:I | grep 'webview probe:' || true)"
    if grep -qE 'webview probe: (ok|[0-9]+ failed)$' <<<"$lines"; then
        echo "$lines"
        grep -qE 'webview probe: ok$' <<<"$lines"
        exit $?
    fi
    sleep 1
done
echo "$lines"
echo "run-probe.sh: no verdict from the probe in 180 s" >&2
adb logcat -d | tail -200 >&2
exit 1
