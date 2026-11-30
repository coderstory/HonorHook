#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""appmarket 12.303 第四批：桥/控制器/顶栏推送 smali 全文（确定回调反射链）。"""
import os
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, os.path.dirname(HERE))
from mtmcp import Apk  # noqa: E402

OUT = os.path.join(HERE, "out-1203")
apk = Apk("mt://installed-app/com.hihonor.appmarket")


def smali_full(cls, tag):
    path = f"{OUT}/{tag}.smali.txt"
    if os.path.exists(path):
        print("SKIP", tag)
        return
    loc = "dex_class:L%s;" % cls.replace(".", "/")
    parts, line, col, total = [], 0, 0, None
    while True:
        w = apk._call("mt_apk_read_text", {
            "locator": loc, "limit": 2000, "maxChars": 40000,
            "startLine": line, "startColumn": col})
        tw = w["textWindow"]
        parts.append(tw["text"])
        total = tw.get("totalLineCount", total)
        line, col = tw.get("nextLine"), tw.get("nextColumn")
        if line is None or (total and line >= total):
            break
    with open(path, "w") as f:
        f.write("".join(parts))
    print("OK smali", tag, total, "lines")


smali_full("com.hihonor.appmarket.app.details.controller.RecommendDataController$requestMiddle$1$1", "bridge-reqmid")
smali_full("com.hihonor.appmarket.app.details.controller.RecommendDataController", "RecommendDataController")
print("DONE4")
