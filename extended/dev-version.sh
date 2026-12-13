# Sourced by publish-local-all.sh --dev (extended/tests/dev-version.test.sh tests it).
#
# The Compose build turns the fork's version into -ext.<N>-dev itself (-Pextended.publication.dev,
# JetBrainsVersionsService). Amper and the scripts that publish skiko-awt and native/linux do not
# read gradle.properties: they name the version in their own files, as a module's own version and
# as its dependencies on the fork's Compose. For a -dev run those files say -dev for as long as
# the run lasts, and are put back as they were when it ends, so nothing of it is committed.

# The files of the Amper projects and the skiko scripts that name <base>, documentation and tests
# aside. Not the publishing scripts in extended/ and extended/compose: bash reads a running
# script as it goes, and those only name the version in comments.
dev_version_files() { # <root> <base>
    git -C "$1" grep -l -F "$2" -- extended/window extended/design-systems extended/skiko \
        ':!*.md' ':!*/tests/*' ':!*test*' || true
}

# Copies each such file to <save-dir> and rewrites <base> to <base>-dev in it (a version that is
# already -dev stays as it is).
dev_version_apply() { # <root> <base> <save-dir>
    local root="$1" base="$2" saved="$3" file
    rm -rf "$saved"
    mkdir -p "$saved"
    while IFS= read -r file; do
        [[ -n "$file" ]] || continue
        mkdir -p "$saved/$(dirname "$file")"
        cp -p "$root/$file" "$saved/$file"
        BASE="$base" perl -pi -e 's/\Q$ENV{BASE}\E(?!-dev)/$ENV{BASE}-dev/g' "$root/$file"
    done < <(dev_version_files "$root" "$base")
}

# Puts back every file dev_version_apply saved.
dev_version_restore() { # <save-dir> <root>
    local saved="$1" root="$2"
    [[ -d "$saved" ]] || return 0
    (cd "$saved" && find . -type f) | while IFS= read -r file; do
        cp -p "$saved/$file" "$root/$file"
    done
}
