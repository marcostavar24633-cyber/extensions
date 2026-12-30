#!/usr/bin/env python3
"""Read-only, local USB export for the debuggable AutoClick Pro Android app.

No network, credential files, device writes, signing operations or APK install.
The output is plaintext configuration, not a complete device/app backup.
"""
from __future__ import annotations

import argparse
import base64
import hashlib
import re
import shutil
import subprocess
import sys
import xml.etree.ElementTree as ET
from dataclasses import dataclass
from pathlib import Path
from typing import Callable

PACKAGE = "com.projectmanagerpro.compat"
HEADER = "AUTOCLICK-PRO-SETTINGS/1"
MAX_BYTES = 2 * 1024 * 1024
MAX_PROFILES = 32
MAX_SOURCE_BYTES = 8 * MAX_BYTES
ID = re.compile(r"[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\Z")
PANEL_BOOLS = {"nativeAutoScroll", "nativeAutoModel", "autoCollapse", "keepPanelUnfocused", "snapEdge"}
PANEL_INTS = {"size": (70, 130), "opacity": (20, 100), "x": (0, 100000), "y": (0, 100000)}
PROFILE_BOOLS = {"quickVisible", "strict", "antiStuck"}
PROFILE_INTS = {
    "interval": (1, 3600), "maxIterations": (1, 1000), "cycleSeconds": (1, 3600),
    "ciWaitSeconds": (0, 3600), "stallLimit": (1, 20), "repeatThreshold": (2, 5),
    "sendPollMs": (250, 2000), "quickPollMs": (250, 2000),
}
PROFILE_STRINGS = {
    "command": 16000, "first": 16000, "second": 16000, "presets": 320000,
    **{"recovery_" + k: 16000 for k in ("alternative", "first", "second", "tools", "extended")},
    **{f"quickLabel{i}": 24 for i in range(5)},
    **{f"quickCommand{i}": 16000 for i in range(5)},
}
Setting = bool | int | str


class ExportError(Exception):
    """Fixed, non-data-bearing error message."""


@dataclass(frozen=True)
class Profile:
    name: str
    values: dict[str, Setting]


@dataclass(frozen=True)
class Backup:
    active: int
    panel: dict[str, Setting]
    profiles: tuple[Profile, ...]


def require(condition: bool, message: str = "Invalid or unsupported settings") -> None:
    if not condition:
        raise ExportError(message)


def utf16_len(value: str) -> int:
    return len(value.encode("utf-16-le")) // 2


def control(value: str) -> bool:
    return any(ord(ch) < 32 or 127 <= ord(ch) <= 159 for ch in value)


def valid_id(value: str) -> bool:
    return value == "default" or bool(ID.fullmatch(value))


def valid_name(value: str) -> bool:
    return 1 <= utf16_len(value) <= 48 and bool(value.strip()) and value == value.strip() and not control(value)


def preferences(panel: bool) -> set[str]:
    return PANEL_BOOLS | set(PANEL_INTS) if panel else PROFILE_BOOLS | set(PROFILE_INTS) | set(PROFILE_STRINGS)


def valid_value(panel: bool, key: str, value: Setting) -> bool:
    ints = PANEL_INTS if panel else PROFILE_INTS
    bools = PANEL_BOOLS if panel else PROFILE_BOOLS
    if key in ints:
        lo, hi = ints[key]
        return type(value) is int and lo <= value <= hi and (
            key not in {"sendPollMs", "quickPollMs"} or value % 250 == 0
        )
    if key in bools:
        return type(value) is bool
    if panel or key not in PROFILE_STRINGS or type(value) is not str:
        return False
    if utf16_len(value) > PROFILE_STRINGS[key] or "\0" in value:
        return False
    if key.startswith("quickLabel"):
        return bool(value.strip()) and not control(value)
    if key.startswith("quickCommand") or key == "command":
        return bool(value.strip())
    return True


def xml_map(data: bytes) -> list[ET.Element]:
    require(0 < len(data) <= MAX_BYTES, "Invalid preference file size")
    try:
        # Android SharedPreferences is UTF-8. Reject DTDs/entities, including
        # alternate encodings, before parsing. Never print data or parser errors.
        text = data.decode("utf-8-sig", errors="strict")
        require("<!DOCTYPE" not in text.upper() and "<!ENTITY" not in text.upper(),
                "Unsupported XML declaration")
        root = ET.fromstring(text)
        require(root.tag == "map" and len(root) <= 4096, "Invalid preference structure")
        return list(root)
    except (UnicodeError, ET.ParseError):
        raise ExportError("Invalid preference XML") from None


def one_value(node: ET.Element) -> Setting:
    require(len(node) == 0, "Invalid nested preference")
    if node.tag == "string":
        require(set(node.attrib) == {"name"}, "Invalid string preference")
        return node.text or ""
    if node.tag == "boolean":
        require(set(node.attrib) == {"name", "value"} and node.get("value") in {"true", "false"},
                "Invalid boolean preference")
        return node.get("value") == "true"
    if node.tag == "int":
        raw = node.get("value", "")
        require(set(node.attrib) == {"name", "value"} and bool(re.fullmatch(r"-?[0-9]{1,10}", raw)),
                "Invalid integer preference")
        return int(raw)
    raise ExportError("Unsupported preference type")


def filter_settings(nodes: list[ET.Element], panel: bool) -> dict[str, Setting]:
    allow = preferences(panel)
    result: dict[str, Setting] = {}
    for node in nodes:
        key = node.get("name")
        if key not in allow:
            continue
        require(key not in result, "Duplicate preference")
        value = one_value(node)
        require(valid_value(panel, key, value), "Preference outside supported range")
        result[key] = value
    return result


def read_index(nodes: list[ET.Element]) -> tuple[str, list[tuple[str, str]]]:
    ids = {"default"}
    active = "default"
    names: dict[str, str] = {}
    seen: set[str] = set()
    for node in nodes:
        key = node.get("name", "")
        if key not in {"ids", "active"} and not key.startswith("name."):
            continue
        require(key not in seen, "Duplicate profile index key")
        seen.add(key)
        if key == "ids":
            require(node.tag == "set" and set(node.attrib) == {"name"} and len(node) <= MAX_PROFILES,
                    "Invalid profile index")
            for child in node:
                require(child.tag == "string" and not child.attrib and len(child) == 0,
                        "Invalid profile ID")
                value = child.text or ""
                require(valid_id(value), "Unsupported profile ID")
                ids.add(value)
        elif key == "active":
            value = one_value(node)
            require(type(value) is str and valid_id(value), "Invalid active profile")
            active = value
        else:
            ident = key[5:]
            require(valid_id(ident), "Unsupported profile ID")
            name = one_value(node)
            require(type(name) is str and valid_name(name), "Invalid profile name")
            names[ident] = name
    require(active in ids and len(ids) <= MAX_PROFILES, "Invalid active profile or profile count")
    rows = sorted(((i, names.get(i, "Основной")) for i in ids), key=lambda x: (x[1].lower(), x[0]))
    require(len({name.lower() for _, name in rows}) == len(rows), "Duplicate profile names")
    return active, rows


def capture(list_files: Callable[[], set[str]], read_file: Callable[[str], bytes]) -> Backup:
    files = list_files()
    require("overlay.xml" in files or "project_index.xml" in files,
            "No saved AutoClick Pro settings found")
    consumed = 0

    def read(name: str) -> list[ET.Element]:
        nonlocal consumed
        require(name + ".bak" not in files, "Preferences are being changed; close the panel and retry")
        if name not in files:
            return []
        raw = read_file(name)
        consumed += len(raw)
        require(consumed <= MAX_SOURCE_BYTES, "Source settings exceed size limit")
        return xml_map(raw)

    default_nodes = read("overlay.xml")
    active, rows = read_index(read("project_index.xml"))
    profiles = []
    for ident, name in rows:
        # Newly created, untouched profiles legitimately have no overlay file.
        nodes = default_nodes if ident == "default" else read(f"overlay_{ident}.xml")
        profiles.append(Profile(name, filter_settings(nodes, False)))
    backup = Backup(next(i for i, row in enumerate(rows) if row[0] == active),
                    filter_settings(default_nodes, True), tuple(profiles))
    encode(backup)
    return backup


def b64(value: str) -> str:
    return base64.urlsafe_b64encode(value.encode("utf-8")).decode("ascii").rstrip("=")


def un64(value: str) -> str:
    require(bool(re.fullmatch(r"[A-Za-z0-9_-]*", value)), "Invalid backup encoding")
    try:
        decoded = base64.urlsafe_b64decode(value + "=" * (-len(value) % 4)).decode("utf-8")
    except (ValueError, UnicodeError):
        raise ExportError("Invalid backup encoding") from None
    require(b64(decoded) == value, "Invalid backup encoding")
    return decoded


def encode(backup: Backup) -> bytes:
    require(1 <= len(backup.profiles) <= MAX_PROFILES and 0 <= backup.active < len(backup.profiles))
    require(len({p.name.lower() for p in backup.profiles}) == len(backup.profiles), "Duplicate profile names")
    lines = [HEADER, f"A|{backup.active}|{len(backup.profiles)}"]

    def add(scope: str, values: dict[str, Setting], panel: bool) -> None:
        for key, value in sorted(values.items()):
            require(valid_value(panel, key, value), "Invalid backup setting")
            if type(value) is bool:
                kind, raw = "b", str(value).lower()
            elif type(value) is int:
                kind, raw = "i", str(value)
            else:
                kind, raw = "s", b64(value)
            lines.append(f"{scope}|{key}|{kind}|{raw}")

    add("G", backup.panel, True)
    for i, profile in enumerate(backup.profiles):
        require(valid_name(profile.name), "Invalid profile name")
        lines.append(f"P|{i}|{b64(profile.name)}")
        add(f"V|{i}", profile.values, False)
    body = ("\n".join(lines) + "\n").encode("utf-8")
    complete = body + ("H|" + hashlib.sha256(body).hexdigest() + "\n").encode("ascii")
    require(len(complete) <= MAX_BYTES, "Backup exceeds size limit")
    return complete


def verify(data: bytes) -> Backup:
    require(0 < len(data) <= MAX_BYTES, "Invalid backup size")
    try:
        lines = data.decode("utf-8").split("\n")
        require(5 <= len(lines) <= 2000 and lines[0] == HEADER and lines[-1] == "",
                "Unsupported backup format")
        body = ("\n".join(lines[:-2]) + "\n").encode("utf-8")
        require(lines[-2] == "H|" + hashlib.sha256(body).hexdigest(), "Backup checksum mismatch")
        marker = lines[1].split("|")
        require(len(marker) == 3 and marker[0] == "A", "Invalid backup index")
        active, count = int(marker[1]), int(marker[2])
        require(1 <= count <= MAX_PROFILES and 0 <= active < count)
        panel: dict[str, Setting] = {}
        profiles: list[Profile] = []

        def entry(parts: list[str], target: dict[str, Setting], is_panel: bool) -> None:
            require(len(parts) == 3, "Invalid backup row")
            key, kind, raw = parts
            require(key not in target, "Duplicate backup key")
            if kind == "b":
                require(raw in {"true", "false"})
                value = raw == "true"
            elif kind == "i":
                require(bool(re.fullmatch(r"-?[0-9]{1,10}", raw)))
                value = int(raw)
            elif kind == "s":
                value = un64(raw)
            else:
                raise ExportError("Unsupported backup type")
            require(valid_value(is_panel, key, value), "Invalid backup setting")
            target[key] = value

        for line in lines[2:-2]:
            parts = line.split("|")
            if parts[0] == "G":
                require(not profiles)
                entry(parts[1:], panel, True)
            elif parts[0] == "P":
                require(len(parts) == 3 and int(parts[1]) == len(profiles) < MAX_PROFILES)
                profiles.append(Profile(un64(parts[2]), {}))
            elif parts[0] == "V":
                require(len(parts) == 5 and profiles and int(parts[1]) == len(profiles) - 1)
                entry(parts[2:], profiles[-1].values, False)
            else:
                raise ExportError("Unknown backup row")
        require(len(profiles) == count)
        backup = Backup(active, panel, tuple(profiles))
        require(encode(backup) == data, "Noncanonical backup")
        return backup
    except (ValueError, UnicodeError, IndexError):
        raise ExportError("Invalid backup format") from None


class AdbReader:
    """Fixed read-only operations; only one explicitly authorized USB device."""

    def __init__(self, adb: str):
        path = shutil.which(adb)
        require(path is not None, "ADB not found; supply the installed platform-tools adb path")
        self.adb = path
        self.serial = self._usb_serial()

    def _run(self, *args: str) -> bytes:
        try:
            result = subprocess.run([self.adb, *args], stdin=subprocess.DEVNULL,
                                    stdout=subprocess.PIPE, stderr=subprocess.DEVNULL,
                                    timeout=20, check=False)
        except (OSError, subprocess.TimeoutExpired):
            raise ExportError("ADB unavailable or timed out") from None
        require(result.returncode == 0, "USB read refused; authorize one device and use a debuggable installation")
        require(len(result.stdout) <= MAX_BYTES + 1, "USB read exceeds size limit")
        return result.stdout

    def _usb_serial(self) -> str:
        try:
            serial = self._run("-d", "get-serialno").decode("ascii").strip()
        except UnicodeError:
            raise ExportError("Invalid USB device identity") from None
        require(bool(re.fullmatch(r"[A-Za-z0-9._:-]{1,128}", serial)) and serial != "unknown",
                "One authorized USB device required")
        return serial

    def assert_usb(self) -> None:
        require(self._usb_serial() == self.serial, "USB device changed during export")
        require(self._run("-s", self.serial, "get-state").strip() == b"device", "USB device not ready")

    def list_files(self) -> set[str]:
        self.assert_usb()
        raw = self._run("-s", self.serial, "exec-out", "run-as", PACKAGE, "ls", "-1", "shared_prefs")
        try:
            names = set(raw.decode("utf-8").splitlines())
        except UnicodeError:
            raise ExportError("Invalid preference listing") from None
        require(len(names) <= 4096, "Invalid preference listing")
        return names

    def read_file(self, name: str) -> bytes:
        require(name in {"overlay.xml", "project_index.xml"} or (
            name.startswith("overlay_") and name.endswith(".xml") and bool(ID.fullmatch(name[8:-4]))
        ), "Unapproved preference path")
        self.assert_usb()
        # head bounds the bytes at the source, including files modified after listing.
        data = self._run("-s", self.serial, "exec-out", "run-as", PACKAGE, "head", "-c",
                         str(MAX_BYTES + 1), f"shared_prefs/{name}")
        require(len(data) <= MAX_BYTES, "Preference file exceeds size limit")
        return data


def stable_export(reader: AdbReader) -> bytes:
    # A user must close the panel/settings first. A second independent read
    # detects changed relevant fields instead of delivering a mixed snapshot.
    first = capture(reader.list_files, reader.read_file)
    second = capture(reader.list_files, reader.read_file)
    reader.assert_usb()
    require(first == second, "Settings changed during export; close AutoClick Pro and retry")
    data = encode(first)
    verify(data)
    return data


def write_new(path: Path, data: bytes) -> None:
    require(not path.exists(), "Output already exists; choose a different filename")
    created = False
    try:
        # Exclusive creation; neither an existing backup nor a symlink is replaced.
        import os
        fd = os.open(path, os.O_WRONLY | os.O_CREAT | os.O_EXCL, 0o600)
        created = True
        with os.fdopen(fd, "wb") as stream:
            stream.write(data)
            stream.flush()
            os.fsync(stream.fileno())
        with path.open("rb") as stream:
            require(stream.read(MAX_BYTES + 1) == data, "Backup verification failed")
    except (OSError, ExportError):
        if created:
            try:
                path.unlink()
            except OSError:
                pass
        raise ExportError("Could not save and verify a new backup file") from None


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    commands = parser.add_subparsers(dest="action", required=True)
    export = commands.add_parser("export", help="Read only from one authorized USB device")
    export.add_argument("--adb", default="adb", help="Installed adb executable")
    export.add_argument("--output", type=Path, required=True, help="New .acpbackup file")
    export.add_argument("--confirm-stopped", action="store_true", help="Confirm app and panel are closed")
    check = commands.add_parser("verify", help="Offline check without ADB")
    check.add_argument("file", type=Path)
    args = parser.parse_args(argv)
    try:
        if args.action == "export":
            require(args.confirm_stopped, "Stop the session, close the app and panel, then confirm")
            require(args.output.suffix.lower() == ".acpbackup", "Choose a .acpbackup filename")
            require(not args.output.exists(), "Output already exists; choose a different filename")
            data = stable_export(AdbReader(args.adb))
            write_new(args.output, data)
            backup = verify(data)
            print(f"Verified backup saved: {len(backup.profiles)} profile(s). Configuration is plaintext; keep it private.")
        else:
            with args.file.open("rb") as stream:
                backup = verify(stream.read(MAX_BYTES + 1))
            print(f"Valid backup: {len(backup.profiles)} profile(s). No device access.")
        return 0
    except (ExportError, OSError, UnicodeError) as error:
        # Never output paths, ADB stderr, profile names or configuration values.
        print(str(error) if isinstance(error, ExportError) else "Local file or encoding error", file=sys.stderr)
        return 1


if __name__ == "__main__":
    raise SystemExit(main())

