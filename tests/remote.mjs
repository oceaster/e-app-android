import {readFile} from 'node:fs/promises';
import assert from 'node:assert/strict';
const {chromium}=await import(process.env.PLAYWRIGHT_MODULE||'playwright');
const browser=await chromium.launch({headless:true,args:['--no-sandbox']});
try{
 const page=await browser.newPage();const errors=[];page.on('pageerror',e=>errors.push(e.message));
 const script=await readFile('app/src/main/assets/android-remote.js','utf8');
 await page.route('https://fixture.example/**',route=>{
  if(route.request().url().endsWith('/marker'))return route.fulfill({contentType:'application/json',body:JSON.stringify({marker:route.request().headers()['x-easter-desktop']})});
  return route.fulfill({contentType:'text/html',body:'<!doctype html><html><head></head><body>Fixture server</body></html>'});
 });
 await page.addInitScript(()=>{window.prompts=[];window.prompt=(message,payload)=>{window.prompts.push(JSON.parse(payload));return 'true';};});
 await page.goto('https://fixture.example/fixture');await page.addScriptTag({content:script});
 assert.deepEqual(await page.evaluate(async()=>fetch('/marker').then(r=>r.json())),{marker:'e-server/1'});
 assert.deepEqual(await page.evaluate(()=>new Promise(resolve=>{const xhr=new XMLHttpRequest();xhr.open('GET','/marker');xhr.onload=()=>resolve(JSON.parse(xhr.responseText));xhr.send();})),{marker:'e-server/1'});
 const result=await page.evaluate(async()=>{
  const s=new WebSocket('wss://fixture.example/_agent-harness/ws');window.__androidDispatch({origin:location.origin,id:s.id,kind:'open',data:''});s.send('fixture-message');await s._queue;
  let incoming;s.onmessage=e=>incoming=e.data;window.__androidDispatch({origin:location.origin,id:s.id,kind:'message',data:'fixture-reply'});
  let foreign=false;try{new WebSocket('wss://other.example/socket');}catch(e){foreign=e.name==='SecurityError';}
  s.close();return {incoming,foreign,readyState:s.readyState,operations:prompts.map(p=>p.action),sent:prompts.find(p=>p.action==='socket-send').data};
 });
 assert.equal(result.incoming,'fixture-reply');assert.equal(result.foreign,true);assert.equal(result.sent,'fixture-message');assert.equal(result.readyState,2);assert.deepEqual(result.operations,['socket-open','socket-send','socket-close']);assert.deepEqual(errors,[]);
 const server='https://fixture.example';
 const harness=server+':8443';
 const injected='<script src="/android.js" data-server-origin="'+server+'" data-harness-origin="'+harness+'"></script>';
 await page.route(/^https:\/\/fixture\.example(?::8443)?\//,route=>{
  const url=new URL(route.request().url());
  if(url.pathname==='/android.js')return route.fulfill({contentType:'application/javascript',body:script});
  const iframe=url.pathname==='/outer'?'<iframe src="/middle"></iframe>'
   :url.pathname==='/middle'?'<iframe src="'+harness+'/harness"></iframe>':'';
  return route.fulfill({contentType:'text/html',body:'<!doctype html>'+injected+iframe});
 });
 await page.goto(server+'/outer');
 const child=page.frames().find(frame=>frame.url()===harness+'/harness');
 assert.ok(child,'Harness frame mounted on its companion origin');
 const socketId=await child.evaluate(()=>{
  const socket=new WebSocket('wss://fixture.example:8443/events.mux');
  window.received=null;
  socket.addEventListener('message',event=>window.received=event.data);
  return socket.id;
 });
 await page.evaluate(({id,origin})=>{
  window.__androidDispatch({id,origin,kind:'open',data:''});
  window.__androidDispatch({id,origin,kind:'message',data:'Harness ready'});
 },{id:socketId,origin:harness});
 await child.waitForFunction(()=>window.received==='Harness ready');
 assert.deepEqual(errors,[]);
 await page.addInitScript(()=>{
  let hidden=false;
  Object.defineProperty(document,'hidden',{get:()=>hidden});
  window.setFixtureHidden=value=>{hidden=value;document.dispatchEvent(new Event('visibilitychange'));};
  navigator.mediaDevices.getUserMedia=async options=>{
   if(options.audio)await new Promise(resolve=>window.finishFixturePermission=resolve);
   return new MediaStream();
  };
  HTMLMediaElement.prototype.play=async()=>{};
 });
 await page.goto(server+'/desktop/chrome/');
 await page.waitForFunction(()=>window.prompts.some(p=>p.action==='socket-open'));
 await page.evaluate(()=>{
  const id=window.prompts.find(p=>p.action==='socket-open').id;
  window.__androidDispatch({id,origin:location.origin,kind:'open',data:''});
  window.__androidDispatch({id,origin:location.origin,kind:'message',data:JSON.stringify({type:'welcome',epoch:'fixture'})});
 });
 await page.waitForFunction(()=>window.finishFixturePermission);
 await page.evaluate(()=>{window.setFixtureHidden(true);window.setFixtureHidden(false);window.finishFixturePermission();});
 // The app's player in this window, and this server's on its way to the app.
 const player=await page.evaluate(()=>{window.prompts=[...window.prompts];let heard=null;eServerChrome.appMusic(music=>heard=music);window.__appMusic({title:'One'});eServerChrome.appMusicCommand('seek',12);eServerChrome.serverMusic({key:'a',position:3});return {heard,said:window.prompts.splice(-3)};});
 assert.deepEqual(player,{heard:{title:'One'},said:[{action:'appMusicShown'},{action:'appMusicCommand',control:'seek',at:12},{action:'serverMusic',music:{key:'a',position:3}}]});
 const operations=await page.evaluate(()=>window.prompts.map(p=>p.action));
 assert.equal(operations.filter(p=>p==='socket-open').length,1,'permission activity must not restart the publisher');
 assert.equal(operations.includes('socket-close'),false);
 await page.waitForFunction(()=>window.prompts.some(p=>p.action==='socket-send'&&p.data.includes('"camera":"granted"')));
 await page.evaluate(()=>window.setFixtureHidden(true));
 assert.equal(await page.evaluate(()=>window.prompts.filter(p=>p.action==='socket-close').length),1,'backgrounding stops publication');
 assert.deepEqual(errors,[]);
 // ON DEMAND (Owen, 2026-12-21): the camera opens only while the e-server asks for it.
 const onDemand=await browser.newPage();onDemand.on('pageerror',e=>errors.push(e.message));
 await onDemand.route(server+'/**',route=>route.fulfill({contentType:'text/html',body:'<!doctype html><html><head></head><body>Chrome</body></html>'}));
 await onDemand.addInitScript(()=>{
  window.prompts=[];window.prompt=(message,payload)=>{const p=JSON.parse(payload);window.prompts.push(p);return p.action==='mediaPermission'?JSON.stringify({camera:true,microphone:false}):'true';};
  window.opened=[];
  navigator.mediaDevices.getUserMedia=async options=>{const canvas=document.createElement('canvas');const stream=canvas.captureStream();window.opened.push({options,stream});return stream;};
  HTMLMediaElement.prototype.play=async()=>{};
 });
 await onDemand.goto(server+'/desktop/chrome/');
 await onDemand.addScriptTag({content:script});
 await onDemand.waitForFunction(()=>window.prompts.some(p=>p.action==='socket-open'));
 const sent=()=>onDemand.evaluate(()=>window.prompts.filter(p=>p.action==='socket-send').map(p=>p.data));
 await onDemand.evaluate(()=>{
  const id=window.prompts.find(p=>p.action==='socket-open').id;window.feedSocket=id;
  window.__androidDispatch({id,origin:location.origin,kind:'open',data:''});
  window.__androidDispatch({id,origin:location.origin,kind:'message',data:JSON.stringify({type:'welcome',epoch:'fixture',on_demand:true})});
  window.__androidDispatch({id,origin:location.origin,kind:'message',data:JSON.stringify({type:'demand',epoch:'fixture',on:false})});
 });
 await onDemand.waitForFunction(()=>window.prompts.some(p=>p.action==='socket-send'&&p.data.includes('"type":"report"')));
 assert.ok((await sent()).some(data=>data.includes('"on_demand":true')),'the hello says this app waits to be asked');
 assert.ok((await sent()).some(data=>data.includes('"camera":"granted"')&&data.includes('"microphone":"pending"')),'the permission is reported from what the phone allows');
 assert.ok(await onDemand.evaluate(()=>window.prompts.some(p=>p.action==='mediaPermission'&&p.ask===true)),'Android is asked at connect, not the camera');
 await onDemand.evaluate(()=>window.dispatchEvent(new Event('eapp-media-permission')));
 await onDemand.waitForFunction(()=>window.prompts.some(p=>p.action==='socket-send'&&p.data.includes('"microphone":"denied"')));
 await onDemand.waitForTimeout(200);
 assert.equal(await onDemand.evaluate(()=>window.opened.length),0,'nobody is watching: no camera and no microphone');
 await onDemand.evaluate(()=>window.__androidDispatch({id:window.feedSocket,origin:location.origin,kind:'message',data:JSON.stringify({type:'demand',epoch:'another-connection',on:true})}));
 await onDemand.waitForTimeout(200);
 assert.equal(await onDemand.evaluate(()=>window.opened.length),0,'a demand naming another connection is ignored');
 await onDemand.evaluate(()=>window.__androidDispatch({id:window.feedSocket,origin:location.origin,kind:'message',data:JSON.stringify({type:'demand',epoch:'fixture',on:true})}));
 await onDemand.waitForFunction(()=>window.opened.length===1);
 assert.ok(await onDemand.evaluate(()=>Boolean(window.opened[0].options.video)&&!window.opened[0].options.audio),'only the camera opens, when asked');
 await onDemand.evaluate(()=>window.__androidDispatch({id:window.feedSocket,origin:location.origin,kind:'message',data:JSON.stringify({type:'demand',epoch:'fixture',on:false})}));
 await onDemand.waitForFunction(()=>window.opened[0].stream.getTracks().every(track=>track.readyState==='ended'));
 assert.equal(await onDemand.evaluate(()=>window.prompts.filter(p=>p.action==='socket-close').length),0,'the feed stays connected with the camera off');
 assert.deepEqual(errors,[]);
 console.log('PASS: marked HTTP, Harness socket routing, and camera permission transitions');
}finally{await browser.close();}
