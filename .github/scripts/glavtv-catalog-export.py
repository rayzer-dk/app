#!/usr/bin/env python3
"""Run the original app's normal first-run/update UI and export provider metadata only."""
import json, pathlib, re, subprocess, time, xml.etree.ElementTree as ET

audit = pathlib.Path("audit")
audit.mkdir(exist_ok=True)
root = "/data/user/0/net.glavnee.glavtv/www/GlavTV"
package = "net.glavnee.glavtv"

def adb(*args, check=True, timeout=45):
    return subprocess.run(["adb", *args], stdout=subprocess.PIPE, stderr=subprocess.PIPE,
                          check=check, timeout=timeout).stdout

def shell(*args, **kwargs):
    return adb("shell", *args, **kwargs)

def snapshot(index):
    try:
        shell("uiautomator", "dump", "/sdcard/glavtv-window.xml", timeout=35)
        xml = adb("exec-out", "cat", "/sdcard/glavtv-window.xml")
        nodes = list(ET.fromstring(xml).iter("node"))
        (audit / f"ui-{index:02}.png").write_bytes(adb("exec-out", "screencap", "-p"))
        return nodes
    except (subprocess.SubprocessError, ET.ParseError):
        return []

def choose(nodes, labels):
    def name(node):
        return (node.get("text") or node.get("content-desc") or "").strip().casefold()

    def tap(node):
        m = re.findall(r"\d+", node.get("bounds", ""))
        if len(m) != 4:
            return False
        x1,y1,x2,y2 = map(int,m)
        if x2 <= x1 or y2 <= y1:
            return False
        shell("input", "tap", str((x1+x2)//2), str((y1+y2)//2))
        print("Tapped known setup label:", name(node), flush=True)
        return True

    names = [name(n) for n in nodes]
    # The last audit was blocked by the emulator launcher ANR, not GlavTV.
    if any("pixel launcher" in n and ("responding" in n or "не отвечает" in n) for n in names):
        for n in nodes:
            if n.get("package") in {"android","com.android.systemui"} and name(n) in {"close app","закрыть приложение"}:
                if tap(n):
                    time.sleep(2)
                    shell("monkey","-p",package,"-c","android.intent.category.LAUNCHER","1",check=False)
                    return True
        return False
    updater = any(("обновление до" in n or "update to" in n) and ("шаг" in n or "step" in n) for n in names)
    if updater:
        # Close only after the actual success message; never dismiss an in-progress update.
        complete = any("установка успешно завершена" in n or "installation completed successfully" in n for n in names)
        if complete:
            for n in nodes:
                if n.get("package") == package and name(n) in {"закрыть", "close"} and n.get("enabled") != "false":
                    return tap(n)
            return False
        # The four step titles are labels, not buttons. Only press the visible launch control.
        for n in nodes:
            if n.get("package") == package and name(n) in {"запустить", "start", "run"} and n.get("enabled") != "false":
                return tap(n)
        return False

    for node in nodes:
        if node.get("package") not in (package, "com.android.systemui"):
            continue
        if node.get("enabled") == "false":
            continue
        value = name(node)
        timezone = value.startswith("gmt+1 - europe/berlin") and any("выбор временного пояса" in n for n in names)
        if value not in labels and not timezone:
            continue
        if tap(node):
            return True
    return False

def export():
    paths = shell("find", root, "-name", "providers.json", check=False).decode(errors="replace").splitlines()
    for path in paths:
        if path != root + "/providers/providers.json":
            continue
        raw = adb("exec-out", "cat", path, check=False)
        if not raw or len(raw)>8*1024*1024:
            continue
        try:
            obj=json.loads(raw)
        except (ValueError, UnicodeError):
            continue
        if not isinstance(obj, dict):
            continue
        rows=[]
        for key, entry in obj.items():
            if not isinstance(entry, dict) or not re.fullmatch(r"[a-zA-Z0-9._-]{1,100}",key):
                continue
            title=entry.get("title")
            if not isinstance(title,str) or not title.strip() or len(title)>200 or "://" in title:
                continue
            row={"id":key,"title":title}
            for k in ("SOURCE_ID","PROVIDER_VERSION","extProvider","getPlaylist"):
                value=entry.get(k)
                if isinstance(value,(int,bool)) or isinstance(value,str) and re.fullmatch(r"[0-9.]{1,32}",value):
                    row[k]=value
            rows.append(row)
        if rows:
            (audit/"providers-metadata.json").write_text(json.dumps(rows,ensure_ascii=False,indent=2),encoding="utf-8")
            (audit/"result.txt").write_text(f"EXPORTED {len(rows)} provider metadata entries\n")
            print(f"EXPORTED {len(rows)} provider metadata entries",flush=True)
            return True
    return False

def export_services():
    """Export only non-executable service descriptors; never configuration, credentials or URLs."""
    listing = shell("find", root+"/services", "-maxdepth", "2", "-name", "service.xml", check=False).decode(errors="replace").splitlines()
    rows = []
    for path in sorted(set(listing)):
        match = re.fullmatch(re.escape(root)+r"/services/([a-zA-Z0-9._-]{1,100})/service\.xml",path)
        if not match:
            continue
        service_id = match.group(1)
        raw = adb("exec-out","cat",path,check=False)
        if not raw or len(raw)>256*1024 or b"<!DOCTYPE" in raw.upper() or b"<!ENTITY" in raw.upper():
            continue
        try:
            descriptor = ET.fromstring(raw)
        except (ET.ParseError,ValueError):
            continue
        title = service_id
        for key in ("title","name","caption"):
            candidate = descriptor.get(key) or descriptor.findtext(key) or ""
            candidate = candidate.strip()
            if 0 < len(candidate) <= 150 and not any(x in candidate for x in ("://","@", "\n", "\r")):
                title = candidate
                break
        rows.append({"id":service_id,"title":title,"descriptor":"service.xml","playback_verified":False})
    if not rows:
        return False
    (audit/"services-metadata.json").write_text(json.dumps(rows,ensure_ascii=False,indent=2),encoding="utf-8")
    (audit/"result.txt").write_text(f"EXPORTED {len(rows)} installed service descriptors; playback not verified\n",encoding="utf-8")
    print(f"EXPORTED {len(rows)} installed service descriptors; playback not verified",flush=True)
    return True


def export_module_inventory():
    """Inspect installed service modules after the normal updater. Export public technical metadata,
    not credentials, executable third-party PHP, private URLs or account configuration."""
    import hashlib
    from urllib.parse import urlsplit
    allowed = {"animespirit","antenasport","arjlover","baskino","dokonline","domatvnet","filmix","filmix2","filmpalast","goblins","hdrezka","hdvb","kadikama","kinokong","kinotochka","kinovibe","kodik","livetvru","mosfilm","multlove","mults","rufilmtv","tivix","vikstv","vkt","voenhronika","youtube","zona"}
    listing = shell("find",root+"/services",root+"/providers","-maxdepth","2","-type","f",check=False).decode(errors="replace").splitlines()
    report=[]
    for path in sorted(set(listing)):
        service=re.fullmatch(re.escape(root)+r"/services/([a-zA-Z0-9._-]+)/([a-zA-Z0-9._-]+)",path)
        provider=re.fullmatch(re.escape(root)+r"/providers/([a-zA-Z0-9._-]+)\.inc",path)
        ident=service.group(1) if service else provider.group(1) if provider else ""
        if ident not in allowed:continue
        name=path.rsplit("/",1)[-1]
        if not (name.endswith(".inc") or name=="service.xml" or name=="logo.png"):continue
        raw=adb("exec-out","cat",path,check=False)
        if not raw or len(raw)>2*1024*1024:continue
        row={"source":ident,"file":path[len(root)+1:],"bytes":len(raw),"sha256":hashlib.sha256(raw).hexdigest()}
        if name=="logo.png":
            if raw[:8]==b"\x89PNG\r\n\x1a\n":
                dest=audit/"original-logos"
                dest.mkdir(exist_ok=True)
                (dest/(ident+".png")).write_bytes(raw)
            else:continue
        elif name.endswith(".inc"):
            source=raw.decode("utf-8",errors="replace")
            row["functions"]=sorted(set(re.findall(r"\bfunction\s+([A-Za-z_][A-Za-z0-9_]*)\s*\(",source)))
            origins=set()
            for match in re.finditer(r"https?://[A-Za-z0-9.-]+(?::[0-9]+)?",source):
                try:
                    u=urlsplit(match.group())
                    host=u.hostname or ""
                    if not re.fullmatch(r"[a-zA-Z0-9.-]+\.[a-zA-Z]{2,}",host) or host.endswith((".local",".internal",".localhost")):continue
                    if u.port not in (None,80,443):continue
                    origins.add(u.scheme+"://"+host.lower())
                except ValueError:continue
            row["literal_public_origins"]=sorted(origins)
            row["has_catalog_methods"]=bool(re.search(r"\b(?:getCatalog|getFilms|getChannels|getMovies|getItems|getPage|search|loadPage)\b",source,re.I))
        report.append(row)
    (audit/"original-module-inventory.json").write_text(json.dumps(report,ensure_ascii=False,indent=2),encoding="utf-8")
    print("ORIGINAL_MODULE_INVENTORY:",len(report),"files;",
          len({x["source"] for x in report}),"services;",
          sum(x["file"].endswith("logo.png") for x in report),"logos",flush=True)

def main():
    shell("id")
    shell("svc","wifi","enable",check=False)
    shell("svc","data","enable",check=False)
    shell("settings","put","global","private_dns_mode","off",check=False)
    shell("settings","put","secure","immersive_mode_confirmations","confirmed",check=False)
    time.sleep(10)
    (audit/"network.txt").write_bytes(shell("ip","route","show","table","all",check=False))
    adb("install","/tmp/glavtv.apk",timeout=120)
    # Resolve and launch the actual activity explicitly instead of depending on Pixel Launcher.
    component=shell("cmd","package","resolve-activity","--brief","-a","android.intent.action.MAIN","-c","android.intent.category.LAUNCHER",package).decode(errors="replace").strip().splitlines()[-1]
    if not re.fullmatch(re.escape(package)+r"/[A-Za-z0-9_.$]+",component):
        raise RuntimeError("Unable to resolve original launcher activity")
    def launch():
        shell("am","force-stop",package)
        time.sleep(2)
        result=shell("am","start","-W","-n",component,timeout=60).decode(errors="replace")
        print("Original activity start:", "OK" if "Status: ok" in result else "check",flush=True)
    launch()
    safe_labels={"got it","зап. европа","западная европа","western europe",
                 "установить","install","скачать","download",
                 "обновить список поставщиков","update providers list"}
    # Only normal UI actions; do not enter credentials, change the app, or bypass authentication.
    # Let the normal updater finish all service packs; do not treat the first manifest as a complete installation.
    last_ui = None
    last_tap = 0.0
    ready_count = 0
    completed_update = False
    restart_count = 0
    identical_count = 0
    for i in range(60):
        time.sleep(15)
        nodes = snapshot(i)
        signature = tuple((n.get("text"), n.get("content-desc"), n.get("bounds")) for n in nodes)
        labels = [(n.get("text") or n.get("content-desc") or "").strip().casefold() for n in nodes]
        if any("установка успешно завершена" in n or "installation completed successfully" in n for n in labels):
            completed_update = True
        updater_visible = any(("обновление до" in n or "update to" in n) and ("шаг" in n or "step" in n) for n in labels)
        updating = any(any(k in name for k in ("скачивание", "загрузка пакета", "установка пакета", "downloading", "installing", "скачать пакет", "download service pack")) for name in labels)
        if signature == last_ui:
            identical_count += 1
        else:
            identical_count = 0
        # A stuck initial splash has no actionable setup controls. Never interrupt an update.
        setup_visible=any(n in safe_labels or n in {"запустить","start","run","закрыть","close"} for n in labels)
        if not completed_update and not updater_visible and not updating and not setup_visible and identical_count>=5 and restart_count<2:
            restart_count+=1
            identical_count=0
            print("Startup screen unchanged; restarting original activity, attempt",restart_count,flush=True)
            launch()
            last_ui=None
            continue
        if signature != last_ui or time.monotonic() - last_tap > 90:
            if choose(nodes,safe_labels):
                last_ui = signature
                last_tap = time.monotonic()
                ready_count = 0
                continue
        last_ui = signature
        if completed_update and nodes and not updater_visible and not updating and (export_services() or export()):
            ready_count += 1
            if ready_count >= 2:
                export_module_inventory()
                return 0
        else:
            ready_count = 0
    # Incomplete updates must not be reported as a successful catalog extraction.
    for name in ("providers-metadata.json", "services-metadata.json", "result.txt"):
        (audit / name).unlink(missing_ok=True)
    return 1

try:
    rc=main()
finally:
    # Record actual module names; do not expose executable third-party PHP or configuration.
    listing=shell("find",root+"/providers",root+"/services","-maxdepth","2","-type","f",check=False)
    (audit/"module-file-list.txt").write_bytes(listing)
    files=listing.decode(errors="replace").splitlines()
    common=("provider.inc","videoFormat.inc","detailsItemHandler.inc","providerPlayer.inc","videoFile.inc","movieHandler.inc","itemContainer.inc")
    status={"installed_php_files":sum(x.endswith((".php",".inc")) for x in files),"common_components":[{"name":n,"present":root+"/providers/classes/"+n in files} for n in common],"code_exported":False}
    (audit/"framework-presence.json").write_text(json.dumps(status,indent=2),encoding="utf-8")
    print("FRAMEWORK_PRESENCE:",sum(x["present"] for x in status["common_components"]),"of",len(common),flush=True)
    if not (audit/"result.txt").exists():
        (audit/"result.txt").write_text("NOT EXPORTED: service descriptors not verified after completed normal setup\n")
    print((audit/"result.txt").read_text(),flush=True)
raise SystemExit(rc)
