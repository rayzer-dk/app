(function (env) {
  'use strict';

  function compareVersions(first, second) {
    const pattern = /^\d{1,6}\.\d{1,6}\.\d{1,6}$/;
    if (!pattern.test(first) || !pattern.test(second)) return null;
    const numbers = second.split('.').map(Number);
    return first.split('.').map((part, index) => Number(part) - numbers[index]).find(Boolean) || 0;
  }

  function create({version, onStatus, onOffline, beforeReload}) {
    const service = env.navigator.serviceWorker;
    let registration, startup, checking, checkingByUser=false, updateTimeout, applyTimeout, lastCheck = 0;
    let hadController = Boolean(service?.controller), autoOffline=false, downloadTimeout;
    let status = {phase: 'idle', remote: null};

    function report(phase, remote = status.remote) {
      status = {phase, remote};
      onStatus(status);
    }

    function checkOffline() {
      if(service?.controller)service.controller.postMessage({type:'OFFLINE_STATUS'});else onOffline({type:'OFFLINE_STATUS',ready:false,error:true});
    }

    function downloadOfflineAudio() {
      if(service?.controller){service.controller.postMessage({type:'DOWNLOAD_OFFLINE_AUDIO'});clearTimeout(downloadTimeout);downloadTimeout=setTimeout(()=>onOffline({type:'OFFLINE_STATUS',ready:false,error:true}),60000);}else {onOffline({type:'OFFLINE_STATUS',ready:false,error:true});if(service&&env.navigator.onLine)service.register('./sw.js',{updateViaCache:'none'}).catch(()=>{});}
    }

    function setUpdateTimeout() {
      clearTimeout(updateTimeout);
      updateTimeout = setTimeout(() => {
        if (status.phase === 'loading') report('slow');
      }, 16000);
    }

    function syncInstaller(worker) {
      if (!worker) return;
      if (hadController && !registration.waiting && status.phase !== 'applying') {
        report('loading');
        setUpdateTimeout();
      }
      worker.addEventListener('statechange', () => {
        if (worker.state === 'installed') {
          setTimeout(()=>{
            if(!registration.waiting||status.phase==='applying')return;
            clearTimeout(updateTimeout);
            report('ready');
          },0);
        }
        if (worker.state === 'redundant' && !hadController) onOffline({type:'OFFLINE_STATUS',ready:false});
        if (worker.state === 'redundant' && !registration.waiting && ['loading','slow','checking'].includes(status.phase)) {
          clearTimeout(updateTimeout);
          if (!registration.installing || registration.installing === worker) report('retry');
        }
      });
    }

    async function readRelease() {
      const url = new URL('./release.json', env.location.href);
      url.searchParams.set('_check', String(Date.now()));
      const controller = new AbortController();
      const timer = setTimeout(() => controller.abort(), 9000);
      try {
        const response = await env.fetch(url.href, {cache:'no-store', signal:controller.signal});
        if (!response.ok || response.redirected) throw Error('Release unavailable');
        const {version: remote} = await response.json();
        if (compareVersions(remote, version) === null) throw Error('Invalid release version');
        return remote;
      } finally {
        clearTimeout(timer);
      }
    }

    async function check(manual = false) {
      if (checking) {
        if(manual) {
          checkingByUser=true;
          if(status.phase==='idle')report('checking');
        }
        return checking;
      }
      if (!manual && Date.now() - lastCheck < 30000) return;
      lastCheck = Date.now();
      checkingByUser=manual;
      if (manual) report('checking');
      checking = (async () => {
        if (!startup) {
          if (checkingByUser) report('unsupported');
          return;
        }
        // Fetch release information independently, so a failed install is not shown as "current".
        const [release, updated] = await Promise.allSettled([
          readRelease(),
          startup.then(async reg => {
            if (!reg) throw Error('Registration unavailable');
            let timer;
            try {
              await Promise.race([reg.update(),new Promise((_,reject)=>{
                timer=setTimeout(()=>reject(Error('Update check timed out')),15000);
              })]);
            } finally {clearTimeout(timer);}
          })
        ]);
        if (status.phase === 'activated' || status.phase === 'applying') return;
        const remote = release.status === 'fulfilled' ? release.value : status.remote;
        if (registration?.waiting) return report('ready', remote);
        if (registration?.installing) {
          if (hadController || compareVersions(remote, version)>0) {
            report('loading', remote);
            setUpdateTimeout();
          }
          return;
        }
        if (release.status==='fulfilled' && compareVersions(remote, version)>0) return report('retry', remote);
        if (release.status==='fulfilled') {
          if (checkingByUser) report(updated.status==='fulfilled'&&registration?.active?'current':'inactive', remote);
          else if (['retry','offline','checking','loading','slow'].includes(status.phase)) report('idle', remote);
          return;
        }
        if (checkingByUser || updated.status==='rejected' && status.phase==='checking') report('offline', remote);
      })().finally(() => {checking = null;});
      return checking;
    }

    async function reload() {
      try { await beforeReload(); }
      finally { env.location.reload(); }
    }

    function apply() {
      if (status.phase==='activated') {
        report('applying');
        return reload();
      }
      if (!registration?.waiting) return check(true);
      report('applying');
      registration.waiting.postMessage({type:'SKIP_WAITING'});
      clearTimeout(applyTimeout);
      applyTimeout = setTimeout(() => report(registration.waiting?'ready':'retry'), 12000);
    }

    function start() {
      if (!service || !env.isSecureContext || startup) return;
      service.addEventListener('controllerchange', () => {
        clearTimeout(applyTimeout);
        clearTimeout(updateTimeout);
        const replacing = hadController;
        hadController = Boolean(service.controller);
        if (status.phase==='applying' && hadController) {
          reload();
          return;
        }
        if (replacing && hadController) report('activated');
        autoOffline=false;checkOffline();
      });
      service.addEventListener('message', event => {
        if (event.source && event.source !== service.controller) return;
        if (['OFFLINE_STATUS','OFFLINE_PROGRESS'].includes(event.data?.type)){clearTimeout(downloadTimeout);onOffline(event.data);if(event.data.downloading||event.data.type==='OFFLINE_PROGRESS')downloadTimeout=setTimeout(()=>onOffline({type:'OFFLINE_STATUS',ready:false,error:true}),60000);if(!autoOffline&&event.data.type==='OFFLINE_STATUS'&&event.data.split&&!event.data.ready&&!event.data.downloading&&env.navigator.onLine){autoOffline=true;downloadOfflineAudio();}}
      });
      startup = service.register('./sw.js',{updateViaCache:'none'}).then(reg => {
        registration = reg;
        if (reg.waiting) report('ready');
        syncInstaller(reg.installing);
        reg.addEventListener('updatefound',()=>syncInstaller(reg.installing));
        checkOffline();
        return reg;
      }).catch(() => {
        onOffline({type:'OFFLINE_STATUS',ready:false});
        return null;
      });
      check();
      env.document.addEventListener('visibilitychange',()=>{
        if(!env.document.hidden){check();checkOffline();}
      });
      env.addEventListener('online',()=>{
        lastCheck=0;autoOffline=false;
        check();
        checkOffline();
      });
    }

    return {start, check, apply, checkOffline, downloadOfflineAudio, status:()=>status};
  }

  env.AzbukaUpdates = Object.freeze({create,compareVersions});
})(window);
