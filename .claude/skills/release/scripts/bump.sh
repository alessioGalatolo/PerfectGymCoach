#!/usr/bin/env bash
# Usage: bump.sh <version>. Sets versionName in both apps and gives them the next two version codes.
set -euo pipefail
source "$(dirname "$0")/common.sh"

new=${1:-}
valid_version "$new" || die "usage: bump.sh 1.2.3"
[[ $new != "$(version_name app)" ]] || die "the version is already $new"
app=$(version_code app); wear=$(version_code wear)
last=$(( app > wear ? app : wear ))

set_version() {
    sed -i -E "s/^( *versionCode = )[0-9]+/\1$2/; s/^( *versionName = )\"[^\"]*\"/\1\"$new\"/" "$1/build.gradle.kts"
    [[ $(version_code "$1") == "$2" && $(version_name "$1") == "$new" ]] || die "could not set the version of $1"
}
set_version app $((last + 1))
set_version wear $((last + 2))
git --no-pager diff -U0 -- app/build.gradle.kts wear/build.gradle.kts
