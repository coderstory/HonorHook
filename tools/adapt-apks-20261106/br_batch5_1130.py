#!/usr/bin/env python3
# 浏览器开屏广告逆向批 5：fv20 调度器全量 + BaseLauncherActivity/BrowserLifecycleObserver/ev20/kx20$f
import sys, os
sys.path.insert(0, 'tools')
from mtmcp import Apk

OUT = 'tools/adapt-apks-20261106/out-br1130'
os.makedirs(OUT, exist_ok=True)
apk = Apk('mt://installed-app/com.honor.browser')

def smali_full(cls, tag, max_chars=40000):
    p = os.path.join(OUT, tag)
    if os.path.exists(p):
        print('SKIP', tag); return
    loc = 'dex_class:%s' % cls
    chunks, line, col = [], 0, 0
    while True:
        ww = apk._call('mt_apk_read_text', {
            'locator': loc, 'limit': 2000, 'maxChars': max_chars,
            'startLine': line, 'startColumn': col})
        tw = (ww or {}).get('textWindow') or {}
        txt = tw.get('text')
        if txt is None:
            break
        chunks.append(txt)
        nl, nc = tw.get('nextLine'), tw.get('nextColumn')
        if nl is None and nc is None:
            break
        if (nl is not None and nl <= line) and (nc is None or nc <= col):
            break
        line = nl if nl is not None else line
        col = nc if nc is not None else 0
        if len(chunks) > 120:
            break
    text = ''.join(chunks)
    with open(p, 'w') as f: f.write(text)
    print('WROTE', tag, len(text))

def outline_java(java, tag):
    p = os.path.join(OUT, tag)
    if os.path.exists(p):
        print('SKIP', tag); return
    t = apk.outline(java)
    lines = ['source: %s | super: %s' % (t.get('source'), t.get('super'))]
    for m in t['methods']:
        lines.append('  %s | %s | %s' % (m['name'], m.get('access'), m.get('sig')))
    with open(p, 'w') as f: f.write('\n'.join(lines))
    print('WROTE', tag, len(lines))

smali_full('Lfv20;', 'fv20.smali.txt')
smali_full('Lkx20$f;', 'kx20-f.smali.txt')
smali_full('Lev20;', 'ev20.smali.txt')
outline_java('com.honor.browser.BaseLauncherActivity', 'BaseLauncherActivity.outline.txt')
outline_java('com.honor.browser.BrowserLifecycleObserver', 'BrowserLifecycleObserver.outline.txt')
outline_java('com.honor.browser.BrowserMainActivity', 'BrowserMainActivity.outline.txt')
print('DONE')
