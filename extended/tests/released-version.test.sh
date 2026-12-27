#!/usr/bin/env bash
# Tests released-version.sh, and that publish-local-all.sh asks it before it publishes anything.
set -euo pipefail

here="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
extended="$(cd "$here/.." && pwd)"
work="$(mktemp -d "${RUNNER_TEMP:-$here}/released-version.XXXXXX")"
trap 'rm -rf "$work"' EXIT
failures=0
fail() { echo "  FAIL: $1" >&2; failures=$((failures + 1)); }
commit() { git -C "$1" -c user.name=test -c user.email=test@example.invalid commit -q --allow-empty -m "$2"; }

# The fork's repository, with a plain tag, an annotated tag and a commit after both.
origin="$work/origin"
git init -q "$origin"
mkdir -p "$origin/extended"
cp "$extended/released-version.sh" "$extended/publish-local-all.sh" "$origin/extended/"
{
    echo "jetbrains.publication.version.COMPOSE=9.0-ext.1"
    echo "jetbrains.publication.version.NAVIGATION=9.0-ext.1"
} > "$origin/gradle.properties"
git -C "$origin" add -A
commit "$origin" "the release"
git -C "$origin" tag v9.0-ext.1
git -C "$origin" -c user.name=test -c user.email=test@example.invalid tag -a -m "annotated" v9.0-ext.2
commit "$origin" "after the release"

# A clone without tags, as a CI checkout is.
clone="$work/clone"
git clone -q --no-tags "$origin" "$clone"
export EXTENDED_RELEASES_REPOSITORY="$origin"
says() { "$clone/extended/released-version.sh" "$1" 2>/dev/null || echo "exit $?"; }
expect() { [[ "$2" == "$3" ]] || fail "$1: expected '$2', got '$3'"; }

echo "released-version.sh"
expect "a release made from another commit" released "$(says 9.0-ext.1)"
expect "an annotated release made from another commit" released "$(says 9.0-ext.2)"
expect "a number no release has" free "$(says 9.0-ext.3)"
expect "a number that begins like a release's" free "$(says 9.0-ext.10)"
git -C "$clone" checkout -q HEAD~1
expect "the release's own commit" free "$(says 9.0-ext.1)"
expect "the annotated release's own commit" free "$(says 9.0-ext.2)"
git -C "$clone" checkout -q -

# With nobody to ask, the clone's own tag answers, and without one there is no answer.
export EXTENDED_RELEASES_REPOSITORY="$work/nowhere"
expect "no repository and no tag" "exit 1" "$(says 9.0-ext.1)"
git -C "$clone" fetch -q "$origin" refs/tags/v9.0-ext.1:refs/tags/v9.0-ext.1
expect "no repository and the clone's own tag" released "$(says 9.0-ext.1)"

echo "publish-local-all.sh"
export EXTENDED_RELEASES_REPOSITORY="$origin"
# It stops at the first thing after the check that is missing here, so nothing is ever built: the
# message says how far it came.
publish() { JAVA_HOME="$work" XWIN_DIR="$work" bash "$clone/extended/publish-local-all.sh" "$work/out" "$@" 2>&1 || true; }
[[ "$(publish --targets desktop)" == *"9.0-ext.1 is a release, made from another commit"* ]] ||
    fail "a released number is published from another commit"
[[ ! -e "$work/out" ]] || fail "it made its work directory before refusing"
[[ "$(publish --targets desktop --dev)" != *"is a release"* ]] || fail "--dev is refused"

if [[ $failures -gt 0 ]]; then
    echo "$failures failure(s)" >&2
    exit 1
fi
echo "ok"
