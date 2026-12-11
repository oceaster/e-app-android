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
  const s=new WebSocket('wss://fixture.example/_agent-harness/ws');window.__androidDispatch({id:s.id,kind:'open',data:''});s.send('fixture-message');await s._queue;
  let incoming;s.onmessage=e=>incoming=e.data;window.__androidDispatch({id:s.id,kind:'message',data:'fixture-reply'});
  let foreign=false;try{new WebSocket('wss://other.example/socket');}catch(e){foreign=e.name==='SecurityError';}
  s.close();return {incoming,foreign,readyState:s.readyState,operations:prompts.map(p=>p.action),sent:prompts.find(p=>p.action==='socket-send').data};
 });
 assert.equal(result.incoming,'fixture-reply');assert.equal(result.foreign,true);assert.equal(result.sent,'fixture-message');assert.equal(result.readyState,2);assert.deepEqual(result.operations,['socket-open','socket-send','socket-close']);assert.deepEqual(errors,[]);
 console.log('PASS: marked fetch/XHR, socket open/send/receive/close, foreign socket refused, no page exceptions');
}finally{await browser.close();}
