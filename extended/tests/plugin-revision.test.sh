#!/usr/bin/env bash
# Tests plugin-revision.sh, and that publish-local-all.sh asks it before it builds anything.
set -euo pipefail

here="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
extended="$(cd "$here/.." && pwd)"
work="$(mktemp -d "${RUNNER_TEMP:-$here}/plugin-revision.XXXXXX")"
trap 'rm -rf "$work"' EXIT
failures=0
fail() { echo "  FAIL: $1" >&2; failures=$((failures + 1)); }
unset PLUGIN_BEHIND

# The plugin's repository: two commits on extended, and a newer one on another branch.
plugin="$work/plugin"
git init -q "$plugin"
git -C "$plugin" checkout -q -b extended
commit() { git -C "$plugin" -c user.name=test -c user.email=test@example.invalid commit -q --allow-empty -m "$1"; git -C "$plugin" rev-parse HEAD; }
old="$(commit old)"
head="$(commit head)"
git -C "$plugin" checkout -q -b other
other="$(commit other)"

mkdir -p "$work/extended"
cp "$extended/plugin-revision.sh" "$work/extended/"
pin() { # <commit> <reason in the script>
    sed -e "s/^PLUGIN_REVISION=.*/PLUGIN_REVISION=\"$1\"/" -e "s/^PLUGIN_BEHIND_REASON=.*/PLUGIN_BEHIND_REASON=\"$2\"/" \
        "$extended/publish-local-all.sh" > "$work/extended/publish-local-all.sh"
}
export PLUGIN_REPOSITORY="$plugin"
check() { "$work/extended/plugin-revision.sh" > "$work/said" 2>&1; }

echo "plugin-revision.sh"
pin "$head" ""
check || fail "the head of extended is refused: $(cat "$work/said")"
pin "$old" ""
! check || fail "an old commit passes"
grep -qF "$head" "$work/said" || fail "the refusal does not name the head"
pin "$other" ""
! check || fail "a commit of another branch passes"
pin "$old" "the next one needs a newer Gradle"
check || fail "an old commit with a written reason is refused"
grep -qF "the next one needs a newer Gradle" "$work/said" || fail "the reason is not printed"
pin "$old" ""
PLUGIN_BEHIND="the tag is older" check || fail "a reason for one run is refused"
! PLUGIN_BEHIND="  " check || fail "a blank reason passes"
pin "$head" "no longer true"
! check || fail "a reason that is no longer true stays in the script"
pin "$head" ""
PLUGIN_BEHIND="the tag is older" check || fail "a reason for one run is refused at the head"
pin "${old:0:10}" ""
! check || fail "a short commit passes"
pin "$head" ""
! PLUGIN_REPOSITORY="$work/nowhere" check || fail "it passes with no repository to ask"

echo "publish-local-all.sh"
script="$extended/publish-local-all.sh"
[[ "$(grep -c '^PLUGIN_REVISION="[0-9a-f]\{40\}"$' "$script")" == 1 ]] || fail "it does not name one full plugin commit"
[[ "$(grep -c '^PLUGIN_BEHIND_REASON=".*"$' "$script")" == 1 ]] || fail "it has no line for the reason"
asks="$(grep -n '"\$here/plugin-revision.sh"' "$script" | cut -d: -f1 || true)"
builds="$(grep -n '^echo "==> 1\|^    *echo "==> 1\. ' "$script" | head -1 | cut -d: -f1)"
[[ -n "$asks" && "$asks" -lt "$builds" ]] || fail "it does not ask before the first build"

if [[ $failures -gt 0 ]]; then
    echo "$failures failure(s)" >&2
    exit 1
fi
echo "ok"
