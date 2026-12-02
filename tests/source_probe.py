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
        req=urllib.request.Request(url,headers={"User-Agent":"MusicDay/0.1.3 (Android; https://github.com/rayzer-dk/app)","Accept":"application/json"})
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
