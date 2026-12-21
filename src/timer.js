/** Pure deadline state. Only the running page can signal; no reliance on counting ticks. */
export const emptyTimer=()=>({duration:300000,remaining:300000,deadline:null,label:'',status:'idle'});
export const remainingMs=(s,now=Date.now())=>s.status==='running'?Math.max(0,s.deadline-now):Math.max(0,s.remaining||0);
export const startTimer=(s,duration,label,now=Date.now())=>{const ms=Math.max(1000,Math.min(86400000,Number(duration)||1000));return {duration:ms,remaining:ms,deadline:now+ms,label:String(label||''),status:'running'}};
export const pauseTimer=(s,now=Date.now())=>({...s,remaining:remainingMs(s,now),deadline:null,status:remainingMs(s,now)>0?'paused':'done'});
export const resumeTimer=(s,now=Date.now())=>s.status==='paused'&&s.remaining>0?{...s,status:'running',deadline:now+s.remaining}:s;
export const settleTimer=(s,now=Date.now())=>s.status==='running'&&remainingMs(s,now)===0?{...s,status:'done',remaining:0,deadline:null}:s;
export const resetTimer=s=>({...s,status:'idle',deadline:null,remaining:s.duration||300000});
export const clockText=ms=>{const seconds=Math.ceil(Math.max(0,ms)/1000),h=Math.floor(seconds/3600),m=Math.floor(seconds%3600/60),s=seconds%60;return (h?String(h)+':':'')+String(m).padStart(2,'0')+':'+String(s).padStart(2,'0')};
