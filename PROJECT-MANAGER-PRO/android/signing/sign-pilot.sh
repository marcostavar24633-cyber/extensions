#!/usr/bin/env bash
set -euo pipefail
umask 077
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
[[ "$#" == 4 ]]
[[ "${PILOT_CERT_SHA256:-}" =~ ^[0-9a-f]{64}$ ]] || { echo "::error::Set the public PILOT_CERT_SHA256 variable."; exit 1; }
[[ -n ${PILOT_SIGNING_BUNDLE:-} ]] || { echo "::error::Configure PILOT_SIGNING_BUNDLE in Actions Secrets. No signed APK produced."; exit 1; }
printf '%s' "$PILOT_SIGNING_BUNDLE" > "$tmp/bundle"
unset PILOT_SIGNING_BUNDLE
cert=$(jq -er .sha256 "$tmp/bundle")
[[ "$cert" == "$PILOT_CERT_SHA256" ]] || { echo "::error::PILOT certificate does not match the pinned fingerprint."; exit 1; }
jq -er .key "$tmp/bundle" | base64 -d > "$tmp/key.der"
jq -er .cert "$tmp/bundle" | base64 -d > "$tmp/cert.der"
rm "$tmp/bundle"
[[ "$(sha256sum "$tmp/cert.der" | cut -d' ' -f1)" == "$PILOT_CERT_SHA256" ]]
signer=$(find "$ANDROID_HOME/build-tools" -name apksigner | sort -V | tail -1)
aapt=$(find "$ANDROID_HOME/build-tools" -name aapt | sort -V | tail -1)
[[ -x "$signer" && -x "$aapt" ]]
sign_one(){
 local src="$1" dst="$2"
 local pkg actual
 pkg=$("$aapt" dump badging "$src" | sed -n "s/^package: name='\([^']*\)'.*/\1/p")
 [[ "$pkg" == "com.projectmanagerpro.compat.pilot" ]] || { echo "::error::Refusing to sign non-PILOT package."; exit 1; }
 "$signer" sign --key "$tmp/key.der" --cert "$tmp/cert.der" --out "$dst" "$src"
 "$signer" verify --verbose --print-certs "$dst" > "$tmp/verify"
 actual=$(awk '/certificate SHA-256 digest:/{print $NF}' "$tmp/verify" | sort -u)
 [[ "$actual" == "$PILOT_CERT_SHA256" ]] || { echo "::error::PILOT APK signer mismatch."; exit 1; }
}
sign_one "$1" "$2"
sign_one "$3" "$4"
echo "PILOT certificate SHA-256: $PILOT_CERT_SHA256"
