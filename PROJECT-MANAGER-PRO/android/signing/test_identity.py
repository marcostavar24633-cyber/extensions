import hashlib
import secrets
import unittest

from identity import identity


class IdentityTests(unittest.TestCase):
    def test_public_fixture(self):
        # Public compatibility vector only, never sign APKs with this.
        _, cert = identity("0123456789abcdef" * 4)
        self.assertEqual(hashlib.sha256(cert).hexdigest(),
                         "7ea43a7a803f00013166aff2405587229f399b2cdb4c825d353deb3398b0cdab")

    def test_stable_and_distinct(self):
        seed = secrets.token_hex(32)
        first = identity(seed)
        self.assertEqual(first, identity(seed))
        self.assertNotEqual(first[1], identity(secrets.token_hex(32))[1])

    def test_invalid_inputs(self):
        for seed in ["", "a" * 64, secrets.token_hex(32) + " ", "password"]:
            with self.assertRaises(SystemExit):
                identity(seed)


if __name__ == "__main__":
    unittest.main()
