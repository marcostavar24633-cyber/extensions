#!/usr/bin/env bash
# Never trace this script: the signing bundle is confidential.
set +x
set -euo pipefail
umask 077
fail(){ printf '::error::%s\n' "$1" >&2; exit 1; }
check=false
if [[ "$#" == 1 && "$1" == "--check" ]]; then check=true
elif [[ "$#" != 4 ]]; then fail "PILOT signer requires --check or two input/output APK pairs."; fi
[[ "${PILOT_CERT_SHA256:-}" =~ ^[0-9a-f]{64}$ ]] || fail "Set the public PILOT_CERT_SHA256 variable (64 lowercase hex characters)."
[[ -n ${PILOT_SIGNING_BUNDLE:-} ]] || fail "Configure PILOT_SIGNING_BUNDLE in Actions Secrets. No signed APK produced."
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT

# Keep all private material out of command arguments and logs. Fixed diagnostic
# messages only; JSON parse errors can contain fragments of the secret.
node - "$tmp" <<'NODE'
const fs = require('node:fs');
const { X509Certificate, createPrivateKey, createHash } = require('node:crypto');
const path = require('node:path');
const fail = message => { console.error('::error::' + message); process.exit(1); };
let bundle;
try { bundle = JSON.parse(process.env.PILOT_SIGNING_BUNDLE); }
catch { fail('PILOT secret is not valid JSON. Restore the existing encrypted backup and copy the signing secret, not the fingerprint or password.'); }
if (!bundle || typeof bundle !== 'object' || Array.isArray(bundle) ||
    !['key','cert','sha256'].every(k => typeof bundle[k] === 'string') ||
    !/^[0-9a-f]{64}$/.test(bundle.sha256))
  fail('PILOT secret has the wrong structure. Copy the signing bundle from the existing verified backup, not the encrypted backup or SHA-256.');
const pinned = process.env.PILOT_CERT_SHA256;
if (bundle.sha256 !== pinned) fail('PILOT secret fingerprint differs from the pinned public variable. Restore the same key; do not generate a replacement.');
function decode(value) {
  const decoded = Buffer.from(value,'base64');
  if (!decoded.length || decoded.toString('base64') !== value) fail('PILOT secret contains invalid base64. Restore and copy the original bundle.');
  return decoded;
}
const certBytes = decode(bundle.cert), keyBytes = decode(bundle.key);
if (createHash('sha256').update(certBytes).digest('hex') !== pinned)
  fail('PILOT certificate bytes do not match the pinned fingerprint.');
let certificate, privateKey;
try {
  certificate = new X509Certificate(certBytes);
  privateKey = createPrivateKey({ key: keyBytes, format:'der', type:'pkcs8' });
} catch { fail('PILOT certificate or private key cannot be decoded. Restore the original backup.'); }
if (!certificate.checkPrivateKey(privateKey) || !certificate.verify(certificate.publicKey))
  fail('PILOT certificate and private key do not form the expected self-signed pair.');
try {
  fs.writeFileSync(path.join(process.argv[2],'key.der'),keyBytes,{mode:0o600});
  fs.writeFileSync(path.join(process.argv[2],'cert.der'),certBytes,{mode:0o600});
} catch { fail('PILOT signing material could not be prepared in the temporary directory.'); }
console.log('PILOT bundle, pinned certificate and private key verified.');
NODE
unset PILOT_SIGNING_BUNDLE
if "$check"; then exit 0; fi
[[ -d "${ANDROID_HOME:-}/build-tools" ]] || fail "Android SDK build-tools not found."
signer=$(find "$ANDROID_HOME/build-tools" -name apksigner | sort -V | tail -1)
aapt=$(find "$ANDROID_HOME/build-tools" -name aapt | sort -V | tail -1)
[[ -x "$signer" && -x "$aapt" ]] || fail "Android apksigner or aapt not found."
signer_dir=$(dirname "$signer")
apkjar="$signer_dir/lib/apksigner.jar"
[[ -f "$apkjar" ]] || fail "Android apksigner library not found."
script_dir=$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)
[[ -f "$script_dir/VerifyPilotSigner.java" ]] || fail "PILOT APK verifier source not found."
# Compile once with the same SDK library used by apksigner. Never use text-report
# labels to determine the identity of the verified signer.
mkdir "$tmp/classes"
javac -cp "$apkjar" -d "$tmp/classes" "$script_dir/VerifyPilotSigner.java" || fail "PILOT verifier compilation failed."
verify_pin(){ java -cp "$apkjar:$tmp/classes" VerifyPilotSigner "$1" "$2"; }
sign_one(){
 local src="$1" dst="$2"
 local pkg
 [[ -f "$src" ]] || fail "Unsigned PILOT APK not found."
 pkg=$("$aapt" dump badging "$src" | sed -n "s/^package: name='\([^']*\)'.*/\1/p") || fail "Could not read APK package."
 [[ "$pkg" == "com.projectmanagerpro.compat.pilot" ]] || fail "Refusing to sign non-PILOT package."
 "$signer" sign --key "$tmp/key.der" --cert "$tmp/cert.der" --out "$dst" "$src" || fail "Android apksigner failed."
 "$signer" verify "$dst" || fail "Android APK signature verification failed."
 verify_pin "$dst" "$PILOT_CERT_SHA256" || fail "PILOT APK pinned signer verification failed."
}
sign_one "$1" "$2"
sign_one "$3" "$4"
# Negative controls exercise the real verifier: a valid APK with a different
# expected pin, and the original unsigned APK, must fail for specific reasons.
wrong_pin=$(printf '0%.0s' {1..64})
if [[ "$wrong_pin" == "$PILOT_CERT_SHA256" ]]; then wrong_pin=$(printf '1%.0s' {1..64}); fi
status=0
verify_pin "$4" "$wrong_pin" > "$tmp/negative" 2>&1 || status=$?
[[ "$status" == 3 ]] || fail "Wrong-pin negative verification test failed."
status=0
verify_pin "$3" "$PILOT_CERT_SHA256" > "$tmp/negative" 2>&1 || status=$?
[[ "$status" == 5 ]] || fail "Unsigned APK negative verification test failed."
echo "Verifier negative controls passed (wrong pin and unsigned APK)."
echo "PILOT certificate SHA-256: $PILOT_CERT_SHA256"
