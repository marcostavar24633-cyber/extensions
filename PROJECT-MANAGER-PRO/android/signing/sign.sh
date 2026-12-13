#!/usr/bin/env bash
set -euo pipefail
umask 077
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
signer=$(find "$ANDROID_HOME/build-tools" -name apksigner | sort -V | tail -1)
test -x "$signer"
mode=test
if [[ ( -n ${BUNDLE:-} && -n ${STORE:-} ) || ( -n ${SIGNING_SEED:-} && ( -n ${BUNDLE:-} || -n ${STORE:-} ) ) ]]; then
 echo "::error::Multiple signing configurations. Refusing to select a key."
 exit 1
fi
if [[ -n ${SIGNING_SEED:-} || ( -z ${STORE:-} && -z ${BUNDLE:-} ) ]]; then
 if [[ -n ${SIGNING_SEED:-} ]]; then
  mode=release
 else
  echo '::warning::Testing with an ephemeral certificate. No Release APK will be exported.'
 fi
 CERT=$(python -B signing/identity.py "$tmp" "$mode")
 unset SIGNING_SEED
 args=(--key "$tmp/key.der" --cert "$tmp/cert.der")
elif [[ -n ${STORE:-} ]]; then
 mode=release
 printf %s "$STORE" | base64 -d > "$tmp/store"
 unset STORE
 args=(--ks "$tmp/store" --ks-key-alias "$KEY_ALIAS" --ks-pass env:STORE_PASS --key-pass env:KEY_PASS)
else
 mode=release
 printf %s "$BUNDLE" > "$tmp/bundle"
 unset BUNDLE
 jq -er .key "$tmp/bundle" | base64 -d > "$tmp/key.der"
 jq -er .cert "$tmp/bundle" | base64 -d > "$tmp/cert.der"
 CERT=$(jq -er .sha256 "$tmp/bundle")
 args=(--key "$tmp/key.der" --cert "$tmp/cert.der")
fi
[[ "$CERT" =~ ^[0-9a-f]{64}$ ]]
verify(){
 "$signer" verify --verbose --print-certs "$1" > "$tmp/verification"
 local actual
 actual=$(awk '/certificate SHA-256 digest:/{print $NF}' "$tmp/verification" | sort -u)
 if [[ "$actual" != "$CERT" ]]; then
  echo "::error::Certificate mismatch. Do not uninstall the existing app."
  exit 1
 fi
}
if [[ "$mode" == release && -f "$RUNNER_TEMP/published.apk" ]]; then
 verify "$RUNNER_TEMP/published.apk"
 cp "$RUNNER_TEMP/published.apk" "$RUNNER_TEMP/upgrade-source.apk"
fi
sign(){
 "$signer" sign "${args[@]}" --out "$2" "$1"
 verify "$2"
}
apk="project-manager-pro-$APK_VERSION_CODE.apk"
sign "$RUNNER_TEMP/lower-release.apk" "$RUNNER_TEMP/previous-release.apk"
sign app/build/outputs/apk/release/app-release-unsigned.apk "$apk"
sha256sum "$apk" > "$apk.sha256"
if [[ "$mode" == release ]]; then
 echo "Release certificate SHA-256: $CERT"
 {
  echo "### Android Release $APK_VERSION_CODE"
  echo "Certificate SHA-256: $CERT"
  echo
  cat "$apk.sha256"
 } >> "$GITHUB_STEP_SUMMARY"
else
 echo "Only a temporary certificate was tested. Do not use Debug for upgrades." >> "$GITHUB_STEP_SUMMARY"
fi
echo "mode=$mode" >> "$GITHUB_OUTPUT"
