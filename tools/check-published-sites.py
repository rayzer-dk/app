from urllib.parse import urljoin,urlparse
from concurrent.futures import ThreadPoolExecutor
from html.parser import HTMLParser
from urllib.request import urlopen
from urllib.error import HTTPError, URLError
import json,subprocess,sys,os
homes={
'MultiChef':'moya-skorovarka','Эврика':'eureka','VibeAudit':'vibeaudit','Лукоморье':'lukomorye','RusDansk':'rusdansk','Азбука':'azbuka-adventure','DanskLæser':'dansklaeser','EnglishDay':'englishday','Danskdag':'danskdag'}
ALLOWED={v+".gontagro.chatgpt.site" for v in homes.values()}
class P(HTMLParser):
 def __init__(self):super().__init__();self.title=False;self.label='';self.assets=[];self.version=None
 def handle_starttag(self,tag,attributes):
  a=dict(attributes)
  if tag=='title': self.title=True
  if tag=='meta' and 'version' in a.get('name',''): self.version=a.get('content')
  if tag=='script' and a.get('src'):self.assets.append((a['src'],'script'))
  rel=a.get('rel','').split()
  if tag=='link' and a.get('href') and set(rel)&{'manifest','stylesheet','icon','modulepreload','apple-touch-icon'}:self.assets.append((a['href'],next(x for x in rel if x in {'manifest','stylesheet','icon','modulepreload','apple-touch-icon'})))
 def handle_endtag(self,tag):
  if tag=='title':self.title=False
 def handle_data(self,data):
  if self.title:self.label+=data
class Response:
 def __init__(self,status,ctype,url,body):
  self.status_code=int(status);self.headers={'content-type':ctype};self.url=url;self.ok=200<=self.status_code<300;self.body=body
 @property
 def text(self):return self.body.decode('utf-8','replace')
 def json(self):return json.loads(self.body)
def get(u):
 expected=urlparse(u)
 if expected.scheme!='https' or expected.hostname not in ALLOWED:raise ValueError('unexpected URL')
 # Use only own public origins and do not follow redirects off this allowlist.
 for _ in range(3):
  meta='\n__SITE_SMOKE__%{http_code}\t%{content_type}\t%{redirect_url}'
  try:
   r=subprocess.run(['curl','--silent','--show-error','--connect-timeout','8','--max-time','20','--proto','=https','--write-out',meta,u],capture_output=True,check=True)
  except subprocess.SubprocessError as e:raise URLError(str(e)) from e
  body, info=r.stdout.rsplit(b'\n__SITE_SMOKE__',1); status,ctype,redirect=info.decode().split('\t',2)
  if redirect and urlparse(redirect).scheme=='https' and urlparse(redirect).hostname==expected.hostname:
   u=redirect
   continue
  return Response(status,ctype,u,body)
 raise URLError('redirect limit')
def audit(x):
 name,slug=x; base=f'https://{slug}.gontagro.chatgpt.site/'
 try:
  r=get(base);p=P();p.feed(r.text)
  issues=[]; checked=[]; versions={}
  if r.status_code!=200 or not p.label:issues.append(f'homepage {r.status_code}')
  assets=list(dict.fromkeys([(urljoin(r.url,q),t) for q,t in p.assets if urlparse(urljoin(r.url,q)).netloc==urlparse(base).netloc]))
  if slug!='vibeaudit':
   if not any(t=='manifest' for _,t in assets):issues.append('installable app has no same-origin manifest')
   worker='service-worker.js' if slug in {'danskdag','englishday'} else 'sw.js'
   assets.append((urljoin(base,worker),'worker'))
  def asset(x):
   url,t=x
   try:
    q=get(url);typ=q.headers.get('content-type','')
    ok=q.status_code==200 and (not t in {'script','modulepreload','stylesheet'} or 'html' not in typ) and (t!='worker' or ('javascript' in typ and len(q.body)>100))
    return (url,t,q,ok)
   except URLError:return(url,t,None,False)
  with ThreadPoolExecutor(max_workers=4) as w:
   for url,t,q,ok in w.map(asset,assets):
    checked.append([t,urlparse(url).path,q.status_code if q is not None else 'timeout'])
    if not ok:issues.append(f'{t} {urlparse(url).path}: {q.status_code if q is not None else "timeout"}')
    if ok and t=='manifest':
     try:
      o=q.json()
      for key in ['start_url','name','icons']:
       if not o.get(key):issues.append('manifest missing '+key)
      for icon in o.get('icons',[]):
       u=urljoin(url,icon.get('src',''))
       if urlparse(u).netloc!=urlparse(base).netloc:continue
       rr=get(u)
       if rr.status_code!=200 or not rr.headers.get('content-type','').startswith('image/'):issues.append('manifest icon '+urlparse(u).path)
     except (ValueError,TypeError):issues.append('manifest malformed')
  for path in ['version.json','release.json']:
   try:
    q=get(urljoin(base,path))
    if q.ok and 'json' in q.headers.get('content-type',''): 
     data=q.json()
     if isinstance(data,dict) and data.get('version'):versions[path]=data['version']
   except (ValueError,URLError):pass
  if p.version and versions and any(v!=p.version for v in versions.values()):issues.append('HTML and release metadata versions disagree')
  return dict(app=name,url=base,title=p.label,checked=checked,versions=versions,htmlVersion=p.version,issues=issues)
 except Exception as e:return dict(app=name,url=base,issues=[str(e)])
selected=sys.argv[1:] or list(homes.values())
if any(k not in homes.values() for k in selected):raise SystemExit('Unknown site slug')
with ThreadPoolExecutor(max_workers=min(3,len(selected))) as x: out=list(x.map(audit, [(n,k) for n,k in homes.items() if k in selected]))
if os.getenv('SITE_SMOKE_REPORT'):
 with open(os.environ['SITE_SMOKE_REPORT'],'w',encoding='utf-8') as report:json.dump(out,report,ensure_ascii=False,indent=2)
for r in out:
 print(r['app'],r.get('versions'),len(r.get('checked',[])),r['issues'])
if any(r['issues'] for r in out):raise SystemExit(1)
