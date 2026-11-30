#!/usr/bin/env python3
# 浏览器开屏广告逆向批 1：定位 provider 链关键类（host 3.10.1.303 命名，MT 读实装 APK 即现版本验证）
# 输出 tools/adapt-apks-20261106/out-br1130/。可重跑（SKIP 已存在）。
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

# 1) 类名/接口名定位（未混淆名）
for q, tag in [('SplashAdvertisement', 'names-splashadv'),
               ('ISplashAdProvider', 'names-isplashprovider'),
               ('FeedAdRootFrameLayout', 'names-feedadroot'),
               ('AdvertisementServiceImpl', 'names-adsvcimpl')]:
    try:
        res = '\n'.join(str(l) for l in apk.search('dex_names', q, limit=50))
        w(tag + '.txt', res)
    except Exception as e:
        print('ERR names', q, e)

# 2) 混淆链类大纲
for cls in ['Lfv20;', 'Lqv0;', 'Liv20;', 'Lp9t;', 'Lkx20;', 'Lvv20;', 'Lrq0;', 'Lra1;']:
    try:
        t = apk.outline(cls)
        lines = ['source: %s | super: %s' % (t.get('source'), t.get('super'))]
        for m in t['methods']:
            lines.append('  %s | %s | %s' % (m['name'], m.get('access'), m.get('sig')))
        w(cls.strip(';').lstrip('L') + '.outline.txt', '\n'.join(lines))
    except Exception as e:
        print('ERR outline', cls, e)

# 3) obtainSplash 全文搜索（接口+实现+调用点）
try:
    res = '\n'.join(str(l) for l in apk.search('smali', 'obtainSplash', limit=60))
    w('smaliq-obtainsplash.txt', res)
except Exception as e:
    print('ERR smaliq', e)

# 4) 场景 key 串 + 广告超时相关
for q, tag in [('ad_splash_operation', 'strings-adsplashop'),
               ('splash_ad_timeout', 'strings-splashtimeout'),
               ('SplashAdLoad', 'names-splashadload')]:
    try:
        res = '\n'.join(str(l) for l in apk.search('dex_strings' if 'strings' in tag else 'dex_names', q, limit=30))
        w(tag + '.txt', res)
    except Exception as e:
        print('ERR search', q, e)

print('DONE')
