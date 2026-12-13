#!/usr/bin/env python3
"""The offsets dxc_webview.h asserts are the ones WebViewLayout.kt reads and writes.

    check-layout.py <dxc_webview.h> <WebViewLayout.kt>

The header states each layout as `offsetof(struct, field) == N` and `sizeof(struct) == N` in
static assertions every backend's compiler checks; the native image uses the constants in
WebViewLayout. This fails when the two disagree.
"""
import re
import sys

header, kotlin = (open(path).read() for path in sys.argv[1:3])
prefix = {"dxc_webview_event": "EVENT", "dxc_webview_callbacks": "CALLBACKS", "dxc_webview_config": "CONFIG"}
rename = {
    "navigation_starting": "NAVIGATION",
    "profile_directory": "PROFILE",
    "user_agent_suffix": "USER_AGENT_SUFFIX",
}
stated = {}
for struct, field, value in re.findall(r"offsetof\((dxc_webview_\w+), (\w+)\) == (\d+)", header):
    stated[f"{prefix[struct]}_{rename.get(field, field.upper())}"] = int(value)
for struct, value in re.findall(r"sizeof\((dxc_webview_\w+)\) == (\d+)", header):
    stated[f"{prefix[struct]}_SIZE"] = int(value)
kept = {name: int(value) for name, value in re.findall(r"const val (\w+) = (\d+)", kotlin)}
wrong = [f"{name}: header {value}, Kotlin {kept.get(name)}" for name, value in sorted(stated.items()) if kept.get(name) != value]
if not stated or wrong:
    print("dxc_webview.h and WebViewLayout.kt disagree:" if wrong else "no layout found in the header", *wrong, sep="\n  ")
    sys.exit(1)
print(f"{len(stated)} offsets and sizes agree")
