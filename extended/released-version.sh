#!/usr/bin/env bash
# Says whether a build of this commit may carry a version of the fork.
#
# Usage: extended/released-version.sh <version>
#
# Prints one word:
#   release   this commit is the one tagged v<version>, so it is that version
#   dev       it is not, so a build of it has to be <version>-dev. Under the plain number it would
#             stand in for the release in a local repository, or be taken for it before there is
#             one, and nothing resolved there afterwards would say so
#
# A release is its tag, v<version>, in the fork's own repository. A clone may hold no tags, as a
# CI checkout does, so the repository is asked. When it cannot be asked and this clone has no such
# tag either, this fails and prints nothing: either word would be a guess.
set -euo pipefail

[[ $# -eq 1 && -n "$1" ]] || { echo "usage: released-version.sh <version>" >&2; exit 2; }
root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
repository="${EXTENDED_RELEASES_REPOSITORY:-https://github.com/thisisthepy/compose-multiplatform-core-extended.git}"
tag="refs/tags/v$1"

head="$(git -C "$root" rev-parse HEAD)"
if listed="$(git ls-remote "$repository" "$tag" "$tag^{}")"; then
    # An annotated tag is listed twice, the commit it names on the ^{} line.
    release="$(awk -v tag="$tag" '$2 == tag && !commit { commit = $1 } $2 == tag "^{}" { commit = $1 } END { print commit }' <<< "$listed")"
elif ! release="$(git -C "$root" rev-parse -q --verify "$tag^{commit}")"; then
    echo "error: cannot ask $repository which commit $1 is, and this clone has no tag v$1" >&2
    exit 1
fi

if [[ "$release" == "$head" ]]; then echo release; else echo dev; fi
