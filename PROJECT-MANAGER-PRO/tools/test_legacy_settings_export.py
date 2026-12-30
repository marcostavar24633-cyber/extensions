import hashlib
import pathlib
import tempfile
import unittest
from unittest.mock import patch, Mock

import legacy_settings_export as export


ID = "46b00000-0000-4000-8000-000000000001"
DEFAULT = """<?xml version='1.0' encoding='utf-8' standalone='yes' ?>
<map>
 <int name="interval" value="5" />
 <int name="size" value="90" />
 <boolean name="nativeAutoScroll" value="true" />
 <string name="command">Продолжай&#10;строка | 🧪</string>
 <string name="token">never export</string>
 <string name="lastPackage">com.android.chrome</string>
 <boolean name="autoConfirm" value="true" />
 <boolean name="restorePanel" value="true" />
</map>""".encode()
INDEX = f"""<map>
 <set name="ids"><string>default</string><string>{ID}</string></set>
 <string name="active">{ID}</string>
 <string name="name.{ID}">Второй</string>
</map>""".encode()
SECOND = b"""<map><string name="quickLabel0">QA</string>
<string name="quickCommand0">Check</string><int name="interval" value="3"/></map>"""
FILES = {
    "overlay.xml": DEFAULT, "project_index.xml": INDEX, f"overlay_{ID}.xml": SECOND,
    "github_monitor.xml": b"<map><string name='token'>SECRET</string></map>",
    "credential.xml": b"<map><string name='password'>SECRET</string></map>",
}
EXPECTED = export.Backup(
    0, {"size": 90, "nativeAutoScroll": True},
    (export.Profile("Второй", {"quickLabel0": "QA", "quickCommand0": "Check", "interval": 3}),
     export.Profile("Основной", {"interval": 5, "command": "Продолжай\nстрока | 🧪"})),
)


class CaptureTests(unittest.TestCase):
    def test_roundtrip_profiles_and_allowlist(self):
        reads = []

        def read(name):
            reads.append(name)
            return FILES[name]

        backup = export.capture(lambda: set(FILES), read)
        self.assertEqual(backup, EXPECTED)
        self.assertEqual(set(reads), {"overlay.xml", "project_index.xml", f"overlay_{ID}.xml"})
        encoded = export.encode(backup)
        self.assertEqual(export.verify(encoded), EXPECTED)
        self.assertNotIn(b"token", encoded)
        self.assertNotIn(b"restorePanel", encoded)
        self.assertNotIn(b"autoConfirm", encoded)

    def test_legacy_default_without_index_and_untouched_profile(self):
        self.assertEqual(export.capture(lambda: {"overlay.xml"}, lambda _: DEFAULT).active, 0)
        files = {"overlay.xml": DEFAULT, "project_index.xml": INDEX}
        backup = export.capture(lambda: set(files), files.__getitem__)
        self.assertEqual(backup.profiles[0].values, {})

    def test_bad_profile_id_never_used_as_path(self):
        data = b'<map><set name="ids"><string>../../secret</string></set></map>'
        files = {"overlay.xml": DEFAULT, "project_index.xml": data}
        seen = []

        def read(name):
            seen.append(name)
            return files[name]

        with self.assertRaises(export.ExportError):
            export.capture(lambda: set(files), read)
        self.assertEqual(seen, ["overlay.xml", "project_index.xml"])

    def test_xml_and_invalid_values(self):
        defects = [
            b'<!DOCTYPE map [<!ENTITY x "x">]><map/>',
            b'<map><int name="interval" value="0"/></map>',
            b'<map><int name="interval" value="3"/><int name="interval" value="4"/></map>',
            b'<map><string name="interval">5</string></map>',
            b'<map><int name="sendPollMs" value="333"/></map>',
            b'<map><boolean name="strict" value="yes"/></map>',
        ]
        for data in defects:
            with self.subTest(data=data), self.assertRaises(export.ExportError):
                export.capture(lambda: {"overlay.xml"}, lambda _: data)
        with self.assertRaises(export.ExportError):
            export.capture(lambda: {"overlay.xml", "overlay.xml.bak"}, lambda _: DEFAULT)

    def test_changed_snapshot_refused(self):
        stable = Mock(spec=export.AdbReader)
        stable.list_files.side_effect = [set(FILES), set(FILES)]
        stable.read_file.side_effect = FILES.__getitem__
        self.assertEqual(export.verify(export.stable_export(stable)), EXPECTED)
        changed = Mock(spec=export.AdbReader)
        changed.list_files.return_value = {"overlay.xml"}
        changed.read_file.side_effect = [DEFAULT, DEFAULT.replace(b'value="5"', b'value="6"')]
        with self.assertRaises(export.ExportError):
            export.stable_export(changed)


class BackupTests(unittest.TestCase):
    def test_canonical_golden_and_crc(self):
        data = export.encode(EXPECTED)
        body = (
            "AUTOCLICK-PRO-SETTINGS/1\nA|0|2\nG|nativeAutoScroll|b|true\nG|size|i|90\n"
            "P|0|0JLRgtC-0YDQvtC5\nV|0|interval|i|3\nV|0|quickCommand0|s|Q2hlY2s\n"
            "V|0|quickLabel0|s|UUE\nP|1|0J7RgdC90L7QstC90L7QuQ\n"
            "V|1|command|s|0J_RgNC-0LTQvtC70LbQsNC5CtGB0YLRgNC-0LrQsCB8IPCfp6o\nV|1|interval|i|5\n"
        ).encode()
        # Literal independent format fixture; Kotlin's Base64 and SHA256 contract.
        self.assertEqual(data, body + b"H|" + hashlib.sha256(body).hexdigest().encode() + b"\n")
        for broken in (data[:-1], data.replace(b"size|i|90", b"size|i|91"), b"\xff", b"x" * (export.MAX_BYTES + 1)):
            with self.assertRaises(export.ExportError):
                export.verify(broken)

    def test_signed_unknown_setting_and_duplicate_refused(self):
        good = export.encode(EXPECTED)
        prefix = good.rsplit(b"H|", 1)[0]
        for extra in (b"V|1|token|s|c2VjcmV0\n", b"V|1|interval|i|7\n", b"V|1|autoConfirm|b|true\n"):
            body = prefix + extra
            with self.assertRaises(export.ExportError):
                export.verify(body + b"H|" + hashlib.sha256(body).hexdigest().encode() + b"\n")

    def test_utf16_limits(self):
        p = export.Profile("😀" * 25, {})
        with self.assertRaises(export.ExportError):
            export.encode(export.Backup(0, {}, (p,)))

    def test_exclusive_output_and_verify(self):
        with tempfile.TemporaryDirectory() as tmp:
            target = pathlib.Path(tmp) / "settings.acpbackup"
            data = export.encode(EXPECTED)
            export.write_new(target, data)
            self.assertEqual(target.read_bytes(), data)
            with self.assertRaises(export.ExportError):
                export.write_new(target, b"other")
            self.assertEqual(target.read_bytes(), data)


class UsbTests(unittest.TestCase):
    @patch.object(export.shutil, "which", return_value="adb")
    @patch.object(export.subprocess, "run")
    def test_only_fixed_read_operations(self, run, which):
        def fake(argv, **kwargs):
            self.assertFalse(kwargs.get("shell", False))
            args = argv[1:]
            if args == ["-d", "get-serialno"]:
                content = b"usb1\n"
            elif args == ["-s", "usb1", "get-state"]:
                content = b"device\n"
            elif args == ["-s", "usb1", "exec-out", "run-as", export.PACKAGE, "ls", "-1", "shared_prefs"]:
                content = b"overlay.xml\ncredential.xml\n"
            elif args == ["-s", "usb1", "exec-out", "run-as", export.PACKAGE, "head", "-c",
                          str(export.MAX_BYTES + 1), "shared_prefs/overlay.xml"]:
                content = DEFAULT
            else:
                self.fail("Unexpected ADB operation")
            return Mock(returncode=0, stdout=content)

        run.side_effect = fake
        reader = export.AdbReader("adb")
        data = export.stable_export(reader)
        self.assertEqual(export.verify(data).profiles[0].name, "Основной")
        before = run.call_count
        for path in ("credential.xml", "../overlay.xml", "overlay_../../secret.xml"):
            with self.assertRaises(export.ExportError):
                reader.read_file(path)
        self.assertEqual(run.call_count, before)

    @patch.object(export.shutil, "which", return_value="adb")
    @patch.object(export.subprocess, "run")
    def test_device_change_and_permission_denied(self, run, which):
        run.side_effect = [Mock(returncode=0, stdout=b"usb1\n"), Mock(returncode=0, stdout=b"usb2\n")]
        reader = export.AdbReader("adb")
        with self.assertRaises(export.ExportError):
            reader.list_files()
        run.side_effect = [Mock(returncode=0, stdout=b"usb1\n"),
                           Mock(returncode=0, stdout=b"usb1\n"), Mock(returncode=0, stdout=b"device\n"),
                           Mock(returncode=1, stdout=b"private error")]
        reader = export.AdbReader("adb")
        with self.assertRaises(export.ExportError) as error:
            reader.list_files()
        self.assertNotIn("private error", str(error.exception))


if __name__ == "__main__":
    unittest.main()

