#!/usr/bin/env bash
# Fetches the WebView2 SDK the Windows webview host is compiled and linked against: its headers
# (WebView2.h, WebView2EnvironmentOptions.h) and WebView2LoaderStatic.lib, the loader linked into
# the application so no WebView2Loader.dll ships beside it (docs/webview-host.md §11, decision 1).
#
#   fetch-webview2-sdk.sh <dir>   → <dir>/include/*.h and <dir>/x64/WebView2LoaderStatic.lib
#
# One pinned version and its SHA-256, for CI and for the packager that links an application.
set -euo pipefail

version=1.0.4314.35
sha256=90778deb1b77e36292828b4b5833c9255c27533f40e0ddd55891ae718944edc4

out="${1:?usage: fetch-webview2-sdk.sh <dir>}"
mkdir -p "$out"
package="$out/microsoft.web.webview2.$version.nupkg"
if [[ ! -f "$package" ]]; then
    curl -fsSL --retry 5 --retry-all-errors -o "$package.part" \
        "https://api.nuget.org/v3-flatcontainer/microsoft.web.webview2/$version/microsoft.web.webview2.$version.nupkg"
    mv "$package.part" "$package"
fi
if command -v sha256sum >/dev/null; then got="$(sha256sum "$package" | cut -d' ' -f1)"; else got="$(shasum -a 256 "$package" | cut -d' ' -f1)"; fi
if [[ "$got" != "$sha256" ]]; then
    echo "fetch-webview2-sdk.sh: $package has SHA-256 $got, not $sha256" >&2
    exit 1
fi
rm -rf "${out:?}/include" "${out:?}/x64"
unzip -q -o "$package" 'build/native/include/*' 'build/native/x64/WebView2LoaderStatic.lib' -d "$out/unpacked"
mv "$out/unpacked/build/native/include" "$out/include"
mv "$out/unpacked/build/native/x64" "$out/x64"
rm -rf "${out:?}/unpacked"
echo "WebView2 SDK $version in $out"
