#!/usr/bin/env bash
# Refuses to publish the Gradle plugin from an old commit without a written reason.
#
# Usage: extended/plugin-revision.sh
#
# publish-local-all.sh publishes the plugin at the commit it names, PLUGIN_REVISION. Nothing in the
# build notices when that commit is left behind: 1.13.0-rc01-ext.3 was published with a plugin 176
# commits old. So the commit has to be the head of the plugin repository's branch extended, or
# a reason has to be written for another one.
#
# The reason is PLUGIN_BEHIND in the environment, or else PLUGIN_BEHIND_REASON in that script. The
# script's is for a commit that is meant to stay for a while. The environment is for one run, such as
# publishing a tagged commit after the plugin repository has moved on. A reason that is no longer
# true, because the commit is the head, is refused too when it is in the file: left there, it would
# excuse the next old commit.
#
# Only a run that publishes the plugin asks. A check on every pull request would fail for a commit
# somebody else merged into the plugin repository.
set -euo pipefail

script="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)/publish-local-all.sh"
value() { sed -n "s/^$1=\"\(.*\)\"\$/\1/p" "$script"; }
repository="${PLUGIN_REPOSITORY:-$(value PLUGIN_REPOSITORY)}"
revision="$(value PLUGIN_REVISION)"
written="$(value PLUGIN_BEHIND_REASON)"
reason="${PLUGIN_BEHIND:-$written}"

[[ "$revision" =~ ^[0-9a-f]{40}$ ]] || {
    echo "error: PLUGIN_REVISION in publish-local-all.sh is '$revision', not a full commit" >&2
    exit 1
}
listed="$(git ls-remote "$repository" refs/heads/extended)" || {
    echo "error: cannot ask $repository for the head of extended" >&2
    exit 1
}
head="${listed%%[[:space:]]*}"
[[ -n "$head" ]] || { echo "error: $repository has no branch extended" >&2; exit 1; }

if [[ "$revision" == "$head" ]]; then
    [[ -z "$written" ]] || {
        echo "error: PLUGIN_BEHIND_REASON in publish-local-all.sh says '$written', but the plugin is at the head of extended" >&2
        echo "       Empty it, or it would excuse the next old commit." >&2
        exit 1
    }
    echo "the plugin is at the head of extended, $head"
elif [[ -n "${reason//[[:space:]]/}" ]]; then
    echo "the plugin is at $revision, not at the head of extended, $head: $reason"
else
    echo "error: the plugin would be published from $revision, but extended is at $head" >&2
    echo "       Set PLUGIN_REVISION in extended/publish-local-all.sh to that commit. If the other one is" >&2
    echo "       meant, say why in PLUGIN_BEHIND_REASON there, or in PLUGIN_BEHIND for one run." >&2
    exit 1
fi
