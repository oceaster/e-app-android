// THE APP'S OWN MEDIA AND MESSAGES on a phone's screen, over three pretend e-servers. The native half
// (Library.java) is stood in for here; it is tried for real on the emulator.
import {createServer} from 'node:http';
import {readFile} from 'node:fs/promises';
import {createRequire} from 'node:module';
import {resolve,extname} from 'node:path';
import assert from 'node:assert/strict';
const {chromium}=await import(process.env.PLAYWRIGHT_MODULE||'playwright');
const {TOKEN,household}=createRequire(import.meta.url)('./library-servers.cjs');
const {home,cloud,all}=await household();
const base=resolve('app/src/main/assets'),types={'.html':'text/html','.css':'text/css','.js':'text/javascript','.mjs':'text/javascript','.svg':'image/svg+xml'};
const files=createServer(async(req,res)=>{try{
 const path=resolve(base,'.'+new URL(req.url,'http://x').pathname);let data=await readFile(path);
 if(path.endsWith('/shell.html'))data=String(data).replace('<head>','<head><meta name="host-key" content="only-this-page">');
 res.setHeader('Content-Type',types[extname(path)]||'application/octet-stream');res.end(data);
}catch{res.statusCode=404;res.end();}});
await new Promise(done=>files.listen(0,'127.0.0.1',done));
// ── the native half, stood in for ──
const cookies=new Map(),kept=new Map(),uploads=new Map(),calls=[],music=[];let slots=[],hold=true;
const film=Buffer.from(Array.from({length:250000},(_,at)=>at*7%256)),fetched=new Map(),dropped=[];
const account={id:1,username:'tester',displayName:'Tester',passwordRequired:false,providers:[]};
async function ask(server,path,{method='GET',body,headers={}}={}){
 for(let hop=0;;hop++){
  const answer=await fetch(server+path,{method,body,redirect:'manual',headers:{'x-easter-desktop':'e-server/1','x-easter-desktop-request':'1',...(cookies.has(server)?{cookie:cookies.get(server)}:{}),...headers}});
  const set=answer.headers.get('set-cookie');if(set)cookies.set(server,set.split(';')[0]);
  if(answer.status===303&&hop<3)continue;
  return answer;
 }
}
async function native(op,p){
 calls.push(op);if(op==='playerMusic')music.push(p.music);
 if(op==='app')return {version:'9.8.7',update:false};
 if(op==='fetch'){
  const path=new URL(p.url).pathname;let body={},status=200;
  if(path.endsWith('/password/login'))body={account,session:{token:'android-session',expiresAt:new Date(Date.now()+3600000).toISOString()}};
  else if(path.endsWith('/accounts/me'))body={account};
  else if(path.endsWith('/instances'))body={instances:all.map(one=>({id:one.id,displayName:one.name,origin:one.origin.replace('http://127.0.0.1:','https://s')+'.example',domain:'x',role:'owner',rank:'owner',state:'active'}))};
  else if(path.endsWith('/connections'))body={connections:[]};
  else if(path.endsWith('/wake')){for(const one of all)if(path.includes('/'+one.id+'/'))one.asleep=false;body={state:'ready'};}
  else status=404;
  return {status,body:JSON.stringify(body)};
 }
 if(op==='libraryServers'){for(const one of p.servers)if(!slots.includes(one))slots.push(one);return Object.fromEntries(slots.map((one,at)=>[one,at]));}
 if(op==='libraryRead')return kept.get(p.server)||null;
 if(op==='libraryKeep'){kept.set(p.server,p.text);return true;}
 if(op==='libraryPart'){uploads.set(p.upload,Buffer.concat([uploads.get(p.upload)||Buffer.alloc(0),Buffer.from(p.data,'base64')]));return true;}
 if(op==='librarySend'){
  const answer=await ask(real(p.server),p.path,{method:p.method,body:p.upload?uploads.get(p.upload):p.body,headers:{...(p.type?{'content-type':p.type}:{}),...(p.company?{authorization:'Bearer '+TOKEN}:{})}});
  return {status:answer.status,body:await answer.text()};
 }
 // What Fetches.java does: the file, its state, and one part of it to a server.
 if(op==='libraryFetchJobs'){if(p.text){kept.set('jobs',p.text);return true;}return kept.get('jobs')||null;}
 if(op==='libraryFetchStart'){fetched.set(p.id,{state:'running',bytes:150000,total:film.length,name:'The Long/ Way.mp4',type:'video/mp4',size:150000});return true;}
 if(op==='libraryFetchState'){const one=fetched.get(p.id);if(!hold&&one.state==='running')Object.assign(one,{state:'done',bytes:film.length,size:film.length});return one;}
 if(op==='libraryFetchStop'||op==='libraryFetchDrop'){dropped.push(op+p.id);return true;}
 if(op==='libraryFetchKeep'){dropped.push('kept '+p.name);return true;}
 if(op==='libraryFetchSend'){const answer=await ask(real(p.server),p.path,{method:'PUT',body:film.subarray(p.from,p.from+p.size),headers:{'content-type':'application/octet-stream'}});return {status:answer.status,body:await answer.text()};}
 if(op==='connect')return true;
 return null;
}
const real=origin=>origin.replace(/^https:\/\/s(\d+)\.example$/,'http://127.0.0.1:$1');
const browser=await chromium.launch({headless:true,args:['--no-sandbox','--autoplay-policy=no-user-gesture-required','--mute-audio']});
try{
 const page=await browser.newPage({viewport:{width:360,height:740},userAgent:'Mozilla/5.0 (Linux; Android 16; Pixel 9) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/140.0.0.0 Mobile Safari/537.36'}),errors=[];page.on('pageerror',error=>errors.push(error.message));
 await page.exposeFunction('nativeHalf',async(key,op,payload)=>{assert.equal(key,'only-this-page',op);try{return {value:await native(op,JSON.parse(payload)),error:null};}catch(error){return {value:null,error:String(error.message)};}});
 await page.addInitScript(()=>{if(top===window)window.AndroidHost={call(key,id,op,payload){void window.nativeHalf(key,op,payload).then(answer=>window.__nativeReply(id,answer));}};});
 await page.route('https://library.easter.local/**',async route=>{
  const url=new URL(route.request().url()),at=/^\/at\/(\d+)(\/.*)$/.exec(url.pathname);
  if(at){const range=route.request().headers().range,answer=await ask(real(slots[at[1]]),at[2]+url.search,{headers:range?{range}:{}});return route.fulfill({status:answer.status,headers:Object.fromEntries([...answer.headers].filter(([name])=>/^(content-type|content-range|accept-ranges)$/.test(name))),body:Buffer.from(await answer.arrayBuffer())});}
  if(/^\/(api\/media\/(art|covers)|profiles)\//.test(url.pathname))return route.fulfill({status:404});
  const file=url.pathname.startsWith('/library/')?url.pathname:'/vendor/library'+url.pathname;
  try{await route.fulfill({status:200,contentType:types[extname(file)],headers:{'content-security-policy':"default-src 'none'; script-src 'self'; style-src 'self' 'unsafe-inline'; img-src 'self' data: blob:; media-src 'self' blob:; connect-src 'self' blob:; frame-src 'self'"},body:await readFile(base+file)});}catch{await route.fulfill({status:404});}
 });
 await page.goto(`http://127.0.0.1:${files.address().port}/shell.html`);
 await page.getByRole('textbox',{name:'Username or Email'}).fill('tester');await page.locator('input[type=password]').first().fill('not a real password');
 await page.getByRole('button',{name:'Sign in',exact:true}).click();await page.locator('#server-list button.server-connect').first().waitFor();
 for(const id of ['media-open','messages-open','servers-open','instance-create'])assert.equal(await page.locator('#'+id).isVisible(),true,id);
 assert.equal(await page.evaluate(()=>document.documentElement.scrollWidth>innerWidth),false,'the bar fits a narrow phone');
 await page.locator('#media-open').click();
 const shelf=page.frameLocator('#library iframe'),media=shelf.frameLocator('#media'),letters=shelf.frameLocator('#messages'),pad=shelf.locator('#server-pin-ask');
 const enter=async pin=>{for(const digit of pin)await pad.getByRole('button',{name:digit,exact:true}).click();await pad.locator('#pin-submit').click();};
 // A server without a PIN is here at once; the others once they are chosen.
 await shelf.locator('#sources-open').click();await page.screenshot({path:'build/android-sources-360.png'});await shelf.getByRole('button',{name:'Studio, up to date'}).waitFor();await shelf.locator('#sources-open').click();
 for(const [name,pin] of [['Home','1234'],['Cloud','9999']]){await shelf.locator('#sources-open').click();await shelf.locator('#sources-list button').filter({hasText:name}).click();await pad.locator('.pin-server').filter({hasText:name}).waitFor();await enter(pin);await shelf.locator('#sources-list button[data-live]').filter({hasText:name}).waitFor({state:'attached'});}
 await shelf.locator('#libraries [data-library=music]').click();
 for(const title of ['Paper Boats','Harbour Lights','Open Door'])await media.getByText(title).first().waitFor();
 assert.equal(await media.getByText('Secret holiday').count(),0);
 await page.screenshot({path:'build/android-media-360.png'});
 // Downloads: this phone fetches a link and the chosen server gets the file, whole. Video links are a server's work.
 await shelf.locator('#libraries [data-library=downloads]').click();
 const link=media.locator('#downloads-link'),row=name=>media.locator('#downloads .dl',{hasText:name}),go=media.getByRole('button',{name:'Download',exact:true});
 await media.locator('#library-with').selectOption({label:'This phone'});await media.locator('#library-to').selectOption({label:'Home'});
 await link.fill('https://files.example/film');await go.click();await row('The Long Way').getByText('Downloading, on this phone, for Home').waitFor();
 await page.screenshot({path:'build/android-downloads-360.png'});
 assert.equal(await media.locator('html').evaluate(one=>one.scrollWidth>innerWidth),false,'it fits a narrow phone');
 assert.equal(await shelf.locator('html').evaluate(one=>one.scrollWidth>innerWidth),false,'and so does what is above it');
 await row('The Long Way').getByRole('button',{name:/^Pause/}).click();await row('The Long Way').getByText('Paused, on this phone').waitFor();assert.ok(dropped.some(one=>one.startsWith('libraryFetchStop')));
 hold=false;await row('The Long Way').getByRole('button',{name:/^Continue/}).click();await row('The Long Way').getByText('In TV & Movies, ready to play').waitFor({timeout:15000});
 const [there]=home.uploads;assert.ok(Buffer.concat([1,2,3].map(number=>there.bytes[number])).equals(film));assert.match(there.path,/^movies\/[\da-f-]+\/The Long Way\.mp4$/);
 await media.locator('#library-to').selectOption({label:'Nowhere, keep it on this phone'});
 await link.fill('https://files.example/film');await go.click();await media.getByText('Saved in Downloads on this phone').waitFor({timeout:15000});assert.ok(dropped.includes('kept The Long Way.mp4'));
 for(const [url,why] of [['https://youtu.be/abc','A server downloads video links'],['http://files.example/a.mp4','Only secure links'],['magnet:?xt=urn:btih:aa','A server downloads torrents']]){await link.fill(url);await go.click();await media.locator('#downloads-error',{hasText:why}).waitFor();}
 await shelf.locator('#libraries [data-library=music]').click();
 // Music plays, says so to the phone, and a server's own page quiets it.
 await media.getByText('Open Door').first().click();
 await media.locator('audio').first().evaluate(async one=>{for(let i=0;i<80&&!(one.currentTime>0);i++)await new Promise(done=>setTimeout(done,100));if(!(one.currentTime>0))throw Error('not playing');});await page.screenshot({path:'build/android-music-bar-360.png'});
 assert.ok(calls.includes('libraryPlaying'));
 // An e-server's island is told of it and steers it, and what that server played goes on here (MainActivity, THE PLAYER).
 assert.ok(music.some(one=>one?.about?.title==='Open Door'&&!one.paused));
 const playing=()=>media.locator('audio').first().evaluate(one=>({on:!one.paused,at:one.currentTime,src:decodeURIComponent(one.src)})).catch(()=>({}));
 const soon=async(what,check)=>{for(let i=0;i<100;i++){if(check(await playing()))return;await new Promise(done=>setTimeout(done,100));}throw Error(what+': '+JSON.stringify(await playing()));};
 await page.evaluate(()=>window.__playerCommand('pause'));await soon('paused',one=>one.on===false);
 const boats=home.key('music/Harbour Lights.mp3');
 await page.evaluate(music=>window.__playerCommand('take',music),{key:boats,kind:'music',queue:[boats],mixed:true,position:5,paused:false,server:home.origin.replace('http://127.0.0.1:','https://s')+'.example'});
 await soon('handed over',one=>one.on&&one.src.includes('Harbour+Lights')&&one.at>=5);
 await page.screenshot({path:'build/android-handed-over-360.png'});
 // Behind an e-server's page nobody sees a PIN pad: a song that wants one is passed over.
 home.lock();await page.evaluate(()=>window.__playerCommand('behind',true));
 const met=await shelf.locator('body').evaluate(async()=>{const {server}=library.servers().find(one=>one.name==='Home');library.forget(server);const answer=await Promise.race([library.ensure(server,{timed:true}),new Promise(done=>setTimeout(()=>done('waiting'),3000))]);return [answer,document.getElementById('server-pin-ask')?.open===true];});
 assert.notEqual(met[0],'waiting');assert.notEqual(met[0],'open');assert.equal(met[1],false);
 await page.evaluate(()=>window.__playerCommand('behind',false));
 await media.getByText('Open Door').first().click();await soon('the first again',one=>one.on&&one.src.includes('Open+Door'));
 // Messages: one person, two servers; a file goes in parts. Back closes the chat, then leaves.
 await page.locator('#messages-open').click();
 await letters.getByTestId('ui-people-open-person:2').click();await letters.getByText('Hello from Home').waitFor();await letters.getByText('Hello from Cloud').last().waitFor();
 await letters.locator('[data-testid=ui-people-composer] textarea').fill('On my way');await letters.locator('[data-testid=ui-people-composer] textarea').press('Enter');
 await letters.getByText('On my way').last().waitFor();assert.ok(cloud.sent.some(one=>one.body==='On my way'));assert.ok(!home.sent.some(one=>one.body));
 await letters.locator('body').evaluate(()=>fetch('/v1/browser/messages/file?name=a.png&thread=person%3A2',{method:'POST',body:new Blob([new Uint8Array(1500000)],{type:'image/png'})}));
 assert.ok(cloud.sent.some(one=>one.size===1500000),'the whole file arrives');assert.ok(calls.filter(op=>op==='libraryPart').length>=2);
 await page.screenshot({path:'build/android-messages-360.png'});
 await page.evaluate(()=>window.__back());await letters.locator('.app-messages[data-view=list]').waitFor();
 await page.screenshot({path:'build/android-people-360.png'});
 await page.evaluate(()=>window.__back());await page.locator('#server-list button.server-connect').first().waitFor();
 // What plays is on every page, in one bar along the bottom that covers nothing; Back closes its player first.
 const island=page.locator('#shell-music');await island.getByText('Open Door').waitFor();
 assert.ok(await page.evaluate(()=>{const bar=document.getElementById('shell-music').getBoundingClientRect();return Math.abs(bar.bottom-innerHeight)<1&&bar.width===innerWidth&&document.documentElement.scrollWidth<=innerWidth;}));
 await page.screenshot({path:'build/android-island-360.png'});
 await page.locator('#messages-open').click();assert.ok(await page.evaluate(()=>document.getElementById('library').getBoundingClientRect().bottom<=document.getElementById('shell-music').getBoundingClientRect().top+1));
 await page.locator('.sf-music-open').click();await page.locator('#shell-music-player').waitFor();await page.screenshot({path:'build/android-player-360.png'});
 await page.evaluate(()=>window.__back());await page.locator('#shell-music-player').waitFor({state:'hidden'});assert.ok(await page.evaluate(()=>document.body.classList.contains('library-open')));
 // A film waits for the PIN; Back takes the pad away, and the film with it.
 for(const one of all)one.lock();
 await page.locator('#media-open').click();
 await shelf.locator('body').evaluate(()=>{for(const one of library.servers())library.forget(one.server);});
 await shelf.locator('#libraries [data-library=movies]').click();await media.getByRole('button',{name:/^\W*Play$/}).first().click();
 await pad.locator('.pin-server').filter({hasText:'Home'}).waitFor();await page.screenshot({path:'build/android-pin-360.png'});
 await page.evaluate(()=>window.__back());await media.locator('video').waitFor({state:'detached'});
 // What was kept belongs to its account: signing out leaves no page behind.
 await page.evaluate(()=>window.eServerSetup.signOut());await page.locator('#library iframe').waitFor({state:'detached'});assert.ok(calls.includes('clear'));
 assert.deepEqual(errors,[]);
 console.log('PASS: Media and Messages of three e-servers on a 360px phone, PINs, Back, and sign-out');
}finally{await browser.close();files.close();for(const one of all)one.close();}
