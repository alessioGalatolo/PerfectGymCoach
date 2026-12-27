#!/usr/bin/env bash
# One-time setup, run by the user in a terminal: stores the keystore password for the release builds.
set -euo pipefail
source "$(dirname "$0")/common.sh"

[[ -f $KEYSTORE ]] || die "keystore not found: $KEYSTORE"
[[ -t 0 ]] || die "run this in your own terminal, it asks for the password"
IFS= read -rsp "Password of $KEYSTORE: " EF_STORE_PASS; echo
export EF_STORE_PASS
check_key || die "wrong password, or the key '$KEY_ALIAS' is not the one of the published APKs. Nothing was saved."

mkdir -p "$(dirname "$PASS_FILE")"
(umask 077; printf '%s\n' "$EF_STORE_PASS" > "$PASS_FILE")
chmod 600 "$PASS_FILE"
echo "Password checked and saved in $PASS_FILE (plain text, readable only by you)."
