import {createServer} from 'node:http';
import {readFile} from 'node:fs/promises';
import {resolve,extname} from 'node:path';
import assert from 'node:assert/strict';
const {chromium}=await import(process.env.PLAYWRIGHT_MODULE||'playwright');
const base=resolve('app/src/main/assets');
const server=createServer(async(req,res)=>{try{const path=resolve(base,'.'+new URL(req.url,'http://localhost').pathname);if(!path.startsWith(base+'/'))throw Error();const data=await readFile(path);res.setHeader('Content-Type',({'.mjs':'application/javascript','.js':'application/javascript','.css':'text/css','.svg':'image/svg+xml'}[extname(path)]||'text/html'));res.end(data);}catch{res.writeHead(404);res.end();}});
await new Promise(r=>server.listen(0,'127.0.0.1',r));
const browser=await chromium.launch({headless:true,args:['--no-sandbox']});
try{
 const page=await browser.newPage({viewport:{width:360,height:780}});const errors=[];page.on('pageerror',e=>errors.push(e.message));
 const host=()=>{const account={picture:'https://lh3.googleusercontent.com/fixture',id:999,username:'fixture-owner',displayName:'Fixture Owner',passwordRequired:false,providers:[]};let rows=[{id:'fixture-connection',origin:'https://fixture.example',label:'Fixture server'}];const instance={id:'fixture-instance',displayName:'Fixture instance',domain:'fixture.example',role:'owner',rank:'owner',ownerName:'Fixture Owner',plan:{key:'plus',name:'Plus'},usage:{aiUsedNano:2e9,aiTotalNano:8e9,storageUsed:5e9,storageTotal:5e10},state:'active'};const invited={id:'guild',displayName:'Guild',role:'pending',ownerName:'Ada',inviteId:'i1',state:'active'};let list=[instance,invited];
 window.AndroidHost={call(key,id,op,payload){const p=JSON.parse(payload);let value=null;
  if(op==='libraryServers')value=Object.fromEntries(p.servers.map((one,at)=>[one,at]));
  if(op==='picture')value='data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg==';
  if(op==='app')value={version:'9.8.7',update:false};
  if(op==='external')(window.opened??=[]).push(p.url);
  if(op==='applyUpdate')window.applied=(window.applied||0)+1;
  if(op==='probe')value={ok:sessionStorage.down!=='yes'};
  if(op==='restore'&&sessionStorage.signedIn)value={account,session:{token:'android-session',expiresAt:new Date(Date.now()+3600000).toISOString()}};
  if(op==='freshLaunch')value=sessionStorage.fresh==='yes';
  if(op==='connect'){sessionStorage.connected=(sessionStorage.connected||'')+p.origin+' ';value=true;}
  if(op==='fetch'){let body={providers:[]},status=200;const path=new URL(p.url).pathname;
   if(path.endsWith('/accounts/me'))body={account};
   else if(path.endsWith('/password/login')){if(JSON.parse(p.body).identifier==='fixture-owner')body={account,session:{token:'android-session',expiresAt:new Date(Date.now()+3600000).toISOString()}};else{body={error:'invalid_credentials'};status=401;}}
   else if(path.endsWith('/connections')){if(p.method==='POST'){const row={id:'added-fixture',...JSON.parse(p.body)};rows.push(row);body={connection:row};}else body={connections:rows};}
   else if(path.endsWith('/instances'))body={instances:list};
   else if(path.endsWith('/instances/guild/invitations')){const sent=JSON.parse(p.body);window.invitationCalls=[...(window.invitationCalls||[]),sent];if(sent.action==='accept')Object.assign(invited,{role:'member',rank:'user',domain:'guild.example',plan:{key:'basic',name:'Basic'}});body={ok:true};}
   else if(path.endsWith('/instances/fixture-instance')&&p.method==='PATCH'){Object.assign(instance,JSON.parse(p.body));body={instance};}
   else if(path.endsWith('/instance-plans'))body={configured:true,mode:'test',plans:[{key:'fixture',name:'Fixture plan',monthlyPence:3999,currency:'USD'}]};
   if(path.endsWith('/runtime'))body={runtime:{client_connections:2,active_turns:1},derived:{status:'serving'}};
   if(path.endsWith('/schedule')){if(p.method==='PUT')window.zoned=JSON.parse(p.body);body={zone:'UTC'};}
   if(path.endsWith('/billing')){status=404;body={error:'not_found'};}
   if(path.endsWith('/instances')&&sessionStorage.odd==='yes')body={};
   if(path.endsWith('/instances')&&sessionStorage.none==='yes')body={instances:[]};
   if((window.unstable||sessionStorage.cut==='yes')&&/instances|connections/.test(path)){status=503;body={error:'unavailable'};}
   value={status,body:JSON.stringify(body)};}
  const slow=op==='fetch'&&sessionStorage.slow&&new URL(p.url).pathname.endsWith('/accounts/me');
  const dropped=slow&&Number(sessionStorage.slow)>1;if(slow)sessionStorage.slow=Number(sessionStorage.slow)-1||'';
  setTimeout(()=>window.__nativeReply(id,dropped?{error:'dropped'}:{value,error:null}),slow?800:0);
 }};};
 await page.addInitScript(host);
 // A card beside the middle one is reached by turning to it, as a person does.
 const bring=async name=>{for(let i=0;i<9;i++){if(await page.locator('#server-list [aria-current] .server-name').textContent()===name)break;await page.locator('#carousel-bar button').last().click();}await page.waitForTimeout(900);};
 await page.goto(`http://127.0.0.1:${server.address().port}/shell.html`);
 await page.getByRole('textbox',{name:'Username or Email'}).waitFor();
 assert.equal(await page.locator('header.site-header').count(),1);
 assert.equal(await page.evaluate(()=>document.documentElement.scrollWidth>innerWidth),false,'screen must fit a narrow phone');
 await page.getByRole('textbox',{name:'Username or Email'}).fill('fixture-user');
 await page.locator('input[type=password]').first().fill('fixture-password');
 await page.getByRole('button',{name:'Sign in',exact:true}).click();
 await page.locator('#account-error').filter({hasText:/password|accepted|sign.in/i}).waitFor({timeout:10000});
 assert.deepEqual(errors,[]);await page.screenshot({path:'build/android-signin-360.png',fullPage:true});
 await page.getByRole('textbox',{name:'Username or Email'}).fill('fixture-owner');await page.locator('input[type=password]').first().fill('fixture-password');await page.getByRole('button',{name:'Sign in',exact:true}).click();
 await page.locator('#server-list .server-row:not(.twin) button.server-connect').waitFor();assert.equal(await page.locator('#server-list .server-row:not(.twin)').count(),2,'one server and one invitation');
 assert.match(await page.locator('[data-instance=fixture-instance]').innerText(),/Plus[\s\S]*Owner · Fixture Owner \(you\)/);assert.equal(await page.locator('[data-instance=fixture-instance] :is(.flag,.rank) svg').count(),2,'its region and its plan badge');
 assert.match(await page.locator('#servers-summary').innerText(),/^1 server, 1 awake$/);
 // A server's name is its owner's, set in that server's own Settings: the list offers no Rename.
 assert.equal(await page.locator('#server-list .server-rename').count(),0,'no rename on the list');
 assert.equal(await page.locator('#instance-create').isVisible(),true);assert.equal(await page.locator('#nodes-open').isVisible(),false,'a phone cannot be a node');
 assert.equal(await page.locator('#server-add').count(),0,'joining is by invitation only');
 await page.screenshot({path:'build/android-invitation-360.png',fullPage:true});
 await page.waitForTimeout(700);assert.equal(await page.locator('#server-list [aria-current] .server-name').textContent(),'Guild','a new invitation comes to the middle');await page.getByRole('button',{name:'Accept',exact:true}).click();await page.getByRole('button',{name:'Leave Guild',exact:true}).waitFor();
 assert.deepEqual(await page.evaluate(()=>window.invitationCalls),[{action:'accept',inviteId:'i1'}]);
 // An update that waits says so on the list, with the way to install it, and the version is the app's own.
 assert.equal(await page.locator('#version').textContent(),'9.8.7 Android');
 assert.equal(await page.locator('#update-ready').isVisible(),false);
 await page.evaluate(()=>window.__appState({version:'9.8.7',update:true}));
 assert.equal(await page.locator('#update-ready').isVisible(),true);
 assert.ok((await page.locator('#update-ready').boundingBox()).y<(await page.locator('#server-list').boundingBox()).y,'above the list');
 await page.screenshot({path:'build/android-update-360.png',fullPage:true});
 await page.getByRole('button',{name:'Install now and close e-app'}).click();assert.equal(await page.evaluate(()=>window.applied),1);
 await page.evaluate(()=>window.__appState({version:'9.8.7',update:false}));assert.equal(await page.locator('#update-ready').isVisible(),false);
 await bring(await page.locator('[data-instance=fixture-instance] .server-name').textContent());
 // The APK sells nothing itself: its plan and card buttons open the website's account page.
 await page.evaluate(()=>{window.opened=[];});
 await page.locator('#instance-create').click();await page.locator('.server-plan').first().click();await page.locator('.server-card').first().click();
 assert.deepEqual(await page.evaluate(()=>window.opened),['buy','servers','servers'].map(view=>'https://easter.company/account/servers/#'+view));
 assert.equal(await page.locator('#create-instance-view').isVisible(),false);assert.equal(await page.locator('#change-plan-view').isVisible(),false);
 assert.equal(await page.locator('#plans-elsewhere').isVisible(),false);
 await page.locator('#account-pill .web-account-face.has-picture').waitFor();
 // ONE SERVER IS A CARD, SWIPED THROUGH WITH A FINGER (Owen, 2026-12-31). The list goes round.
 const middle=()=>page.evaluate(()=>{const c=document.querySelector('#server-list [aria-current]'),r=c.getBoundingClientRect();return {name:c.querySelector('.server-name').textContent,off:Math.abs(r.left+r.width/2-innerWidth/2)};});
 const touch=await page.context().newCDPSession(page);await touch.send('Emulation.setTouchEmulationEnabled',{enabled:true});
 const swipe=async(dx,dy=0)=>{const box=await page.locator('#server-list').boundingBox(),x=180-dx/2,y=box.y+90;
  await touch.send('Input.dispatchTouchEvent',{type:'touchStart',touchPoints:[{x,y}]});
  for(let i=1;i<=8;i++){await touch.send('Input.dispatchTouchEvent',{type:'touchMove',touchPoints:[{x:x+dx*i/8,y:y+dy*i/8}]});await page.waitForTimeout(16);}
  await touch.send('Input.dispatchTouchEvent',{type:'touchEnd',touchPoints:[]});await page.waitForTimeout(900);};
 const first=await middle();assert.ok(first.off<1);
 await swipe(-140);const second=await middle();assert.notEqual(second.name,first.name);assert.ok(second.off<1);
 await swipe(-140);assert.equal((await middle()).name,first.name,'and round to the first again');
 await swipe(8,-120);assert.equal((await middle()).name,first.name,'scrolling the page turns nothing');
 await touch.send('Emulation.setTouchEmulationEnabled',{enabled:false});await page.evaluate(()=>scrollTo(0,0));
 await page.screenshot({path:'build/android-cards-360.png'});
 // The same servers as a list, remembered on this phone, with the same actions.
 await page.locator('#layout-switch').click();await page.locator('#server-rack .unit').first().waitFor();
 assert.equal(await page.locator('#server-list .server-row:not(.twin)').count(),0);assert.equal(await page.locator('#server-rack .unit').count(),2);
 assert.equal(await page.evaluate(()=>localStorage.getItem('e-server-layout')),'list');
 const unit=page.locator('.unit[data-server=fixture-instance]');
 assert.equal(await unit.locator('.face .server-connect').isEnabled(),true);
 if(await unit.locator('.pull').getAttribute('aria-expanded')!=='true')await unit.locator('.pull').click();
 await unit.locator('.server-delete').waitFor();assert.match(await unit.innerText(),/Awake[\s\S]*People connected\s*2/);
 assert.equal(await page.evaluate(()=>document.documentElement.scrollWidth>innerWidth),false,'the list fits a narrow phone');
 await page.screenshot({path:'build/android-list-360.png',fullPage:true});
 await page.evaluate(()=>{window.opened=[];});await unit.locator('.server-plan').click();assert.equal((await page.evaluate(()=>window.opened)).length,1);
 await page.locator('#layout-switch').click();await page.locator('#server-list .server-row:not(.twin)').first().waitFor();
 // An unstable connection disables what it must; nothing leaves the screen.
 const rows=await page.locator('#server-list .server-row:not(.twin)').count();
 await page.evaluate(()=>{window.unstable=true;return window.eServerSetup.refresh();});
 assert.equal(await page.locator('#instance-create').isVisible(),true);assert.equal(await page.locator('#instance-create').isDisabled(),true);
 assert.equal(await page.locator('#server-list .server-row:not(.twin)').count(),rows);
 assert.equal(await page.locator('.server-delete').first().isDisabled(),true);
 await page.evaluate(()=>{window.unstable=false;return window.eServerSetup.refresh();});
 assert.equal(await page.locator('#instance-create').isEnabled(),true);assert.equal(await page.locator('.server-delete').first().isEnabled(),true);
 // Auto Join: choosing it never connects; only a fresh launch that signed itself in does.
 const auto=page.locator('#server-list .server-row:not(.twin)').first().locator('.server-auto-join');
 assert.equal(await auto.textContent(),'Auto Join');await auto.click();
 const off=page.locator('.server-row:not(.twin) .server-auto-join[data-on=true]');await off.waitFor();
 assert.equal(await off.textContent(),'Disable');assert.equal(await off.locator('svg').count(),1);
 const box=await off.boundingBox(),row=await page.locator('#server-list .server-actions').first().boundingBox();
 assert.ok(box.x>=row.x&&box.x+box.width<=row.x+row.width&&box.y>=row.y&&box.y+box.height<=row.y+row.height,'auto join sits within the actions');
 assert.equal(await page.evaluate(()=>document.documentElement.scrollWidth>innerWidth),false,'the actions wrap rather than scroll');
 await page.screenshot({path:'build/android-autojoin-360.png',fullPage:true});
 const connected=()=>page.evaluate(()=>sessionStorage.connected||'');
 const relaunch=async fresh=>{await page.evaluate(f=>{sessionStorage.signedIn='yes';sessionStorage.connected='';sessionStorage.fresh=f;},fresh);await page.reload();await off.waitFor();};
 assert.equal(await connected(),'');
 await relaunch('yes');assert.equal((await connected()).trim(),'https://fixture.example');
 await page.evaluate(()=>{sessionStorage.down='yes';});await relaunch('yes');assert.equal(await connected(),'','a server that does not answer leaves the list');await page.evaluate(()=>{sessionStorage.down='';});
 await relaunch('no');assert.equal(await connected(),'','a recreated view stays on the list');
 // The list never says "none" unless the service did. The last known list is there at once.
 const look=()=>page.evaluate(()=>({state:document.querySelector('#client-servers').dataset.state,empty:!document.querySelector('#servers-empty').hidden,rows:document.querySelectorAll('.server-row:not(.twin)').length,old:document.querySelector('#instances-error').hidden?'':document.querySelector('#instances-error-text').textContent}));
 const reopen=async set=>{await page.evaluate(values=>{for(const [key,value] of Object.entries(values))sessionStorage[key]=value;},set);await page.reload();};
 const watchEmpty=()=>page.addInitScript(()=>{document.addEventListener('DOMContentLoaded',()=>new MutationObserver(()=>{const empty=document.querySelector('#servers-empty'),pane=document.querySelector('#client-servers');if(empty&&!empty.hidden&&!pane.hidden)window.saidEmpty=true;}).observe(document.body,{subtree:true,attributes:true,childList:true}));});
 await watchEmpty();
 const known=(await look()).rows;assert.ok(known>0);
 await reopen({cut:'yes',signedIn:'yes',fresh:'no'});await page.locator('#instances-error').waitFor();
 let seen=await look();assert.equal(seen.rows,known,'the saved list survives a service that cannot be reached');assert.match(seen.old,/could not be updated/);
 assert.equal(await page.locator('.server-connect:not(:disabled)').count()>0,true);
 await page.screenshot({path:'build/android-saved-360.png',fullPage:true});
 assert.equal(await page.evaluate(()=>!!window.saidEmpty),false);
 await page.evaluate(()=>localStorage.removeItem('e-servers'));await reopen({cut:'',odd:'yes'});
 await page.locator('#servers-error').waitFor();seen=await look();assert.deepEqual([seen.state,seen.empty],['error',false],'an unreadable answer is a failure');
 assert.equal(await page.evaluate(()=>!!window.saidEmpty),false);
 await reopen({odd:'',none:'yes'});await page.locator('#servers-empty').waitFor();assert.equal((await look()).state,'empty');
 await reopen({none:''});await off.waitFor();
 // A slow or dropped restore is a wait, never a sign-in form.
 await page.evaluate(()=>{sessionStorage.slow='3';sessionStorage.signedIn='yes';});
 await page.reload();await page.locator('#account-panel[data-busy=true]').waitFor();
 assert.equal(await page.locator('#account-root').isVisible(),false);
 for(let i=0;i<200&&!await off.isVisible();i++){assert.equal(await page.locator('#account-root').isVisible(),false,'no sign-in form while restoring');await page.waitForTimeout(50);}
 await off.waitFor();
 await off.click();await page.waitForFunction(()=>!document.querySelector('.server-row:not(.twin) .server-auto-join[data-on=true]'));
 assert.equal(await page.evaluate(()=>localStorage.getItem('auto-join')),'{}');
 assert.deepEqual(errors,[]);assert.equal(await page.evaluate(()=>document.documentElement.scrollWidth>innerWidth),false);await page.screenshot({path:'build/android-servers-360.png',fullPage:true});
 // GOOGLE PLAY'S EDITION: nothing to buy, change or pay for, for an owner as for a member, and no link to where one could.
 const agent=await page.evaluate(()=>navigator.userAgent);
 const store=await browser.newPage({viewport:{width:360,height:780},userAgent:agent+' EasterAndroid/0.1.0 EasterStore/play'});store.on('pageerror',e=>errors.push(e.message));
 await store.addInitScript(host);await store.addInitScript(()=>{sessionStorage.signedIn='yes';sessionStorage.fresh='no';});
 await store.goto(`http://127.0.0.1:${server.address().port}/shell.html`);await store.locator('.server-row:not(.twin) .server-delete').waitFor();
 for(const sold of ['#instance-create','.server-plan','.server-card'])assert.equal(await store.locator(sold).first().isVisible(),false,sold);
 assert.equal(await store.locator('#servers-open').isVisible(),true);
 assert.equal(await store.locator('#plans-elsewhere').isVisible(),true);
 const said=await store.locator('#client-servers').innerText();
 assert.doesNotMatch(said,/\$|create|upgrade|website|payment method|buy/i);
 await store.locator('#layout-switch').click();const kept=store.locator('.unit').first();await kept.waitFor();
 if(await kept.locator('.pull').getAttribute('aria-expanded')!=='true')await kept.locator('.pull').click();
 await kept.locator('.server-delete').waitFor();
 for(const sold of ['.server-plan','.server-card'])assert.equal(await kept.locator(sold).isVisible(),false,sold);
 assert.doesNotMatch(await store.locator('#client-servers').innerText(),/\$|cost|bill|upgrade|website|payment method|buy/i,'nor in the list');
 assert.equal(await store.evaluate(()=>document.documentElement.scrollWidth>innerWidth),false);
 const asks=await store.locator('#server-list .server-row').boundingBox();assert.ok(asks.x>=12&&asks.x+asks.width<=348,'an invitation above the list keeps the column');
 await store.screenshot({path:'build/android-play-360.png',fullPage:true});
 await store.evaluate(()=>{sessionStorage.none='yes';});await store.reload();await store.locator('#servers-empty').waitFor();
 assert.doesNotMatch(await store.locator('#client-servers').innerText(),/create|buy/i);assert.equal(await store.locator('#plans-elsewhere').isVisible(),false);
 assert.deepEqual(errors,[]);
 console.log('PASS: 360px sign-in, refusal, sign-in success, merged instances, no rename, invitation, plans, no overflow or page exceptions');
}finally{await browser.close();server.close();}
