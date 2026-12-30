import unittest
from verify_migration_apk import GateError, verify_badging, verify_cert

PIN = "a" * 64
HEADER = "Verifies\nVerified using v2 scheme (APK Signature Scheme v2): true\nNumber of signers: 1\n"
LEGACY = f"Signer #1 certificate SHA-256 digest: {PIN}\n"
MODERN = f"V2 Signer: certificate SHA-256 digest: {PIN}\n"
PACKAGE = "package: name='com.projectmanagerpro.compat' versionCode='711' versionName='0.1.711'\n"


class CertificateTests(unittest.TestCase):
    def test_legacy(self):
        verify_cert(HEADER + LEGACY, PIN)

    def test_observed_ci_format(self):
        verify_cert(HEADER + MODERN, PIN)

    def test_multiple_schemes_same_cert(self):
        verify_cert(HEADER + MODERN + f"V3 Signer: certificate SHA-256 digest: {PIN.upper()}\n", PIN)

    def test_v31(self):
        verify_cert(HEADER.replace("v2 scheme", "v3.1 scheme")
                    + f"V3.1 Signer: certificate SHA-256 digest: {PIN}\n", PIN)

    def test_missing_digest(self):
        with self.assertRaisesRegex(GateError, "SIGNER_DIGEST_MISSING"):
            verify_cert(HEADER, PIN)

    def test_wrong_cert(self):
        with self.assertRaisesRegex(GateError, "CERTIFICATE_MISMATCH"):
            verify_cert(HEADER + MODERN.replace(PIN, "b" * 64), PIN)

    def test_other_scheme_wrong_cert(self):
        with self.assertRaisesRegex(GateError, "CERTIFICATE_MISMATCH"):
            verify_cert(HEADER + MODERN + f"V3 Signer: certificate SHA-256 digest: {'b' * 64}\n", PIN)

    def test_multiple_signers(self):
        with self.assertRaisesRegex(GateError, "SIGNER_COUNT"):
            verify_cert(HEADER.replace("signers: 1", "signers: 2") + MODERN, PIN)

    def test_numbered_second_signer(self):
        with self.assertRaisesRegex(GateError, "SIGNER_REPORT_FORMAT"):
            verify_cert(HEADER + MODERN + f"Signer #2 certificate SHA-256 digest: {PIN}\n", PIN)

    def test_duplicate_label(self):
        with self.assertRaisesRegex(GateError, "SIGNER_REPORT_DUPLICATE"):
            verify_cert(HEADER + MODERN + MODERN, PIN)

    def test_missing_modern_scheme(self):
        with self.assertRaisesRegex(GateError, "MODERN_SIGNATURE_MISSING"):
            verify_cert(HEADER.replace(": true", ": false") + MODERN, PIN)

    def test_unknown_signer_label(self):
        with self.assertRaisesRegex(GateError, "SIGNER_REPORT_FORMAT"):
            verify_cert(HEADER + f"Unknown certificate SHA-256 digest: {PIN}\n", PIN)

    def test_invalid_pin(self):
        with self.assertRaisesRegex(GateError, "EXPECTED_PIN_INVALID"):
            verify_cert(HEADER + MODERN, "")


class PackageTests(unittest.TestCase):
    def test_expected(self):
        verify_badging(PACKAGE, 711)

    def test_noncanonical_field_order(self):
        verify_badging("package: versionCode='711' name='com.projectmanagerpro.compat' versionName='0.1.711'\n", 711)

    def test_lower_version(self):
        verify_badging(PACKAGE.replace("711", "710"), 710)

    def test_wrong_package(self):
        with self.assertRaisesRegex(GateError, "PACKAGE_MISMATCH"):
            verify_badging(PACKAGE.replace(".compat", ".other"), 711)

    def test_wrong_version_code(self):
        with self.assertRaisesRegex(GateError, "VERSION_CODE_MISMATCH"):
            verify_badging(PACKAGE, 710)

    def test_wrong_version_name(self):
        with self.assertRaisesRegex(GateError, "VERSION_NAME_MISMATCH"):
            verify_badging(PACKAGE.replace("0.1.711", "0.1.710"), 711)

    def test_duplicate_field(self):
        with self.assertRaisesRegex(GateError, "PACKAGE_REPORT_FORMAT"):
            verify_badging(PACKAGE.strip() + " versionCode='711'\n", 711)

    def test_split(self):
        with self.assertRaisesRegex(GateError, "PACKAGE_REPORT_FORMAT"):
            verify_badging(PACKAGE.strip() + " split='feature'\n", 711)


if __name__ == "__main__":
    unittest.main()
