#!/usr/bin/env python3
"""Vendor the desktop UI and transport contracts from an explicit local checkout."""
import pathlib
import shutil
import sys
import hashlib
source = pathlib.Path(sys.argv[1] if len(sys.argv)>1 else '/root/e-app')
target = pathlib.Path(__file__).resolve().parents[1]/'app/src/main/assets'
for name in ['shell.html','shell.mjs','setup-account.mjs','theme-shell.js','app-bar.css','shell.css','shell-bar-adapter.css','connections.css']:
    shutil.copy2(source/'desktop'/name,target/name)
shutil.copytree(source/'desktop/vendor',target/'vendor',dirs_exist_ok=True)
for name in ['company','connections','instances']:
    text=(source/f'desktop/{name}.cjs').read_text()
    text=text.replace("const {serverOrigin}=require('./security.cjs');", "import {serverOrigin} from './android-security.mjs';")
    text=text.replace('module.exports={','export {')
    (target/f'{name}.mjs').write_text(text)
html=(target/'shell.html').read_text().replace("script-src 'self';", "script-src 'self';").replace('<script src="theme-shell.js">','<script src="android-bridge.js"></script><script src="theme-shell.js">')
(target/'shell.html').write_text(html)
revision=__import__('subprocess').check_output(['git','-C',str(source),'rev-parse','HEAD'],text=True).strip()
(target/'UPSTREAM.txt').write_text(f'e-app {revision}\nShared UI and transports copied by scripts/sync-ui.py. Android bridge and host are maintained here.\n')
files=sorted(p for p in target.rglob('*') if p.is_file() and p.name!='SHA256SUMS')
(target/'SHA256SUMS').write_text(''.join(f'{hashlib.sha256(p.read_bytes()).hexdigest()}  {p.relative_to(target)}\n' for p in files))
