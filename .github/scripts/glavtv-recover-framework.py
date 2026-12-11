#!/usr/bin/env python3
"""Read common runtime source from an updated test installation for local compatibility analysis.
Do not export account settings, keys, or third-party service adapters. Only the seven shared
framework files are sealed to the local audit recipient; plaintext never enters the repository
or an Actions artifact. Other module paths are counted only.
"""
import hashlib, io, json, pathlib, re, subprocess, tarfile, tempfile
ROOT="/data/user/0/net.glavnee.glavtv/www/GlavTV"
COMMON=("provider.inc","videoFormat.inc","detailsItemHandler.inc","providerPlayer.inc","videoFile.inc","movieHandler.inc","itemContainer.inc")
OUT=pathlib.Path("audit")
OUT.mkdir(exist_ok=True)
CERT=pathlib.Path(__file__).with_name("glavtv-recovery-recipient.pem").resolve()
def adb(*args):
    return subprocess.run(["adb",*args],check=True,capture_output=True,timeout=60).stdout
listing=adb("shell","find",ROOT+"/providers",ROOT+"/services","-maxdepth","2","-type","f").decode().splitlines()
php=[x for x in listing if x.endswith((".inc",".php"))]
report={"installed_php_files":len(php),"common_components":[],"configuration_exported":False,"service_code_exported":False}
with tempfile.TemporaryDirectory(prefix="glavtv-recovery-") as work:
    package=pathlib.Path(work)/"framework.tar.gz"
    with tarfile.open(package,"w:gz") as archive:
        for name in COMMON:
            remote=ROOT+"/providers/classes/"+name
            if remote not in listing:
                report["common_components"].append({"name":name,"present":False})
                continue
            raw=adb("exec-out","cat",remote)
            if not raw or len(raw)>2*1024*1024 or not raw.lstrip().startswith(b"<?"):
                raise ValueError("Invalid shared component "+name)
            entry=tarfile.TarInfo("providers/classes/"+name)
            entry.size=len(raw);entry.mode=0o600;entry.mtime=0
            archive.addfile(entry,io.BytesIO(raw))
            report["common_components"].append({"name":name,"present":True,"bytes":len(raw),"sha256":hashlib.sha256(raw).hexdigest()})
        manifest=json.dumps(report,indent=2).encode()
        entry=tarfile.TarInfo("manifest.json");entry.size=len(manifest);entry.mode=0o600
        archive.addfile(entry,io.BytesIO(manifest))
    if not all(x["present"] for x in report["common_components"]):
        (OUT/"framework-recovery-report.json").write_text(json.dumps(report,indent=2))
        raise RuntimeError("Missing common components after updater")
    sealed=pathlib.Path(work)/"framework.cms"
    subprocess.run(["openssl","cms","-encrypt","-binary","-aes-256-gcm","-in",str(package),"-out",str(sealed),"-outform","DER",str(CERT)],check=True,capture_output=True)
    (OUT/"framework-recovery.cms").write_bytes(sealed.read_bytes())
(OUT/"framework-recovery-report.json").write_text(json.dumps(report,indent=2))
print("FRAMEWORK_RECOVERED:",len(report["common_components"]),"shared components; installed PHP files:",len(php),"; sealed for local analysis",flush=True)
