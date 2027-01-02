// DOWNLOADING ON THIS PHONE (Owen, 2027-01-02): the setup page's half. The desktop's is desktop/downloads.cjs, and the
// records are the same, because one page draws both. The link, the file and its parts are native (Fetches.java).
// Links to a file only: what fetches video sites on a computer may not be part of this app, so a server does those.
const KINDS={movies:/\.(mp4|m4v|mkv|avi|mov|webm|flv|wmv|mpg|mpeg|ts|m2ts|3gp|ogv)$/i,music:/\.(mp3|m4a|aac|flac|ogg|oga|opus|wav|wma|aiff|alac|mka)$/i,
 photos:/\.(jpg|jpeg|png|gif|webp|bmp|tiff|tif|heic|avif)$/i};
const ENDINGS={'video/mp4':'.mp4','video/webm':'.webm','video/x-matroska':'.mkv','video/quicktime':'.mov','audio/mpeg':'.mp3','audio/mp4':'.m4a','audio/flac':'.flac','audio/ogg':'.ogg',
 'audio/wav':'.wav','audio/x-wav':'.wav','image/jpeg':'.jpg','image/png':'.png','image/gif':'.gif','image/webp':'.webp','image/avif':'.avif'};
const VIDEO=/^(?:(?:www\.|m\.|music\.)?youtube\.com|(?:www\.)?youtu\.be|(?:www\.)?youtube-nocookie\.com)$/;
const PUBLIC=['id','kind','source','label','library','state','phase','progress','bytes','total','files','items','error','note','sends','server','ups','created','updated'];
const OPEN=['queued','running','storing','paused'],AT_ONCE=2,PARTS=2,KEPT=50;
const libraryOf=name=>Object.keys(KINDS).find(kind=>KINDS[kind].test(name))||null;
const refused=words=>Object.assign(Error(words),{said:true}),stopped=()=>Object.assign(Error('stopped'),{stopped:true});
export function clean(name){
 const text=String(name||'').normalize('NFC').replace(/[\u0000-\u001f\u007f<>:"/\\|?*]+/g,' ').replace(/\s+/g,' ').replace(/^[. ]+|[. ]+$/g,''),at=text.lastIndexOf('.');
 const end=at>0?text.slice(at).slice(0,12):'',stem=at>0?text.slice(0,at):text;
 return ([...stem].slice(0,80).join('')||'Download')+end;
}
function checked(source){
 let url;try{url=new URL(String(source||'').trim());}catch{throw refused('That is not a link.');}
 if(url.protocol==='magnet:'||/\.torrent$/i.test(url.pathname))throw refused('A server downloads torrents. Choose one under Download on.');
 if(VIDEO.test(url.hostname))throw refused('A server downloads video links. Choose it under Download on.');
 if(url.protocol!=='https:'||url.username||url.password)throw refused('Only secure links, which begin with https, can be downloaded on this phone.');
 return url;
}

/** @param open (server) => door.open's answer, waking it   @param send (server, path, init) => {status, body}   @param nameOf, gather (server)
 *  @param native (operation, payload, wait) => Promise   @param who () => the account */
export function createDownloads({native,open,send,nameOf,gather,who,pause=ms=>new Promise(done=>setTimeout(done,ms))}){
 const jobs=new Map(),running=new Map();let whose=null,loading=null;
 const save=()=>native('libraryFetchJobs',{text:JSON.stringify({whose,jobs:[...jobs.values()]})}).catch(()=>{});
 const set=(job,more)=>{Object.assign(job,more,{updated:Date.now()/1000});return save();};
 const shown=job=>Object.fromEntries(PUBLIC.map(key=>[key,job[key]??null]));
 function load(){
  if(whose===who())return loading;
  forget();whose=who();
  return loading=(async()=>{
   let held=null;try{held=JSON.parse(await native('libraryFetchJobs'));}catch{/* None yet. */}
   if(held?.whose===whose)for(const job of held.jobs||[]){if(['running','storing'].includes(job.state))job.state='queued';jobs.set(job.id,job);}
   pump();
  })();
 }
 function forget(){for(const one of running.values())one.stop=true;running.clear();jobs.clear();whose=null;}
 const check=turn=>{if(turn.stop)throw stopped();};
 const drop=job=>native('libraryFetchDrop',{id:job.id}).catch(()=>{});

 function pump(){
  for(const job of jobs.values()){
   if(running.size>=AT_ONCE)return;
   if(job.state!=='queued'||running.has(job.id))continue;
   const turn={stop:false};running.set(job.id,turn);
   turn.ended=work(job,turn).catch(async error=>{
    if(turn.stop||error.stopped)return;
    if(error.waits)return set(job,{state:'paused',note:error.waits});
    await set(job,{state:'failed',error:error.said?error.message:'This download failed.'});await drop(job);
   }).catch(()=>{}).finally(()=>{if(running.get(job.id)===turn){running.delete(job.id);pump();}});
  }
 }
 async function work(job,turn){
  if(!job.got){await set(job,{state:'running',phase:'Downloading.',note:null});await fetchIt(job,turn);}
  return job.server?store(job,turn):keep(job);
 }
 async function fetchIt(job,turn){
  for(let tries=0,had=0;;){
   await native('libraryFetchStart',{id:job.id,url:job.source});
   let at;
   for(;;){
    await pause(700);
    check(turn);
    at=await native('libraryFetchState',{id:job.id});
    job.bytes=at.bytes||0;job.total=at.total||null;job.progress=at.total?at.bytes/at.total*100:null;job.updated=Date.now()/1000;
    if(at.name){let name=clean(at.name);if(!libraryOf(name)&&ENDINGS[at.type])name+=ENDINGS[at.type];job.name=name;job.type=at.type;job.library=libraryOf(name)||job.library;job.label=name.replace(/\.\w+$/,'');
     if(!libraryOf(name)){await native('libraryFetchStop',{id:job.id});throw refused('That is not a kind of file Media can hold.');}}
    if(at.state!=='running')break;
   }
   if(at.state==='done')break;
   if(at.error)throw refused(at.error);
   if(job.bytes>had)tries=0;had=job.bytes;
   if(++tries>6)throw refused('The source stopped answering.');
   await pause(Math.min(30000,2000*2**(tries-1)));check(turn);
  }
  const {size}=await native('libraryFetchState',{id:job.id});if(!size)throw refused('The source sent an empty file.');
  await set(job,{got:true,size,items:[{name:job.name,size,state:'waiting',progress:0,converts:false}]});
 }
 async function keep(job){
  try{await native('libraryFetchKeep',{id:job.id,name:job.name,type:job.type||''},600000);}catch(error){throw refused(error.message);}
  job.items[0].state='ready';await set(job,{state:'done',progress:100,note:'Saved in Downloads on this phone'});await drop(job);
 }

 async function answer(got){
  let data={};try{data=JSON.parse(got.body)||{};}catch{/* Not a document. */}
  if(got.status>=200&&got.status<300)return data;
  if(data.detail?.code==='upload_held')throw Object.assign(Error(),{waits:'Paused by an admin'});
  if([401,408,421,429].includes(got.status)||got.status>=500)throw Error('status '+got.status);
  throw Object.assign(refused(data.detail?.message||(typeof data.detail==='string'?data.detail:'')||'The server refused this file.'),{gone:got.status===404||got.status===410});
 }
 async function reach(job){
  const name=nameOf(job.server),{access}=await open(job.server);
  if(access==='full')return;
  if(access==='pin')throw Object.assign(Error(),{waits:'Downloaded. '+name+' needs its PIN before this can be added'});
  if(access==='signin')throw Object.assign(Error(),{waits:'Downloaded. Sign in again to add it to '+name});
  if(access==='refused')throw refused('Your account cannot open '+name+'.');
  throw Error(access);
 }
 async function store(job,turn){
  await set(job,{state:'storing',phase:'Uploading.',bytes:0,progress:0,total:job.size,note:null});
  const [item]=job.items;item.state='uploading';
  for(let wait=2000,again=false;;){
   try{
    await reach(job);check(turn);job.phase='Uploading.';
    if(!job.up){
     const {id,partSize,partCount,parts=[]}=await answer(await send(job.server,'/api/media/uploads',{method:'POST',type:'application/json',body:JSON.stringify({path:libraryOf(job.name)+'/'+crypto.randomUUID()+'/'+job.name,size:job.size})}));
     job.up={id,partSize,partCount,parts};job.ups.push(id);await save();
    }
    const {id,partSize,partCount,parts}=job.up,left=[],size=number=>number<partCount?partSize:job.size-partSize*(partCount-1);let broken=null;
    const count=()=>{job.bytes=parts.reduce((sum,number)=>sum+size(number),0);job.progress=item.progress=job.bytes/job.size*100;job.updated=Date.now()/1000;};
    for(let number=1;number<=partCount;number++)if(!parts.includes(number))left.push(number);
    count();
    await Promise.all(Array.from({length:PARTS},async()=>{
     while(left.length&&!broken&&!turn.stop){
      const number=left.shift();
      try{await answer(await native('libraryFetchSend',{id:job.id,server:job.server,path:'/api/media/uploads/'+id+'?partNumber='+number,from:(number-1)*partSize,size:size(number)},1800000));parts.push(number);wait=2000;count();await save();}
      catch(error){broken??=error;}
     }
    }));
    check(turn);if(broken)throw broken;
    const {key}=await answer(await send(job.server,'/api/media/uploads/'+id+'/complete',{method:'POST'})),library=libraryOf(job.name);
    Object.assign(item,{state:'ready',key,progress:100});job.files=[{key,path:job.name,library}];break;
   }catch(error){
    check(turn);
    if(error.gone&&!again){again=true;job.up=null;continue;}
    if(error.said||error.waits)throw error;
    job.phase='Waiting for the connection.';await pause(wait);check(turn);wait=Math.min(30000,wait*2);
   }
  }
  await set(job,{state:'done',progress:100,phase:'',up:null});await drop(job);void Promise.resolve(gather(job.server)).catch(()=>{});
 }

 async function halt(job,more){const turn=running.get(job.id);running.delete(job.id);
  // A part already on its way is not waited for: it counts if it arrives.
  if(turn){turn.stop=true;await native('libraryFetchStop',{id:job.id}).catch(()=>{});}await set(job,more);pump();}
 return {forget,load,
  /** What the page asks (desktop/library/core.mjs). */
  async call(name,...args){
   await load();
   if(name==='able')return {video:false};
   if(name==='list')return [...jobs.values()].map(shown);
   if(name==='add'){
    const source=String(args[0]?.url||'').trim().slice(0,4096),url=checked(source),server=String(args[0]?.server||''),now=Date.now()/1000;
    let last=url.pathname.split('/').pop();try{last=decodeURIComponent(last);}catch{/* As it is. */}
    const job={id:crypto.randomUUID(),kind:'device',source,server,sends:Boolean(server),ups:[],label:clean(last),library:libraryOf(last)||'movies',state:'queued',phase:'',progress:null,bytes:0,total:null,files:[],items:[],error:null,note:null,created:now,updated:now};
    jobs.set(job.id,job);
    for(const old of [...jobs.values()].filter(one=>!OPEN.includes(one.state)).sort((a,b)=>b.updated-a.updated).slice(KEPT))jobs.delete(old.id);
    await save();pump();return shown(job);
   }
   const job=jobs.get(String(args[0]));if(!job)throw refused('That download is no longer here.');
   if(name==='pause'&&OPEN.includes(job.state))return halt(job,{state:'paused',note:null});
   if(name==='resume'&&job.state==='paused'){await set(job,{state:'queued',note:null,error:null});return pump();}
   if(name==='cancel'&&OPEN.includes(job.state)){await halt(job,{state:'cancelled'});return drop(job);}
   if(name==='remove'&&!OPEN.includes(job.state)){jobs.delete(job.id);await drop(job);return save();}
  }};
}
