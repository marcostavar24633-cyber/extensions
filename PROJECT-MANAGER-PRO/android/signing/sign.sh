#!/usr/bin/env bash
set -euo pipefail
umask 077
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
signer=$(find "$ANDROID_HOME/build-tools" -name apksigner | sort -V | tail -1)
test -x "$signer"
mode=test
if [[ -n ${BUNDLE:-} && -n ${STORE:-} ]]; then
 echo "::error::Multiple signing configurations. Refusing to select a key."
 exit 1
fi
if [[ -n ${STORE:-} ]]; then
 mode=release
 printf %s "$STORE" | base64 -d > "$tmp/store"
 unset STORE
 args=(--ks "$tmp/store" --ks-key-alias "$KEY_ALIAS" --ks-pass env:STORE_PASS --key-pass env:KEY_PASS)
else
 if [[ -n ${BUNDLE:-} ]]; then
  mode=release
  printf %s "$BUNDLE" > "$tmp/bundle"
  unset BUNDLE
 else
  echo '::warning::Testing with an ephemeral certificate. No Release APK will be exported.'
  node signing/test-generator.cjs "$tmp/bundle"
 fi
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
echo "mode=$mode" >> "$GITHUB_OUTPUT"
