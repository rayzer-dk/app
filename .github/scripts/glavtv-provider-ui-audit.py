#!/usr/bin/env python3
"""Read-only, normal-UI catalog probes. No content scraping, credentials, playback or restriction bypass."""
import json, pathlib, re, subprocess, time, unicodedata, xml.etree.ElementTree as ET

audit=pathlib.Path("audit")
package="net.glavnee.glavtv"
restricted={"erotixtv","hentaiz","pornolab","prostoporno","vtraxe","xnxx"}
utility={"epg","fav","globalsearch","playlists","themoviedb","kpapiunofficial","akado","radiopotok","enigma2"}
categories={"фильмы","кино","сериалы","мультфильмы","мультсериалы","телевидение","тв","видео","спорт","каталоги","сервисы","источники","документальное кино","кинотеатры","movies","series","tv","video","sports","services"}
rows=json.loads((audit/"services-metadata.json").read_text())
results={r["id"]:{"id":r["id"],"title":r["title"],"catalog_ui":"not_reached","playback_verified":False} for r in rows}
for id in restricted:
    if id in results: results[id]["catalog_ui"]="restricted_not_probed"
for id in utility:
    if id in results: results[id]["catalog_ui"]="utility_or_requires_configuration"

def adb(*args,timeout=40):
    return subprocess.run(["adb",*args],capture_output=True,check=True,timeout=timeout).stdout

def norm(x):
    return " ".join(unicodedata.normalize("NFKC",x or "").casefold().split())

def name(n):
    return norm(n.get("text") or n.get("content-desc"))

def nodes():
    try:
        adb("shell","uiautomator","dump","/sdcard/glavtv-provider-audit.xml",timeout=30)
        raw=adb("exec-out","cat","/sdcard/glavtv-provider-audit.xml")
        return [n for n in ET.fromstring(raw).iter("node") if n.get("package")==package]
    except (subprocess.SubprocessError,ET.ParseError):
        return []

def signature(ns):
    return tuple((name(n),n.get("class"),n.get("bounds")) for n in ns)

def tap(n):
    coords=list(map(int,re.findall(r"\d+",n.get("bounds",""))))
    if len(coords)!=4 or coords[2]<=coords[0] or coords[3]<=coords[1] or n.get("enabled")=="false":
        return False
    adb("shell","input","tap",str((coords[0]+coords[2])//2),str((coords[1]+coords[3])//2))
    return True

def wait_screen():
    time.sleep(3)
    current=nodes()
    for _ in range(3):
        if current and not any(name(n) in {"загрузка...","загрузка","loading...","loading","пожалуйста, подождите"} for n in current):
            break
        time.sleep(3)
        current=nodes()
    return current

def save():
    (audit/"provider-ui-results.json").write_text(json.dumps(list(results.values()),ensure_ascii=False,indent=2),encoding="utf-8")

def restore(expected):
    # Compare semantic labels, not exact pixel coordinates after a scroll or redraw.
    expected_labels={label for label,cls,bounds in expected if label}
    def matches(current):
        if not current:
            return False
        if signature(current)==expected:
            return True
        labels={name(n) for n in current if name(n)}
        return bool(expected_labels) and len(labels & expected_labels)>=max(2, (len(expected_labels)*2+2)//3)
    current=nodes()
    for attempt in range(4):
        if matches(current):
            return True
        # Prefer the application's visible Back control if it exists.
        back=next((n for n in current if name(n) in {"назад","back","вернуться"} and n.get("enabled")!="false"),None)
        if back is not None:
            tap(back)
        elif current:
            adb("shell","input","keyevent","KEYCODE_BACK")
        else:
            adb("shell","monkey","-p",package,"-c","android.intent.category.LAUNCHER","1")
        current=wait_screen()
    return matches(current)


def inspect(ns):
    values=[name(n) for n in ns]
    def contains(terms):
        return any(any(term in value for term in terms) for value in values)
    if contains(("введите пароль","вход в аккаунт","требуется авторизация","необходимо авториз","авторизуйтесь","login required","sign in required","enter password")):
        return "authentication_required"
    if contains(("возрастное ограничение","подтвердите возраст","age restricted","age verification")):
        return "age_restriction"
    if contains(("недоступно в вашем регионе","недоступен в вашем регионе","not available in your region")):
        return "region_restriction"
    if contains(("ошибка загрузки","ошибка соединения","нет соединения","не удалось загрузить","сервис недоступен","error loading","connection error","unavailable")):
        return "explicit_load_error"
    return "different_screen_opened" if values else "no_accessible_ui"

def find_provider(ns,row):
    expected={norm(row["title"]),norm(row["id"])}
    return next((n for n in ns if name(n) in expected and n.get("enabled")!="false"),None)

def scroll_menu(ns):
    # Work with the normal visible scroll container; do not guess hidden provider links.
    areas=[]
    for n in ns:
        if n.get("scrollable")!="true":continue
        coords=list(map(int,re.findall(r"\d+",n.get("bounds",""))))
        if len(coords)!=4:continue
        x1,y1,x2,y2=coords
        if x2-x1>=60 and y2-y1>=160:areas.append((x1,y1,x2,y2))
    if not areas:
        return False
    x1,y1,x2,y2=max(areas,key=lambda r:(r[2]-r[0])*(r[3]-r[1]))
    x=(x1+x2)//2
    adb("shell","input","swipe",str(x),str(y1+int((y2-y1)*.84)),str(x),str(y1+int((y2-y1)*.22)),"450")
    time.sleep(2)
    return True

def scan(depth=0):
    root=nodes()
    if not root:return
    seen=set()
    for page in range(16):
        current=nodes()
        if not current:break
        fingerprint=signature(current)
        if fingerprint in seen:break
        seen.add(fingerprint)
        for row in rows:
            rec=results[row["id"]]
            if rec["catalog_ui"]!="not_reached":continue
            current=nodes()
            n=find_provider(current,row)
            if n is None:continue
            before=signature(current)
            if not tap(n):continue
            after=wait_screen()
            if signature(after)==before:
                rec["catalog_ui"]="unchanged_after_tap"
            else:
                rec["catalog_ui"]=inspect(after)
                if not restore(before):
                    rec["return_to_menu"]="unconfirmed"
                    print(row["id"]+": return to original menu failed after retries",flush=True)
                    save()
                    return
            print(row["id"]+": "+rec["catalog_ui"],flush=True)
            save()
        current=nodes()
        if not scroll_menu(current):break
        if signature(nodes())==signature(current):break
    if depth<2:
        visited=set()
        for n in root:
            label=name(n)
            if label not in categories or label in visited:continue
            visited.add(label)
            current=nodes()
            target=next((x for x in current if name(x)==label),None)
            if target is None:continue
            before=signature(current)
            if not tap(target):continue
            after=wait_screen()
            if signature(after)==before:continue
            scan(depth+1)
            if not restore(before):return

try:
    current=nodes()
    if any(name(n) in {"информация","information"} for n in current):
        ok=next((n for n in current if name(n) in {"ok","ок"}),None)
        if ok is not None:tap(ok);wait_screen()
    scan()
finally:
    save()
    counts={}
    for rec in results.values():counts[rec["catalog_ui"]]=counts.get(rec["catalog_ui"],0)+1
    print(json.dumps(counts,ensure_ascii=False),flush=True)
