importScripts('./vendor/workbox-7.3.0.js');
const {clientsClaim,setCacheNameDetails,PrecacheController,PrecacheRoute,registerRoute}=OfflineWorkbox;
const scope=self.registration.scope;
const prefix='dansklaeser:'+scope+':';
const release='2.1.8';
const homePath=new URL(scope).pathname;
function legacyCaches(keys){
 const version=key=>key.slice(prefix.length).split('.').map(Number);
 return keys.filter(key=>key.startsWith(prefix)&&/^\d+\.\d+\.\d+$/.test(key.slice(prefix.length))).sort((a,b)=>{
  const x=version(a),y=version(b);return x[0]-y[0]||x[1]-y[1]||x[2]-y[2];
 });
}
setCacheNameDetails({prefix,precache:'workbox',suffix:'assets-'+release});
const precache=new PrecacheController({plugins:[{
 async cacheWillUpdate({response,request}){
  if(!response.ok||response.redirected)return null;
  if(new URL(request.url).pathname!==homePath)return response;
  if(!/^text\/html\b/i.test(response.headers.get('content-type')||''))return null;
  const marker='<meta name="dansklaeser-version" content="'+release+'"';
  return (await response.clone().text()).includes(marker)?response:null;
 }
}]});
const entries=[{"url":"offline-shell.txt","revision":"b0d5fb0e98480c4326b1c800","integrity":"sha256-sNX7DphIDEMmscgA2LHzN1s7C1LVbKhgtgGs5uLjixE="},{"url":"books/fixture.json","revision":"84030921b16ba7b339d794b8","integrity":"sha256-hAMJIbFrp7M515S4mMLMkXqwUcDCXanlT151oTzRS+Y="},{"url":"covers/test.svg","revision":"87a3172c4d0b884563c5bd45","integrity":"sha256-h6MXLE0LiEVjxb1Fav00p5Ov6BFjm1FVr+E8lynrdzM="},{"url":"assets/fixture.js","revision":"ab176eb40b0b291c587e6668","integrity":"sha256-qxdutAsLKRxYfmZolW4KmtbrSrntvZ0lOlGwhk85ehE="}];
precache.precache(entries);
registerRoute(({request,url,sameOrigin})=>sameOrigin&&request.mode==='navigate'&&
 (url.pathname===homePath||url.pathname===homePath+'index.html'),
 async ({request})=>(async()=>{const shell=await precache.matchPrecache(new URL('offline-shell.txt',scope).href);return shell?new Response(await shell.text(),{headers:{'Content-Type':'text/html; charset=utf-8'}}):fetch(request);})());
registerRoute(new PrecacheRoute(precache,{directoryIndex:null,cleanURLs:false}));
registerRoute(({url,sameOrigin})=>sameOrigin&&url.pathname.startsWith(homePath)&&/\/(?:app(?:-[\d.]+)?\.(?:js|css)|catalog(?:-[\d.]+)?\.js)$/.test(url.pathname),
 async ({request})=>{
  const prior=(await caches.keys()).filter(key=>key.startsWith(prefix)&&key!==precache.strategy.cacheName);
  for(const key of prior.reverse()){const stored=await (await caches.open(key)).match(request);if(stored)return stored;}
  return fetch(request);
 });
let repair=null;
async function getOfflineStatus(){
 const matches=await Promise.all(entries.map(entry=>precache.matchPrecache(new URL(entry.url,scope).href)));
 return {ready:matches.every(Boolean),done:matches.filter(Boolean).length,total:entries.length,version:release};
}
async function repairOffline(){
 if(repair)return repair;
 repair=(async()=>{
  const store=await caches.open(precache.strategy.cacheName);
  const missing=entries.map(entry=>({entry,url:new URL(entry.url,scope).href}));
  for(let i=0;i<missing.length;i+=8)await Promise.allSettled(missing.slice(i,i+8).map(async({entry,url})=>{
   if(await precache.matchPrecache(url))return;
   const response=await fetch(url,{cache:'reload',redirect:'error',integrity:entry.integrity});
   if(!response.ok)throw Error('Offline asset unavailable');
   if(entry.url==='./'){
    const marker='<meta name="dansklaeser-version" content="'+release+'"';
    if(!/^text\/html\b/i.test(response.headers.get('content-type')||'')||!(await response.clone().text()).includes(marker))throw Error('Wrong release');
   }
   await store.put(precache.getCacheKeyForURL(url),response);
  }));
  if(!(await getOfflineStatus()).ready)throw Error('Не все файлы сохранены');
 })().finally(()=>{repair=null;});
 return repair;
}
self.addEventListener('message',event=>{
 if(['OFFLINE_STATUS','PREPARE_OFFLINE'].includes(event.data?.type)){
  event.waitUntil((async()=>{
   try{
    if(event.data.type==='PREPARE_OFFLINE')await repairOffline();
    event.ports[0]?.postMessage(await getOfflineStatus());
   }catch(error){event.ports[0]?.postMessage({...await getOfflineStatus(),ready:false,error:error.message});}
  })());
  return;
 }
 if(event.data?.type==='ACTIVATE_UPDATE')event.waitUntil(self.skipWaiting());
 if(event.data?.type==='GET_VERSION')event.ports[0]?.postMessage(release);
});
clientsClaim();
self.addEventListener('activate',event=>event.waitUntil((async()=>{
 const prior=(await caches.keys()).filter(key=>key.startsWith(prefix)&&key!==precache.strategy.cacheName);
 await Promise.all(prior.slice(0,-1).map(key=>caches.delete(key)));
})()));
