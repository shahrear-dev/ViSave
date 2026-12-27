#!/usr/bin/env bash
# Only the protected signing step receives the four signing secrets.
set -euo pipefail
set +x
umask 077
: "${VISAVE_KEYSTORE_BASE64:?Missing original signing keystore}"
: "${VISAVE_KEY_ALIAS:?Missing signing alias}"
: "${VISAVE_STORE_PASSWORD:?Missing keystore password}"
: "${VISAVE_KEY_PASSWORD:?Missing key password}"
ks=$(mktemp "$RUNNER_TEMP/visave.XXXXXXXX")
trap 'rm -f "$ks"' EXIT
printf '%s' "$VISAVE_KEYSTORE_BASE64" | base64 --decode > "$ks"
unset VISAVE_KEYSTORE_BASE64
tools="$ANDROID_HOME/build-tools/35.0.0"
mkdir signed
for abi in arm64-v8a armeabi-v7a; do
    "$tools/apksigner" sign --ks "$ks" --ks-key-alias "$VISAVE_KEY_ALIAS" \
        --ks-pass env:VISAVE_STORE_PASSWORD --key-pass env:VISAVE_KEY_PASSWORD \
        --out "signed/ViSave-$abi.apk" "unsigned/ViSave-$abi.apk"
done
