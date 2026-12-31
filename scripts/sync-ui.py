#!/usr/bin/env python3
"""Vendor the desktop UI and transport contracts from an explicit local checkout.

`--check` writes nothing: it fails and names the files when this app's copy is not the desktop's."""
import pathlib
import shutil
import sys
import hashlib
import filecmp
import tempfile
check = '--check' in sys.argv
args = [value for value in sys.argv[1:] if value != '--check']
source = pathlib.Path(args[0] if args else '/root/e-app')
shipped = target = pathlib.Path(__file__).resolve().parents[1]/'app/src/main/assets'
if check:
    if not source.is_dir():
        print('No desktop e-app checkout here: design check skipped.')
        raise SystemExit(0)
    scratch = tempfile.TemporaryDirectory()
    target = pathlib.Path(scratch.name)
for name in ['shell.html','shell.mjs','setup-account.mjs','theme-shell.js','app-bar.css','shell.css','shell-bar-adapter.css','connections.css','asleep-screen.js','library-frame.mjs','island.mjs','carousel.mjs','island.css']:
    shutil.copy2(source/'desktop'/name,target/name)
# Copied whole: a file the desktop no longer has does not stay here.
for name in ['vendor','library']:
    shutil.rmtree(target/name,ignore_errors=True)
    shutil.copytree(source/'desktop'/name,target/name)
for name in ['company','connections','instances']:
    text=(source/f'desktop/{name}.cjs').read_text()
    text=text.replace("const {serverOrigin}=require('./security.cjs');", "import {serverOrigin} from './android-security.mjs';")
    text=text.replace('module.exports={','export {')
    (target/f'{name}.mjs').write_text(text)
html=(target/'shell.html').read_text().replace("script-src 'self';", "script-src 'self';").replace('<script src="theme-shell.js">','<link rel="stylesheet" href="android-shell.css"><script src="android-bridge.js"></script><script src="theme-shell.js">')
(target/'shell.html').write_text(html)
# The pretend e-servers of the desktop's library journey are this app's too (tests/library.mjs).
servers=pathlib.Path(__file__).resolve().parents[1]/'tests/library-servers.cjs'
if check and not (servers.is_file() and filecmp.cmp(source/'tests/library-servers.cjs',servers,shallow=False)):
    raise SystemExit('Behind desktop e-app, run python3 scripts/sync-ui.py: tests/library-servers.cjs')
if not check:
    shutil.copy2(source/'tests/library-servers.cjs',servers)
if check:
    stale=sorted(str(p.relative_to(target)) for p in target.rglob('*') if p.is_file()
                 and not ((shipped/p.relative_to(target)).is_file() and filecmp.cmp(p,shipped/p.relative_to(target),shallow=False)))
    if stale:
        raise SystemExit('Behind desktop e-app, run python3 scripts/sync-ui.py:\n  '+'\n  '.join(stale))
    print('PASS: the shared screens are the desktop e-app\'s own')
    raise SystemExit(0)
revision=__import__('subprocess').check_output(['git','-C',str(source),'rev-parse','HEAD'],text=True).strip()
(target/'UPSTREAM.txt').write_text(f'e-app {revision}\nShared UI and transports copied by scripts/sync-ui.py. Android bridge and host are maintained here.\n')
files=sorted(p for p in target.rglob('*') if p.is_file() and p.name!='SHA256SUMS')
(target/'SHA256SUMS').write_text(''.join(f'{hashlib.sha256(p.read_bytes()).hexdigest()}  {p.relative_to(target)}\n' for p in files))
