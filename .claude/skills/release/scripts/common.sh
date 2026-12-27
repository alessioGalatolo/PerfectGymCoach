# Shared by the release scripts (sourced).
ROOT=$(git -C "$(dirname "${BASH_SOURCE[0]}")" rev-parse --show-toplevel)
cd "$ROOT"

KEYSTORE=${EF_KEYSTORE:-$ROOT/keystore.jks}
KEY_ALIAS=${EF_KEY_ALIAS:-upload}
# The keystore password, on one line. Outside the repository, readable only by the user.
PASS_FILE=${EF_PASS_FILE:-$HOME/.config/elevatefitness/keystore-password}
# SHA-256 of the certificate of the published APKs: an update signed with another one can't be installed.
CERT_SHA256=${EF_CERT_SHA256:-bd1ed4011c14e8f6a4fa290ec7c6569106bc918e0b572241253ec161589221dd}

die() { echo "ERROR: $*" >&2; exit 1; }

# Puts the password in the environment, so that it never shows up in a command line.
load_password() {
    [[ -r $PASS_FILE ]] || return 1
    IFS= read -r EF_STORE_PASS < "$PASS_FILE" || [[ -n $EF_STORE_PASS ]] || return 1
    export EF_STORE_PASS
}

# Fails if the password is wrong or the certificate is not the published one.
check_key() {
    local sha
    sha=$(keytool -exportcert -keystore "$KEYSTORE" -alias "$KEY_ALIAS" -storepass:env EF_STORE_PASS 2>/dev/null \
        | sha256sum | cut -d' ' -f1)
    [[ $sha == "$CERT_SHA256" ]]
}

valid_version() { [[ $1 =~ ^[0-9]+\.[0-9]+\.[0-9]+$ ]]; }
version_name() { sed -nE 's/^ *versionName = "([^"]+)".*/\1/p' "$1/build.gradle.kts"; }
version_code() { sed -nE 's/^ *versionCode = ([0-9]+).*/\1/p' "$1/build.gradle.kts"; }
