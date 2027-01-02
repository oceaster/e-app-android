'use strict';
// WHICH EDITION THIS IS (src/apk, src/play). Neither sells anything: the APK's plan and card buttons open
// the website's account page, and Google Play's edition has no such buttons (Owen, 2026-12-29).
const edition=document.documentElement.dataset.edition=/ EasterStore\/play\b/.test(navigator.userAgent)?'play':'apk';
document.addEventListener('DOMContentLoaded',()=>{
 if(edition!=='play')return;
 document.querySelector('#servers-empty .client-copy').textContent='Ask an owner or admin of an e-server to invite you. Invitations appear here.';
 const note=document.createElement('p');note.className='client-hint';note.id='plans-elsewhere';
 note.textContent='Plans and payments are not managed in this app.';
 document.querySelector('#server-rack').after(note);
});
// The shared account client needs AbortSignal.any, which a WebView older than 116 does not have:
// without it no request is ever sent and nobody can sign in.
if(!AbortSignal.any)AbortSignal.any=signals=>{
 const joined=new AbortController(),stop=signal=>{if(!joined.signal.aborted)joined.abort(signal.reason);};
 for(const signal of signals){if(signal.aborted){stop(signal);break;}signal.addEventListener('abort',()=>stop(signal),{once:true,signal:joined.signal});}
 return joined.signal;
};
// The host answers this page alone: a frame in it can neither read this nor use the interface without it.
const hostKey=document.querySelector('meta[name=host-key]')?.content||'';
const pending=new Map();let serial=0;
window.__nativeReply=(id,result)=>{const p=pending.get(id);if(!p)return;pending.delete(id);clearTimeout(p.timer);result.error?p.reject(Error(result.error)):p.resolve(result.value);};
window.nativeCall=(op,payload={},wait=35000)=>new Promise((resolve,reject)=>{const id=String(++serial);const timer=setTimeout(()=>{pending.delete(id);reject(Error('The request timed out. Try again.'));},op==='microsoft'?300000:wait);pending.set(id,{resolve,reject,timer});AndroidHost.call(hostKey,id,op,JSON.stringify(payload));});
window.fetch=async(url,options={})=>{if(options.signal?.aborted)throw new DOMException('Cancelled','AbortError');const r=await nativeCall('fetch',{url:String(url),method:options.method||'GET',body:options.body||''});if(options.signal?.aborted)throw new DOMException('Cancelled','AbortError');return new Response(r.body||null,{status:r.status});};
const listeners=new Set();let controller;
// Until the saved session answers, this is a wait and not a sign-in form. A listener that arrives
// late is told the latest state, so a slow connection never looks like being signed out.
let last={version:'',phase:'auth',account:null,accountReady:false,accountBusy:true};
let started,done=false;const loaded=import('./android-controller.mjs').then(m=>{controller=m;started=m.init(s=>{last=s;listeners.forEach(fn=>fn(s));});started.catch(()=>{}).then(()=>{done=true;});});
const anytime=new Set(['state','cancelAccount']);
const invoke=(name,...args)=>loaded.then(()=>done||anytime.has(name)?controller.call(name,...args):started.then(()=>controller.call(name,...args)));
// The app's own Media and Messages (android-library.mjs, Library.java).
let shelf=null;
// An e-server's island steers this app's player, and hands over what it played when it is left (MainActivity, THE PLAYER).
let steer=null;const unsteered=[];
window.__playerCommand=(control,at)=>{if(control==='open'||control==='share')void window.eServerSetup.view('media');if(steer)steer(control,at);else unsteered.push([control,at]);};
window.__serverOpen=origin=>{void controller?.visiting(origin);};
window.__back=()=>{if(shelf&&['media','messages'].includes(last.view))shelf.back();else void window.eServerSetup.view('servers');};
window.eServerSetup={theme:'system',libraryPage:'https://library.easter.local/library/index.html',
 onLibrary(frame){shelf=frame;},libraryPlaying(on){void nativeCall('libraryPlaying',{on});},library:(name,...args)=>invoke('library',name,...args),libraryMusic(music){void nativeCall('playerMusic',{music}).catch(()=>{});},onLibraryCommand(run){steer=run;for(const [control,at] of unsteered.splice(0))run(control,at);},onState(fn){listeners.add(fn);fn(last);return()=>listeners.delete(fn);}};
for(const name of ['state','connect','wakeOpenPage','backToServers','view','refresh','removeServer','instances','instanceRead','instanceZone','openBill','setAutoJoin','plans','checkUsername','accountRequest','undoDeleteInstance','deleteInstance','leaveInstance','invitation','retry','download','applyUpdate','login','provider','providers','finish','cancelAccount','signOut','themeRefresh'])window.eServerSetup[name]=(...args)=>invoke(name,...args);
