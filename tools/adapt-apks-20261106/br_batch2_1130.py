#!/usr/bin/env python3
# 浏览器开屏广告逆向批 2：全量拉取 provider 链 smali（obtainSplash 搜索已定位真实类名）
import sys, os, time
sys.path.insert(0, 'tools')
from mtmcp import Apk

OUT = 'tools/adapt-apks-20261106/out-br1130'
os.makedirs(OUT, exist_ok=True)
apk = Apk('mt://installed-app/com.honor.browser')

def smali_full(cls, tag, max_chars=40000):
    """分页拉全量 smali（read_text 的响应在 textWindow 里，翻页键 nextLine/nextColumn/totalLineCount）。"""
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
            break  # 没有下一页
        if (nl is not None and nl <= line) and (nc is None or nc <= col):
            break  # 防死循环
        line = nl if nl is not None else line
        col = nc if nc is not None else 0
        if len(chunks) > 80:
            break
    text = ''.join(chunks)
    with open(p, 'w') as f: f.write(text)
    print('WROTE', tag, len(text))

def outline(cls, tag):
    p = os.path.join(OUT, tag)
    if os.path.exists(p):
        print('SKIP', tag); return
    t = apk.outline(cls)  # wrapper 吃 JAVA 名；cls 传 java 全名
    lines = ['source: %s | super: %s' % (t.get('source'), t.get('super'))]
    for m in t['methods']:
        lines.append('  %s | %s | %s' % (m['name'], m.get('access'), m.get('sig')))
    with open(p, 'w') as f: f.write('\n'.join(lines))
    print('WROTE', tag, len(lines))

# 关键类全量（provider 接口 + 两个实现 + 工厂 + 请求 bean + Activity）
smali_full('Lcom/honor/browser/services/advertisement/provider/ISplashAdProvider;', 'ISplashAdProvider.smali.txt')
smali_full('Liv20;', 'iv20.smali.txt')
smali_full('Lp9t;', 'p9t.smali.txt')
smali_full('Lkx20;', 'kx20.smali.txt')
smali_full('Lcom/honor/browser/advertisement/activity/SplashAdvertisementActivity;', 'SplashAdvertisementActivity.smali.txt')

# 大纲（调用方工厂 + 主 Activity 的调度链）——outline wrapper 吃 JAVA 名
outline('com.honor.browser.services.advertisement.provider.ISplashProvider', 'ISplashProvider.outline.txt')
outline('com.honor.browser.services.advertisement.provider.ISplashAdProvider$DefaultImpls', 'ISplashAdProvider-DefaultImpls.outline.txt')
outline('com.honor.browser.services.config.bean.AdConfigKt', 'AdConfigKt.outline.txt')
print('DONE')
