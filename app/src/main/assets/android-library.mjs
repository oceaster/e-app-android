// THE APP'S OWN MEDIA AND MESSAGES, the setup page's half on a phone (the desktop's is desktop/library.cjs).
// Which servers there are, what was kept of each, and being let in to them. The requests, the files and
// what is kept are native (Library.java); the pages themselves are in a frame that has neither.
import {collect} from './library/collect.mjs';
import {createDoor,createVisits} from './library/door.mjs';
import {createDownloads} from './android-downloads.mjs';
const PART=1024*1024,SLOW=130000,PART_WAIT=1800000;
const base64=bytes=>{let text='';for(let i=0;i<bytes.length;i+=32768)text+=String.fromCharCode.apply(null,bytes.subarray(i,i+32768));return btoa(text);};

/** @param rows () => [{origin,name,manages}]   @param whole () => whether that is the whole list   @param who () => the account   @param wake (origin) => Promise<boolean> */
export function createLibrary({rows,whole,who,wake}){
 const held=new Map();let turn=Promise.resolve();
 const known=server=>rows().some(row=>row.origin===server);
 async function send(server,path,{method='GET',type='',body,company=false}={}){
  const wanted={server,path,method,type,company};
  if(typeof body==='string')wanted.body=body;
  else if(body){
   const bytes=new Uint8Array(body);wanted.upload=crypto.randomUUID();
   for(let at=0;at<bytes.length;at+=PART)await nativeCall('libraryPart',{upload:wanted.upload,data:base64(bytes.subarray(at,at+PART))});
   if(!bytes.length)await nativeCall('libraryPart',{upload:wanted.upload,data:''});
  }
  return nativeCall('librarySend',wanted,wanted.upload?path.startsWith('/api/media/uploads/')?PART_WAIT:SLOW:45000);
 }
 const door=createDoor({known,send,wake,bind:async server=>{
  const answer=await send(server,'/desktop/auth/company',{method:'POST',type:'application/json',body:'{"next":"/"}',company:true});
  let said={};try{said=JSON.parse(answer.body);}catch{/* Not an answer of its. */}
  return {ok:answer.status===200&&said.ok===true,status:answer.status,error:said.error};
 }});
 async function read(server){
  const mark=who()+'\0'+server;
  if(!held.has(mark)){
   let doc=null;try{doc=JSON.parse(await nativeCall('libraryRead',{server}));if(doc?.v!==1||doc.whose!==who())doc=null;}catch{/* Nothing is kept yet. */}
   held.set(mark,doc);
  }
  return held.get(mark);
 }
 async function servers(){
  const list=rows(),slots=await nativeCall('libraryServers',{servers:list.map(row=>row.origin),whole:whole()});
  return Promise.all(list.map(async row=>({server:row.origin,slot:slots[row.origin],name:row.name,manages:row.manages===true,doc:await read(row.origin)})));
 }
 function gather(server){
  const account=who();
  return turn=turn.catch(()=>{}).then(async()=>{
   const doc=await collect({server,previous:await read(server),get:async path=>{
    const answer=await send(server,path);if(answer.status!==200)throw Error('This e-server answered '+answer.status+'.');return JSON.parse(answer.body);
   }});
   if(who()!==account)return null;
   doc.whose=account;held.set(account+'\0'+server,doc);
   await nativeCall('libraryKeep',{server,text:JSON.stringify(doc)});
   void nativeCall('libraryPictures',{server,list:doc.pictures||[]}).catch(()=>{});
   return doc;
  });
 }
 const visits=createVisits(gather);
 const downloads=createDownloads({native:nativeCall,who,gather,nameOf:server=>rows().find(row=>row.origin===server)?.name||'Your e-server',
  send,open:server=>door.open(server,null,{full:true,wake:true})});
 return {
  /** What the pages may have done for them (desktop/library/core.mjs). */
  call(name,args){
   if(name==='servers')return servers();
   if(name==='open')return door.open(String(args[0]),args[1]?String(args[1]).slice(0,64):null,args[2]||{});
   if(name==='ask')return door.ask(String(args[0]),args[1],args[2]||{});
   if(name==='gather')return gather(String(args[0]));
   if(name==='downloads')return downloads.call(String(args[0]),...args.slice(1));
   throw Error('Unknown library action.');
  },
  /** Its own page is open: the PIN was given there, and what is on it is read now and then. '' when it was left. */
  async visiting(server){visits.stop();if(!server||!known(server))return;await servers();door.bound.add(server);visits.start(server);},
  wipe(){visits.stop();downloads.forget();held.clear();door.bound.clear();},
 };
}
