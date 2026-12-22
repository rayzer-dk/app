(function(){try{self[`workbox:core:7.2.0`]&&_()}catch{}var e=(e,...t)=>{let n=e;return t.length>0&&(n+=` :: ${JSON.stringify(t)}`),n},t=class extends Error{constructor(t,n){let r=e(t,n);super(r),this.name=t,this.details=n}};try{self[`workbox:routing:7.2.0`]&&_()}catch{}var n=e=>e&&typeof e==`object`?e:{handle:e},r=class{constructor(e,t,r=`GET`){this.handler=n(t),this.match=e,this.method=r}setCatchHandler(e){this.catchHandler=n(e)}},i=class extends r{constructor(e,t,n){super(({url:t})=>{let n=e.exec(t.href);if(n&&(t.origin===location.origin||n.index===0))return n.slice(1)},t,n)}},a=class{constructor(){this._routes=new Map,this._defaultHandlerMap=new Map}get routes(){return this._routes}addFetchListener(){self.addEventListener(`fetch`,(e=>{let{request:t}=e,n=this.handleRequest({request:t,event:e});n&&e.respondWith(n)}))}addCacheListener(){self.addEventListener(`message`,(e=>{if(e.data&&e.data.type===`CACHE_URLS`){let{payload:t}=e.data,n=Promise.all(t.urlsToCache.map(t=>{typeof t==`string`&&(t=[t]);let n=new Request(...t);return this.handleRequest({request:n,event:e})}));e.waitUntil(n),e.ports&&e.ports[0]&&n.then(()=>e.ports[0].postMessage(!0))}}))}handleRequest({request:e,event:t}){let n=new URL(e.url,location.href);if(!n.protocol.startsWith(`http`))return;let r=n.origin===location.origin,{params:i,route:a}=this.findMatchingRoute({event:t,request:e,sameOrigin:r,url:n}),o=a&&a.handler,s=e.method;if(!o&&this._defaultHandlerMap.has(s)&&(o=this._defaultHandlerMap.get(s)),!o)return;let c;try{c=o.handle({url:n,request:e,event:t,params:i})}catch(e){c=Promise.reject(e)}let l=a&&a.catchHandler;return c instanceof Promise&&(this._catchHandler||l)&&(c=c.catch(async r=>{if(l)try{return await l.handle({url:n,request:e,event:t,params:i})}catch(e){e instanceof Error&&(r=e)}if(this._catchHandler)return this._catchHandler.handle({url:n,request:e,event:t});throw r})),c}findMatchingRoute({url:e,sameOrigin:t,request:n,event:r}){let i=this._routes.get(n.method)||[];for(let a of i){let i,o=a.match({url:e,sameOrigin:t,request:n,event:r});if(o)return i=o,(Array.isArray(i)&&i.length===0||o.constructor===Object&&Object.keys(o).length===0||typeof o==`boolean`)&&(i=void 0),{route:a,params:i}}return{}}setDefaultHandler(e,t=`GET`){this._defaultHandlerMap.set(t,n(e))}setCatchHandler(e){this._catchHandler=n(e)}registerRoute(e){this._routes.has(e.method)||this._routes.set(e.method,[]),this._routes.get(e.method).push(e)}unregisterRoute(e){if(!this._routes.has(e.method))throw new t(`unregister-route-but-not-found-with-method`,{method:e.method});let n=this._routes.get(e.method).indexOf(e);if(n>-1)this._routes.get(e.method).splice(n,1);else throw new t(`unregister-route-route-not-registered`)}},o,s=()=>(o||(o=new a,o.addFetchListener(),o.addCacheListener()),o);function c(e,n,a){let o;if(typeof e==`string`){let t=new URL(e,location.href);o=new r(({url:e})=>e.href===t.href,n,a)}else if(e instanceof RegExp)o=new i(e,n,a);else if(typeof e==`function`)o=new r(e,n,a);else if(e instanceof r)o=e;else throw new t(`unsupported-route-type`,{moduleName:`workbox-routing`,funcName:`registerRoute`,paramName:`capture`});return s().registerRoute(o),o}var l=self.registration.scope,u=`lukomorye-shell:`+l+`:`,d=`2.1.7`,f=u+`2.1.7-9d05c8c297628e94`,p=new Map(Object.entries({"offline-shell.txt":`sha256-sNX7DphIDEMmscgA2LHzN1s7C1LVbKhgtgGs5uLjixE=`,"books/fixture.json":`sha256-hAMJIbFrp7M515S4mMLMkXqwUcDCXanlT151oTzRS+Y=`,"covers/test.svg":`sha256-h6MXLE0LiEVjxb1Fav00p5Ov6BFjm1FVr+E8lynrdzM=`,"assets/fixture.js":`sha256-qxdutAsLKRxYfmZolW4KmtbrSrntvZ0lOlGwhk85ehE=`}).map(([e,t])=>[new URL(e,l).href,t])),m=new URL(`./`,l).href,h=new URL(`index.html`,l).href,g=new URL(`offline-shell.txt`,l).href;let repair=null;
async function valid(candidate,integrity){
 if(!candidate?.ok||candidate.redirected)return false;
 const digest=new Uint8Array(await crypto.subtle.digest('SHA-256',await candidate.clone().arrayBuffer()));
 return 'sha256-'+btoa(String.fromCharCode(...digest))===integrity;
}
async function saveAsset(cache,url,integrity,previous=[]){
 if(await valid(await cache.match(url),integrity))return;
 for(const old of previous){
  const candidate=await old.match(url);
  if(await valid(candidate,integrity)){await cache.put(url,candidate);return;}
 }
 const response=await fetch(url,{cache:'reload',redirect:'error',integrity});
 if(!(await valid(response,integrity)))throw Error('Не удалось проверить файл '+new URL(url).pathname);
 await cache.put(url,response);
}
async function ensure(){
 if(repair)return repair;
 repair=(async()=>{
  const cache=await caches.open(f),previous=await Promise.all((await caches.keys()).filter(k=>k.startsWith(u)&&k!==f).reverse().map(k=>caches.open(k)));
  const files=Array.from(p);
  for(let i=0;i<files.length;i+=8){
   const result=await Promise.allSettled(files.slice(i,i+8).map(([url,integrity])=>saveAsset(cache,url,integrity,previous)));
   const failed=result.find(r=>r.status==='rejected');if(failed)throw failed.reason;
  }
  const shell=await cache.match(g);if(!shell)throw Error('Нет проверенной страницы приложения');
  await cache.put(m,new Response(await shell.text(),{headers:{'Content-Type':'text/html; charset=utf-8'}}));
 })().finally(()=>{repair=null});
 return repair;
}
async function offlineStatus(){
 const cache=await caches.open(f),present=new Set((await cache.keys()).map(x=>x.url));
 const done=Array.from(p.keys()).filter(x=>present.has(x)).length;
 return {ready:done===p.size&&present.has(m),done,total:p.size,version:d};
}
self.addEventListener('install',e=>e.waitUntil(ensure().then(()=>self.skipWaiting())));
self.addEventListener('activate',e=>e.waitUntil((async()=>{
 const older=(await caches.keys()).filter(k=>k.startsWith(u)&&k!==f);
 await Promise.all(older.slice(0,-1).map(k=>caches.delete(k)));
 await self.clients.claim();
})()));
self.addEventListener('message',e=>{
 if(e.data?.type==='ACTIVATE_UPDATE')e.waitUntil(self.skipWaiting());
 if(e.data?.type==='LUKO_VERSION')e.ports[0]?.postMessage({type:'LUKO_VERSION',version:d});
 if(['OFFLINE_STATUS','PREPARE_OFFLINE'].includes(e.data?.type))e.waitUntil((async()=>{
  try{if(e.data.type==='PREPARE_OFFLINE')await ensure();e.ports[0]?.postMessage(await offlineStatus());}
  catch(err){e.ports[0]?.postMessage({...await offlineStatus(),ready:false,error:err?.message||'Ошибка сохранения'});}
 })());
});
function v(request){let t=new URL(request.url);t.search='';return request.mode==='navigate'&&(t.href===m||t.href===h)?m:p.has(t.href)?t.href:null;}
c(({request:e})=>!!v(e),async({request:e})=>{
 const url=v(e), cache=await caches.open(f);
 const stored=await cache.match(url);if(stored)return stored;
 try{
  if(url===m){await saveAsset(cache,g,p.get(g));const shell=await cache.match(g);await cache.put(m,new Response(await shell.text(),{headers:{'Content-Type':'text/html; charset=utf-8'}}));}
  else await saveAsset(cache,url,p.get(url));
  return await cache.match(url)||Response.error();
 }catch{return Response.error();}
},'GET');
c(({url})=>url.origin===location.origin&&url.pathname.startsWith(new URL('assets/',l).pathname),async({request})=>{
 for(const key of (await caches.keys()).filter(k=>k.startsWith(u)&&k!==f).reverse()){
  const cached=await (await caches.open(key)).match(request);if(cached)return cached;
 }return fetch(request);
},'GET');
})();
