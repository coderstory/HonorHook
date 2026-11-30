#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""appmarket 16.1.12.303 批量逆向（单 workspace 会话）。

为什么单脚本：mtmcp.py CLI 每次调用都 workspace_open + session_create（实测 ~75s/次），
13 个挂载点重定位要十几次查询 —— 开一次会话跑完全部。
输出：tools/adapt-apks-20261106/out-1203/（outline 全量 / 搜索命中）。
"""
import os
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, os.path.dirname(HERE))  # tools/
from mtmcp import Apk  # noqa: E402

OUT = os.path.join(HERE, "out-1203")
os.makedirs(OUT, exist_ok=True)

apk = Apk("mt://installed-app/com.hihonor.appmarket")

CLASSES = [
    "com.hihonor.appmarket.operation.toolpage.ToolPageActivityPopDialog",
    "com.hihonor.appmarket.operation.FloatingPushHandler",
    "com.hihonor.appmarket.search.adapter.AssSearchResultAdapter",
    "com.hihonor.appmarket.module.main.adapter.CommAssAdapter",
    "com.hihonor.appmarket.mine.MarketManageFragment",
    "com.hihonor.appmarket.mine.viewmodel.MarketManageViewModel",
    "com.hihonor.appmarket.search.model.SearchActivationViewModel",
    "com.hihonor.appmarket.search.fragment.SearchActivationFragment",
    "com.hihonor.appmarket.search.adapter.AssSearchActivationAdapter",
    "com.hihonor.appmarket.base.support.push.honor.AppMarketPushMessageService",
]
for cls in CLASSES:
    safe = cls.replace(".", "-")
    path = f"{OUT}/{safe}.outline.txt"
    if os.path.exists(path):
        print("SKIP (exists)", cls)
        continue
    try:
        d = apk.outline(cls)
        with open(path, "w") as f:
            f.write("source: %s | super: %s\n" % (d.get("source"), d.get("super")))
            for m in d["methods"]:
                f.write("  %s | %s | %s\n" % (m["name"], m.get("access"), m.get("sig")))
        print("OK outline", cls, len(d["methods"]), "methods")
    except Exception as e:
        print("ERR outline", cls, str(e)[:150])

# —— 锚点搜索（漂移点定位）——
SEARCHES = [
    ("smaliq", "UpdateNotifyHandler.kt", "unh"),        # dda 替身（.source 锚）
    ("strings", "setRecommendResponseData", "mmf"),      # MarketManageFragment 应答汇锚
    ("smaliq", "realRequestRecommend", "savm"),          # SearchActivationViewModel 请求源锚
    ("names", "AppDetailsActivity$requestMiddle", "ada"),  # 详情页协程桥类名链
]
for target, q, tag in SEARCHES:
    path = f"{OUT}/search-{tag}.txt"
    if os.path.exists(path):
        print("SKIP search", q)
        continue
    try:
        hits = apk.search(target, q, limit=40)
        with open(path, "w") as f:
            f.write("\n".join(hits))
        print("OK search", target, q, len(hits), "hits")
    except Exception as e:
        print("ERR search", target, q, str(e)[:150])

# —— AppDetailsActivity 内部类清单（requestMiddle 桥重命名确认）——
path = f"{OUT}/list-AppDetailsActivity.txt"
if not os.path.exists(path):
    try:
        items = apk.list_classes("com.hihonor.appmarket.app.details.activity.AppDetailsActivity$", limit=100)
        with open(path, "w") as f:
            f.write("\n".join("%s %s" % (n, c) for n, c in items))
        print("OK list", len(items), "inner classes")
    except Exception as e:
        print("ERR list", str(e)[:150])

print("DONE")
