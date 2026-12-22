let installEvent=null;
export const installed=()=>window.matchMedia('(display-mode: standalone)').matches||navigator.standalone===true;
window.addEventListener('beforeinstallprompt',e=>{e.preventDefault();installEvent=e;window.dispatchEvent(new Event('savora-install-state'))});
window.addEventListener('appinstalled',()=>{installEvent=null;window.dispatchEvent(new Event('savora-install-state'))});
export const canInstall=()=>Boolean(installEvent);
export async function install(){if(installed())return 'installed';if(!installEvent)return 'manual';const p=installEvent;installEvent=null;window.dispatchEvent(new Event('savora-install-state'));await p.prompt();const choice=await p.userChoice;return choice.outcome==='accepted'?'accepted':'declined'}
export async function checkUpdate(current){if(!navigator.onLine)throw Error('Немає підключення до інтернету');const r=await fetch('./version.json?t='+Date.now(),{cache:'no-store'});if(!r.ok||!r.headers.get('content-type')?.includes('json'))throw Error('Сервер оновлень недоступний');const v=await r.json();if(!/^\d+\.\d+\.\d+$/.test(v.version))throw Error('Некоректна версія');const reg=await navigator.serviceWorker?.getRegistration();if(reg){await Promise.race([reg.update(),new Promise((_,reject)=>setTimeout(()=>reject(Error('Оновлення ще перевіряється. Спробуйте пізніше.')),15000))]);const worker=reg.installing||reg.waiting;if(v.version!==current&&worker&&worker.state!=='activated'){await new Promise((resolve,reject)=>{let timer;const done=()=>{clearTimeout(timer);worker.removeEventListener('statechange',check)};const check=()=>{if(worker.state==='activated'){done();resolve()}else if(worker.state==='redundant'){done();reject(Error('Не вдалося завантажити оновлення повністю'))}};worker.addEventListener('statechange',check);timer=setTimeout(()=>{done();reject(Error('Оновлення ще завантажується. Спробуйте пізніше.'))},30000);check()})}}return {version:v.version,available:v.version!==current}}
export async function shareData(data){if(navigator.share){try{await navigator.share(data);return 'shared'}catch(e){if(e.name==='AbortError')return 'cancelled'}}const text=[data.text,data.url].filter(Boolean).join('\n');try{await navigator.clipboard.writeText(text);return 'copied'}catch{return 'manual'}}
export function appendDictation(current,text,max=3000){const value=String(current??'');const phrase=String(text??'').trim();const sep=value&&!value.endsWith('\n')?'\n':'';const room=max-value.length-sep.length;if(!phrase||room<=0)return value;return value+sep+phrase.slice(0,room)}
let activeSpeech=null;
export function speakSearch(input,notify,lang,{append=false,button=null}={}){
 const R=window.SpeechRecognition||window.webkitSpeechRecognition;
 if(!R){notify('Голосове введення тут недоступне. Скористайтеся мікрофоном клавіатури або відкрийте Chrome.');return}
 if(activeSpeech){if(activeSpeech.input===input){try{activeSpeech.rec.stop()}catch{}return}
  try{activeSpeech.rec.abort()}catch{}activeSpeech=null}
 if(!localStorage.getItem('savora:voice-approved')){if(!confirm('Для розпізнавання мовлення браузер може використовувати інтернет і передавати аудіо своєму сервісу. Продовжити?'))return;localStorage.setItem('savora:voice-approved','1')}
 try{
  const rec=new R(),session={rec,input};activeSpeech=session;
  const updateButton=on=>{if(button?.isConnected){button.classList.toggle('listening',on);button.setAttribute('aria-pressed',String(on))}};
  const finish=()=>{updateButton(false);if(activeSpeech===session)activeSpeech=null;};
  rec.lang=lang||'ru-RU';rec.interimResults=false;rec.maxAlternatives=1;
  rec.onstart=()=>{if(activeSpeech!==session)return;updateButton(true);if(input.isConnected)notify('Слухаю…')};
  rec.onresult=e=>{if(activeSpeech!==session||!input.isConnected)return;const text=e.results?.[0]?.[0]?.transcript||'';if(!text.trim())return;
    input.value=append?appendDictation(input.value,text,input.maxLength>0?input.maxLength:3000):text;
    input.dispatchEvent(new Event('input',{bubbles:true}));if(append){input.focus({preventScroll:true});input.setSelectionRange(input.value.length,input.value.length);notify('Нотатку збережено')}else input.focus();
  };
  rec.onerror=e=>{if(activeSpeech===session&&input.isConnected&&e.error!=='aborted')notify(e.error==='not-allowed'?'Мікрофон недоступний: перевірте дозвіл браузера.':'Не вдалося розпізнати мовлення. Спробуйте ще раз.');finish()};
  rec.onend=finish;rec.start();
 }catch{activeSpeech=null;button?.classList.remove('listening');button?.setAttribute('aria-pressed','false');notify('Не вдалося ввімкнути мікрофон')}
}
