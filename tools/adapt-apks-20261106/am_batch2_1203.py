#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""appmarket 12.303 第二批：桥类确认 + 锚点搜索（修 target 名）+ 关键方法体抽查。"""
import os
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, os.path.dirname(HERE))
from mtmcp import Apk  # noqa: E402

OUT = os.path.join(HERE, "out-1203")
apk = Apk("mt://installed-app/com.hihonor.appmarket")

# 1) AppDetailsActivity 桥候选 outline
for cls in ["com.hihonor.appmarket.app.details.activity.AppDetailsActivity$b",
            "com.hihonor.appmarket.app.details.activity.AppDetailsActivity$c",
            "com.hihonor.appmarket.app.details.activity.AppDetailsActivity$d",
            "com.hihonor.appmarket.app.details.activity.AppDetailsActivity$e"]:
    safe = cls.replace(".", "-").replace("$", "-")
    path = f"{OUT}/{safe}.outline.txt"
    if os.path.exists(path):
        continue
    try:
        d = apk.outline(cls)
        with open(path, "w") as f:
            f.write("source: %s | super: %s\n" % (d.get("source"), d.get("super")))
            for m in d["methods"]:
                f.write("  %s | %s | %s\n" % (m["name"], m.get("access"), m.get("sig")))
        print("OK outline", cls, len(d["methods"]))
    except Exception as e:
        print("ERR outline", cls, str(e)[:150])

# 2) 搜索（target 用 mt_apk_search 的真名）
for target, q, tag in [
    ("smali", "UpdateNotifyHandler.kt", "unh"),
    ("dex_strings", "setRecommendResponseData", "srrd"),
    ("smali", "realRequestRecommend", "rrr"),
    ("dex_names", "requestMiddle", "reqmid"),
    ("smali", "AppDetailRecommendViewModel", "adrv"),  # 桥类反查：谁引用推荐 VM
]:
    path = f"{OUT}/search-{tag}.txt"
    if os.path.exists(path):
        continue
    try:
        hits = apk.search(target, q, limit=40)
        with open(path, "w") as f:
            f.write("\n".join(hits))
        print("OK search", target, q, len(hits))
    except Exception as e:
        print("ERR search", target, q, str(e)[:150])

# 3) 关键方法体抽查（验证 show/请求源身份）
for tag, cls in [
    ("toolpage-m0", "com.hihonor.appmarket.operation.toolpage.ToolPageActivityPopDialog"),
    ("floatpush-i", "com.hihonor.appmarket.operation.FloatingPushHandler"),
    ("savm-w", "com.hihonor.appmarket.search.model.SearchActivationViewModel"),
]:
    path = f"{OUT}/{tag}.smali.txt"
    if os.path.exists(path):
        continue
    try:
        text = apk.smali(cls)
        with open(path, "w") as f:
            f.write(text)
        print("OK smali", tag, len(text), "chars")
    except Exception as e:
        print("ERR smali", tag, str(e)[:150])

print("DONE2")
