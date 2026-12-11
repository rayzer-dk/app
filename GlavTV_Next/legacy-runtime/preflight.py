#!/usr/bin/env python3
"""Read-only preflight for an authorized, already prepared local installation.
Never downloads, executes, copies or exports provider code, secrets or settings.
A structural pass is NOT evidence that a provider is accessible or licensed.
"""
import argparse
import json
import pathlib
import re
import sys

FRAMEWORK = ("provider.inc", "videoFormat.inc", "detailsItemHandler.inc",
             "providerPlayer.inc", "videoFile.inc", "movieHandler.inc", "itemContainer.inc")
ID = re.compile(r"[A-Za-z][A-Za-z0-9_]{0,40}\Z")
METHOD = re.compile(r"[A-Za-z][A-Za-z0-9_]{0,60}\Z")
BLOCKED = re.compile(r"^(save|set|delete|remove|reset|clear|uninstall|install|update|login|logout|auth|register|password|exec|proxy|prelogin|sortdesktop)", re.I)

def present(root, relative):
    path = root / relative
    try:
        resolved = path.resolve(strict=True)
        return (resolved.is_relative_to(root.resolve()) and path.is_file()
                and not path.is_symlink() and path.stat().st_size > 0)
    except (OSError, RuntimeError):
        return False

def inspect(root):
    root = pathlib.Path(root).resolve()
    core = root / "www/GlavTV"
    required_core = ["index.php", "invoker.inc", "interfaces/channel.inc",
                     "interfaces/item.inc", "coretools/xml.inc", "platform.ini"]
    missing_core = [p for p in required_core if not present(root, "www/GlavTV/"+p)]
    missing_framework = [p for p in FRAMEWORK if not present(root, "www/GlavTV/providers/classes/"+p)]
    cfg = present(root, "www/GlavTV-cfg/config.ini")
    policy_error = None
    entries = []
    try:
        policy = root / "approved-services.json"
        if not present(root, "approved-services.json") or policy.stat().st_size > 256*1024:
            raise ValueError()
        entries = json.loads(policy.read_text(encoding="utf-8"))
        if not isinstance(entries, list) or len(entries)>200:
            raise ValueError()
    except (OSError, ValueError, UnicodeError):
        policy_error = "Missing or invalid local approval policy"
        entries = []
    checks = []
    ids = set()
    for entry in entries:
        if not isinstance(entry, dict):
            policy_error = "Invalid service record"
            continue
        ident = entry.get("id")
        methods = entry.get("methods")
        start = entry.get("start")
        parameters = entry.get("parameters", [])
        valid = (isinstance(ident,str) and ID.fullmatch(ident) and ident!="utils" and ident not in ids
                 and isinstance(methods,list) and bool(methods)
                 and all(isinstance(m,str) and METHOD.fullmatch(m) and not BLOCKED.match(m) for m in methods)
                 and isinstance(start,str) and start in methods
                 and isinstance(parameters,list) and all(isinstance(p,str) and ID.fullmatch(p) for p in parameters)
                 and not any(p.lower() in {"password","token","cookie","authorization","apikey","api_key"} for p in parameters))
        if not valid:
            policy_error = "Invalid or duplicate approved service definition"
            continue
        ids.add(ident)
        path = "www/GlavTV/services/"+ident+"/"+ident+"Service.inc"
        checks.append({"id":ident,"module_present":present(root,path),"access_verified":False})
    ready = bool(checks) and not missing_core and not missing_framework and cfg and not policy_error and all(x["module_present"] for x in checks)
    return {"core_present":not missing_core,"missing_core":missing_core,
            "framework_present":not missing_framework,"missing_framework":missing_framework,
            "local_config_present":cfg,"policy_error":policy_error,
            "approved_modules":checks,"structural_ready":ready,
            "live_catalogue_verified":False,"native_android_runtime_verified":False}

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--root", required=True, type=pathlib.Path)
    parser.add_argument("--require-ready", action="store_true")
    args = parser.parse_args()
    report = inspect(args.root)
    print(json.dumps(report,indent=2))
    return 2 if args.require_ready and not report["structural_ready"] else 0

if __name__ == "__main__":
    sys.exit(main())
