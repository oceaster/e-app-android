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
 console.log('PASS: marked fetch/XHR, socket lifecycle, foreign socket refused, and Harness frames relayed across TLS ports');
}finally{await browser.close();}
