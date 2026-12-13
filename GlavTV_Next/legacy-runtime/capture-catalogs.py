#!/usr/bin/env python3
"""Bundle actual public publisher catalogue responses, not fabricated demo entries."""
import concurrent.futures, datetime, hashlib, json, pathlib, re, sys, time
import urllib.request, urllib.parse, xml.etree.ElementTree as ET
CHANNELS=["UCEK3tT7DcfWGWJpNEDBdWog","UCfDRjvQuyBA3YT0aXQ0DtLw","UCMCki87naJE-NFYB0Ex5L4g","UCxh_TkSralaVxmsLNYCXeoQ","UCO4955GoiqlIB0yyybBx6KQ","UC8IHAQMuiJdY6ALuhG7iU8Q"]
FEEDS=[("youtube","https://www.youtube.com/feeds/videos.xml?channel_id="+c,c) for c in CHANNELS]+[
    ("1tv","https://api.1tv.ru/www/v1/collection/147?types=&page=1&per_page=100","1tv.ru"),
    ("ntv","https://www.ntv.ru/peredacha/svoya_igra/issues/58980?page=1","ntv.ru"),
    ("mosfilm","https://www.mosfilm.ru/cinema/films/","mosfilm.ru"),
    ("peredelka","https://peredelka.tv/episodes/kv/","kv"),
    ("peredelka","https://peredelka.tv/episodes/do/","do"),
    ("filmix-metadata","https://filmix.pub/","filmix")
]
CAP=8*1024*1024
OUT=pathlib.Path(sys.argv[1])
OUT.mkdir(parents=True,exist_ok=True)
class SafeRedirect(urllib.request.HTTPRedirectHandler):
    def __init__(self,host):self.host=host
    def redirect_request(self,req,fp,code,msg,headers,newurl):
        u=urllib.parse.urlsplit(newurl)
        if u.scheme!="https" or u.hostname!=self.host or u.username or u.password or u.port not in (None,443):raise ValueError("Unexpected redirect")
        return super().redirect_request(req,fp,code,msg,headers,newurl)
def count(kind,data,expected):
    if kind=="youtube":
        if re.search(br"<!\s*(DOCTYPE|ENTITY)",data,re.I):raise ValueError("Unsafe XML")
        root=ET.fromstring(data)
        ns={"a":"http://www.w3.org/2005/Atom","y":"http://www.youtube.com/xml/schemas/2015"}
        if root.tag!="{http://www.w3.org/2005/Atom}feed":raise ValueError("Not Atom")
        return sum(e.findtext("y:channelId",namespaces=ns)==expected and bool(e.findtext("a:title",namespaces=ns)) and bool(re.fullmatch(r"[A-Za-z0-9_-]{11}",e.findtext("y:videoId",default="",namespaces=ns))) for e in root.findall("a:entry",ns))
    if kind=="1tv":
        return sum(isinstance(e,dict) and bool(e.get("title")) and "/shows/chto-gde-kogda/" in e.get("href","") for e in json.loads(data)["data"])
    if kind=="filmix-metadata":
        from html.parser import HTMLParser
        class FilmCards(HTMLParser):
            def __init__(self):super().__init__();self.cards=0
            def handle_starttag(self,tag,attrs):
                a=dict(attrs)
                if tag=="article" and "shortstory" in a.get("class","").split():self.cards+=1
        p=FilmCards();p.feed(data.decode("utf-8",errors="replace"));return p.cards
    if kind=="peredelka":
        from html.parser import HTMLParser
        class Cards(HTMLParser):
            def __init__(self):super().__init__();self.links=set()
            def handle_starttag(self,tag,attrs):
                a=dict(attrs)
                if tag=="a" and "base-card__title" in a.get("class","").split():
                    href=a.get("href","")
                    if re.fullmatch(r"/episodes/"+expected+r"/[^/?#]+/?",href):self.links.add(href)
        p=Cards();p.feed(data.decode("utf-8",errors="replace"));return len(p.links)
    pattern=r"/peredacha/svoya_igra/m\d+/o\d+" if kind=="ntv" else r"/cinema/films/[\w-]+/"
    return len(set(re.findall(pattern,data.decode("utf-8",errors="replace"))))
def fetch(feed):
    kind,url,expected=feed
    host=urllib.parse.urlsplit(url).hostname
    opener=urllib.request.build_opener(SafeRedirect(host))
    for attempt in range(2):
        try:
            with opener.open(url,timeout=15) as response:
                data=response.read(CAP+1)
            if len(data)>CAP:raise ValueError("Catalogue too large")
            n=count(kind,data,expected)
            if n<=0:raise ValueError("No matching records")
            ident=hashlib.sha256(url.encode()).hexdigest()
            (OUT/(ident+".txt")).write_bytes(data)
            (OUT/(ident+".date")).write_text(datetime.datetime.now(datetime.timezone.utc).date().isoformat(),encoding="ascii")
            return {"kind":kind,"source":expected,"count":n,"status":"captured"}
        except Exception as e:
            if attempt==0:time.sleep(2)
            else:return {"kind":kind,"source":expected,"status":"unavailable","error":type(e).__name__}
with concurrent.futures.ThreadPoolExecutor(max_workers=4) as pool:
    report=list(pool.map(fetch,FEEDS))
for row in report:print("CATALOG_SNAPSHOT",json.dumps(row,ensure_ascii=False),flush=True)
(OUT/"report.json").write_text(json.dumps(report,indent=2),encoding="utf-8")
print("CATALOG_SNAPSHOTS_OK:",sum(r["status"]=="captured" for r in report),"of",len(FEEDS))
