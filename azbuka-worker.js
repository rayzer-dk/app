importScripts('./vendor/workbox-7.4.0.js');
const {cacheNames,clientsClaim,setCacheNameDetails,PrecacheController,PrecacheRoute,registerRoute,createPartialResponse}=OfflineWorkbox;
const scope=self.registration.scope;
const prefix='azbuka-adventure:'+scope+':';
setCacheNameDetails({prefix,precache:'workbox',suffix:'assets'});
const manifest=[];
const address=path=>new URL(path,scope).href;
const audioIndex=address('audio/files.json');
const packUrl=index=>address('audio/pack-'+index+'.bin');
const marker=address('.offline-layout-v2');
const isPack=entry=>/^audio\/pack-\d+\.bin$/.test(entry.url);
const isVoiceImport=entry=>entry.url==='assets/azbuka-piper-denis.json';
const immutableBlob=entry=>{
  const url=address(entry.url),key=new URL(url);
  key.searchParams.set('__WB_REVISION__',entry.revision);
  return {...entry,url,key:key.href};
};
const optional=new Map(manifest.filter(entry=>isPack(entry)||isVoiceImport(entry)).map(entry=>{
  const item=immutableBlob(entry);
  return [item.url,item];
}));
const packs=[...optional.values()].filter(entry=>entry.url!==address('assets/azbuka-piper-denis.json'));
const core=manifest.filter(entry=>!optional.has(address(entry.url)));
const precache=new PrecacheController({plugins:[{
  cacheWillUpdate:({response})=>response.ok&&!response.redirected?response:null
}]});
precache.addToCacheList(core);
const openCache=()=>caches.open(cacheNames.precache);
const loading=new Map();
let locations,download;

// One migration lets old builds restart into the new updater without waiting for the voice packs.
self.addEventListener('install',event=>event.waitUntil((async()=>{
  await precache.install(event);
  const cache=await openCache();
  if (self.registration.active&&!await cache.match(marker)) await self.skipWaiting();
})()));

self.addEventListener('activate',event=>event.waitUntil((async()=>{
  const cache=await openCache();
  const valid=new Set([...precache.getURLsToCacheKeys().values(), ...[...optional.values()].map(item=>item.key), marker]);
  const stale=(await cache.keys()).filter(request=>!valid.has(request.url)&&!new URL(request.url).pathname.includes('/audio/pack-'));
  await Promise.all(stale.map(request=>cache.delete(request)));
  await cache.put(marker,new Response('2'));
  const old=(await caches.keys()).filter(name=>name.startsWith(prefix)&&/^\d+\.\d+\.\d+$/.test(name.slice(prefix.length)));
  await Promise.all(old.map(name=>caches.delete(name)));
})()));
clientsClaim();

registerRoute(new PrecacheRoute(precache,{directoryIndex:null,cleanURLs:false}));
const entryPaths = new Set([new URL(scope).pathname,new URL('index.html',scope).pathname]);
registerRoute(({request,url})=>request.mode==='navigate'&&entryPaths.has(url.pathname)&&url.href.startsWith(scope),
  async ({request})=>{
    const shell=await precache.matchPrecache(address('app-shell.txt'));
    if(!shell)return fetch(request);
    const headers=new Headers(shell.headers);
    headers.set('Content-Type','text/html; charset=utf-8');
    for (const header of ['Content-Disposition','Content-Encoding','Content-Length']) headers.delete(header);
    return new Response(shell.body,{headers});
  });

async function loadOptional(item) {
  const cache=await openCache();
  const cached=await cache.match(item.key);
  if(cached)return cached;
  let task=loading.get(item.url);
  if(!task){
    task=(async()=>{
      const controller=new AbortController();
      const timer=setTimeout(()=>controller.abort(),30000);
      try{
        const response=await fetch(item.url,{cache:'no-store',integrity:item.integrity,signal:controller.signal});
        if(!response.ok||response.redirected)throw Error('Optional resource unavailable');
        try{await cache.put(item.key,response.clone());}catch{/* Audio remains playable even if storage is full. */}
        return response;
      }finally{clearTimeout(timer);}
    })().finally(()=>loading.delete(item.url));
    loading.set(item.url,task);
  }
  return (await task).clone();
}

registerRoute(({url})=>optional.has(url.href),({url})=>loadOptional(optional.get(url.href)));

function locate({files,packs}) {
  const result=new Map();
  let fileIndex=0;
  packs.forEach((sizes,index)=>{
    let offset=0;
    sizes.forEach(bytes=>{
      if (!Number.isSafeInteger(bytes)||bytes<=0) throw Error('Invalid audio pack size');
      const file=files[fileIndex++];
      if (!/^[a-f0-9]{16}\.mp3$/.test(file)||result.has(file)) throw Error('Invalid audio pack entry');
      result.set(file,{index,start:offset,end:offset+bytes});
      offset+=bytes;
    });
  });
  if (fileIndex!==files.length) throw Error('Incomplete audio pack');
  return result;
}

async function matchAudio(file) {
  if (!locations) {
    const index=await precache.matchPrecache(audioIndex);
    if (index) locations=locate(await index.json());
  }
  const entry=locations?.get(file);
  if (!entry) return null;
  const item=optional.get(packUrl(entry.index));
  if(!item)return null;
  const pack=await loadOptional(item);
  const bytes=(await pack.blob()).slice(entry.start,entry.end);
  if (bytes.size!==entry.end-entry.start) return null;
  return new Response(bytes,{headers:{'Content-Type':'audio/mpeg','Content-Length':String(bytes.size)}});
}

registerRoute(({url})=>url.href.startsWith(scope)&&/^audio\/[a-f0-9]{16}\.mp3$/.test(url.pathname.slice(new URL(scope).pathname.length)),
  async ({request,url})=>{
    const response=await matchAudio(url.pathname.split('/').at(-1)).catch(()=>null);
    if (!response) return fetch(request);
    return request.headers.has('Range')?createPartialResponse(request,response):response;
  });

async function missingPacks(){
  const cache=await openCache();
  const available=new Set((await cache.keys()).map(request=>request.url));
  return packs.filter(item=>!available.has(item.key));
}
async function reportOffline(source,error=false){
  const remaining=await missingPacks();
  const available=new Set((await (await openCache()).keys()).map(request=>request.url));
  const coreMissing=[...precache.getURLsToCacheKeys().values()].filter(key=>!available.has(key)).length;
  source?.postMessage({type:'OFFLINE_STATUS',ready:remaining.length===0&&coreMissing===0,missing:remaining.length,
    total:packs.length,downloading:Boolean(download),error:coreMissing>0||error&&remaining.length>0,split:true,coreMissing});
}
async function downloadPacks(source,event){
  if(download)return reportOffline(source);
  download=(async()=>{
    try{await precache.install(event);}catch{}
    const items=await missingPacks();
    let completed=packs.length-items.length;
    const run=async()=>{
      while(items.length){
        const item=items.shift();
        try{
          await loadOptional(item);
          if(!(await (await openCache()).match(item.key)))continue;
          completed++;
          source?.postMessage({type:'OFFLINE_PROGRESS',completed,total:packs.length});
        }catch{/* Keep downloaded packs and retry missing ones on request. */}
      }
    };
    await Promise.all(Array.from({length:3},run));
  })();
  try{
    await reportOffline(source);
    await download;
  }finally{
    download=null;
    await reportOffline(source,true);
  }
}
self.addEventListener('message',event=>{
  if(event.data?.type==='SKIP_WAITING')event.waitUntil(self.skipWaiting());
  if(event.data?.type==='OFFLINE_STATUS')event.waitUntil(reportOffline(event.source));
  if(event.data?.type==='DOWNLOAD_OFFLINE_AUDIO')event.waitUntil(downloadPacks(event.source,event));
});
