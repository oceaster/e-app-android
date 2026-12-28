'use strict';
// The shared account client needs AbortSignal.any, which a WebView older than 116 does not have:
// without it no request is ever sent and nobody can sign in.
if(!AbortSignal.any)AbortSignal.any=signals=>{
 const joined=new AbortController(),stop=signal=>{if(!joined.signal.aborted)joined.abort(signal.reason);};
 for(const signal of signals){if(signal.aborted){stop(signal);break;}signal.addEventListener('abort',()=>stop(signal),{once:true,signal:joined.signal});}
 return joined.signal;
};
const pending=new Map();let serial=0;
window.__nativeReply=(id,result)=>{const p=pending.get(id);if(!p)return;pending.delete(id);clearTimeout(p.timer);result.error?p.reject(Error(result.error)):p.resolve(result.value);};
window.nativeCall=(op,payload={})=>new Promise((resolve,reject)=>{const id=String(++serial);const timer=setTimeout(()=>{pending.delete(id);reject(Error('The request timed out. Try again.'));},op==='payment'?1860000:op==='microsoft'?300000:35000);pending.set(id,{resolve,reject,timer});AndroidHost.call(id,op,JSON.stringify(payload));});
window.fetch=async(url,options={})=>{if(options.signal?.aborted)throw new DOMException('Cancelled','AbortError');const r=await nativeCall('fetch',{url:String(url),method:options.method||'GET',body:options.body||''});if(options.signal?.aborted)throw new DOMException('Cancelled','AbortError');return new Response(r.body||null,{status:r.status});};
const listeners=new Set();let controller;
// Until the saved session answers, this is a wait and not a sign-in form. A listener that arrives
// late is told the latest state, so a slow connection never looks like being signed out.
let last={version:'',phase:'auth',account:null,accountReady:false,accountBusy:true};
let started,done=false;const loaded=import('./android-controller.mjs').then(m=>{controller=m;started=m.init(s=>{last=s;listeners.forEach(fn=>fn(s));});started.catch(()=>{}).then(()=>{done=true;});});
const anytime=new Set(['state','cancelAccount']);
const invoke=(name,...args)=>loaded.then(()=>done||anytime.has(name)?controller.call(name,...args):started.then(()=>controller.call(name,...args)));
window.eServerSetup={theme:'system',onState(fn){listeners.add(fn);fn(last);return()=>listeners.delete(fn);}};
for(const name of ['state','connect','wakeOpenPage','backToServers','view','refresh','removeServer','instances','setAutoJoin','plans','createInstance','changePlan','paymentMethod','checkUsername','accountRequest','undoDeleteInstance','deleteInstance','leaveInstance','invitation','retry','download','applyUpdate','login','provider','providers','finish','cancelAccount','signOut','themeRefresh'])window.eServerSetup[name]=(...args)=>invoke(name,...args);
