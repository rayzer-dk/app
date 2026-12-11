#!/usr/bin/env python3
"""Local-only launcher for a user-supplied, authorized GlavTV 2.0.813 installation.
No service packs, account data or third-party executable binaries are distributed.
"""
import argparse, hashlib, io, json, os, pathlib, shutil, stat, subprocess, sys, zipfile
import xml.etree.ElementTree as ET

APK_SHA256 = "e9209a0d76d9ca2a995a0153f291ca4e2cd652879633f51ac486364ead99b974"
HERE = pathlib.Path(__file__).resolve().parent
def unpack(archive, target):
    total=0
    for info in archive.infolist():
        path=pathlib.PurePosixPath(info.filename)
        total+=info.file_size
        if path.is_absolute() or ".." in path.parts or "\\" in info.filename or stat.S_ISLNK(info.external_attr>>16) or total>32*1024*1024:
            raise ValueError("Unsafe inner archive")
        out=target.joinpath(*path.parts)
        if info.is_dir():out.mkdir(parents=True,exist_ok=True)
        else:
            out.parent.mkdir(parents=True,exist_ok=True)
            out.write_bytes(archive.read(info))

def prepare(apk,target):
    if target.exists():raise ValueError("Choose a new private runtime directory")
    if hashlib.file_digest(apk.open("rb"),"sha256").hexdigest()!=APK_SHA256:
        raise ValueError("APK is not the inspected 2.0.813 ARM64 build")
    target.mkdir(mode=0o700,parents=True)
    try:
        with zipfile.ZipFile(apk) as z:
            for n in ("assets/glavtv-android.zip","assets/php-server-conf.zip"):
                with zipfile.ZipFile(io.BytesIO(z.read(n))) as inner:unpack(inner,target)
        (target/"www/GlavTV-cfg").mkdir(exist_ok=True)
        (target/"approved-services.json").write_text("[]\n",encoding="utf-8")
        (target/"www/GlavTV/index.php").stat()
    except Exception:
        shutil.rmtree(target)
        raise
    print("Core extracted from local APK; no downloaded provider packs installed.")

def php(root,*args,**kwargs):
    env={**os.environ,"GLAVTV_RUNTIME":str(root)}
    return subprocess.run(["php",*args],cwd=root/"www/GlavTV",env=env,**kwargs)

def probe(root):
    p=php(root,str(HERE/"probe.php"),check=True,capture_output=True,timeout=20)
    xml=ET.fromstring(p.stdout)
    assert xml.tag=="channel"
    assert xml.findtext("title")=="Compatibility test"
    assert xml.findtext("searchUrl").endswith("req=search")
    assert xml.findtext("pager/total")=="25"
    assert xml.findtext("items/item/thumbnail")=="https://example.org/poster.jpg"
    assert xml.find("items/item/enclosures/enclosure").get("url")=="https://example.org/demo.m3u8"
    print("ORIGINAL_PHP_SERIALIZER_OK",len(p.stdout),"bytes; fixture only, no provider playback")
    print(p.stdout.decode("utf-8"))

def serve(root,port):
    if not 1024<=port<=65535:raise ValueError("Port must be 1024-65535")
    modules=set(php(root,"-m",check=True,capture_output=True,timeout=10).stdout.decode().lower().splitlines())
    missing={"curl","mbstring","simplexml","dom","sqlite3","zip"}-modules
    if missing:raise ValueError("Install PHP extensions: "+", ".join(sorted(missing)))
    approved=json.loads((root/"approved-services.json").read_text())
    if not isinstance(approved,list) or not approved:
        raise ValueError("No explicitly approved local service modules. Configure approved-services.json first.")
    print("Local server: http://127.0.0.1:"+str(port)+"/GlavTV/",flush=True)
    # The PHP development server is never bound to a public or LAN interface.
    return php(root,"-d","display_errors=0","-d","log_errors=1","-d","session.save_path="+str(root/"php-server/tmp"),"-S","127.0.0.1:"+str(port),str(HERE/"router.php")).returncode

def main():
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument("command",choices=["prepare","probe","serve"])
    p.add_argument("--root",type=pathlib.Path,required=True)
    p.add_argument("--apk",type=pathlib.Path)
    p.add_argument("--port",type=int,default=19090)
    a=p.parse_args();root=a.root.expanduser().resolve()
    if a.command=="prepare":
        if a.apk is None:p.error("--apk is required")
        prepare(a.apk,root)
    elif a.command=="probe":probe(root)
    else:return serve(root,a.port)
if __name__=="__main__":
    try:sys.exit(main())
    except (ValueError,OSError,subprocess.SubprocessError,ET.ParseError,AssertionError) as e:
        print("Runtime check failed:",e,file=sys.stderr);sys.exit(1)
