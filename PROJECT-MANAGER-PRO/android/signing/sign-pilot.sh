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
sign_one(){
 local src="$1" dst="$2"
 local pkg actual
 [[ -f "$src" ]] || fail "Unsigned PILOT APK not found."
 pkg=$("$aapt" dump badging "$src" | sed -n "s/^package: name='\([^']*\)'.*/\1/p") || fail "Could not read APK package."
 [[ "$pkg" == "com.projectmanagerpro.compat.pilot" ]] || fail "Refusing to sign non-PILOT package."
 "$signer" sign --key "$tmp/key.der" --cert "$tmp/cert.der" --out "$dst" "$src" || fail "Android apksigner failed."
 "$signer" verify --verbose --print-certs "$dst" > "$tmp/verify" || fail "Android APK signature verification failed."
 actual=$(awk '/^Signer #[0-9]+ certificate SHA-256 digest:/{print $NF}' "$tmp/verify")
 [[ "$actual" == "$PILOT_CERT_SHA256" ]] || fail "PILOT APK signer mismatch or unexpected signer count."
}
sign_one "$1" "$2"
sign_one "$3" "$4"
echo "PILOT certificate SHA-256: $PILOT_CERT_SHA256"
