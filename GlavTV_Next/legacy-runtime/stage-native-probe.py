#!/usr/bin/env python3
"""Stage only the original JNI runtime in a local debug build. No provider code or settings."""
import argparse, hashlib, pathlib, shutil, tempfile, zipfile
EXPECTED="64d4f24945ad3accc24281a478186e732e750b8ed06cf38e9be8deb62340823b"
ABIS=("arm64-v8a","armeabi-v7a","x86","x86_64")
LIBS=("libphp.so","libphp-jni.so","libc++_shared.so")
def stage(apk,dest):
    with apk.open("rb") as f:
        if hashlib.file_digest(f,"sha256").hexdigest()!=EXPECTED:
            raise ValueError("Original universal APK SHA-256 mismatch")
    if dest.exists():
        raise ValueError("Choose a new staging directory")
    dest.parent.mkdir(parents=True,exist_ok=True)
    with tempfile.TemporaryDirectory(dir=dest.parent) as temp:
        tmp=pathlib.Path(temp)/"jni"
        with zipfile.ZipFile(apk) as z:
            for abi in ABIS:
                (tmp/abi).mkdir(parents=True)
                for lib in LIBS:
                    name="lib/"+abi+"/"+lib
                    i=z.getinfo(name)
                    if not 0<i.file_size<=64*1024*1024:
                        raise ValueError("Invalid native library size")
                    data=z.read(i)
                    if not data.startswith(b"\x7fELF"):
                        raise ValueError("Expected ELF library")
                    (tmp/abi/lib).write_bytes(data)
        tmp.rename(dest)
    print("PHP_JNI_STAGED",len(ABIS),"ABIs",len(ABIS)*len(LIBS),"libraries; no provider modules or settings")
if __name__=="__main__":
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument("--apk",required=True,type=pathlib.Path)
    p.add_argument("--out",required=True,type=pathlib.Path)
    a=p.parse_args()
    stage(a.apk.resolve(),a.out.resolve())
