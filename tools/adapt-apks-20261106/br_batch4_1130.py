#!/usr/bin/env python3
# 浏览器开屏广告逆向批 4：找 requestSplash/obtainSplash 的调用方 + 冷启动 in-window splash 链
import sys, os
sys.path.insert(0, 'tools')
from mtmcp import Apk

OUT = 'tools/adapt-apks-20261106/out-br1130'
os.makedirs(OUT, exist_ok=True)
apk = Apk('mt://installed-app/com.honor.browser')

def w(name, text):
    p = os.path.join(OUT, name)
    if os.path.exists(p):
        print('SKIP', name); return
    with open(p, 'w') as f: f.write(text)
    print('WROTE', name, len(text))

def smaliq(q, tag, prefix='', limit=60):
    try:
        res = '\n'.join(str(l) for l in apk.search('smali', q, limit=limit, prefix=prefix))
        w(tag, res)
    except Exception as e:
        print('ERR smaliq', q, e)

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
        if len(chunks) > 80:
            break
    text = ''.join(chunks)
    with open(p, 'w') as f: f.write(text)
    print('WROTE', tag, len(text))

# 1) requestSplash$default / requestSplash 调用方（排除 kx20/接口自身）
smaliq('Lkx20;->requestSplash', 'smaliq-call-requestsplash.txt')
smaliq('SplashAdvertisementActivity;', 'smaliq-splashadv-refs.txt', limit=80)

# 2) 冷启动 in-window splash：垫 view 的类（doc 记 vv20）+ "splashView"
smaliq('vv20', 'smaliq-vv20.txt', limit=40)
smaliq('BROWSER_SPLASH', 'smaliq-browser-splash-tag.txt', limit=80)

# 3) fv20 是否还存在（doc 记的调度类名）
smaliq('Lfv20;->', 'smaliq-fv20.txt', limit=40)

# 4) kx20 内部协程（obtainSplash 的 wrapper 逻辑 + 失败分发）
smali_full('Lkx20$c;', 'kx20-c.smali.txt')
smali_full('Lkx20$e;', 'kx20-e.smali.txt')
print('DONE')
