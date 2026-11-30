#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""appmarket 12.303 第三批：SearchActivationViewModel 全文翻页 + g4b/u82/桥类 outline+smali。"""
import os
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, os.path.dirname(HERE))
from mtmcp import Apk  # noqa: E402

OUT = os.path.join(HERE, "out-1203")
apk = Apk("mt://installed-app/com.hihonor.appmarket")


def smali_full(cls, tag):
    """分页读全类 smali（mt_apk_read_text 40K 窗口循环）。"""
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


def outline(cls, tag):
    path = f"{OUT}/{tag}.outline.txt"
    if os.path.exists(path):
        print("SKIP", tag)
        return
    try:
        d = apk.outline(cls)
        with open(path, "w") as f:
            f.write("source: %s | super: %s\n" % (d.get("source"), d.get("super")))
            for m in d["methods"]:
                f.write("  %s | %s | %s\n" % (m["name"], m.get("access"), m.get("sig")))
        print("OK outline", tag, len(d["methods"]))
    except Exception as e:
        print("ERR outline", tag, str(e)[:150])


# g4b = UpdateNotifyHandler 混淆替身；u82 = realRequestRecommend 串宿主；
# RecommendDataController = requestMiddle 新家
outline("g4b", "g4b-unh")
outline("u82", "u82")
outline("com.hihonor.appmarket.app.details.controller.RecommendDataController", "RecommendDataController")
outline("com.hihonor.appmarket.app.details.controller.RecommendDataController$requestMiddle$1$1", "bridge-reqmid")
smali_full("com.hihonor.appmarket.search.model.SearchActivationViewModel", "savm-full")
smali_full("com.hihonor.appmarket.mine.MarketManageFragment", "mmf-full")
print("DONE3")
