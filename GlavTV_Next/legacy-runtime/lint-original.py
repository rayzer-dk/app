#!/usr/bin/env python3
"""Check syntax of the supplied original archive without executing provider code."""
import argparse, concurrent.futures, json, pathlib, stat, subprocess, tempfile, zipfile

def run(archive,php):
    prefix="GlavTV_FULL/www/GlavTV/"
    with zipfile.ZipFile(archive) as z, tempfile.TemporaryDirectory(prefix="glavtv-lint-") as work:
        root=pathlib.Path(work)
        files=[]
        total=0
        for entry in z.infolist():
            if not entry.filename.startswith(prefix) or not entry.filename.endswith((".php",".inc")):continue
            rel=pathlib.PurePosixPath(entry.filename[len(prefix):])
            total+=entry.file_size
            if rel.is_absolute() or ".." in rel.parts or "\\" in str(rel) or stat.S_ISLNK(entry.external_attr>>16) or total>32*1024*1024:
                raise ValueError("Unsafe source archive")
            # No account configuration, saved sessions or credentials are extracted.
            dest=root.joinpath(*rel.parts)
            dest.parent.mkdir(parents=True,exist_ok=True)
            dest.write_bytes(z.read(entry))
            files.append((str(rel),dest))
        if not files:raise ValueError("No PHP source files")
        def lint(item):
            name,path=item
            result=subprocess.run([php,"-n","-l",str(path)],capture_output=True,timeout=15)
            return name,result.returncode==0
        with concurrent.futures.ThreadPoolExecutor(max_workers=4) as pool:
            result=list(pool.map(lint,files))
        report={"php":subprocess.check_output([php,"-n","-r","echo PHP_VERSION;"],text=True),
                "files":len(result),"passed":sum(ok for _,ok in result),
                "failures":[name for name,ok in result if not ok],
                "runtime_verified":False,"providers_verified":False}
        print(json.dumps(report,indent=2))
        return 0 if not report["failures"] else 1
if __name__=="__main__":
    p=argparse.ArgumentParser()
    p.add_argument("--archive",required=True,type=pathlib.Path)
    p.add_argument("--php",default="php")
    a=p.parse_args()
    raise SystemExit(run(a.archive,a.php))
