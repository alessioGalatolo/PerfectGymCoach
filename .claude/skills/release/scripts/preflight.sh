#!/usr/bin/env bash
# Usage: preflight.sh <version>. Checks everything a release needs, changes nothing (it only fetches).
set -uo pipefail
source "$(dirname "$0")/common.sh"
failed=0
ok() { echo "ok    $*"; }
fail() { echo "FAIL  $*"; failed=1; }

new=${1:-}
current=$(version_name app)
echo "current: $current (app $(version_code app), wear $(version_code wear))"
if ! valid_version "$new"; then
    fail "version must look like 1.2.3, got '$new'"
elif [[ $new == "$current" || $(printf '%s\n' "$new" "$current" | sort -V | tail -1) != "$new" ]]; then
    fail "$new is not newer than $current"
else
    ok "version $new"
fi

[[ $(git branch --show-current) == dev ]] && ok "on dev" || fail "not on the dev branch"
[[ -z $(git status --porcelain --untracked-files=no) ]] && ok "no uncommitted changes" || fail "uncommitted changes"
untracked=$(git ls-files --others --exclude-standard -- app wear shared gradle)
[[ -z $untracked ]] || echo "note  untracked files, not part of the release:"$'\n'"$untracked"

if git fetch --quiet origin --tags; then
    git merge-base --is-ancestor origin/dev dev && ok "dev has everything from origin/dev" || fail "origin/dev has commits that dev does not have"
    git merge-base --is-ancestor main origin/main && ok "local main can be updated" || fail "local main has commits that are not on origin/main"
    [[ -z $(git tag -l "v$new") ]] && ok "tag v$new is free" || fail "tag v$new already exists"

    # main only gets squash commits: the last released commit of dev is the newest one with the same files.
    main_tree=$(git rev-parse 'origin/main^{tree}')
    released=$(git log --format='%H %T' dev | awk -v t="$main_tree" '$2 == t && !f { print $1; f = 1 }')
    if [[ -n $released ]]; then
        echo "RELEASED=$released ($(git rev-list --count --no-merges "$released..dev") commits since)"
        git merge-base --is-ancestor origin/main dev && echo "SYNC=no" || echo "SYNC=needed"
    elif git merge-base --is-ancestor origin/main dev; then
        echo "note  main was merged into dev together with other changes: find the last released commit by hand"
        echo "SYNC=no"
    else
        fail "main has changes that dev never had (a hotfix?): merge main into dev normally first"
    fi
else
    fail "could not fetch from origin"
fi

if gh auth status -h github.com >/dev/null 2>&1; then
    ok "GitHub login"
    GIT_TERMINAL_PROMPT=0 GIT_ASKPASS=true SSH_ASKPASS=true \
        git -c credential.helper='!gh auth git-credential' push --quiet --dry-run origin dev 2>/dev/null \
        && ok "can push to origin" || fail "GitHub login can't push to origin (needs the repo scope)"
else
    fail "not logged in to GitHub: gh auth login -h github.com"
fi

if ! load_password; then
    fail "signing not set up: .claude/skills/release/scripts/setup-signing.sh"
elif check_key; then
    ok "signing key"
else
    fail "keystore password is wrong or the key is not the published one"
fi

exit $failed
