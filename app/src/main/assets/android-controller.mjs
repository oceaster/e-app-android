import {AccountClient,companySession,publicAccount,API_ORIGIN} from './vendor/account-ui/account-client.mjs';
import {CompanyAccount} from './company.mjs';
import {Connections} from './connections.mjs';
import {Instances,NO_LIST,beginList,answeredList,failedList,savedList} from './instances.mjs';
import {serverOrigin} from './android-security.mjs';
import {createLibrary} from './android-library.mjs';
const client=new AccountClient({client:'e-app-android/0.1.0'});
let notify=()=>{},account,connections,instances;
let pollDeadline=0,lastRefresh=0;
let state={version:'',update:'',phase:'setup',view:'servers',theme:'system',servers:{state:'idle',rows:[]},instances:NO_LIST,plans:{loaded:false,rows:[]}};
// AUTO JOIN: one server per account, kept on this phone. `joining` holds the wait line on screen.
let joining=false,starting=true;
const autoJoins=()=>{try{return JSON.parse(localStorage.getItem('auto-join'))||{};}catch{return {};}};
function setAutoJoin(value){
 account.require();const chosen=autoJoins();
 if(value)chosen[account.key()]=serverOrigin(value);else delete chosen[account.key()];
 localStorage.setItem('auto-join',JSON.stringify(chosen));publish();return {ok:true};
}
// Only a fresh launch that signed itself in gets here, and the server must still be on this
// account's lists. Anything else leaves the person on the list.
async function autoJoin(){
 const wanted=account.authorized()&&autoJoins()[account.key()];
 if(!wanted)return refresh();
 joining=true;
 try{
  const fresh=await nativeCall('freshLaunch');
  if(!fresh)joining=false;
  const id=account.key();await refresh();
  const host=origin=>{try{return new URL(origin).hostname;}catch{return '';}};
  const row=state.instances.rows.find(item=>item.role!=='pending'&&item.origin&&host(item.origin)===host(wanted));
  const up=row&&joining&&await wakeServer(row.origin)&&joining&&await nativeCall('probe',{origin:row.origin}).then(answer=>answer.ok,()=>false);
  if(up&&joining&&account.authorized()&&account.key()===id)await nativeCall('connect',{origin:row.origin});
 }catch{}finally{joining=false;publish();}
}
// The desktop's wakeServer (desktop/main.cjs): wake the server behind an origin, if it is one of
// ours and asleep. False: the person moved on.
let wakeTurn=0;
async function wakeServer(origin){
 const turn=++wakeTurn,id=account.key(),row=(state.instances.rows||[]).find(item=>item.origin===origin);
 if(!row)return true;
 try{
  return await instances.awake(row.id,{onWaking:()=>{state.waking=origin;publish();},
   current:()=>turn===wakeTurn&&account.authorized()&&account.key()===id});
 }finally{if(turn===wakeTurn){state.waking='';publish();}}
}
// EVERY E-SERVER'S MEDIA AND MESSAGES IN ONE PLACE: the account's own list first, then those added by address.
const library=createLibrary({who:()=>String(account?.key()??''),wake:origin=>wakeServer(origin),whole:()=>['ready','empty'].includes(state.instances.state)&&state.servers.state==='ready',rows:()=>{
 const found=new Map();if(!account?.authorized())return [];
 for(const row of state.instances.rows||[])if(row.origin&&row.role!=='pending')found.set(row.origin,{origin:row.origin,name:row.displayName,manages:row.rank==='owner'||row.rank==='admin'});
 for(const row of state.servers.rows||[])if(!found.has(row.origin))found.set(row.origin,{origin:row.origin,name:row.label});
 return [...found.values()];}});
export const visiting=origin=>library.visiting(origin).catch(()=>{});
// Every server's address on its Tailscale network, for MainActivity, which picks the road (Road.java).
let roads='';
function keepRoads(){
 const rows=JSON.stringify(Object.fromEntries((state.instances.rows||[]).filter(row=>row.origin&&row.tailnet).map(row=>[row.origin,row.tailnet])));
 if(rows===roads||!account.authorized()||!['ready','empty'].includes(state.instances.state))return;
 roads=rows;void nativeCall('roads',{rows:JSON.parse(rows)}).catch(()=>{roads='';});
}
const publish=()=>{keepRoads();Object.assign(state,account.view());state.autoJoin=account.authorized()?autoJoins()[account.key()]||'':'';if(joining||starting)state.accountBusy=true;void nativeCall('publicAccount',{account:state.account}).catch(()=>{});notify({...state});return {...state};};
const credential=()=>account.credential();
// HEALTH AND DIAGNOSTICS (e-cloud api/diagnostics.py): this app's crashes (MainActivity keeps the
// last one) and this page's uncaught errors, kept on the phone until the person is signed in and
// sent while their "Send error reports" setting is on. Each distinct problem once, with a count.
const REPORTS='diagnostics';
const scrub=(text,limit)=>String(text??'').replace(/[A-Z0-9._%+-]+@[A-Z0-9.-]+\.[A-Z]{2,}/gi,'<email>').replace(/\b(?:\d{1,3}\.){3}\d{1,3}\b/g,'<ip>').replace(/\b(?:Bearer|Basic)\s+[^\s,;]+/gi,'<credential>').replace(/\b[A-Za-z0-9_-]{32,}={0,2}/g,'<token>').slice(0,limit);
function heldReports(){try{const held=JSON.parse(localStorage.getItem(REPORTS));return Array.isArray(held)?held:[];}catch{return [];}}
function capture(kind,type,message,frames=[],extra={}){
 try{
  const report={surface:'e-app-android',kind,type:scrub(type,120)||'Error',message:scrub(message,500),frames:frames.slice(0,20).map(frame=>scrub(frame,240)),version:scrub(extra.version||state.version,40),os:scrub(extra.os||'Android',60),arch:scrub(extra.arch||'',20),context:{}};
  const held=heldReports(),key=[report.kind,report.type,...report.frames.slice(0,5),report.frames.length?'':report.message].join('|');
  const same=held.find(entry=>entry.key===key);
  if(same)same.count+=1;else if(held.length<50)held.push({key,report,count:1});
  localStorage.setItem(REPORTS,JSON.stringify(held));
 }catch{}
}
window.addEventListener('error',event=>{const error=event.error;if(!error&&!event.message)return;capture('exception',error?.name||'Error',error?.message||event.message,String(error?.stack||'').split('\n').slice(1).map(line=>line.trim()));});
window.addEventListener('unhandledrejection',event=>{const reason=event.reason;if(reason?.name==='AbortError')return;capture('exception',reason?.name||'UnhandledRejection',reason?.message||String(reason),String(reason?.stack||'').split('\n').slice(1).map(line=>line.trim()));});
async function sendReports(){
 try{
  const crash=await nativeCall('takeCrash').catch(()=>null);
  if(crash&&crash.type)capture('crash',crash.type,crash.message,crash.frames||[],crash);
  const held=heldReports();
  if(!held.length||!account?.authorized())return;
  const allowed=await account.errorReportsAllowed().catch(()=>null);
  if(allowed===false){localStorage.removeItem(REPORTS);return;}
  if(allowed!==true)return;
  const reports=held.slice(0,20).map(({report,count})=>({...report,context:{...report.context,occurrences:String(count)}}));
  if(await account.sendDiagnostics(reports).catch(()=>false))localStorage.setItem(REPORTS,JSON.stringify(heldReports().slice(reports.length)));
 }catch{}
}
setInterval(()=>{void sendReports();},60000);
// PLANS AND CARDS ARE THE WEBSITE'S (Owen, 2026-12-29): the shared screens' own buttons open its account page.
const edition=document.documentElement.dataset.edition;
const website=view=>nativeCall('external',{url:'https://easter.company/account/servers/#'+view});
if(edition==='apk')document.addEventListener('click',event=>{
 const button=event.target.closest?.('#instance-create,.server-plan,.server-card');
 if(!button||button.disabled)return;
 event.preventDefault();event.stopImmediatePropagation();
 void website(button.id==='instance-create'?'buy':'servers');
},true);
// A provider picture is a web address, which this page may not load. Native code fetches it and
// answers a PNG, without holding up the sign-in; until then, and if it never comes, the face is
// the Minecraft head, then the letter, as on every other surface.
const pictures=new Map();
let pictureSource='';
function loadPicture(source){
 if(!source||pictures.get(source))return;
 pictures.set(source,'');
 void nativeCall('picture',{url:source}).catch(()=>null).then(picture=>{
  if(!picture){pictures.delete(source);return;}
  pictures.set(source,picture);
  const held=account.session?.account;
  if(held&&!held.picture&&pictureSource===source){held.picture=picture;publish();}
 });
}
async function hydratePicture(next){
 const source=next?.picture;
 pictureSource='';
 if(!source||source.startsWith('data:image/png;base64,'))return next;
 pictureSource=source;loadPicture(source);
 return {...next,picture:pictures.get(source)||null};
}
// This phone's copy of the server list, per account (see instances.cjs): on screen at once, and while
// the service cannot be reached. Removed when the person signs out.
const savedLists=()=>{try{return JSON.parse(localStorage.getItem('e-servers'))||{};}catch{return {};}};
function keepList(id,list){
 try{const all=savedLists();if(list)all[id]={at:list.at,rows:list.rows};else delete all[id];localStorage.setItem('e-servers',JSON.stringify(all));}catch{}
}
let listTurn=0;
async function refresh(){
 if(!account.authorized())return publish();
 const id=String(account.key()),turn=++listTurn;
 // Only the newest question may answer, and only for the person who is still signed in.
 const current=()=>turn===listTurn&&account.authorized()&&String(account.key())===id;
 lastRefresh=Date.now();
 if(!account.session.account.picture)loadPicture(pictureSource);
 state.servers={...state.servers,state:'loading'};state.instances=beginList(state.instances,id,savedList(savedLists(),id));publish();
 await Promise.all([connections.list().then(v=>state.servers={state:'ready',rows:v.connections}).catch(e=>state.servers={...state.servers,state:'error',error:e.message}),instances.list().then(v=>{if(current()){state.instances=answeredList(id,v.instances);keepList(id,state.instances);}},e=>{if(current())state.instances=failedList(state.instances,e);})]);return publish();
}
async function refreshTheme(){if(account.authorized())try{const result=await client.settings(credential());state.theme=result.settings?.theme||'system';}catch{}return publish();}
async function provider(name,signal){
 if(!['google','discord','steam'].includes(name))throw Error('Microsoft sign-in is not available in this Android build yet. Use your Company password or another linked provider.');
 const bytes=crypto.getRandomValues(new Uint8Array(32));const verifier=btoa(String.fromCharCode(...bytes)).replace(/\+/g,'-').replace(/\//g,'_').replace(/=+$/,'');
 const flow=await client.attempt('/v2/accounts/providers/start',{method:'POST',signal,body:{provider:name,verifier,client:client.client}});
 const url=new URL(flow.url);const expected={google:'https://accounts.google.com/o/oauth2/v2/auth',discord:'https://discord.com/oauth2/authorize',steam:'https://steamcommunity.com/openid/login'};
 if(url.origin+url.pathname!==expected[name]||!/^[-_a-zA-Z0-9]{43}$/.test(flow.flow))throw Error('The sign-in address is invalid.');
 await nativeCall('external',{url:url.href});const end=Date.now()+Math.min(Number(flow.expiresIn)||600,600)*1000;
 while(Date.now()<end){if(signal.aborted)throw Error('Sign-in cancelled.');await new Promise(r=>setTimeout(r,2000));const result=await client.attempt('/v2/accounts/providers/finish',{method:'POST',signal,body:{flow:flow.flow,verifier,client:client.client}});if(!result.pending)return client.signed(result);}
 throw Error('Sign-in expired. Try again.');
}
// UPDATES (Updater.java). The app installs one by itself once it is left. When Android will not let it,
// this line, the same one desktop shows, is how the person finds out and installs it.
function tellApp({version,update}){if(version)state.version=version+' Android';state.update=update?'ready':'';}
window.__appState=app=>{tellApp(app);if(account)publish();};
export async function init(changed){
 notify=changed;
 const apply=document.querySelector('#apply-update');if(apply){
  apply.textContent='Install now and close e-app';
  // Above the list: below it, a phone with a few servers never shows it.
  const line=document.querySelector('#update-ready');apply.style.marginTop='10px';line.style.marginBottom='24px';
  document.querySelector('#account-panel').prepend(line);
 }
 await nativeCall('app').then(tellApp,()=>{});
 account=new CompanyAccount({client,toSession:companySession,publicAccount,file:'native',hydrateAccount:hydratePicture,vault:{writeEncrypted:async()=>true,readEncrypted:async()=>{const s=await nativeCall('restore');return s?companySession(client.signed(s)):null;},remove:async()=>nativeCall('clear')},changed:()=>publish(),provider:(name,signal)=>provider(name,signal),microsoft:async signal=>{const cancel=()=>nativeCall('cancelMicrosoft');signal.addEventListener('abort',cancel,{once:true});try{return client.signed(await nativeCall('microsoft'));}finally{signal.removeEventListener('abort',cancel);}}});
 connections=new Connections({origin:API_ORIGIN,credential});instances=new Instances({origin:API_ORIGIN,credential});
 publish();
 try{
  await account.restore();
  // A session the service has not refused is still good: try again before asking for a password.
  for(let turn=0;turn<2&&starting&&account.error&&!account.authorized()&&await nativeCall('restore');turn++){
   await new Promise(resolve=>setTimeout(resolve,2000));
   if(starting){account.error='';await account.restore();}
  }
 }finally{starting=false;const joined=account.authorized()?autoJoin():null;publish();await joined;}
 void sendReports();
 window.addEventListener('focus',()=>{if(account.authorized()&&Date.now()-lastRefresh>10000)void refresh();});
 setInterval(()=>{if(account.authorized()&&!document.hidden&&(Date.now()<pollDeadline||state.instances.rows.some(row=>row.setup&&row.setup.stage!=='failed')))void refresh();},3000);
}
async function plans(){state.plans={...state.plans,loaded:false,error:''};publish();try{const p=await instances.plans();state.plans={...p,loaded:true,rows:p.plans};}catch(e){state.plans={...state.plans,loaded:true,error:e.message};}return publish();}
async function accountRequest(method,...args){
 const token=credential();let value;
 switch(method){
 case 'emails':return client.emails(token);
 case 'selectEmail':value=await client.selectLoginEmail(token,args[0]);break;
 case 'settings':value=await client.settings(token);break;
 case 'saveSettings':value=await client.saveSettings(token,args[0],args[1]);state.theme=value.settings?.theme||'system';publish();break;
 case 'languages':return client.settingsLanguages();
 // Privacy (the shared settings window; e-cloud api/privacy.py).
 case 'privacy':value=await client.privacy(token);break;
 case 'privacyAct':{const body=args[0]||{};if(!['mode','key','expire'].includes(body.action))throw Error('Choose a privacy action.');value=await client.privacyAct(token,{action:body.action,...(body.action==='mode'?{mode:body.mode}:{})});break;}
 case 'profile':account.session.account=await hydratePicture(await client.updateProfile(token,args[0]));publish();break;
 case 'password':await account.run(()=>client.setPassword(token,args[0],true));break;
 case 'link':await account.signIn(args[0]);break;
 default:throw Error('This account action is unavailable.');
 }return {ok:true,value};
}
// What My Servers' list asks about one server. A refusal keeps its status, which the list has words for.
async function answered(work){account.require();try{return {ok:true,value:await work()};}catch(error){return {ok:false,status:error.status||0,error:error.message};}}
export async function call(name,...args){
 switch(name){
 case 'instanceRead':return answered(()=>instances.read(args[0],args[1]));
 case 'instanceZone':return answered(()=>instances.setZone(args[0],args[1]));
 case 'openBill':{const url=new URL(args[0]);if(edition!=='apk'||url.origin!=='https://invoice.stripe.com')throw Error('This bill cannot be opened here.');await nativeCall('external',{url:url.href});return {ok:true};}
 case 'library':if(args[0]==='link'){const url=new URL(String(args[1]));if(url.protocol!=='https:')throw Error('This link cannot be opened here.');await nativeCall('external',{url:url.href});return {ok:true};}
  return answered(()=>library.call(args[0],args.slice(1)));
 case 'state':return publish();case 'themeRefresh':return refreshTheme();
 case 'login':await account.login(...args);return refresh();
 case 'finish':await account.finish(...args);return refresh();
 case 'provider':await account.signIn(args[0]);return refresh();
 case 'providers':return client.providers();case 'checkUsername':return client.usernameAvailable(args[0]);
 case 'setAutoJoin':return setAutoJoin(args[0]);
 case 'cancelAccount':joining=starting=false;account.cancel();await nativeCall('cancelAccount');return publish();
 case 'signOut':roads='';library.wipe();instances.forget();if(account.authorized())keepList(String(account.key()),null);await account.signOut();state.servers={state:'idle',rows:[]};state.instances=NO_LIST;return publish();
 case 'view':state.view=args[0];if(state.view==='create')await plans();return publish();
 case 'refresh':case 'instances':case 'retry':return refresh();case 'plans':return plans();
 case 'applyUpdate':await nativeCall('applyUpdate');return publish();
 case 'connect':account.require();if(!await wakeServer(args[0]))return {ok:false,cancelled:true};window.eServerSetup.pauseLibrary();{const own=state.instances.rows.find(row=>row.origin===args[0]);if(own)void instances.opened(own.id);}return nativeCall('connect',{origin:args[0]});
 // The server behind the open page went to sleep and the person is back (MainActivity.asleepScreen).
 case 'wakeOpenPage':{let ready=false;try{
  if(!state.instances.rows.some(row=>row.origin===args[0]))await refresh();
  const up=account.authorized()&&await wakeServer(args[0]);
  for(let i=0;up&&!ready&&i<20;i++){ // the address follows the server by a moment
   ready=await nativeCall('probe',{origin:args[0]}).then(answer=>answer.ok,()=>false);
   if(!ready)await new Promise(done=>setTimeout(done,1500));
  }
  return {ok:ready};}finally{await nativeCall('awake',{origin:args[0],ready});}}
 case 'backToServers':return call('view','servers');
 case 'addServer':{const origin=serverOrigin(args[0].origin);const found=await nativeCall('probe',{origin});if(!found.ok)throw Error('No e-server answered at that address.');const row=await connections.add({...args[0],origin});await refresh();return {ok:true,row};}
 case 'removeServer':if(!confirm('Remove '+(args[1]||'this e-server')+' from your list?'))return {ok:false};await connections.remove(args[0]);return refresh();
 case 'undoDeleteInstance':{
  // Null when it is simply kept. An address means its plan has ended and must be paid for again, which no edition does.
  const ended=await instances.undo(args[0]);await refresh();
  if(!ended)return {ok:true,payment:''};
  if(edition==='play')throw Error('Its plan has ended, so it cannot be kept from this app.');
  website('servers');throw Error('Its plan has ended. Pay for it again on your account page to keep it.');}
 case 'deleteInstance':if(state.instances.rows.find(item=>item.id===args[0])?.deletion?.scheduledFor){
  // ALREADY GOING TO BE DELETED: Delete now deletes it at once (Owen, 2026-12-24).
  if(!confirm('Delete this e-server now? Its plan ends now, and the rest of this month is not refunded. Any open bills are paid with its card. Everything on it, including its Media, is deleted for good. No backup is kept.'))return {ok:false,cancelled:true};
  await instances.removeNow(args[0]);await refresh();return {ok:true,deleted:true,deletion:{scheduledFor:null}};}
  if(!confirm('Delete this e-server? It runs until the paid period ends, then switches off. You can undo this until 24 hours after that. Then everything on it, including its Media, is deleted for good.'))return {ok:false};await instances.remove(args[0]);await refresh();return {ok:true};
 case 'invitation':try{return await instances.invitation(...args);}finally{await refresh();}
 case 'leaveInstance':if(!confirm('Leave this e-server? Your files on it are deleted for good. Your messages, and anything you added to Media, stay.'))return {ok:false};await instances.leave(args[0]);await refresh();return {ok:true};
 case 'accountRequest':return accountRequest(...args);
 default:throw Error('This action is unavailable in this Android build.');
 }
}
