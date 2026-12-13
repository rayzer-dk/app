#!/usr/bin/env python3
"""Read-only comparison of the local FULL archive with the 60-source registry.
A file or descriptor is not a working provider. No provider execution, network
access, configuration, tokens, cookies or source contents are exported.
"""
import argparse, json, pathlib, re, zipfile

PREFIX="GlavTV_FULL/www/GlavTV/services/"
REGISTRY=pathlib.Path(__file__).resolve().parents[1]/"app/src/main/java/com/glavtvnext/player/SourceRegistry.kt"

def coverage(archive,registry=REGISTRY):
    text=registry.read_text(encoding="utf-8")
    blocks=[]
    for name in ("originalSources","additionalSources"):
        found=re.search(r"val\s+"+name+r"\s*=\s*listOf\((.*?)^\)",text,re.M|re.S)
        if not found: raise ValueError("Missing registry block "+name)
        blocks.extend(re.findall(r'SourceDescriptor\("([a-z0-9_]+)"',found.group(1)))
    if len(blocks)!=60 or len(set(blocks))!=60:raise ValueError("Expected 60 unique original IDs")
    dirs={}
    with zipfile.ZipFile(archive) as z:
        if len(z.infolist())>10000:raise ValueError("Archive entry limit")
        for entry in z.infolist():
            if entry.is_dir() or not entry.filename.startswith(PREFIX):continue
            rel=entry.filename[len(PREFIX):].split("/")
            if len(rel)<2 or any(p in (".","..","") for p in rel):continue
            dirs.setdefault(rel[0],set()).add("/".join(rel[1:]))
    rows=[]
    for ident in blocks:
        files=dirs.get(ident,set())
        implementation=any(p.lower().endswith("service.inc") and "/" not in p for p in files)
        descriptor="service.xml" in files
        rows.append({"id":ident,"folder_present":bool(files),"implementation_present":implementation,
                     "descriptor_present":descriptor,"live_catalog":"not_tested","playback":"not_tested"})
    return {"registry_count":len(rows),"folder_count":sum(r["folder_present"] for r in rows),
            "implementation_count":sum(r["implementation_present"] for r in rows),
            "descriptor_count":sum(r["descriptor_present"] for r in rows),
            "missing_implementations":[r["id"] for r in rows if not r["implementation_present"]],
            "missing_descriptors":[r["id"] for r in rows if not r["descriptor_present"]],
            "providers_live_verified":0,"sources":rows}

if __name__=="__main__":
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument("--archive",required=True,type=pathlib.Path)
    p.add_argument("--registry",type=pathlib.Path,default=REGISTRY)
    p.add_argument("--require-complete",action="store_true")
    args=p.parse_args()
    result=coverage(args.archive,args.registry)
    print(json.dumps(result,indent=2,ensure_ascii=False))
    if args.require_complete and (result["missing_implementations"] or result["missing_descriptors"]):
        raise SystemExit(1)
