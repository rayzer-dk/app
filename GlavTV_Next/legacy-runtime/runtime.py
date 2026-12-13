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
        (target/"php-server/tmp").mkdir(parents=True,exist_ok=True)
        # Preserve the bundled platform config, except path formatting for HTTP clients.
        platform=target/"www/GlavTV/platform.ini"
        import re
        content=platform.read_text(encoding="utf-8")
        content,n=re.subn(r"(?m)^useLocalPath\s*=\s*1\s*$","useLocalPath = 0",content)
        if n!=1: raise ValueError("Unexpected original platform config")
        platform.write_text(content,encoding="utf-8")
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

def invoker_probe(root):
    # A temporary copy keeps test modules and session state out of the user's runtime.
    import tempfile
    with tempfile.TemporaryDirectory(prefix="glavtv-invoker-") as work:
        isolated=pathlib.Path(work)/"runtime"
        shutil.copytree(root,isolated)
        service=isolated/"www/GlavTV/services/compatdemo"
        service.mkdir()
        shutil.copyfile(HERE/"fixtures/compatdemoService.inc",service/"compatdemoService.inc")
        for mode in ("page","search"):
            p=php(isolated,str(HERE/"invoker-probe.php"),mode,check=True,capture_output=True,timeout=20)
            xml=ET.fromstring(p.stdout)
            assert xml.tag=="channel"
            if mode=="page":
                assert xml.findtext("pager/current")=="2"
                assert xml.findtext("items/item/title")=="Sample 2"
                assert xml.findtext("items/item/thumbnail")=="https://example.org/poster.jpg"
                assert xml.find("items/item/enclosures/enclosure").get("url")=="https://example.org/sample2.mp4"
                assert xml.findtext("searchUrl").endswith("req=search")
            else:
                assert xml.findtext("items/item/title")=="Sample match"
            print("ORIGINAL_INVOKER_OK",mode,len(p.stdout),"bytes; independent fixture")
def diagnose(root):
    core=root/"www/GlavTV"
    modules=set(php(root,"-m",check=True,capture_output=True,timeout=10).stdout.decode().lower().splitlines())
    approved=json.loads((root/"approved-services.json").read_text())
    services=[]
    import re
    for entry in approved if isinstance(approved,list) else []:
        if not isinstance(entry,dict):continue
        ident=entry.get("id","")
        if not isinstance(ident,str) or not re.fullmatch(r"[a-zA-Z][a-zA-Z0-9_]{0,40}",ident):continue
        services.append({"id":ident,"module_present":(core/"services"/ident/(ident+"Service.inc")).is_file()})
    return {"core_present":(core/"index.php").is_file(),
            "missing_php_extensions":sorted({"curl","mbstring","simplexml","dom","sqlite3","zip"}-modules),
            "provider_framework_present":(core/"providers/classes/movieHandler.inc").is_file(),
            "local_config_present":(root/"www/GlavTV-cfg/config.ini").is_file(),
            "approved_services":services}
def serve(root,port):
    if not 1024<=port<=65535:raise ValueError("Port must be 1024-65535")
    modules=set(php(root,"-m",check=True,capture_output=True,timeout=10).stdout.decode().lower().splitlines())
    missing={"curl","mbstring","simplexml","dom","sqlite3","zip"}-modules
    if missing:raise ValueError("Install PHP extensions: "+", ".join(sorted(missing)))
    approved=json.loads((root/"approved-services.json").read_text())
    if not isinstance(approved,list) or not approved:
        raise ValueError("No explicitly approved local service modules. Configure approved-services.json first.")
    from preflight import inspect
    status=inspect(root)
    if not status["structural_ready"]:
        raise ValueError("Incomplete authorized runtime. Run preflight.py --root <runtime> --require-ready. No provider server started.")
    print("Local server: http://127.0.0.1:"+str(port)+"/GlavTV/",flush=True)
    # The PHP development server is never bound to a public or LAN interface.
    return php(root,"-d","display_errors=0","-d","log_errors=1","-d","session.save_path="+str(root/"php-server/tmp"),"-S","127.0.0.1:"+str(port),str(HERE/"router.php")).returncode

def main():
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument("command",choices=["prepare","prepare-full","probe","invoker-probe","diagnose","serve"])
    p.add_argument("--root",type=pathlib.Path,required=True)
    p.add_argument("--apk",type=pathlib.Path)
    p.add_argument("--archive",type=pathlib.Path)
    p.add_argument("--authorized-service",action="append",default=[])
    p.add_argument("--port",type=int,default=19090)
    a=p.parse_args();root=a.root.expanduser().resolve()
    if a.command=="prepare":
        if a.apk is None:p.error("--apk is required")
        prepare(a.apk,root)
    elif a.command=="prepare-full":
        if a.archive is None or not a.authorized_service:p.error("--archive and explicitly authorized service IDs required")
        from full_import import import_full
        print(json.dumps(import_full(a.archive,root,a.authorized_service),indent=2))
    elif a.command=="probe":probe(root)
    elif a.command=="invoker-probe":invoker_probe(root)
    elif a.command=="diagnose":print(json.dumps(diagnose(root),indent=2))
    else:return serve(root,a.port)
if __name__=="__main__":
    try:sys.exit(main())
    except (ValueError,OSError,subprocess.SubprocessError,ET.ParseError,AssertionError) as e:
        print("Runtime check failed:",e,file=sys.stderr);sys.exit(1)
