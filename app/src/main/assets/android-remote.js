/* Injected before server scripts, on the selected HTTPS origin only. No Company credential. */
(()=>{'use strict';
 const origin=location.origin;
 const {serverOrigin=origin,harnessOrigin=origin}=document.currentScript?.dataset||{};
 const call=p=>prompt('easter-android',JSON.stringify(p))==='true';
 const fetchOriginal=window.fetch.bind(window);
 window.fetch=(input,init={})=>{const r=new Request(input,init);if(new URL(r.url).origin===origin){const headers=new Headers(r.headers);headers.set('X-Easter-Desktop','e-server/1');return fetchOriginal(new Request(r,{headers}));}return fetchOriginal(r);};
 const open=XMLHttpRequest.prototype.open,send=XMLHttpRequest.prototype.send;
 XMLHttpRequest.prototype.open=function(method,url,...rest){this.__eappOrigin=new URL(url,location.href).origin;return open.call(this,method,url,...rest);};
 XMLHttpRequest.prototype.send=function(body){if(this.__eappOrigin===origin)this.setRequestHeader('X-Easter-Desktop','e-server/1');return send.call(this,body);};
 document.addEventListener('submit',async event=>{const f=event.target;if(!(f instanceof HTMLFormElement)||f.method.toLowerCase()!=='post'||new URL(f.action).origin!==origin||event.defaultPrevented)return;event.preventDefault();try{const data=new FormData(f);if(event.submitter?.name)data.append(event.submitter.name,event.submitter.value);const response=await fetch(f.action,{method:'POST',body:data,credentials:'same-origin'});if(response.redirected){location.href=response.url;return;}const html=await response.text();document.open();document.write(html);document.close();}catch(e){alert('The e-server could not be reached. Try again.');}});
 const active=new Map();let serial=0;const realm=crypto.randomUUID();
 class AndroidSocket extends EventTarget{
  constructor(url,protocols=[]){super();const u=new URL(url,location.href);if(u.protocol==='https:')u.protocol='wss:';if(u.protocol!=='wss:'||u.host!==location.host)throw new DOMException('Only this e-server can open a socket.','SecurityError');this.url=u.href;this.readyState=0;this.bufferedAmount=0;this.binaryType='blob';this.protocol='';this.extensions='';this.id=realm+':'+(++serial);this._queue=Promise.resolve();active.set(this.id,this);if(!call({action:'socket-open',id:this.id,url:this.url,protocols:typeof protocols==='string'?[protocols]:protocols}))throw Error('The socket could not be opened.');}
  send(data){if(this.readyState!==1)throw new DOMException('The socket is not open.','InvalidStateError');this._queue=this._queue.then(async()=>{if(typeof data==='string'){if(!call({action:'socket-send',id:this.id,data}))throw Error('Socket send failed.');return;}const bytes=data instanceof Blob?new Uint8Array(await data.arrayBuffer()):data instanceof ArrayBuffer?new Uint8Array(data):new Uint8Array(data.buffer,data.byteOffset,data.byteLength);if(bytes.length>4*1024*1024)throw Error('Socket message is too large.');let encoded='';for(let i=0;i<bytes.length;i+=8192)encoded+=String.fromCharCode(...bytes.subarray(i,i+8192));call({action:'socket-send',id:this.id,binary:true,data:btoa(encoded)});}).catch(()=>this._emit(new Event('error')));}
  close(code=1000,reason=''){if(this.readyState>=2)return;this.readyState=2;call({action:'socket-close',id:this.id,code,reason});}
  _emit(event){this.dispatchEvent(event);this['on'+event.type]?.call(this,event);}
 }
 for(const [key,value]of Object.entries({CONNECTING:0,OPEN:1,CLOSING:2,CLOSED:3})){AndroidSocket[key]=value;AndroidSocket.prototype[key]=value;}
 window.WebSocket=AndroidSocket;
 window.__androidDispatch=event=>{const socket=event.origin===origin?active.get(event.id):null;if(socket){if(event.kind==='open'){socket.readyState=1;socket.protocol=event.data||'';socket._emit(new Event('open'));}else if(event.kind==='message')socket._emit(new MessageEvent('message',{data:event.data,origin}));else if(event.kind==='binary'){const bytes=Uint8Array.from(atob(event.data),c=>c.charCodeAt(0));socket._emit(new MessageEvent('message',{data:socket.binaryType==='arraybuffer'?bytes.buffer:new Blob([bytes]),origin}));}else if(event.kind==='close'){socket.readyState=3;socket._emit(new CloseEvent('close',event.data));active.delete(event.id);}else socket._emit(new Event('error'));}for(let i=0;i<window.frames.length;i++){
  const frame=window.frames[i];
  let recipient=event.origin;
  try{if(frame.location.origin===origin)recipient=origin;}catch{if(recipient===origin)continue;}
  frame.postMessage({easterAndroidSocket:event},recipient);
 }};
 window.addEventListener('message',event=>{if(event.source===window.parent&&(event.origin===serverOrigin||event.origin===harnessOrigin)&&event.data?.easterAndroidSocket)window.__androidDispatch(event.data.easterAndroidSocket);});
 window.addEventListener('pagehide',()=>{for(const socket of active.values())socket.close();});
 if(window===top&&origin===serverOrigin){
  window.eServerClient={bindSession:()=>new Promise(()=>{}),signOut:async()=>({ok:call({action:'signOut'}),instance:'ended',global:'not_ended'})};
  window.eServerSetup={signOut:()=>call({action:'signOut'})};
  window.eServerChrome={account:()=>call({action:'home'}),servers:()=>call({action:'home'}),
   // The app's own player goes on here, and what this server plays goes on in the app (chrome-host.js).
   appMusic:run=>{window.__appMusic=run;call({action:'appMusicShown'});},appMusicCommand:(control,at)=>call({action:'appMusicCommand',control,at}),serverMusic:music=>call({action:'serverMusic',music})};
  window.eServerClient.backToServers=async()=>call({action:'home'});
  window.eServerClient.pinRecovery=async()=> (await fetch('/__eapp_pin_recovery',{cache:'no-store'})).text();
  window.eServerClient.pinProvider=url=>call({action:'pinProvider',url});
  if(location.pathname==='/desktop/chrome/'){
   let cleanup=null,stopped=false,requestingMedia=false;
   const start=()=>{
    if(cleanup||stopped||document.hidden)return;
    let socket,epoch=null,stream=null,timer=null,retries=0,closed=false,max=4*1024*1024;
    const tracks=()=>{if(timer)clearInterval(timer);timer=null;stream?.getTracks().forEach(t=>t.stop());stream=null;};
    const stop=()=>{cleanup=null;closed=true;tracks();if(socket?.readyState===1&&epoch)socket.send(JSON.stringify({type:'bye',epoch}));socket?.close();};cleanup=stop;
    const connect=()=>{
     if(closed||document.hidden)return;
     socket=new WebSocket(origin.replace('https:','wss:')+'/api/live-feeds/publish');
     const report=state=>{if(socket.readyState===1&&epoch)socket.send(JSON.stringify({type:'report',epoch,...state}));};
     socket.onopen=()=>socket.send(JSON.stringify({type:'hello',device_id:prompt('easter-android',JSON.stringify({action:'device'})),device_name:(()=>{try{return JSON.parse(prompt('easter-android',JSON.stringify({action:'deviceName'}))).name}catch(e){}})()||'e-app Android',epoch:null,on_demand:true}));
     const permission=e=>e?.name==='NotFoundError'?'granted-no-device':'denied';
     // THE CAMERA OPENS ONLY WHEN THE E-SERVER ASKS (Owen, 2026-12-21): while somebody watches this
     // feed or an agent takes a picture. Otherwise the phone shows no camera-in-use notice at all.
     const capture=async()=>{
      if(stream||requestingMedia)return;
      requestingMedia=true;
      try{
       stream=await navigator.mediaDevices.getUserMedia({video:{facingMode:'user',width:{ideal:640},height:{ideal:480},frameRate:{ideal:15,max:15}}});requestingMedia=false;if(closed||document.hidden||!wanted){tracks();if(document.hidden&&!closed)stop();return;}
       report({camera:'granted'});const video=document.createElement('video');video.muted=true;video.playsInline=true;video.srcObject=stream;await video.play();if(closed||!stream)return;
       const canvas=document.createElement('canvas');canvas.width=640;canvas.height=480;const ctx=canvas.getContext('2d');let busy=false,first=true;
       timer=setInterval(()=>{if(busy||closed||document.hidden||socket.readyState!==1||video.readyState<2)return;busy=true;ctx.drawImage(video,0,0,640,480);canvas.toBlob(blob=>{if(blob&&blob.size<=max&&socket.readyState===1){socket.send(blob);if(first){first=false;report({camera:'granted'});}}busy=false;},'image/jpeg',0.7);},66);
      }catch(e){tracks();report({camera:permission(e)});}
      finally{requestingMedia=false;if(document.hidden&&!closed)stop();}
     };
     let wanted=false,onDemand=false;
     socket.onmessage=async event=>{
      let answer;try{answer=JSON.parse(event.data);}catch{return;}
      if(closed)return;
      if(answer.type==='demand'&&onDemand&&answer.epoch===epoch){wanted=answer.on===true;if(wanted)void capture();else tracks();return;}
      if(answer.type!=='welcome')return;epoch=answer.epoch;max=Math.min(max,Number(answer.max_frame_bytes)||max);onDemand=answer.on_demand===true;
      if(onDemand){
       // What the phone already allows, reported without opening the camera or the microphone.
       const allowed=ask=>{let known={};try{known=JSON.parse(prompt('easter-android',JSON.stringify({action:'mediaPermission',ask}))||'{}');}catch{}
        // Before the answer a missing permission is pending; after it, what was not allowed is denied.
        const no=ask?'pending':'denied';report({camera:known.camera?'granted':no,microphone:known.microphone?'granted':no});};
       allowed(true);
       // The person answered Android's question: say what they chose.
       window.addEventListener('eapp-media-permission',()=>{if(!closed)allowed(false);});
       return;
      }
      // An older e-server, which expects frames from the start.
      report({camera:'pending',microphone:'pending'});
      requestingMedia=true;
      try{const mic=await navigator.mediaDevices.getUserMedia({audio:true});mic.getTracks().forEach(t=>t.stop());report({microphone:'granted'});}catch(e){report({microphone:permission(e)});}
      requestingMedia=false;
      if(closed||document.hidden){if(!closed)stop();return;}
      wanted=true;void capture();
     };
     socket.onclose=()=>{tracks();if(!closed&&retries<3)setTimeout(connect,[1000,2000,5000][retries++]);};
    };connect();
   };
   document.addEventListener('visibilitychange',()=>{
    // Android briefly hides the WebView while its permission activity is in front.
    if(document.hidden){if(!requestingMedia)cleanup?.();}
    else start();
   });
   window.addEventListener('pagehide',()=>{stopped=true;cleanup?.();});start();
  }
 }
})();
