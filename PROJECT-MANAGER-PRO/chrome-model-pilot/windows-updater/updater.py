"""AutoClick Pro Chrome unpacked-test updater. No credentials, no arbitrary commands."""
import base64
import hashlib
import json
import os
from pathlib import Path
import re
import shutil
import stat
import struct
import sys
import tempfile
import time
import urllib.request
import uuid
import zipfile

HOST = "com.autoclickpro.chrome_updater"
REPO = "marcostavar24633-cyber/extensions"
BRANCH = "codex/chrome-model-next-pilot"
WORKFLOW = ".github/workflows/chrome-model-pilot.yml"
API = "https://api.github.com/repos/" + REPO
MANIFEST_PATH = "PROJECT-MANAGER-PRO/chrome-model-pilot/manifest.json"
NAME = "AutoClick Pro — Chrome MODEL_NEXT (pilot)"
ARTIFACT = "chrome-model-pilot-unpacked-test-only"
MARKER = "autoclick-updater-binding.json"
FILES = frozenset(("manifest.json", "recommendation.js", "response-watcher.js",
                  "chat-scroll.js", "panel.js", "update-background.js", "update.html",
                  "update.css", "update.js", "update-core.js", "UPDATE.md", "model-picker.js"))
MAX_ZIP = 20_000_000
MAX_UNPACKED = 40_000_000
MAX_MESSAGE = 65_536

class Refusal(Exception):
    pass

def require(condition, code):
    if not condition:
        raise Refusal(code)

def version(text):
    require(isinstance(text, str) and re.fullmatch(r"(0|[1-9]\d{0,4})\.(0|[1-9]\d{0,4})\.(0|[1-9]\d{0,4})", text), "bad-version")
    return tuple(map(int, text.split(".")))

def valid_id(value):
    return type(value) is int and 0 < value <= 2**53 - 1

def valid_extension(value):
    return isinstance(value, str) and bool(re.fullmatch(r"[a-p]{32}", value))

def valid_binding(value):
    return isinstance(value, str) and bool(re.fullmatch(r"[a-f0-9]{32}", value))

def no_links(path):
    """Reject symlinks, Windows junctions/reparse points, relative and UNC paths."""
    p = Path(path)
    require(p.is_absolute() and ".." not in p.parts, "bad-path")
    if os.name == "nt":
        require(bool(re.fullmatch(r"[A-Za-z]:", p.drive)), "bad-path")
    for x in (p, *p.parents):
        if x.exists() or x.is_symlink():
            st = x.lstat()
            require(not stat.S_ISLNK(st.st_mode) and not (getattr(st, "st_file_attributes", 0) & 0x400), "linked-path")
    return p

def read_json(path):
    path = no_links(path)
    require(path.is_file() and path.stat().st_size <= 65_536, "bad-config")
    return json.loads(path.read_text(encoding="utf-8-sig"))

def write_json(path, value):
    path = no_links(path)
    with path.open("x", encoding="utf-8") as f:
        json.dump(value, f, ensure_ascii=False)

def validate_manifest(manifest):
    require(isinstance(manifest, dict) and manifest.get("name") == NAME and
            manifest.get("manifest_version") == 3 and manifest.get("background", {}).get("service_worker") == "update-background.js",
            "wrong-extension")
    version(manifest.get("version"))
    return manifest["version"]

def validate_root(root):
    root = no_links(root)
    require(root.is_dir() and root != root.parent, "wrong-folder")
    for name in FILES:
        p = no_links(root / name)
        require(p.is_file() and p.stat().st_size <= MAX_UNPACKED, "wrong-folder")
    return root, validate_manifest(read_json(root / "manifest.json"))

def home_dir():
    return no_links(Path(os.environ["LOCALAPPDATA"]) / "AutoClickProChromeUpdater")

class NoRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        return None

def api_json(path):
    # Only fixed API paths constructed from validated identifiers. No cookies,
    # OAuth tokens, local credentials, arbitrary URLs, or cross-origin redirects.
    req = urllib.request.Request(API + path, headers={"User-Agent": "AutoClickProChromeUpdater/1",
        "Accept": "application/vnd.github+json", "X-GitHub-Api-Version": "2022-11-28"})
    with urllib.request.build_opener(NoRedirect()).open(req, timeout=15) as response:
        data = response.read(2_000_001)
        require(len(data) <= 2_000_000, "metadata-too-large")
        return json.loads(data)

def trusted_candidate(run_id, artifact_id, current, getter=api_json):
    require(valid_id(run_id) and valid_id(artifact_id), "bad-id")
    run = getter(f"/actions/runs/{run_id}")
    sha = run.get("head_sha")
    require(run.get("id") == run_id and run.get("status") == "completed" and run.get("conclusion") == "success" and
            run.get("event") == "pull_request" and run.get("head_branch") == BRANCH and
            run.get("head_repository", {}).get("full_name") == REPO and run.get("path") == WORKFLOW and
            isinstance(sha, str) and re.fullmatch(r"[a-f0-9]{40}", sha), "untrusted-ci")
    artifact = getter(f"/actions/artifacts/{artifact_id}")
    lineage = artifact.get("workflow_run") or {}
    digest, size = artifact.get("digest"), artifact.get("size_in_bytes")
    require(artifact.get("id") == artifact_id and artifact.get("name") == ARTIFACT and artifact.get("expired") is False and
            lineage.get("id") == run_id and lineage.get("head_sha") == sha and lineage.get("head_branch") == BRANCH and
            isinstance(digest, str) and re.fullmatch(r"sha256:[a-f0-9]{64}", digest) and
            valid_id(size) and size <= MAX_ZIP, "untrusted-artifact")
    blob = getter(f"/contents/{MANIFEST_PATH}?ref={sha}")
    require(blob.get("encoding") == "base64" and isinstance(blob.get("content"), str) and len(blob["content"]) <= 32_000, "bad-manifest")
    manifest = json.loads(base64.b64decode(blob["content"]))
    new = validate_manifest(manifest)
    require(version(new) > version(current), "not-newer")
    return {"version": new, "digest": digest[7:], "size": size, "manifest": manifest}

def unpack_verified(stream, staging, candidate):
    h = hashlib.sha256()
    total = 0
    while chunk := stream.read(65_536):
        total += len(chunk)
        require(total <= candidate["size"] and total <= MAX_ZIP, "zip-size")
        h.update(chunk)
    require(total == candidate["size"] and h.hexdigest() == candidate["digest"], "zip-digest")
    stream.seek(0)
    with zipfile.ZipFile(stream) as z:
        entries = z.infolist()
        require(len(entries) == len(FILES) and {e.filename for e in entries} == FILES, "zip-files")
        require(sum(e.file_size for e in entries) <= MAX_UNPACKED, "zip-too-large")
        for entry in entries:
            mode = (entry.external_attr >> 16) & 0o170000
            require(not entry.is_dir() and mode in (0, stat.S_IFREG) and not (entry.flag_bits & 1), "zip-entry")
            dest = staging / entry.filename
            with z.open(entry) as src, dest.open("xb") as dst:
                shutil.copyfileobj(src, dst, 65_536)
            require(dest.stat().st_size == entry.file_size, "zip-entry-size")
    require(read_json(staging / "manifest.json") == candidate["manifest"], "manifest-mismatch")

def status(config):
    root, current = validate_root(Path(config["folder"]))
    marker = read_json(root / MARKER)
    require(marker == {"binding": config["binding"], "extensionId": config["extensionId"]}, "binding-mismatch")
    return root, current

def replace_files(root, staging, backup, replacer=os.replace, verify=lambda: None):
    """Keep directory/ID and unrelated files. Backup first; manifest replaced last."""
    order = sorted(FILES - {"manifest.json"}) + ["manifest.json"]
    for name in order:
        shutil.copy2(no_links(root / name), backup / name)
    changed = []
    try:
        for name in order:
            require(no_links(root / name).is_file(), "folder-changed")
            replacer(staging / name, root / name)
            changed.append(name)
        verify()
    except Exception as exc:
        failed = False
        for name in reversed(changed):
            try:
                source = staging / ("restore-" + name)
                shutil.copy2(backup / name, source)
                os.replace(source, no_links(root / name))
            except Exception:
                failed = True
        raise Refusal("rollback-incomplete" if failed else "replace-rolled-back") from exc

def install(config, request, getter=api_json, replacer=os.replace):
    root, current = status(config)
    require(request.get("binding") == config["binding"] and request.get("current") == current, "binding-or-version-mismatch")
    run_id, artifact_id = request.get("runId"), request.get("artifactId")
    candidate = trusted_candidate(run_id, artifact_id, current, getter)
    raw_path = request.get("zipPath")
    require(isinstance(raw_path, str) and 0 < len(raw_path) < 4096, "bad-zip-path")
    source = no_links(Path(raw_path))
    pattern = rf"AutoClickPro-{run_id}-{artifact_id}(?: \(\d+\))?\.zip"
    require(source.is_file() and re.fullmatch(pattern, source.name, re.IGNORECASE) and source.stat().st_size == candidate["size"], "bad-download")
    # Temporary and backup folders are siblings on the same volume. Do not
    # rename the extension directory (its absolute path defines the ID).
    stage = Path(tempfile.mkdtemp(prefix=".autoclick-stage-", dir=root.parent))
    backup = None
    try:
        with source.open("rb") as f:
            unpack_verified(f, stage, candidate)
        require(status(config) == (root, current), "folder-changed")
        backup = Path(tempfile.mkdtemp(prefix="AutoClickPro-backup-" + current + "-", dir=root.parent))
        replace_files(root, stage, backup, replacer, lambda: require(status(config) == (root, candidate["version"]), "post-install-verification"))
        return {"ok": True, "version": candidate["version"], "binding": config["binding"]}
    finally:
        shutil.rmtree(stage, ignore_errors=True)
        # Backup retained deliberately, including on rollback failures.

def load_config(home, origin):
    config = read_json(home / "config.json")
    require(set(config) == {"folder", "binding", "extensionId"} and valid_binding(config["binding"]) and
            valid_extension(config["extensionId"]) and origin == "chrome-extension://" + config["extensionId"] + "/", "origin-denied")
    return config

def dispatch(config, message, home, getter=api_json):
    require(isinstance(message, dict), "bad-message")
    if message == {"action": "status"}:
        _, current = status(config)
        return {"ok": True, "version": current, "binding": config["binding"]}
    require(set(message) == {"action", "binding", "current", "runId", "artifactId", "zipPath"} and message["action"] == "install", "bad-message")
    lock = no_links(home / "install.lock")
    try:
        fd = os.open(lock, os.O_CREAT | os.O_EXCL | os.O_WRONLY)
    except FileExistsError:
        raise Refusal("update-in-progress")
    try:
        os.close(fd)
        return install(config, message, getter)
    finally:
        lock.unlink(missing_ok=True)

def read_exact(stream, count):
    data = bytearray()
    while len(data) < count:
        block = stream.read(count - len(data))
        require(bool(block), "bad-message")
        data.extend(block)
    return bytes(data)

def read_message(stream):
    size = struct.unpack("<I", read_exact(stream, 4))[0]
    require(0 < size <= MAX_MESSAGE, "bad-message")
    return json.loads(read_exact(stream, size).decode("utf-8"))

def write_message(stream, value):
    data = json.dumps(value, ensure_ascii=True, separators=(",", ":")).encode()
    stream.write(struct.pack("<I", len(data)) + data)
    stream.flush()

def native(origin, inp, out, home=None, getter=api_json):
    try:
        folder = home if home is not None else home_dir()
        config = load_config(folder, origin)
        response = dispatch(config, read_message(inp), folder, getter)
    except Refusal as exc:
        response = {"ok": False, "code": str(exc)}
    except Exception:
        response = {"ok": False, "code": "update-failed"}
    write_message(out, response)

def setup():
    import winreg
    print("AutoClick Pro — одноразовая настройка Windows-обновлятора")
    print("Откройте chrome://extensions → Сведения AutoClick Pro. Скопируйте путь распакованного расширения и его ID.")
    root, current = validate_root(Path(input("Папка расширения: ").strip().strip('"')))
    extension_id = input("ID расширения (32 символа): ").strip()
    require(valid_extension(extension_id), "bad-extension-id")
    home = home_dir()
    require(root != home and home not in root.parents and root not in home.parents, "wrong-folder")
    require(not (home / "config.json").exists() and not (root / MARKER).exists(), "already-bound")
    print("Папка:", root, "Версия:", current, "ID:", extension_id)
    require(input("Подтвердить привязку к этой папке? [yes/N] ").strip().lower() == "yes", "cancelled")
    home.mkdir(parents=True, exist_ok=True)
    require(getattr(sys, "frozen", False), "setup-requires-packaged-exe")
    executable = home / "AutoClickProUpdater.exe"
    require(not executable.exists(), "already-bound")
    config = {"folder": str(root), "binding": uuid.uuid4().hex, "extensionId": extension_id}
    paths = []
    key_created = False
    key_path = r"Software\Google\Chrome\NativeMessagingHosts" + chr(92) + HOST
    try:
        try:
            with winreg.OpenKey(winreg.HKEY_CURRENT_USER, key_path):
                raise Refusal("already-registered")
        except FileNotFoundError:
            pass
        shutil.copy2(no_links(Path(sys.executable)), executable); paths.append(executable)
        manifest = home / "host.json"
        write_json(manifest, {"name": HOST, "description": "AutoClick Pro Chrome updater",
                              "path": str(executable), "type": "stdio", "allowed_origins": ["chrome-extension://" + extension_id + "/"]}); paths.append(manifest)
        marker = root / MARKER
        write_json(marker, {"binding": config["binding"], "extensionId": extension_id}); paths.append(marker)
        write_json(home / "config.json", config); paths.append(home / "config.json")
        with winreg.CreateKey(winreg.HKEY_CURRENT_USER, key_path) as key:
            key_created = True
            winreg.SetValueEx(key, "", 0, winreg.REG_SZ, str(manifest))
    except Exception:
        if key_created:
            try: winreg.DeleteKey(winreg.HKEY_CURRENT_USER, key_path)
            except OSError: pass
        for p in reversed(paths):
            try: p.unlink()
            except OSError: pass
        raise
    print("Готово. В Chrome откройте обновления AutoClick Pro и нажмите «Обновить в один клик».")

def main():
    if len(sys.argv) == 2 and sys.argv[1] == "--self-test":
        print("AutoClickProUpdater protocol 1"); return
    if len(sys.argv) >= 2 and sys.argv[1].startswith("chrome-extension://"):
        if os.name == "nt":
            import msvcrt
            msvcrt.setmode(sys.stdin.fileno(), os.O_BINARY)
            msvcrt.setmode(sys.stdout.fileno(), os.O_BINARY)
        native(sys.argv[1], sys.stdin.buffer, sys.stdout.buffer)
        return
    if len(sys.argv) == 1 and os.name == "nt":
        try: setup()
        except Refusal as e: print("Настройка остановлена:", str(e))
        except Exception: print("Не удалось настроить обновлятор. Проверьте папку и доступ.")
        input("Нажмите Enter для выхода.")
        return
    raise SystemExit("Unsupported invocation")

if __name__ == "__main__":
    main()
