import base64
import hashlib
import io
import json
import os
from pathlib import Path
import struct
import tempfile
import unittest
import zipfile
import updater as u

def manifest(v):
    return {"name": u.NAME, "manifest_version": 3, "version": v, "background": {"service_worker": "update-background.js"}}

class TestUpdater(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.base = Path(self.temp.name)
        self.root = self.base / "extension"; self.root.mkdir()
        self.home = self.base / "host"; self.home.mkdir()
        self.config = {"folder": str(self.root), "binding": "b"*32, "extensionId": "a"*32}
        self.origin = "chrome-extension://" + self.config["extensionId"] + "/"
        for f in u.FILES:
            (self.root / f).write_text(json.dumps(manifest("0.3.1")) if f == "manifest.json" else "old-"+f, encoding="utf-8")
        (self.root / "keep.txt").write_text("user file", encoding="utf-8")
        u.write_json(self.root / u.MARKER, {"binding": self.config["binding"], "extensionId": self.config["extensionId"]})
        u.write_json(self.home / "config.json", self.config)
        self.sha = "a"*40
        self.zip = self.base / "AutoClickPro-123-456.zip"
        self.make_zip()
        self.run = {"id":123,"status":"completed","conclusion":"success","event":"pull_request","head_branch":u.BRANCH,"head_repository":{"full_name":u.REPO},"path":u.WORKFLOW,"head_sha":self.sha}
        self.request = {"action":"install","binding":self.config["binding"],"current":"0.3.1","runId":123,"artifactId":456,"zipPath":str(self.zip)}

    def make_zip(self, extra=None, v="0.3.2", omit=None):
        with zipfile.ZipFile(self.zip, "w", compression=zipfile.ZIP_DEFLATED) as z:
            for f in sorted(u.FILES):
                if f == omit: continue
                z.writestr(f,json.dumps(manifest(v)) if f == "manifest.json" else "new-"+f)
            if extra: z.writestr(extra,"bad")

    def metadata(self, path):
        if path=="/actions/runs/123": return self.run
        if path=="/actions/artifacts/456":
            data=self.zip.read_bytes()
            return {"id":456,"name":u.ARTIFACT,"expired":False,"size_in_bytes":len(data),"digest":"sha256:"+hashlib.sha256(data).hexdigest(),"workflow_run":{"id":123,"head_sha":self.sha,"head_branch":u.BRANCH}}
        if path==f"/contents/{u.MANIFEST_PATH}?ref={self.sha}":
            return {"encoding":"base64","content":base64.b64encode(json.dumps(manifest("0.3.2")).encode()).decode()}
        raise AssertionError(path)

    def check_old(self):
        self.assertEqual(u.status(self.config)[1],"0.3.1")
        self.assertEqual((self.root/"panel.js").read_text(),"old-panel.js")
        self.assertEqual((self.root/"keep.txt").read_text(),"user file")

    def test_upgrade_keeps_path_marker_backup_and_unrelated_files(self):
        result=u.dispatch(self.config,self.request,self.home,self.metadata)
        self.assertEqual(result,{"ok":True,"version":"0.3.2","binding":self.config["binding"]})
        self.assertEqual(u.status(self.config)[1],"0.3.2")
        self.assertEqual((self.root/"keep.txt").read_text(),"user file")
        backups=list(self.base.glob("AutoClickPro-backup-0.3.1-*"))
        self.assertEqual(len(backups),1)
        self.assertEqual((backups[0]/"panel.js").read_text(),"old-panel.js")
        self.assertFalse((self.home/"install.lock").exists())
        with self.assertRaises(u.Refusal):u.install(self.config,self.request,self.metadata)

    def test_wrong_origin_and_binding(self):
        payload=io.BytesIO();u.write_message(payload,{"action":"status"});payload.seek(0)
        out=io.BytesIO();u.native("chrome-extension://"+"b"*32+"/",payload,out,self.home,self.metadata)
        out.seek(0);self.assertEqual(u.read_message(out)["code"],"origin-denied")
        with self.assertRaises(u.Refusal):u.install(self.config,{**self.request,"binding":"1"*32},self.metadata)
        self.check_old()

    def test_protocol_roundtrip(self):
        inp=io.BytesIO();u.write_message(inp,{"action":"status"});inp.seek(0)
        out=io.BytesIO();u.native(self.origin,inp,out,self.home,self.metadata)
        out.seek(0);self.assertEqual(u.read_message(out)["version"],"0.3.1")
        with self.assertRaises(u.Refusal):u.read_message(io.BytesIO(struct.pack("<I",999999)))

    def test_reject_wrong_ci(self):
        for key,value in [("conclusion","failure"),("head_branch","wrong"),("path","other.yml"),("head_sha","../main")]:
            original=self.run[key];self.run[key]=value
            with self.assertRaises(u.Refusal):u.install(self.config,self.request,self.metadata)
            self.run[key]=original
        self.check_old()

    def test_reject_wrong_digest_expired_wrong_branch(self):
        for kind in ("digest","expired","branch"):
            def getter(path):
                value=self.metadata(path)
                if "/artifacts/" in path:
                    if kind=="digest":value["digest"]="sha256:"+"0"*64
                    if kind=="expired":value["expired"]=True
                    if kind=="branch":value["workflow_run"]["head_branch"]="other"
                return value
            with self.assertRaises(u.Refusal):u.install(self.config,self.request,getter)
            self.check_old()

    def test_reject_zip_traversal_unknown_missing_and_version(self):
        for extra in ("../outside.js","x.exe","panel.js"):
            self.make_zip(extra)
            with self.assertRaises(u.Refusal):u.install(self.config,self.request,self.metadata)
            self.check_old()
        self.make_zip(omit="panel.js")
        with self.assertRaises(u.Refusal):u.install(self.config,self.request,self.metadata)
        self.make_zip(v="0.3.3")
        with self.assertRaises(u.Refusal):u.install(self.config,self.request,self.metadata)
        self.check_old()
        self.assertFalse((self.base/"outside.js").exists())

    def test_rollback_on_locked_file(self):
        def replace(a,b):
            if b.name=="panel.js":raise PermissionError("locked")
            os.replace(a,b)
        with self.assertRaisesRegex(u.Refusal,"replace-rolled-back"):u.install(self.config,self.request,self.metadata,replacer=replace)
        self.check_old()
        for f in u.FILES-{"manifest.json"}:self.assertEqual((self.root/f).read_text(),"old-"+f)
        self.assertTrue(list(self.base.glob("AutoClickPro-backup-*")))

    def test_reject_unknown_command_and_concurrent_install(self):
        with self.assertRaises(u.Refusal):u.dispatch(self.config,{"action":"exec","command":"anything"},self.home,self.metadata)
        (self.home/"install.lock").write_text("")
        with self.assertRaisesRegex(u.Refusal,"update-in-progress"):u.dispatch(self.config,self.request,self.home,self.metadata)
        self.check_old()

if __name__=="__main__":unittest.main()
