#!/usr/bin/env python3
# 浏览器开屏广告逆向批 3：ISplashLoadListener 接口 + Activity$d 监听器实现 + kx20 大纲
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
        w = apk._call('mt_apk_read_text', {
            'locator': loc, 'limit': 2000, 'maxChars': max_chars,
            'startLine': line, 'startColumn': col})
        tw = (w or {}).get('textWindow') or {}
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

smali_full('Lcom/honor/browser/services/advertisement/ISplashLoadListener;', 'ISplashLoadListener.smali.txt')
smali_full('Lcom/honor/browser/advertisement/activity/SplashAdvertisementActivity$d;', 'Activity-d.smali.txt')
print('DONE')
