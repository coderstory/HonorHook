#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""appmarket 12.303 第五批：VM d() 核对 + q0 调用方核对。"""
import os
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, os.path.dirname(HERE))
from mtmcp import Apk  # noqa: E402

OUT = os.path.join(HERE, "out-1203")
apk = Apk("mt://installed-app/com.hihonor.appmarket")

for cls, tag in [
    ("com.hihonor.appmarket.base.details.recommend.AppDetailRecommendViewModel", "adrv"),
]:
    path = f"{OUT}/{tag}.outline.txt"
    if not os.path.exists(path):
        d = apk.outline(cls)
        with open(path, "w") as f:
            f.write("source: %s | super: %s\n" % (d.get("source"), d.get("super")))
            for m in d["methods"]:
                f.write("  %s | %s | %s\n" % (m["name"], m.get("access"), m.get("sig")))
        print("OK outline", tag, len(d["methods"]))

# q0 调用方反查：smali 搜 "operation/ui/OperationDialog;->q0"
hits = apk.search("smali", "OperationDialog;->q0", limit=10)
print("q0 callers:", hits)
# i0→l0 的调用方（同链确认）
hits2 = apk.search("smali", "OperationDialog;->l0", limit=10)
print("l0 callers:", hits2)
print("DONE5")
