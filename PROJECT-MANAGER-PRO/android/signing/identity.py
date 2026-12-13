"""Fixed Android signing identity v1. Changing any certificate byte breaks upgrades."""
import datetime
import hashlib
import os
import secrets
import sys
from pathlib import Path

from cryptography import x509
from cryptography.hazmat.primitives import hashes, serialization
from cryptography.hazmat.primitives.asymmetric import ec
from cryptography.hazmat.primitives.kdf.hkdf import HKDF
from cryptography.hazmat.primitives.kdf.scrypt import Scrypt


def identity(seed):
    if not (48 <= len(seed) <= 128 and seed.isascii() and seed.isprintable()
            and " " not in seed and len(set(seed)) >= 16):
        raise SystemExit("Use 48–128 random ASCII characters from a password manager.")
    master = Scrypt(salt=b"AutoClickPro/com.projectmanagerpro.compat/signing/v1",
                    length=32, n=2**17, r=8, p=1).derive(seed.encode("ascii"))
    for counter in range(256):
        scalar = HKDF(algorithm=hashes.SHA256(), length=32, salt=None,
                      info=b"signing-key" + bytes([counter])).derive(master)
        value = int.from_bytes(scalar, "big")
        if 0 < value < ec.SECP256R1().group_order:
            break
    else:
        raise RuntimeError("No valid signing scalar")
    key = ec.derive_private_key(value, ec.SECP256R1())
    name = x509.Name([x509.NameAttribute(x509.NameOID.COMMON_NAME, "AutoClick Pro Android")])
    cert = (x509.CertificateBuilder().subject_name(name).issuer_name(name)
            .public_key(key.public_key()).serial_number(1)
            .not_valid_before(datetime.datetime(2024, 1, 1, tzinfo=datetime.timezone.utc))
            .not_valid_after(datetime.datetime(2076, 1, 1, tzinfo=datetime.timezone.utc))
            .sign(key, hashes.SHA256(), ecdsa_deterministic=True))
    der = serialization.Encoding.DER
    return (key.private_bytes(der, serialization.PrivateFormat.PKCS8, serialization.NoEncryption()),
            cert.public_bytes(der))


if __name__ == "__main__":
    os.umask(0o077)
    temp = Path(sys.argv[1])
    seed = os.environ.pop("SIGNING_SEED", "")
    if sys.argv[2] == "test":
        # Only the test branch can create an ephemeral key.
        seed = secrets.token_urlsafe(48)
    elif sys.argv[2] != "release" or not seed or seed in (seed + seed)[1:-1]:
        raise SystemExit("Missing signing configuration")
    key, cert = identity(seed)
    if (key, cert) != identity(seed):
        raise SystemExit("Signing identity is not reproducible")
    (temp / "key.der").write_bytes(key)
    (temp / "cert.der").write_bytes(cert)
    print(hashlib.sha256(cert).hexdigest())
