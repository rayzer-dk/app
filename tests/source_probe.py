import concurrent.futures, json, pathlib, urllib.request, urllib.error

URLS = {
    "openverse": "https://api.openverse.org/v1/audio/?category=music&page_size=5&q=music",
    "audius": "https://api.audius.co/v1/tracks/trending?limit=5&app_name=MusicDay",
    "commons": "https://commons.wikimedia.org/w/api.php?action=query&generator=search&gsrnamespace=6&gsrlimit=5&gsrsearch=filetype%3Aaudio%20music&prop=imageinfo&iiprop=url%7Cmime%7Cextmetadata&format=json&formatversion=2",
    "radio-browser": "https://de1.api.radio-browser.info/json/stations/search?hidebroken=true&limit=5&name=Zaycev",
}
def probe(item):
    name,url=item
    result={"source":name}
    try:
        req=urllib.request.Request(url,headers={"User-Agent":"MusicDay/0.3.3 (Android; https://github.com/rayzer-dk/app)","Accept":"application/json"})
        with urllib.request.urlopen(req,timeout=12) as res:
            result.update(status=res.status,content_type=res.headers.get("Content-Type",""),server=res.headers.get("Server",""))
            data=json.loads(res.read(2_000_000))
            rows=(data if isinstance(data,list) else data.get("results",data.get("data",data.get("query",{}).get("pages",[]))))
            result["rows"]=len(rows) if isinstance(rows,list) else None
            if name=="audius" and isinstance(rows,list):
                result["stream_flags"]=[{"streamable":row.get("is_streamable"),"gated":row.get("is_stream_gated"),"has_conditions":bool(row.get("stream_conditions"))} for row in rows if isinstance(row,dict)]
    except urllib.error.HTTPError as e:
        result.update(status=e.code,content_type=e.headers.get("Content-Type",""),server=e.headers.get("Server",""),challenge=e.headers.get("cf-mitigated",""),retry_after=e.headers.get("Retry-After",""))
    except Exception as e:
        result["error"]=type(e).__name__+": "+str(e)[:250]
    return result
with concurrent.futures.ThreadPoolExecutor(max_workers=4) as executor:
    report=list(executor.map(probe,URLS.items()))
text=json.dumps(report,indent=2,ensure_ascii=False)
pathlib.Path("source-report.json").write_text(text,encoding="utf-8")
print(text)

# Test actual public audio transport, not only catalog JSON.
def stream_probe():
    req=urllib.request.Request(URLS["audius"],headers={"User-Agent":"MusicDay/0.3.3 (Android; https://github.com/rayzer-dk/app)"})
    try:
        with urllib.request.urlopen(req,timeout=12) as res:
            rows=json.load(res)["data"]
        out=[]
        for row in rows[:3]:
            if not row.get("is_streamable") or row.get("is_stream_gated") or row.get("is_unlisted") or row.get("is_delete") or row.get("is_scheduled_release") or row.get("stream_conditions") is not None or row.get("access_authorities") or row.get("allowed_api_keys"): continue
            url="https://api.audius.co/v1/tracks/"+row["id"]+"/stream?app_name=MusicDay"
            try:
                request=urllib.request.Request(url,headers={"User-Agent":"MusicDay/0.3.3 (Android; https://github.com/rayzer-dk/app)","Range":"bytes=0-63"})
                with urllib.request.urlopen(request,timeout=12) as res:
                    sample=res.read(64)
                    mime=res.headers.get("Content-Type","").split(";")[0].lower()
                    mp3_header=sample.startswith(b"ID3") or (len(sample)>1 and sample[0]==255 and sample[1]&224==224)
                    out.append({"id":row["id"],"http":res.status,"type":mime,"sample_bytes":len(sample),"audio_transport_ok":res.status in (200,206) and bool(sample) and (mime.startswith("audio/") or (mime=="application/octet-stream" and mp3_header)),"content_range":res.headers.get("Content-Range","")})
            except urllib.error.HTTPError as e:
                out.append({"id":row["id"],"http":e.code,"type":e.headers.get("Content-Type"),"challenge":e.headers.get("cf-mitigated","")})
            except Exception as e: out.append({"id":row["id"],"error":type(e).__name__})
        return out or [{"stage":"catalog","error":"no eligible public tracks in sample"}]
    except urllib.error.HTTPError as e: return [{"stage":"catalog","http":e.code,"retry_after":e.headers.get("Retry-After",""),"challenge":e.headers.get("cf-mitigated","")}]
    except Exception as e: return [{"stage":"catalog","error":type(e).__name__}]
report.append({"source":"audius-stream","results":stream_probe()})
pathlib.Path("source-report.json").write_text(json.dumps(report,indent=2),encoding="utf-8")
print(json.dumps(report[-1],indent=2))

# Verify different pages are returned without fetching audio files.
def page_probe():
    base="https://api.openverse.org/v1/audio/?category=music&page_size=20&q=music&page="
    output=[]
    for page in [1,2]:
        try:
            req=urllib.request.Request(base+str(page),headers={"User-Agent":"MusicDay/0.3.3 (Android; https://github.com/rayzer-dk/app)","Accept":"application/json"})
            with urllib.request.urlopen(req,timeout=12) as res:
                obj=json.load(res)
                output.append({"page":obj.get("page"),"page_count":obj.get("page_count"),"ids":[row["id"] for row in obj.get("results",[])]})
        except Exception as e: output.append({"error":type(e).__name__+": "+str(e)[:160]})
    distinct=len(set(output[1].get("ids",[]))-set(output[0].get("ids",[]))) if len(output)==2 else 0
    return {"source":"openverse-pagination","page1":output[0].get("page"),"page2":output[1].get("page"),"page_count":output[0].get("page_count"),"new_ids":distinct,"pages":output}
report.append(page_probe())
pathlib.Path("source-report.json").write_text(json.dumps(report,indent=2),encoding="utf-8")
print(json.dumps(report[-1],indent=2))

# Public Archive search and metadata; no copyrighted media downloaded.
def archive_probe():
    from urllib.parse import urlencode
    query="mediatype:audio AND licenseurl:* AND (title:\"Ukrainian music\" OR subject:\"Ukrainian music\" OR creator:\"Ukrainian music\")"
    url="https://archive.org/advancedsearch.php?"+urlencode({"q":query,"fl[]":"identifier","rows":5,"page":1,"output":"json"})
    try:
        req=urllib.request.Request(url,headers={"User-Agent":"MusicDay/0.3.3 (Android; https://github.com/rayzer-dk/app)"})
        with urllib.request.urlopen(req,timeout=12) as res: obj=json.load(res)["response"]
        return {"source":"internet-archive","matches":obj.get("numFound"),"rows":len(obj.get("docs",[]))}
    except Exception as e: return {"source":"internet-archive","error":type(e).__name__+": "+str(e)[:160]}
report.append(archive_probe())
pathlib.Path("source-report.json").write_text(json.dumps(report,indent=2),encoding="utf-8")
print(json.dumps(report[-1],indent=2))

# Website reachability is not evidence that the embedded site player works.
try:
    req=urllib.request.Request("https://zaycev.net/",headers={"User-Agent":"MusicDay/0.3.3 (Android; https://github.com/rayzer-dk/app)"})
    with urllib.request.urlopen(req,timeout=12) as res:
        report.append({"source":"zaycev-website","http":res.status,"type":res.headers.get("Content-Type",""),"playback_verified":False})
except urllib.error.HTTPError as e:
    report.append({"source":"zaycev-website","http":e.code,"playback_verified":False})
except Exception as e:
    report.append({"source":"zaycev-website","error":type(e).__name__,"playback_verified":False})
pathlib.Path("source-report.json").write_text(json.dumps(report,indent=2),encoding="utf-8")
print(json.dumps(report[-1],indent=2))

# Metadata-only verification of the public Z3 catalog. Never fetch media or run page scripts.
from html.parser import HTMLParser
class CatalogMarkup(HTMLParser):
    def __init__(self):
        super().__init__()
        self.artists=0
        self.titles=0
    def handle_starttag(self, tag, attrs):
        classes=dict(attrs).get("class","").split()
        self.artists += "song-artist" in classes
        self.titles += "song-name" in classes

def z3_probe(item):
    name,url=item
    result={"source":name,"playback_verified":False}
    try:
        req=urllib.request.Request(url,headers={"User-Agent":"MusicDay/0.3.3 (Android; https://github.com/rayzer-dk/app)","Accept":"text/html"})
        with urllib.request.urlopen(req,timeout=10) as res:
            html=res.read(2_000_001)
            parser=CatalogMarkup()
            if len(html)<=2_000_000: parser.feed(html.decode(res.headers.get_content_charset() or "utf-8",errors="replace"))
            result.update(http=res.status,artists=parser.artists,titles=parser.titles,metadata_verified=parser.artists>0 and parser.titles>0)
    except urllib.error.HTTPError as e:
        result.update(http=e.code,metadata_verified=False)
    except Exception as e:
        result.update(error=type(e).__name__,metadata_verified=False)
    return result
with concurrent.futures.ThreadPoolExecutor(max_workers=3) as executor:
    report.extend(executor.map(z3_probe,[("z3-popular","https://z3.fm/?sort=views"),("z3-page2","https://z3.fm/?sort=views&page=2"),("z3-search","https://z3.fm/mp3/search?keywords=jazz")]))
pathlib.Path("source-report.json").write_text(json.dumps(report,indent=2,ensure_ascii=False),encoding="utf-8")
print(json.dumps(report[-3:],indent=2))

# Validate public track-page links for each native metadata adapter; never fetch audio.
import re
from urllib.parse import urljoin, urlsplit
class TrackLinks(HTMLParser):
    def __init__(self, base, pattern):
        super().__init__()
        self.base=base
        self.pattern=re.compile(pattern)
        self.links=set()
    def handle_starttag(self, tag, attrs):
        if tag!="a": return
        href=dict(attrs).get("href","")
        url=urlsplit(urljoin(self.base,href))
        if url.scheme=="https" and url.netloc==urlsplit(self.base).netloc and self.pattern.fullmatch(url.path):
            self.links.add(url.path)
def metadata_probe(item):
    name,url,pattern=item
    result={"source":name,"playback_verified":False}
    try:
        req=urllib.request.Request(url,headers={"User-Agent":"MusicDay/0.3.3 (Android; https://github.com/rayzer-dk/app)","Accept":"text/html"})
        with urllib.request.urlopen(req,timeout=10) as res:
            html=res.read(2_000_001)
            parser=TrackLinks(url,pattern)
            if len(html)<=2_000_000: parser.feed(html.decode(res.headers.get_content_charset() or "utf-8",errors="replace"))
            result.update(http=res.status,track_links=len(parser.links),metadata_links_verified=bool(parser.links))
    except urllib.error.HTTPError as e:
        result.update(http=e.code,metadata_links_verified=False)
    except Exception as e:
        result.update(error=type(e).__name__,metadata_links_verified=False)
    return result
with concurrent.futures.ThreadPoolExecutor(max_workers=3) as executor:
    report.extend(executor.map(metadata_probe,[
        ("pisniua-catalog","https://pisniua.com/novi-pisni",r"/vykonavtsi/[^/]+/[^/]+/[^/]+/?"),
        ("muzportal-catalog","https://muzportal.net/ru/novinki/",r"/ru/[0-9]+-[^/]+\.html"),
        ("zaycev-catalog","https://zaycev.net/new/index.html",r"/pages/[0-9]+/[0-9]+\.shtml"),
        ("ukrtone-catalog","https://ukrtone.com/ukrainska-muzyka/",r"/[0-9]+-[^/]+/?")]))
pathlib.Path("source-report.json").write_text(json.dumps(report,indent=2,ensure_ascii=False),encoding="utf-8")
print(json.dumps(report[-3:],indent=2))
