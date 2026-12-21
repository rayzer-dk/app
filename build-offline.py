from pathlib import Path
import json,hashlib
root=Path('dist')
(root/'version.json').write_text(json.dumps({'version':json.loads(Path('package.json').read_text())['version']}))
files=sorted(str(p.relative_to(root)) for p in root.rglob('*') if p.is_file() and p.name!='sw.js')
digest=hashlib.sha256(b''.join((root/f).read_bytes() for f in files)).hexdigest()[:12]
shell=[f for f in files if not f.startswith('photos/')]
sw=rf"""const CACHE='savora-{digest}',SHELL={json.dumps(shell)},ALL={json.dumps(files)};
const assetPath=f=>new URL(f,self.registration.scope).href;
let filling=null;
function fill(){{if(filling)return filling;filling=(async()=>{{const c=await caches.open(CACHE);const missing=[];for(const f of ALL)if(!await c.match(assetPath(f)))missing.push(f);let errors=0;for(let i=0;i<missing.length;i+=8){{const group=missing.slice(i,i+8);await Promise.all(group.map(async f=>{{try{{const r=await fetch(assetPath(f),{{cache:'no-store'}});if(!r.ok||r.redirected)throw Error('Asset not available');await c.put(assetPath(f),r)}}catch{{errors++}}}}))}}return errors===0}})().finally(()=>filling=null);return filling}}
self.addEventListener('install',e=>e.waitUntil((async()=>{{
 const c=await caches.open(CACHE);
 // Only a valid core activates, regardless of unavailable photos. Download each asset group before cache commit.
 for(let i=0;i<SHELL.length;i+=8){{const group=SHELL.slice(i,i+8);const results=await Promise.all(group.map(async f=>{{const r=await fetch(assetPath(f),{{cache:'no-store'}});if(!r.ok||r.redirected)throw Error('Core asset unavailable');if(f==='index.html'&&!(await r.clone().text()).includes('id="app"'))throw Error('Not the app');if(f.endsWith('.json'))await r.clone().json();return [f,r]}}));for(const [f,r] of results)await c.put(assetPath(f),r)}}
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
 const r=await fetch(e.request);if(r.ok&&!r.redirected&&r.type==='basic')await c.put(e.request,r.clone());return r
}})())}});
self.addEventListener('message',e=>{{if(e.data?.type!=='download')return;e.waitUntil((async()=>{{try{{const done=await fill();e.source?.postMessage({{type:done?'offline-done':'offline-error',automatic:!!e.data.automatic}})}}catch{{e.source?.postMessage({{type:'offline-error',automatic:!!e.data.automatic}})}}}})())}});
"""
(root/'sw.js').write_text(sw)
