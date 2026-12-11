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
 await page.addInitScript(()=>{const account={id:999,username:'fixture-owner',displayName:'Fixture Owner',passwordRequired:false,providers:[]};let rows=[{id:'fixture-connection',origin:'https://fixture.example',label:'Fixture server'}];const instance={id:'fixture-instance',displayName:'Fixture instance',domain:'fixture.example',role:'owner',state:'active'};
 window.AndroidHost={call(id,op,payload){const p=JSON.parse(payload);let value=null;
  if(op==='probe')value={ok:true};
  if(op==='restore'&&sessionStorage.signedIn)value={account,session:{token:'android-session',expiresAt:new Date(Date.now()+3600000).toISOString()}};
  if(op==='freshLaunch')value=sessionStorage.fresh==='yes';
  if(op==='connect'){sessionStorage.connected=(sessionStorage.connected||'')+p.origin+' ';value=true;}
  if(op==='fetch'){let body={providers:[]},status=200;const path=new URL(p.url).pathname;
   if(path.endsWith('/accounts/me'))body={account};
   else if(path.endsWith('/password/login')){if(JSON.parse(p.body).identifier==='fixture-owner')body={account,session:{token:'android-session',expiresAt:new Date(Date.now()+3600000).toISOString()}};else{body={error:'invalid_credentials'};status=401;}}
   else if(path.endsWith('/connections')){if(p.method==='POST'){const row={id:'added-fixture',...JSON.parse(p.body)};rows.push(row);body={connection:row};}else body={connections:rows};}
   else if(path.endsWith('/instances'))body={instances:[instance]};
   else if(path.endsWith('/instances/fixture-instance')&&p.method==='PATCH'){Object.assign(instance,JSON.parse(p.body));body={instance};}
   else if(path.endsWith('/instance-plans'))body={configured:true,mode:'test',plans:[{key:'fixture',name:'Fixture plan',monthlyPence:3999,currency:'USD'}]};
   value={status,body:JSON.stringify(body)};}
  setTimeout(()=>window.__nativeReply(id,{value,error:null}),0);
 }};});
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
 await page.locator('#server-list .server-connect').waitFor();assert.equal(await page.locator('#server-list .server-connect').count(),1,'connection and owned instance share one row');
 await page.getByRole('button',{name:'Rename Fixture instance',exact:true}).click();await page.locator('#rename-name').fill('Renamed instance');await page.getByRole('button',{name:'Save name',exact:true}).click();await page.getByRole('button',{name:'Rename Renamed instance',exact:true}).waitFor();
 await page.locator('#server-add').click();await page.locator('#add-origin').fill('https://second-fixture.example');await page.locator('#add-name').fill('Second fixture');await page.locator('#add-submit').click();await page.getByRole('button',{name:'Remove Second fixture',exact:true}).waitFor();
 await page.locator('#instance-create').click();await page.locator('#plan-list input[type=radio]').waitFor();assert.equal(await page.locator('#create-submit').isEnabled(),true);await page.locator('#create-cancel').click();
 // Auto Join: choosing it never connects; only a fresh launch that signed itself in does.
 const auto=page.locator('#server-list .server-row').first().locator('.server-auto-join');
 assert.equal(await auto.textContent(),'Auto Join');await auto.click();
 const off=page.locator('.server-auto-join[data-on=true]');await off.waitFor();
 assert.equal(await off.textContent(),'Disable');assert.equal(await off.locator('svg').count(),1);
 const box=await off.boundingBox(),row=await page.locator('#server-list .server-actions').first().boundingBox();
 assert.ok(row.x+row.width-box.x-box.width<16&&Math.abs(box.y-row.y)<8,'auto join sits at the right end of the same row');
 await page.screenshot({path:'build/android-autojoin-360.png',fullPage:true});
 const connected=()=>page.evaluate(()=>sessionStorage.connected||'');
 const relaunch=async fresh=>{await page.evaluate(f=>{sessionStorage.signedIn='yes';sessionStorage.connected='';sessionStorage.fresh=f;},fresh);await page.reload();await off.waitFor();};
 assert.equal(await connected(),'');
 await relaunch('yes');assert.equal((await connected()).trim(),'https://fixture.example');
 await relaunch('no');assert.equal(await connected(),'','a recreated view stays on the list');
 await off.click();await page.waitForFunction(()=>!document.querySelector('.server-auto-join[data-on=true]'));
 assert.equal(await page.evaluate(()=>localStorage.getItem('auto-join')),'{}');
 assert.deepEqual(errors,[]);assert.equal(await page.evaluate(()=>document.documentElement.scrollWidth>innerWidth),false);await page.screenshot({path:'build/android-servers-360.png',fullPage:true});
 console.log('PASS: 360px sign-in, refusal, sign-in success, merged instances, rename, add server, plans, no overflow or page exceptions');
}finally{await browser.close();server.close();}
