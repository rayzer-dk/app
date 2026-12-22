from pathlib import Path
import json,hashlib
root=Path('dist')
(root/'version.json').write_text(json.dumps({'version':json.loads(Path('package.json').read_text())['version']}))
files=sorted(str(p.relative_to(root)) for p in root.rglob('*') if p.is_file() and p.name!='sw.js')
digest=hashlib.sha256(b''.join((root/f).read_bytes() for f in files)).hexdigest()[:12]
shell=[f for f in files if not f.startswith('photos/')]
sw=rf"""const CACHE='savora-{digest}',SHELL={json.dumps(shell)},ALL={json.dumps(files)};
const assetPath=f=>new URL(f,self.registration.scope).href;
// Cloudflare/static hosts canonicalize /index.html to /. Request the canonical URL,
// but store the verified app shell under its stable cache key.
const assetRequest=f=>f==='index.html'?self.registration.scope:assetPath(f);
let filling=null,progress={{completed:0,total:ALL.length,errors:0}},listeners=new Set();
function post(source,value){{try{{source?.postMessage(value)}}catch{{}}}}
function report(){{for(const fn of listeners)fn(progress)}}
async function inspectCache(c){{const missing=[];for(let i=0;i<ALL.length;i+=64){{const chunk=ALL.slice(i,i+64);const hits=await Promise.all(chunk.map(f=>c.match(assetPath(f))));chunk.forEach((f,j)=>{{if(!hits[j])missing.push(f)}})}}return missing}}
async function validAsset(f,r){{if(!r.ok||r.redirected)return false;
 const mime=r.headers.get('content-type')||'';
 if(f.endsWith('.json')||f.endsWith('.webmanifest')){{try{{await r.clone().json();return true}}catch{{return false}}}}
 if(f.endsWith('.webp')||f.endsWith('.png')){{const b=new Uint8Array(await r.clone().arrayBuffer());return f.endsWith('.webp')?b.length>=12&&String.fromCharCode(...b.slice(0,4))==='RIFF'&&String.fromCharCode(...b.slice(8,12))==='WEBP':b.length>=8&&b[0]===137&&b[1]===80&&b[2]===78&&b[3]===71}}
 if(f==='index.html')return (await r.clone().text()).includes('id="app"');
 if(mime.includes('text/html'))return false;
 return true
}}
function fill(fn){{listeners.add(fn);if(filling){{fn(progress);return filling}}progress={{completed:0,total:ALL.length,errors:0}};report();
 filling=(async()=>{{const c=await caches.open(CACHE),missing=await inspectCache(c);progress={{completed:ALL.length-missing.length,total:ALL.length,errors:0}};report();
 for(let i=0;i<missing.length;i+=8){{const group=missing.slice(i,i+8);await Promise.all(group.map(async f=>{{try{{const r=await fetch(assetRequest(f),{{cache:'no-store',credentials:'same-origin'}});if(!await validAsset(f,r))throw Error('Asset not available');await c.put(assetPath(f),r);progress.completed++}}catch{{progress.errors++}}}}));report()}}
 return {{...progress}}
 }})().finally(()=>{{filling=null;listeners.clear()}});return filling}}
self.addEventListener('install',e=>e.waitUntil((async()=>{{
 const c=await caches.open(CACHE);
 // Only a valid core activates, regardless of unavailable photos. Download each asset group before cache commit.
 for(let i=0;i<SHELL.length;i+=8){{const group=SHELL.slice(i,i+8);const results=await Promise.all(group.map(async f=>{{const r=await fetch(assetRequest(f),{{cache:'no-store',credentials:'same-origin'}});if(!await validAsset(f,r))throw Error('Core asset unavailable');return [f,r]}}));for(const [f,r] of results)await c.put(assetPath(f),r)}}
 await self.skipWaiting()
}})()));
self.addEventListener('activate',e=>e.waitUntil((async()=>{{
 // Keep the preceding cache so pages already open can safely load their old hashed assets.
 const ks=(await caches.keys()).filter(k=>k.startsWith('savora-')&&k!==CACHE);
 await Promise.all(ks.slice(0,Math.max(0,ks.length-1)).map(k=>caches.delete(k)));
 await self.clients.claim();
 // Clients request all photos as soon as the worker is ready. Don't delay activation on 20+ MB of photos.
}})()));
self.addEventListener('fetch',e=>{{const url=new URL(e.request.url);if(e.request.method!=='GET'||url.origin!==location.origin)return;e.respondWith((async()=>{{
 if(e.request.mode==='navigate'){{
  // Recover from a lost/evicted current shell without discarding local user data.
  try{{const c=await caches.open(CACHE);const hit=await c.match(assetPath('index.html'));if(hit)return hit}}catch{{}}
  try{{return await fetch(e.request)}}catch{{}}
  try{{for(const key of (await caches.keys()).filter(k=>k.startsWith('savora-')&&k!==CACHE).reverse()){{const old=await(await caches.open(key)).match(assetPath('index.html'));if(old&&(await old.clone().text()).includes('id="app"'))return old}}}}catch{{}}
  return new Response('<!doctype html><html lang="uk"><meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1"><title>Savora — немає зв’язку</title><body style="font:1rem system-ui;max-width:32rem;margin:10vh auto;padding:1.5rem"><h1>Savora</h1><p>Не вдалося завантажити застосунок. Перевірте підключення та відкрийте Savora у звичайній вкладці браузера. Ваші дані не видалено.</p><a href="./">Спробувати ще раз</a></body></html>',{{status:503,headers:{{'Content-Type':'text/html; charset=utf-8'}}}})
 }}
 const c=await caches.open(CACHE);
 if(url.pathname.endsWith('/version.json')&&url.search)return fetch(e.request,{{cache:'no-store'}});
 const hit=await c.match(e.request);if(hit)return hit;
 // An open previous release may request its own hashed bundle or versioned launcher icon.
 if(url.pathname.includes('/assets/')||/\/icon-\d+-v\d+\.png$/.test(url.pathname)){{for(const key of (await caches.keys()).filter(k=>k.startsWith('savora-')&&k!==CACHE).reverse()){{const old=await (await caches.open(key)).match(e.request);if(old)return old}}}}
 const r=await fetch(e.request);const relative=ALL.find(f=>assetPath(f)===url.href);if(relative&&r.type==='basic'&&await validAsset(relative,r))await c.put(e.request,r.clone());return r
}})())}});
self.addEventListener('message',e=>{{const type=e.data?.type,automatic=!!e.data.automatic;
 if(type==='offline-status'){{e.waitUntil((async()=>{{try{{if(filling){{post(e.source,{{type:'offline-progress',...progress,automatic}});return}}const c=await caches.open(CACHE),missing=await inspectCache(c);post(e.source,{{type:'offline-status',completed:ALL.length-missing.length,total:ALL.length,errors:0,automatic}})}}catch{{post(e.source,{{type:'offline-error',...progress,automatic}})}}}})());return}}
 if(type!=='download')return;
 e.waitUntil((async()=>{{try{{const result=await fill(p=>post(e.source,{{type:'offline-progress',...p,automatic}}));post(e.source,{{type:result.completed===result.total?'offline-done':'offline-error',...result,automatic}})}}catch{{post(e.source,{{type:'offline-error',...progress,automatic}})}}}})())
}});
"""
(root/'sw.js').write_text(sw)
