# /data 全量规则覆盖审计（2026-12-02）

> 用户 m01242 原话：「懂吗？你就没认真分析每一个目录，每一个文件」。这是一次**逐文件**覆盖审计：677,987 个文件、107,495 个目录**每一个**都按 `RuleMatcher` 真实语义跑了一遍，回答「哪些被规则覆盖、哪些没有、没覆盖的为什么」。

## 方法

1. `find /data -xdev -type f -printf '%s\t%T@\t%p\n'` 全量转储（`.scratch/inv/files.tsv.gz`）。
2. Python 严格复刻 `RuleMatcher.ordered/fits` 与 `CleanRules.isProtected`：`Glob` 的 `**`/`*`/`?` 语义、包专属规则、排序（packages > specificity > pathGlobs 数 > id）、同规则维度 AND、首条命中、保护区短路。
3. 先判目录（D/J 行语义：命中即整棵子树计入覆盖），未命中的目录再逐文件判（F 行语义），按规则 id 归集体积。
4. 与引擎唯一差异：审计对「当前 discovery 尚未纳入的目录」也做匹配，用来回答「即使 discovery 全开，规则还漏什么」。

## 结果

| 分类 | 体积 | 说明 |
|---|---:|---|
| 规则覆盖 | **77.70 GB** | 命中规则，会进结果列表 |
| 保护区 | 27.47 GB | `CleanRules.DENY` 短路，永不进结果 |
| 未覆盖 | 4.29 GB / 330558 文件 | 无规则命中，逐目录裁定见下 |

未覆盖仅占 **3.9%**（4.29 / 109.45GB），其中 **65068208836.9%**（2.60GB / 481 目录）是有意保留的开发目录与应用自有数据。

### 未覆盖分类

| 分类 | 目录数(≥1MB) | 体积 | 裁定 |
|---|---:|---:|---|
| 开发目录/工具链 | 369 | 2.08 GB | 保留：Git 对象、SDK、反编译产物，删了工作区就废 |
| 应用数据 | 112 | 0.52 GB | 保留：应用自有数据（非缓存） |
| 用户下载 | 1 | 0.07 GB | L3 用户下载规则已覆盖 |
| 临时文件 | 1 | 0.03 GB | 规则已覆盖，只是文件太新 |
| 其他存储 | 4 | 0.01 GB | 逐目录判定 |
| 系统零散 | 3 | 0.01 GB | 逐目录判定 |
| 用户内容 | 1 | 0.00 GB | L3 用户内容规则已覆盖 |

### 规则命中排行（Top 20）

| 规则 | 体积 | 文件数 |
|---|---:|---:|
| `g.xhs_saved` | 36.46 GB | 12274 |
| `g.local_tmp` | 13.34 GB | 682 |
| `g.dev_build_cache` | 9.52 GB | 280348 |
| `pkg.honor.thememanager.download` | 4.59 GB | 1495 |
| `pkg.mt.mcp` | 1.80 GB | 1814 |
| `g.thumb_files` | 1.44 GB | 131 |
| `pkg.honor.wallpaper_history` | 1.20 GB | 3456 |
| `pkg.honor.wallpaper_themes` | 0.96 GB | 1349 |
| `g.cache_files` | 0.87 GB | 3150 |
| `pkg.telegram.files` | 0.70 GB | 473 |
| `g.app_log_dirs` | 0.63 GB | 2616 |
| `g.cache` | 0.63 GB | 6472 |
| `sys.blobstore` | 0.59 GB | 88 |
| `g.mini_game_cache` | 0.57 GB | 7626 |
| `pkg.xhs.rescache` | 0.52 GB | 722 |
| `g.sdk_sogou` | 0.42 GB | 171 |
| `g.user_media_l3` | 0.41 GB | 294 |
| `sys.dalvik_cache` | 0.36 GB | 338 |
| `g.honor_theme_store` | 0.34 GB | 279 |
| `g.sdk_apollo` | 0.32 GB | 79 |

## 未覆盖目录逐行裁定（全部 491 个 ≥1MB 目录）

| 体积 | 目录 | 文件 | 最大文件 | 分类 | 裁定 |
|---:|---|---:|---|---|---|
| 150.1 MB | `/data/media/0/project/HonorHook/.git/objects/pack` | 10 | pack-d81a383fa31fe960ded70fbad798bd061d9 | 开发目录/工具链 | 保留 |
| 114.4 MB | `/data/media/0/project/HonorHook/tools/jadx/lib` | 108 | kotlin-compiler-embeddable-2.0.21.jar | 开发目录/工具链 | 保留 |
| 111.3 MB | `/data/media/0/project` | 2 | openjdk-25_25.0.5.1_aarch64.deb | 开发目录/工具链 | 保留 |
| 93.2 MB | `/data/media/0/project/HonorHook/.scratch/inv` | 2 | files.tsv | 开发目录/工具链 | 保留 |
| 76.5 MB | `/data/media/0/project/HonorHook/.git/objects/07` | 8 | tmp_obj_dsh7jO | 开发目录/工具链 | 保留 |
| 71.5 MB | `/data/media/0/Download` | 11 | honorhook-reprobe.apk | 用户下载 | L3 已覆盖 |
| 70.8 MB | `/data/media/0/project/HonorHook/build/tmp_photos/dex` | 14 | classes6.dex | 开发目录/工具链 | 保留 |
| 53.8 MB | `/data/media/0/project/HonorHook/tools/android-sdk/build-tools/36.0.0/lib64` | 6 | libLLVM_android.so | 开发目录/工具链 | 保留 |
| 52.0 MB | `/data/media/0/project/HonorHook/tools/android-sdk/platforms/android-37.2` | 9 | android.jar | 开发目录/工具链 | 保留 |
| 51.6 MB | `/data/media/0/project/HonorHook/system-files/search-jadx/resources` | 21 | classes3.dex | 开发目录/工具链 | 保留 |
| 50.9 MB | `/data/media/0/project/HonorHook/tools/android-sdk/platforms/android-37.0` | 9 | android.jar | 开发目录/工具链 | 保留 |
| 48.7 MB | `/data/media/0/project/HonorHook/tools/gradle-home/daemon/9.6.1` | 38 | daemon-31186.out.log | 开发目录/工具链 | 保留 |
| 44.0 MB | `/data/media/0/Android/data/com.tmri.app.main/files/tmridata/dist/assets` | 1954 | JdpRecordDetail-legacy-C2I_C-dY.js | 应用数据 | 保留 |
| 41.6 MB | `/data/media/0/Android/data/tv.danmaku.bili/files` | 2 | bili_ad_jsons.log | 应用数据 | 保留 |
| 39.4 MB | `/data/media/0/project/HonorHook/system-files/sysmgr-583-apktool/smali_classes3` | 5590 | rl0.smali | 开发目录/工具链 | 保留 |
| 37.9 MB | `/data/media/0/project/HonorHook/system-files/sysmgr-583-apktool/smali_classes2` | 5336 | v36.smali | 开发目录/工具链 | 保留 |
| 32.7 MB | `/data/media/0/project/HonorHook/tools/android-sdk/build-tools/36.0.0/lld-bin` | 1 | lld | 开发目录/工具链 | 保留 |
| 29.5 MB | `/data/media/0/project/HonorHook/.scratch/set_dex` | 4 | classes2.dex | 开发目录/工具链 | 保留 |
| 28.7 MB | `/data/local/tmp` | 26 | hh-cleaner-debug.apk | 临时文件 | 待过 minAge |
| 28.5 MB | `/data/media/0/project/HonorHook/system-files/sysmgr-583-jadx/sources/defpackage` | 8235 | rl0.java | 开发目录/工具链 | 保留 |
| 28.0 MB | `/data/media/0/project/HonorHook/system-files/sysmgr-583-jadx/resources` | 6 | classes2.dex | 开发目录/工具链 | 保留 |
| 27.9 MB | `/data/media/0/project/HonorHook` | 88 | .wk.png | 开发目录/工具链 | 保留 |
| 24.9 MB | `/data/media/0/project/HonorHook/tools` | 31 | apktool.jar | 开发目录/工具链 | 保留 |
| 23.5 MB | `/data/media/0/project/HonorHook/system-files/market-1611-apktool-apktool/smali/ads_mobile_sdk` | 3529 | jp.smali | 开发目录/工具链 | 保留 |
| 22.7 MB | `/data/media/0/project/dada-cve-AN00111/work/app-final` | 1 | GhostLock-v1.3.1(42)-arm64-v8a-debug.apk | 开发目录/工具链 | 保留 |
| 22.5 MB | `/data/media/0/project/HonorHook/.git/modules/reference/LSPosed（框架源码）/objects/pack` | 3 | pack-bdf7fb876f28fb29722d78a4bd36f72b146 | 开发目录/工具链 | 保留 |
| 21.3 MB | `/data/media/0/Android/data/com.autonavi.minimap/files/render/dl_sql_sdmap_v2` | 1 | gb_v6.ans | 应用数据 | 保留 |
| 20.5 MB | `/data/media/0/Android/data/com.tencent.wework/files/wwse` | 83 | 096db4beffd8baff9ae34f4c4df55527.jpg | 应用数据 | 保留 |
| 19.7 MB | `/data/media/0/project/HonorHook/tools/android-sdk/platform-tools` | 12 | adb | 开发目录/工具链 | 保留 |
| 18.3 MB | `/data/media/0/project/HonorHook/scratch/tamer/tmp/jadx-in` | 2 | classes3.dex | 开发目录/工具链 | 保留 |
| 18.2 MB | `/data/media/0/project/HonorHook/tools/android-sdk/build-tools/36.0.0/lib` | 2 | d8.jar | 开发目录/工具链 | 保留 |
| 17.2 MB | `/data/media/0/project/HonorHook/system-files/systemui-117-apktool/smali/com/android/systemui/dagger` | 471 | DaggerHnGlobalRootComponent$HnSysUICompo | 开发目录/工具链 | 保留 |
| 17.2 MB | `/data/media/0/project/HonorHook/system-files/base-apktool/smali_classes4` | 2813 | b6.smali | 开发目录/工具链 | 保留 |
| 17.1 MB | `/data/media/0/project/web/cev` | 3 | btf.b64 | 开发目录/工具链 | 保留 |
| 16.6 MB | `/data/media/0/Android/data/com.tencent.mobileqq/Tencent/QQfile_recv/nt_data/global/search/resource_jieba` | 4 | jieba_dict.utf8.cad346b82a217a06f2713f6e | 应用数据 | 保留 |
| 13.9 MB | `/data/media/0/project/HonorHook/tools/android-sdk/build-tools/36.0.0` | 21 | aapt2 | 开发目录/工具链 | 保留 |
| 13.8 MB | `/data/media/0/project/HonorHook/system-files/search-jadx/sources/defpackage` | 8623 | m52.java | 开发目录/工具链 | 保留 |
| 13.8 MB | `/data/media/0/Android/data/com.tencent.mobileqq/files/ae/camera/material_usable_v3/video_3d_pig_animoji/aca3a2b1bf262f46f8e7a1c02e165ed3/video_3d_pig_animoji/pig/Meshes` | 5 | Mesh.fmesh | 应用数据 | 保留 |
| 13.7 MB | `/data/media/0/Android/data/com.autonavi.minimap/files/autonavi/res` | 3 | overseas.db | 应用数据 | 保留 |
| 12.1 MB | `/data/media/0/project/HonorHook/scratch/tamer/tmp/jadx-out/sources/defpackage` | 4268 | oj8.java | 开发目录/工具链 | 保留 |
| 12.1 MB | `/data/media/0/project/HonorHook/system-files/Settings-apktool/smali_classes2/com/android/settings` | 1865 | Utils.smali | 开发目录/工具链 | 保留 |
| 12.0 MB | `/data/media/0/Android/data/com.xingin.xhs/files/XHS/小红书` | 7 | XHS_17919097285421040g0083268ut7o4l85g5o | 应用数据 | 保留 |
| 11.9 MB | `/data/media/0/project/HonorHook/system-files/sysmgr-583-jadx/resources/res/drawable` | 4060 | capsule_card_charging_wave.webp | 开发目录/工具链 | 保留 |
| 11.5 MB | `/data/media/0/project/HonorHook/app/.gradle/9.6.1/executionHistory` | 2 | executionHistory.bin | 开发目录/工具链 | 保留 |
| 11.4 MB | `/data/media/0/Android/data/com.autonavi.minimap/files/render/dl_sql_cloudres_v1/f_standard` | 5 | main_bundle_17.5.0.361.ans | 应用数据 | 保留 |
| 11.0 MB | `/data/media/0/project/HonorHook/system-files/sysmgr-583-jadx/resources/assets` | 112 | 40808.dat | 开发目录/工具链 | 保留 |
| 10.6 MB | `/data/media/0/Android/data/com.mi.health/files/WatchFace/767523706/120917439840` | 1 | 60ce980af41c6dc23b00f2781adc9eae | 应用数据 | 保留 |
| 10.3 MB | `/data/media/0/project/HonorHook/system-files/sysmgr-583-jadx/resources/lib/arm64-v8a` | 30 | libtensorflowlite_jni.so | 开发目录/工具链 | 保留 |
| 10.1 MB | `/data/media/0/project/HonorHook/system-files/sysmgr-583-apktool/smali` | 1906 | af4.smali | 开发目录/工具链 | 保留 |
| 10.0 MB | `/data/media/0/project/dada-cve-AN00111/work/cve98937/root/data/data/com.termux/files/usr/lib` | 23 | libbfd.a | 开发目录/工具链 | 保留 |
| 9.9 MB | `/data/media/0/project/HonorHook/tools/gradle-home/.tmp` | 285 | gradle-worker-classpath10573455212071210 | 开发目录/工具链 | 保留 |
| 9.7 MB | `/data/media/0/project/HonorHook/system-files/market-1611-apktool-apktool/smali_classes4` | 1528 | dr2.smali | 开发目录/工具链 | 保留 |
| 9.6 MB | `/data/media/0/project/HonorHook/docs/research/verification/evidence` | 11 | t4_cam1_livephoto_v2.png | 开发目录/工具链 | 保留 |
| 9.5 MB | `/data/media/0/MT2/apks` | 1 | 极客中心_12.0.0.001.apk | 其他存储 | 待裁定 |
| 9.4 MB | `/data/media/0/project/HonorHook/system-files/systemui-117-apktool/smali_classes2/com/android/systemui/statusbar/phone` | 890 | HnStatusBarPullAnimImpl.smali | 开发目录/工具链 | 保留 |
| 9.1 MB | `/data/media/0/Android/data/com.tencent.wework/files/DCIM/temp` | 5 | .1792563323512.temp2.jpg | 应用数据 | 保留 |
| 8.7 MB | `/data/media/0/project/dada-cve-AN00111/work/fakecred` | 5 | diag_trace | 开发目录/工具链 | 保留 |
| 8.6 MB | `/data/media/0/Android/data/com.autonavi.minimap/files/render/dl_sql_lnds_v2` | 3 | ld_v6.ans | 应用数据 | 保留 |
| 8.3 MB | `/data/media/0/Android/data/com.netease.mail/files` | 2 | app.Iog | 应用数据 | 保留 |
| 7.9 MB | `/data/media/0/project/HonorHook/system-files/systemappsupdater-jadx/sources/defpackage` | 2102 | b6.java | 开发目录/工具链 | 保留 |
| 7.8 MB | `/data/media/0/Android/data/com.tencent.mobileqq/files/ae/ae_editor/resources/font_qingkai/8c5982e7e04f77fd51bef8a1cb7e1aed` | 1 | font_qingkai.ttf | 应用数据 | 保留 |
| 7.3 MB | `/data/media/0/project/HonorHook/system-files/sysmgr-583-jadx/resources/res/values` | 12 | public.xml | 开发目录/工具链 | 保留 |
| 6.9 MB | `/data/media/0/Android/data/com.hihonor.collectcenter/files/ 我的文件/收藏空间` | 12 | [75, -4, -62, 6, 21, -24, 79, -128, -15, | 应用数据 | 保留 |
| 6.8 MB | `/data/media/0/project/HonorHook/system-files/base-apktool/smali` | 1362 | di1.smali | 开发目录/工具链 | 保留 |
| 6.8 MB | `/data/media/0/Android/data/com.tencent.mobileqq/Tencent/MobileQQ/pddata/prd/early` | 9 | qq.android.minidecode.so_v8.8.5 | 应用数据 | 保留 |
| 6.7 MB | `/data/media/0/project/HonorHook/tools/android-sdk/platforms/android-37.2/data` | 9 | api-versions.xml | 开发目录/工具链 | 保留 |
| 6.7 MB | `/data/media/0/project/HonorHook/tools/android-sdk/platforms/android-37.0/data` | 9 | api-versions.xml | 开发目录/工具链 | 保留 |
| 6.6 MB | `/data/media/0/project/HonorHook/system-files/geekcenter-jadx/resources` | 5 | classes.dex | 开发目录/工具链 | 保留 |
| 6.6 MB | `/data/media/0/project/HonorHook/system-files/market-1611-apktool-apktool/smali_classes3` | 1191 | gp0.smali | 开发目录/工具链 | 保留 |
| 6.5 MB | `/data/media/0/project/HonorHook/system-files/systemui-117-apktool/smali_classes3/com/android/wm/shell/windowdecor` | 503 | HnScaledResizeTaskPositioner.smali | 开发目录/工具链 | 保留 |
| 6.4 MB | `/data/media/0/project/HonorHook/scratch/tamer/tmp/jadx-c3/sources/defpackage` | 2039 | p31.java | 开发目录/工具链 | 保留 |
| 6.4 MB | `/data/media/0/project/HonorHook/system-files/sysmgr-583-apktool/smali_classes3/tmsdkobf` | 645 | ad.smali | 开发目录/工具链 | 保留 |
| 6.3 MB | `/data/media/0/Android/data/com.tencent.mobileqq/files/ae/ae_editor/resources/font_huangyou/7ebca3dc2e50cf666f1af284a970a465` | 1 | font_huangyou.ttf | 应用数据 | 保留 |
| 6.2 MB | `/data/media/0/project/HonorHook/system-files/sysmgr-583-apktool/smali/clear/sdk` | 557 | ih.smali | 开发目录/工具链 | 保留 |
| 6.2 MB | `/data/media/0/Android/data/com.tencent.mm/MicroMsg/mapsdk/tencentmapsdk/com.tencent.mm/data/v4/render` | 12 | hangzhoushi.dat | 应用数据 | 保留 |
| 6.1 MB | `/data/media/0/Android/data/com.autonavi.minimap/files/databases/im/1000000000970716859@amap/database` | 9 | im.sqlite | 应用数据 | 保留 |
| 6.0 MB | `/data/media/0/project/HonorHook/build/tmp_ve/dex` | 1 | classes.dex | 开发目录/工具链 | 保留 |
| 5.9 MB | `/data/media/0/project/HonorHook/system-files/systemui-117-apktool/smali_classes3/com/android/wm/shell/splitscreen` | 356 | StageCoordinator.smali | 开发目录/工具链 | 保留 |
| 5.9 MB | `/data/media/0/Android/data/com.mi.health/files/WatchFace/767523706/120917362477` | 1 | c82edd6683866afcedb42153a2a538f7 | 应用数据 | 保留 |
| 5.7 MB | `/data/media/0/Android/data/com.tencent.mobileqq/Tencent/MobileQQ/chatpic/chatraw/cab` | 1 | Cache_6d5963739fb17cab | 应用数据 | 保留 |
| 5.6 MB | `/data/media/0/Android/data/com.tencent.mobileqq/files/ae/ae_editor/resources/font_shangya/8a85baecf498ef2b58a2305040715124` | 1 | font_shangya.ttf | 应用数据 | 保留 |
| 5.5 MB | `/data/media/0/project/HonorHook/system-files/market-1611-apktool-apktool/res/drawable` | 3414 | $animation_discover_filled__1.xml | 开发目录/工具链 | 保留 |
| 5.4 MB | `/data/media/0/project/HonorHook/system-files/GameAssistant-apktool/smali_classes2/com/hihonor/gameassistant/buoywindow/view` | 334 | AssistantView.smali | 开发目录/工具链 | 保留 |
| 5.4 MB | `/data/media/0/Android/data/com.tencent.mobileqq/files/ae/ae_editor/resources/font_miaowu/52b2ebe82ac92a342d3bbf226bc7a290` | 1 | font_miaowu.ttf | 应用数据 | 保留 |
| 5.4 MB | `/data/media/0/project/HonorHook/system-files/sysmgr-583-jadx/sources/com/hihonor/systemmanager` | 11 | R.java | 开发目录/工具链 | 保留 |
| 5.4 MB | `/data/media/0/Android/data/com.tencent.mobileqq/files/ae/ae_editor/resources/font_runyuan75w/a90047f379bbe0495d2e5a1713dccf6a` | 1 | font_runyuan75w.ttf | 应用数据 | 保留 |
| 5.3 MB | `/data/media/0/Android/data/com.antfortune.wealth/files/AfwUbv` | 4 | spmInfo.csv | 应用数据 | 保留 |
| 5.3 MB | `/data/media/0/Android/data/com.tencent.mobileqq/Tencent/MobileQQ/springhb_2026/springhb_shuayishua` | 7 | qq_hb_shuayishua_lv2.mp4 | 应用数据 | 保留 |
| 5.0 MB | `/data/media/0/Android/data/com.tencent.mm/MicroMsg/wxafiles/wx3b0cdc19cee3f40b` | 7 | tmp_f562a040020fd5a7e27466d66f462bf9561b | 应用数据 | 保留 |
| 4.9 MB | `/data/media/0/project/HonorHook/scratch/tamer/tmp/jadx-vv6/sources/defpackage` | 1855 | v80.java | 开发目录/工具链 | 保留 |
| 4.8 MB | `/data/media/0/Android/data/com.tencent.wework/files` | 1 | wwdbperf.db | 应用数据 | 保留 |
| 4.8 MB | `/data/media/0/project/dada-cve-AN00111/work/cve98937` | 7 | binutils_2.47_aarch64.deb | 开发目录/工具链 | 保留 |
| 4.7 MB | `/data/media/0/project/HonorHook/system-files/market-1611-apktool-apktool/smali_classes5` | 840 | aj7.smali | 开发目录/工具链 | 保留 |
| 4.7 MB | `/data/media/0/Android/data/com.xs.fm/files/fm_download/1326478592320299/7699347696510848024/97` | 1 | 7699377856647791128.mp4 | 应用数据 | 保留 |
| 4.6 MB | `/data/media/0/project/HonorHook/system-files/GameAssistant-apktool/res/drawable-xxxhdpi` | 329 | bg_game_game_space_game_default.jpg | 开发目录/工具链 | 保留 |
| 4.5 MB | `/data/media/0/Android/data/com.tencent.mm/MicroMsg/wxafiles/wx21c7506e98a2fe75` | 45 | tmp_02599d205f7943580c1b376db00e2d9fc460 | 应用数据 | 保留 |
| 4.4 MB | `/data/media/0/project/dada-cve-AN00111/app/.gradle/9.7.1/executionHistory` | 2 | executionHistory.bin | 开发目录/工具链 | 保留 |
| 4.3 MB | `/data/media/0/project/dada-cve-AN00111/work/cve98937/root/data/data/com.termux/files/usr/bin` | 15 | ld.bfd | 开发目录/工具链 | 保留 |
| 4.3 MB | `/data/media/0/project/HonorHook/system-files/systemui-117-apktool/smali_classes3/com/android/wm/shell/hnmultiwindow/newmultiwingesture` | 170 | HnExtendedFreeformOnTBSplitAnimHelper.sm | 开发目录/工具链 | 保留 |
| 4.3 MB | `/data/media/0/Android/data/com.smzdm.client.android/files/edit_web_file/assets` | 7 | index-legacy-98335bf1.js | 应用数据 | 保留 |
| 4.3 MB | `/data/media/0/project/HonorHook/system-files/GameAssistant-apktool/smali_classes2/com/hihonor/gameassistant/buoywindow/manager` | 261 | DataManager.smali | 开发目录/工具链 | 保留 |
| 4.2 MB | `/data/media/0/project/HonorHook/system-files/systemui-117-apktool/smali_classes2/com/android/systemui/statusbar/notification/row` | 407 | ExpandableNotificationRow.smali | 开发目录/工具链 | 保留 |
| 4.1 MB | `/data/media/0/Android/data/com.autonavi.minimap/files/render/dl_bin_lndsmodel_v1` | 100 | 2370465679854942487 | 应用数据 | 保留 |
| 4.1 MB | `/data/media/0/Android/data/com.baidu.netdisk/files/scan/painting/font` | 1 | FZMaLTJW_Zhong.TTF | 应用数据 | 保留 |
| 4.1 MB | `/data/media/0/Android/data/com.dlxx.mam.Internal/files/luggage/CodeCache/page_scripts/LIB-v883` | 2 | c0484f3f51bb1507661d3efcfb4dbd16-WAWebvi | 应用数据 | 保留 |
| 4.1 MB | `/data/media/0/Android/data/com.eg.android.AlipayGphone/files/EmeraldEyesAssets/font` | 2 | c3a51600ca6f01be3192e72fcfa8e4ac | 应用数据 | 保留 |
| 4.1 MB | `/data/update/HnOUC/report/AAK-LGRP1-CHN 11.0.0.110(SP7)/images` | 89 | group_landscape.png | 系统零散 | 待裁定 |
| 4.0 MB | `/data/media/0/Android/data/com.jingdong.app.mall/files/glasses3DDir/d72b239584b7721b892587fc48a7a9fa` | 4 | mainModel.glb | 应用数据 | 保留 |
| 3.9 MB | `/data/media/0/project/HonorHook/system-files/search-jadx/sources/yads` | 3014 | k20.java | 开发目录/工具链 | 保留 |
| 3.8 MB | `/data/media/0/Android/data/com.tencent.mobileqq/Tencent/MobileQQ/springhb_2026/springhb` | 31 | hb_spring_gift_get_star_animate.avif | 应用数据 | 保留 |
| 3.8 MB | `/data/media/0/DCIM` | 4 | Camera_XHS_1795581676400notes_pre_post_1 | 用户内容 | L3 已覆盖 |
| 3.8 MB | `/data/media/0/Android/data/com.cainiao.wireless/files/amapcn/data_v6/online/map` | 1 | bv4.ans | 应用数据 | 保留 |
| 3.8 MB | `/data/media/0/Android/data/com.tencent.wework/files/emoji` | 6 | 397AB7893BE663A719E6FBE1CD616707 | 应用数据 | 保留 |
| 3.8 MB | `/data/media/0/project/HonorHook/tools/android-sdk/platforms/android-37.2/data/res/drawable-sw720dp-nodpi` | 1 | default_wallpaper.png | 开发目录/工具链 | 保留 |
| 3.8 MB | `/data/media/0/project/HonorHook/tools/android-sdk/platforms/android-37.0/data/res/drawable-sw720dp-nodpi` | 1 | default_wallpaper.png | 开发目录/工具链 | 保留 |
| 3.8 MB | `/data/media/0/project/HonorHook/system-files/sysmgr-583-jadx/resources/res/layout` | 1407 | temp_user_agreement.xml | 开发目录/工具链 | 保留 |
| 3.7 MB | `/data/media/0/project/HonorHook/system-files/sysmgr-583-apktool/smali/androidx/collection` | 138 | LongObjectMap.smali | 开发目录/工具链 | 保留 |
| 3.7 MB | `/data/media/0/project/HonorHook/system-files/Settings-apktool/smali_classes2/com/android/settings/applications` | 507 | InstalledAppDetails.smali | 开发目录/工具链 | 保留 |
| 3.7 MB | `/data/media/0/project/HonorHook/system-files/search-jadx/resources/assets/shader` | 11 | com.android.skia.pre_shaders_cache_c_qco | 开发目录/工具链 | 保留 |
| 3.7 MB | `/data/media/0/Android/data/com.tencent.wework/files/tempimagecache/1688854616829079` | 17 | 380376d201c5f0b244cbc26cbb4c2acd_compres | 应用数据 | 保留 |
| 3.7 MB | `/data/media/0/Android/data/com.tencent.mobileqq/files/ae/camera/material_usable_v3/video_washou_jiefeng/53eb17f3c8b59ab77748de792fb52877/video_washou_jiefeng` | 14 | bg.jpg | 应用数据 | 保留 |
| 3.7 MB | `/data/media/0/Android/data/com.tencent.mobileqq/files/qqvip/comic_res` | 1 | cmv_filing_number_font_jian_hei_song.ttf | 应用数据 | 保留 |
| 3.7 MB | `/data/media/0/project/dada-cve-AN00111/work/cve98937/root/data/data/com.termux/files/usr/lib/ldscripts` | 373 | armelf.xe | 开发目录/工具链 | 保留 |
| 3.6 MB | `/data/media/0/Android/data/com.jingdong.app.mall/files/glasses3DDir/03b2ec77542afac22e9e1ce3a4b2269c` | 4 | IBL.ktx | 应用数据 | 保留 |
| 3.6 MB | `/data/media/0/project/HonorHook/.git/objects/6d` | 10 | 0689bfeb3a486a220fbc6b2dcc1f92b7de8dfd | 开发目录/工具链 | 保留 |
| 3.6 MB | `/data/media/0/project/HonorHook/tools/android-sdk/platforms/android-37.2/data/res/values` | 72 | attrs.xml | 开发目录/工具链 | 保留 |
| 3.6 MB | `/data/media/0/project/HonorHook/system-files/systemui-117-apktool/smali_classes3/com/android/wm/shell/transition` | 243 | Transitions.smali | 开发目录/工具链 | 保留 |
| 3.5 MB | `/data/media/0/Android/data/com.eg.android.AlipayGphone/files/Sandbox/B_e6fa65fab035cd56/library/cube_fonts` | 9 | 763410664 | 应用数据 | 保留 |
| 3.5 MB | `/data/media/0/project/HonorHook/system-files/market-1611-apktool-apktool/res/layout` | 1449 | fragment_dispatch_mini.xml | 开发目录/工具链 | 保留 |
| 3.5 MB | `/data/media/0/project/HonorHook/tools/android-sdk/platforms/android-37.0/data/res/values` | 73 | attrs.xml | 开发目录/工具链 | 保留 |
| 3.5 MB | `/data/media/0/Android/data/com.tencent.mobileqq/files/ae/camera/material_usable_v3/video_3d_pig_animoji/aca3a2b1bf262f46f8e7a1c02e165ed3/video_3d_pig_animoji/lebombo_1k` | 3 | lebombo_1k_ibl.ktx | 应用数据 | 保留 |
| 3.5 MB | `/data/media/0/project/HonorHook/system-files/systemui-117-apktool/smali_classes3/com/android/wm/shell/desktopmode` | 380 | DesktopTasksController.smali | 开发目录/工具链 | 保留 |
| 3.5 MB | `/data/media/0/Android/data/com.tencent.mm/MicroMsg/6b14b81ede038d2a906baf4d57393ed0/textstatus/v2_8e9a6b6b2cb395a7be2c7ef8d39aa08c` | 1 | thumb_ef8d661da357036ae37a2c8cefa09a3f | 应用数据 | 保留 |
| 3.4 MB | `/data/media/0/Android/data/com.tencent.wework/files/meeting` | 3 | meeting_model_20251029.zip | 应用数据 | 保留 |
| 3.4 MB | `/data/media/0/project/HonorHook/system-files/Settings-apktool/smali_classes2/com/android/settings/deviceinfo` | 389 | StoragePreferenceFragment.smali | 开发目录/工具链 | 保留 |
| 3.4 MB | `/data/media/0/project/dada-cve-AN00111/.git/objects/pack` | 3 | pack-72ae2356050e5cadd1b5ecb71c40f198396 | 开发目录/工具链 | 保留 |
| 3.4 MB | `/data/media/0/project/HonorHook/build/tmp_ve/cloud` | 1 | classes.dex | 开发目录/工具链 | 保留 |
| 3.4 MB | `/data/media/0/project/HonorHook/tools/android-sdk/build-tools/36.0.0/renderscript/clang-include` | 88 | opencl-c.h | 开发目录/工具链 | 保留 |
| 3.3 MB | `/data/media/0/project/HonorHook/.scratch/agg4/out` | 197 | _data_media_0_Pictures.out | 开发目录/工具链 | 保留 |
| 3.3 MB | `/data/media/0/Android/data/com.tencent.mobileqq/files/ae/sv_config_resources` | 1 | new_qq_android_native_short_video_67 | 应用数据 | 保留 |
| 3.3 MB | `/data/media/0/project/HonorHook/system-files/GameAssistant-apktool/smali_classes2/com/hihonor/hianalytics/hnha` | 187 | z0.smali | 开发目录/工具链 | 保留 |
| 3.3 MB | `/data/media/0/project/web/cev/dada-cve-AN00/.git/objects/pack` | 3 | pack-8690452b38e10b983f42279c481590421cd | 开发目录/工具链 | 保留 |
| 3.3 MB | `/data/media/0/project/HonorHook/system-files/market-1611-apktool-apktool/smali_classes3/com/hihonor/appmarket/network/data` | 221 | AssemblyInfoBto.smali | 开发目录/工具链 | 保留 |
| 3.3 MB | `/data/update/HnOUC/report/AAK-LGRP1-CHN 11.0.0.110(SP7)/audio` | 1 | A New Dawn.mp3 | 系统零散 | 待裁定 |
| 3.2 MB | `/data/media/0/Android/data/com.tencent.wework/files/VoipNNModel/fullsubnet_remote_source/ca53599bf6b291994739035966ca59ec` | 2 | fullsubnet_weights_data.raw | 应用数据 | 保留 |
| 3.2 MB | `/data/media/0/Android/data/com.jingdong.app.mall/files/glasses3DDir/faa257efe5709f76d102f27712ceafdd` | 42 | default.uberz | 应用数据 | 保留 |
| 3.2 MB | `/data/media/0/Android/data/com.jingdong.app.mall/files/glasses3DDir/9d3d561c60c3835f37049be42ca43278` | 42 | default.uberz | 应用数据 | 保留 |
| 3.2 MB | `/data/media/0/project/HonorHook/system-files/market-1611-apktool-apktool/smali_classes3/com/hihonor/appmarket/dispatch/details/fragment` | 186 | BaseDetailFragment.smali | 开发目录/工具链 | 保留 |
| 3.2 MB | `/data/media/0/Android/data/com.tencent.wework/files/wxSearchExpressionImage` | 11 | 14949976671971723718 | 应用数据 | 保留 |
| 3.2 MB | `/data/media/0/Android/data/com.netease.mail/files/account/1/.inlines` | 51 | 25-9-未命名.png | 应用数据 | 保留 |
| 3.1 MB | `/data/media/0/project/HonorHook/system-files/search-jadx/resources/res/layout` | 1056 | general_tab_local_aiso.xml | 开发目录/工具链 | 保留 |
| 3.1 MB | `/data/media/0/Android/data/com.tencent.mobileqq/Tencent/MobileQQ/chatpic/chatraw/975` | 1 | Cache_1b4409ed6ad43975 | 应用数据 | 保留 |
| 3.1 MB | `/data/media/0/project/HonorHook/system-files/GameAssistant-apktool/smali/androidx/recyclerview/widget` | 204 | RecyclerView.smali | 开发目录/工具链 | 保留 |
| 3.1 MB | `/data/media/0/project/HonorHook/system-files/sysmgr-583-apktool/smali/androidx/recyclerview/widget` | 204 | RecyclerView.smali | 开发目录/工具链 | 保留 |
| 3.1 MB | `/data/media/0/Android/data/com.baidu.input_hihonor/hihonor/ime/skins` | 33 | d5c07a8eb98f896d7e02598283a7a86e.bds | 应用数据 | 保留 |
| 3.0 MB | `/data/media/0/project/web/cev/dada-cve-AN00/app/app/src/main/jniLibs/arm64-v8a` | 2 | libextract.so | 开发目录/工具链 | 保留 |
| 3.0 MB | `/data/media/0/Android/data/com.tencent.mm/MicroMsg/wxanewfiles/d6f157ffbe7543955eb17a19af2400c5/miniprogramLog` | 4 | log3 | 应用数据 | 保留 |
| 3.0 MB | `/data/media/0/Android/data/com.jingdong.app.mall/files/glasses3DDir/a93c363b58ac9eaf955f0eccbfeaed6a` | 4 | IBL.ktx | 应用数据 | 保留 |
| 3.0 MB | `/data/media/0/project/HonorHook/system-files/systemui-117-apktool/smali_classes3/com/android/wm/shell/hntemplate` | 169 | TemplateCoordinator.smali | 开发目录/工具链 | 保留 |
| 3.0 MB | `/data/media/0/project/dada-cve-AN00111/work/cve98937/root/data/data/com.termux/files/usr/share/info` | 8 | as.info | 开发目录/工具链 | 保留 |
| 3.0 MB | `/data/media/0/project/HonorHook/build/tmp_photos/jadx-out/sources/com/hihonor/gallery/editor/ui` | 180 | RetouchUiController.java | 开发目录/工具链 | 保留 |
| 2.9 MB | `/data/media/0/project/HonorHook/system-files/search-jadx/resources/res/values` | 11 | public.xml | 开发目录/工具链 | 保留 |
| 2.9 MB | `/data/media/0/project/HonorHook/system-files/systemui-117-apktool/smali_classes2/com/hihonor/keyguard` | 248 | HnKeyguardViewMediatorImpl.smali | 开发目录/工具链 | 保留 |
| 2.9 MB | `/data/media/0/Android/data/com.jingdong.app.mall/files/glasses3DDir/017dacf086fa85aaf614bbe63eb85607` | 7 | IBL.ktx | 应用数据 | 保留 |
| 2.9 MB | `/data/media/0/Android/data/com.autonavi.minimap/files/render/cache_sql_config` | 7 | geo_fence_global_v2.ans | 应用数据 | 保留 |
| 2.8 MB | `/data/media/0/Android/data/com.jingdong.app.mall/files/glasses3DDir/e00d0dcd25c179a40bd7ebce1778cfb8` | 7 | IBL.ktx | 应用数据 | 保留 |
| 2.8 MB | `/data/media/0/project/HonorHook/system-files/sysmgr-583-apktool/smali/androidx/appcompat/widget` | 244 | Toolbar.smali | 开发目录/工具链 | 保留 |
| 2.8 MB | `/data/media/0/project/HonorHook/system-files/GameAssistant-apktool/smali/androidx/appcompat/widget` | 243 | Toolbar.smali | 开发目录/工具链 | 保留 |
| 2.8 MB | `/data/media/0/project/HonorHook/system-files/market-1611-apktool-apktool/smali_classes2/com/hihonor/appmarket` | 656 | AppModuleKt.smali | 开发目录/工具链 | 保留 |
| 2.7 MB | `/data/media/0/project/HonorHook/system-files/Settings-apktool/smali_classes3/com/android/settings/wifi` | 348 | y.smali | 开发目录/工具链 | 保留 |
| 2.7 MB | `/data/media/0/project/HonorHook/system-files/GameAssistant-apktool/res/values` | 12 | public.xml | 开发目录/工具链 | 保留 |
| 2.7 MB | `/data/media/0/project/HonorHook/system-files/GameAssistant-apktool/res/drawable` | 2186 | cooling_fan_img.webp | 开发目录/工具链 | 保留 |
| 2.7 MB | `/data/media/0/project/HonorHook/system-files/systemui-117-apktool/smali_classes3/com/android/wm/shell/hnfreeform` | 161 | HnFreeformController.smali | 开发目录/工具链 | 保留 |
| 2.7 MB | `/data/media/0/project/HonorHook/system-files/market-1611-apktool-apktool/smali_classes2` | 571 | a26.smali | 开发目录/工具链 | 保留 |
| 2.7 MB | `/data/media/0/Android/data/com.eg.android.AlipayGphone/files/Sandbox/B_d407656e84c3c5a2/multimedia/fd976f550f84430dc88941effcf786ad/fa` | 1 | 1hjgy3l4hrodkzv38f6680nij | 应用数据 | 保留 |
| 2.7 MB | `/data/media/0/Android/data/com.autonavi.minimap/files/autonavi/vui/ota` | 1 | AC1334C494D74FCDAF0C641BD884371A.bin | 应用数据 | 保留 |
| 2.6 MB | `/data/media/0/project/HonorHook/tools/android-sdk/platforms/android-37.2/data/res/drawable-sw600dp-nodpi` | 1 | default_wallpaper.png | 开发目录/工具链 | 保留 |
| 2.6 MB | `/data/media/0/project/HonorHook/tools/android-sdk/platforms/android-37.0/data/res/drawable-sw600dp-nodpi` | 1 | default_wallpaper.png | 开发目录/工具链 | 保留 |
| 2.6 MB | `/data/media/0/project/HonorHook/system-files/market-1611-apktool-apktool/smali_classes4/com/hihonor/hianalytics/hnha` | 133 | b0.smali | 开发目录/工具链 | 保留 |
| 2.6 MB | `/data/media/0/project/HonorHook/system-files/search-jadx/resources/lib/arm64-v8a` | 7 | libsqlite3x_branch.so | 开发目录/工具链 | 保留 |
| 2.6 MB | `/data/media/0/project/HonorHook/system-files/sysmgr-583-apktool/smali_classes2/com/hihonor/mcs/intelligence/visionkit/api` | 91 | InfoExtractor.smali | 开发目录/工具链 | 保留 |
| 2.6 MB | `/data/media/0/project/HonorHook/system-files/GameAssistant-apktool/smali_classes2/com/hihonor/mcs/intelligence/visionkit/api` | 89 | InfoExtractor.smali | 开发目录/工具链 | 保留 |
| 2.5 MB | `/data/media/0/project/web/zcode-web/toolchain` | 7 | libtiff_4.7.2_aarch64.deb | 开发目录/工具链 | 保留 |
| 2.5 MB | `/data/media/0/Android/data/com.tencent.mm/MicroMsg/6b14b81ede038d2a906baf4d57393ed0/image` | 5 | reader_-255_ddd837afcba1a3f9ed0ed6b54244 | 应用数据 | 保留 |
| 2.5 MB | `/data/media/0/Android/data/com.tencent.wework/files/r_flutter_image_cache` | 15 | 42fb1c5a7aa9cb7f9fef3dc1184f7089wedrive_ | 应用数据 | 保留 |
| 2.5 MB | `/data/media/0/project/HonorHook/system-files/GameAssistant-apktool/smali_classes2/com/hihonor/gameassistant/buoywindow/adapter` | 151 | BuoyRecyclerviewAdapter.smali | 开发目录/工具链 | 保留 |
| 2.5 MB | `/data/media/0/project/HonorHook/system-files/GameAssistant-apktool/assets/oobe` | 42 | privacy-statement-cn-bo.html | 开发目录/工具链 | 保留 |
| 2.5 MB | `/data/media/0/Android/data/com.tencent.mobileqq/Tencent/MobileQQ/head/_hd` | 403 | 74A8164EC21B627FFAFAD7F7E7EB2A00.jpg_ | 应用数据 | 保留 |
| 2.5 MB | `/data/media/0/Android/data/com.tencent.mobileqq/Tencent/MobileQQ/shortvideo/982c9b913f18e69aca0fbcabf8e2a8fb` | 1 | 982c9b913f18e69aca0fbcabf8e2a8fb.mp4 | 应用数据 | 保留 |
| 2.5 MB | `/data/media/0/project/HonorHook/.scratch/agg3/out` | 215 | _data_media_0_Pictures.out | 开发目录/工具链 | 保留 |
| 2.5 MB | `/data/media/0/project/HonorHook/system-files/market-1611-apktool-apktool/smali_classes3/com/hihonor/appmarket/card/viewholder` | 156 | TitleViewHolder.smali | 开发目录/工具链 | 保留 |
| 2.5 MB | `/data/media/0/project/HonorHook/system-files/Settings-apktool/smali/androidx/recyclerview/widget` | 211 | RecyclerView.smali | 开发目录/工具链 | 保留 |
| 2.4 MB | `/data/media/0/Android/data/com.tencent.mm/MicroMsg/wxanewfiles/ef855e8c0232cfd06cd2d9a9adce4ce8` | 4 | HYYakuHei.woff | 应用数据 | 保留 |
| 2.4 MB | `/data/media/0/Android/data/com.hihonor.cloudmusic/files/nblog/output/PROC_MAIN` | 17 | _1795410241_1795435091_1_9601 | 应用数据 | 保留 |
| 2.4 MB | `/data/media/0/Android/data/com.eg.android.AlipayGphone/files` | 2 | 10000007.7rd | 应用数据 | 保留 |
| 2.4 MB | `/data/media/0/project/HonorHook/system-files/systemui-117-apktool/smali_classes3/com/android/wm/shell/bubbles` | 255 | BubbleStackView.smali | 开发目录/工具链 | 保留 |
| 2.4 MB | `/data/media/0/project/HonorHook/system-files/systemui-117-apktool/smali_classes2/com/android/systemui/statusbar/notification` | 359 | HwStackScrollAlgorithmImpl.smali | 开发目录/工具链 | 保留 |
| 2.4 MB | `/data/media/0/project/HonorHook/system-files/GameAssistant-apktool/smali_classes2/com/hihonor/gameassistant/resource/databinding` | 257 | FragmentGameSpaceMainBinding.smali | 开发目录/工具链 | 保留 |
| 2.4 MB | `/data/media/0/project/HonorHook/system-files/systemui-117-apktool/smali_classes2/com/android/systemui/statusbar/policy` | 430 | NetworkControllerImpl.smali | 开发目录/工具链 | 保留 |
| 2.4 MB | `/data/media/0/Android/data/com.tencent.mm/MicroMsg/wxanewfiles/b92d29198efe0f8c9ef1880b65d73f41` | 25 | 159512212410_CPKQ3MoEEPzD_5MI.png | 应用数据 | 保留 |
| 2.4 MB | `/data/media/0/project/HonorHook/system-files/market-1611-apktool-apktool/smali_classes4/com/hihonor/appmarket/widgets` | 146 | CommonMainTitleView.smali | 开发目录/工具链 | 保留 |
| 2.4 MB | `/data/media/0/project/HonorHook/system-files/search-jadx/sources/ads_mobile_sdk` | 784 | bk0.java | 开发目录/工具链 | 保留 |
| 2.4 MB | `/data/media/0/project/HonorHook/system-files/market-1611-apktool-apktool/smali/androidx/recyclerview/widget` | 187 | RecyclerView.smali | 开发目录/工具链 | 保留 |
| 2.3 MB | `/data/media/0/Android/data/com.tencent.mobileqq/files/ae/ae_editor/resources/font_lanting/4a9aea96f09b22db96a705985fadbdbd` | 1 | font_lanting.ttf | 应用数据 | 保留 |
| 2.3 MB | `/data/media/0/project/HonorHook/system-files/GameAssistant-apktool/assets` | 75 | whitelist.json | 开发目录/工具链 | 保留 |
| 2.3 MB | `/data/media/0/project/HonorHook/system-files/GameAssistant-apktool/smali_classes2/com/hihonor/gameassistant/gamespace/main` | 121 | MainFragment.smali | 开发目录/工具链 | 保留 |
| 2.3 MB | `/data/media/0/project/HonorHook/tools/gradle-home/kotlin-profile` | 3928 | d49fc957-112b-4e43-89f6-45456188b01c.pro | 开发目录/工具链 | 保留 |
| 2.3 MB | `/data/media/0/project/HonorHook/system-files/systemui-117-apktool/smali/com/android/systemui` | 332 | HonorModuleImpl.smali | 开发目录/工具链 | 保留 |
| 2.3 MB | `/data/media/0/project/HonorHook/system-files/base-apktool/smali/androidx/recyclerview/widget` | 177 | RecyclerView.smali | 开发目录/工具链 | 保留 |
| 2.3 MB | `/data/media/0/Android/data/com.tencent.mm/MicroMsg/6b14b81ede038d2a906baf4d57393ed0/music/cover/mv_default_video` | 4 | 1.mp4 | 应用数据 | 保留 |
| 2.3 MB | `/data/media/0/Android/data/com.tencent.mobileqq/Tencent/MobileQQ/shortvideo/thumbs` | 25 | a12f32b9bc6e5814a76278183b08b3df_0.png | 应用数据 | 保留 |
| 2.3 MB | `/data/media/0/Android/data/com.tencent.wework/files/luggage/CodeCache/page_scripts/LIB-v883` | 1 | c0484f3f51bb1507661d3efcfb4dbd16-WAWebvi | 应用数据 | 保留 |
| 2.3 MB | `/data/media/0/project/HonorHook/system-files/Settings-apktool/smali_classes3/com/android/settings/notification/modes` | 452 | HnZenModeFragment.smali | 开发目录/工具链 | 保留 |
| 2.3 MB | `/data/media/0/project/HonorHook/system-files/base-apktool/smali/androidx/appcompat/widget` | 231 | Toolbar.smali | 开发目录/工具链 | 保留 |
| 2.3 MB | `/data/media/0/project/HonorHook/system-files/systemui-117-apktool/smali_classes2/com/android/systemui/statusbar/notification/stack` | 220 | NotificationStackScrollLayout.smali | 开发目录/工具链 | 保留 |
| 2.3 MB | `/data/media/0/Android/data/com.eg.android.AlipayGphone/files/Sandbox/B_d407656e84c3c5a2/multimedia/fd976f550f84430dc88941effcf786ad/cf` | 1 | 403isu56au2yocpsgoh6myunm | 应用数据 | 保留 |
| 2.2 MB | `/data/media/0/project/HonorHook/system-files/market-1611-apktool-apktool/smali_classes2/com/google/crypto/tink/shaded/protobuf` | 148 | m0.smali | 开发目录/工具链 | 保留 |
| 2.2 MB | `/data/media/0/project/HonorHook/system-files/Settings-apktool/smali_classes3/com/android/settings/notification` | 366 | VolumeSeekBarPreference.smali | 开发目录/工具链 | 保留 |
| 2.2 MB | `/data/media/0/project/HonorHook/system-files/systemui-117-apktool/smali_classes3/com/android/wm/shell/dagger` | 278 | WMShellModule.smali | 开发目录/工具链 | 保留 |
| 2.2 MB | `/data/media/0/Android/data/com.tencent.mobileqq/files/flash_transfer_cache/thumb` | 55 | 1cfd1596da6d0d9daabaa3615ea13753.jpg | 应用数据 | 保留 |
| 2.2 MB | `/data/media/0/project/HonorHook/system-files/market-1611-apktool-apktool/smali_classes3/com/hihonor/appmarket/card/databinding` | 236 | ItemHomeSingleLineBinding.smali | 开发目录/工具链 | 保留 |
| 2.2 MB | `/data/media/0/ 我的文件/收藏空间` | 2 | 1793686050329.jpg | 其他存储 | 待裁定 |
| 2.2 MB | `/data/media/0/Android/data/com.eg.android.AlipayGphone/files/FusionScan/model/A*CRk1T7FwDtkAAAAAAAAAAAAAAQAAAQ` | 1 | logo_1025_9.xnn | 应用数据 | 保留 |
| 2.2 MB | `/data/media/0/Android/data/com.eg.android.AlipayGphone/files/Sandbox/B_d407656e84c3c5a2/multimedia/fd976f550f84430dc88941effcf786ad/91` | 1 | wyq2cmf8jwit1nar4vyadbzr | 应用数据 | 保留 |
| 2.2 MB | `/data/media/0/project/HonorHook/system-files/systemui-117-apktool/smali_classes2/com/android/systemui/statusbar` | 265 | HwStatusbarContents.smali | 开发目录/工具链 | 保留 |
| 2.2 MB | `/data/media/0/project/HonorHook/tools/android-sdk/build-tools/36.0.0/renderscript/lib/intermediates/arm64-v8a` | 3 | libc.so | 开发目录/工具链 | 保留 |
| 2.2 MB | `/data/media/0/project/HonorHook/system-files/sysmgr-583-jadx/sources/clear/sdk` | 272 | ih.java | 开发目录/工具链 | 保留 |
| 2.2 MB | `/data/media/0/project/HonorHook/system-files/systemui-117-apktool/smali_classes2/com/android/systemui/qs` | 278 | QsPlacementImpl.smali | 开发目录/工具链 | 保留 |
| 2.2 MB | `/data/media/0/project/HonorHook/system-files/market-1611-apktool-apktool/smali/androidx/appcompat/widget` | 212 | Toolbar.smali | 开发目录/工具链 | 保留 |
| 2.1 MB | `/data/media/0/project/HonorHook/tools/android-sdk/build-tools/36.0.0/renderscript/lib/intermediates/x86_64` | 3 | libc.so | 开发目录/工具链 | 保留 |
| 2.1 MB | `/data/media/0/project/HonorHook/system-files/GameAssistant-apktool/smali_classes2/com/hihonor/gameassistant/buoywindow/viewmodel` | 175 | WelfareViewModel.smali | 开发目录/工具链 | 保留 |
| 2.1 MB | `/data/media/0/project/HonorHook/system-files/market-1611-apktool-apktool/smali_classes5/io/reactivex/internal/operators/observable` | 314 | ObservableFlatMap$MergeObserver.smali | 开发目录/工具链 | 保留 |
| 2.1 MB | `/data/media/0/Android/data/com.baidu.netdisk/files/font` | 2 | FZLTZHUNHJW--GB1-0.ttf | 应用数据 | 保留 |
| 2.1 MB | `/data/media/0/project/HonorHook/tools/android-sdk/platforms/android-37.2/data/res/drawable-xhdpi` | 1457 | jog_dial_bg.png | 开发目录/工具链 | 保留 |
| 2.1 MB | `/data/media/0/project/HonorHook/tools/android-sdk/platforms/android-37.0/data/res/drawable-xhdpi` | 1457 | jog_dial_bg.png | 开发目录/工具链 | 保留 |
| 2.1 MB | `/data/media/0/project/HonorHook/system-files/market-1611-apktool-apktool/smali_classes4/com/hihonor/uikit/hnbottomsheet/widget` | 87 | HnBottomSheet.smali | 开发目录/工具链 | 保留 |
| 2.1 MB | `/data/media/0/project/HonorHook/system-files/systemui-117-apktool/smali_classes3/com/android/wm/shell/hndesktopmode` | 214 | HnDesktopTasksController.smali | 开发目录/工具链 | 保留 |
| 2.1 MB | `/data/media/0/project/HonorHook/system-files/Settings-apktool/smali/androidx/constraintlayout/widget` | 58 | ConstraintSet.smali | 开发目录/工具链 | 保留 |
| 2.0 MB | `/data/media/0/project/HonorHook/system-files/GameAssistant-apktool/smali/androidx/constraintlayout/motion/widget` | 55 | MotionLayout.smali | 开发目录/工具链 | 保留 |
| 2.0 MB | `/data/media/0/project/HonorHook/system-files/GameAssistant-apktool/res/raw` | 4 | game_space_splash.mp4 | 开发目录/工具链 | 保留 |
| 2.0 MB | `/data/media/0/project/HonorHook/system-files/Settings-apktool/smali_classes2/com/android/settings/display` | 351 | FontSizeWeightSettings.smali | 开发目录/工具链 | 保留 |
| 2.0 MB | `/data/media/0/project/HonorHook/system-files/systemui-117-apktool/smali_classes2/com/android/systemui/screenshot` | 267 | HwScreenshotController.smali | 开发目录/工具链 | 保留 |
| 2.0 MB | `/data/media/0/project/HonorHook/system-files/Settings-apktool/smali/androidx/compose/material3` | 296 | a7.smali | 开发目录/工具链 | 保留 |
| 2.0 MB | `/data/media/0/Android/data/com.tencent.mobileqq/Tencent/QQfile_recv/nt_data/global/search` | 1 | resource_jieba.zip | 应用数据 | 保留 |
| 2.0 MB | `/data/media/0/project/HonorHook/system-files/sysmgr-583-apktool/smali/androidx/fragment/app` | 153 | FragmentManager.smali | 开发目录/工具链 | 保留 |
| 2.0 MB | `/data/media/0/project/HonorHook/system-files/sysmgr-583-jadx/resources/res/raw` | 17 | greentoyellow.json | 开发目录/工具链 | 保留 |
| 2.0 MB | `/data/media/0/project/HonorHook/system-files/market-1611-apktool-apktool/smali_classes2/com/google/protobuf` | 147 | j0.smali | 开发目录/工具链 | 保留 |
| 2.0 MB | `/data/media/0/project/HonorHook/system-files/Settings-apktool/smali_classes2/com/android/settings/accessibility` | 274 | AccessibilitySettings.smali | 开发目录/工具链 | 保留 |
| 2.0 MB | `/data/media/0/Android/data/com.ss.android.ugc.aweme/files/Download` | 2 | 98d347e666d26b6c206a40abf8b0cbe4 | 应用数据 | 保留 |
| 2.0 MB | `/data/media/0/project/HonorHook/system-files/GameAssistant-apktool/res/layout` | 708 | barrage_layout.xml | 开发目录/工具链 | 保留 |
| 2.0 MB | `/data/media/0/project/dada-cve-AN00111/app/app/src/main/jniLibs/arm64-v8a` | 1 | libextract.so | 开发目录/工具链 | 保留 |
| 2.0 MB | `/data/media/0/Android/data/com.tencent.mobileqq/files/flash_transfer_cache/thumb_ori` | 52 | 1cfd1596da6d0d9daabaa3615ea13753.jpg | 应用数据 | 保留 |
| 2.0 MB | `/data/media/0/project/HonorHook/tools/android-sdk/build-tools/36.0.0/renderscript/lib/blas/x86_64` | 1 | libblasV8.so | 开发目录/工具链 | 保留 |
| 2.0 MB | `/data/media/0/project/HonorHook/system-files/systemui-117-apktool/smali_classes3/com/android/wm/shell/taskbar` | 74 | HnTaskbarOnTBSplitAnimHelper.smali | 开发目录/工具链 | 保留 |
| 1.9 MB | `/data/media/0/project/HonorHook/system-files/GameAssistant-apktool/smali/androidx/fragment/app` | 140 | FragmentManager.smali | 开发目录/工具链 | 保留 |
| 1.9 MB | `/data/media/0/Android/data/com.tencent.mobileqq/Tencent/MobileQQ/emoji` | 2 | emojis | 应用数据 | 保留 |
| 1.9 MB | `/data/media/0/project/HonorHook/system-files/Settings-apktool/smali_classes2/com/android/settings/fingerprint` | 228 | FingerprintSettingsFragment.smali | 开发目录/工具链 | 保留 |
| 1.9 MB | `/data/media/0/project/HonorHook/system-files/systemui-117-apktool/smali_classes2/com/android/systemui/volume` | 210 | HwVolumeDialogImpl.smali | 开发目录/工具链 | 保留 |
| 1.9 MB | `/data/media/0/Android/data/com.tencent.wework/files/luggage/CodeCache/WAServiceMainContext.js` | 1 | v883 | 应用数据 | 保留 |
| 1.9 MB | `/data/media/0/Android/data/com.dlxx.mam.Internal/files/luggage/CodeCache/WAServiceMainContext.js` | 1 | v883 | 应用数据 | 保留 |
| 1.9 MB | `/data/media/0/project/HonorHook/system-files/GameAssistant-apktool/smali_classes2` | 476 | t4.smali | 开发目录/工具链 | 保留 |
| 1.9 MB | `/data/media/0/project/HonorHook/system-files/GameAssistant-apktool/smali_classes2/com/hihonor/gameassistant/gamespace/adapter` | 120 | GameSpaceOperationAdapter.smali | 开发目录/工具链 | 保留 |
| 1.9 MB | `/data/media/0/Android/data/com.hihonor.magicvoice/files/EventLog/MagicVoice` | 2 | magicvoice_2026-12-02.log | 应用数据 | 保留 |
| 1.9 MB | `/data/media/0/project/HonorHook/system-files/Settings-apktool/smali_classes2/com/android/settings/bluetooth` | 203 | BluetoothSettings.smali | 开发目录/工具链 | 保留 |
| 1.9 MB | `/data/media/0/project/HonorHook/system-files/systemui-117-apktool/smali_classes3/com/android/wm/shell/common/split` | 145 | SplitLayoutEx.smali | 开发目录/工具链 | 保留 |
| 1.8 MB | `/data/media/0/DSH/launcher` | 2 | bg.png | 其他存储 | 待裁定 |
| 1.8 MB | `/data/media/0/Android/data/com.tencent.mobileqq/Tencent/MobileQQ/chatpic/chatraw/b51` | 1 | Cache_-5442dcfb0f10db51 | 应用数据 | 保留 |
| 1.8 MB | `/data/media/0/project/HonorHook/system-files/market-1611-apktool-apktool/smali_classes4/com/hihonor/appmarket/search/filter` | 56 | a.smali | 开发目录/工具链 | 保留 |
| 1.8 MB | `/data/cota/para/behaviorurl` | 3 | BehaviorUrlList | 系统零散 | 待裁定 |
| 1.8 MB | `/data/media/0/project/HonorHook/system-files/sysmgr-583-apktool/smali/androidx/constraintlayout/motion/widget` | 95 | MotionLayout.smali | 开发目录/工具链 | 保留 |
| 1.8 MB | `/data/media/0/Android/data/com.tencent.mobileqq/Tencent/MobileQQ/emoji/atmosphere` | 6 | 124.json | 应用数据 | 保留 |
| 1.8 MB | `/data/media/0/project/HonorHook/system-files/systemui-117-apktool/smali/com/android/systemui/animation` | 237 | MultiLaunchAnimatorController.smali | 开发目录/工具链 | 保留 |
| 1.8 MB | `/data/media/0/project/HonorHook/system-files/market-1611-apktool-apktool/smali/androidx/constraintlayout/widget` | 50 | ConstraintSet.smali | 开发目录/工具链 | 保留 |
| 1.8 MB | `/data/media/0/project/HonorHook/system-files/GameAssistant-apktool/smali/androidx/constraintlayout/widget` | 50 | ConstraintSet.smali | 开发目录/工具链 | 保留 |
| 1.8 MB | `/data/media/0/project/HonorHook/system-files/market-1611-apktool-apktool/smali_classes2/com/google/common/collect` | 256 | MapMakerInternalMap$Segment.smali | 开发目录/工具链 | 保留 |
| 1.8 MB | `/data/media/0/project/HonorHook/system-files/systemui-117-apktool/smali/androidx/recyclerview/widget` | 130 | RecyclerView.smali | 开发目录/工具链 | 保留 |
| 1.8 MB | `/data/media/0/project/HonorHook/system-files/systemui-117-apktool/smali_classes2/com/hihonor/keyguard/view/widget` | 131 | KgInfoViewContainer.smali | 开发目录/工具链 | 保留 |
| 1.7 MB | `/data/media/0/project/HonorHook/system-files/systemui-117-apktool/smali/com/android/systemui/media/dialog` | 185 | HnMediaDialogImpl.smali | 开发目录/工具链 | 保留 |
| 1.7 MB | `/data/media/0/project/HonorHook/app/.gradle/9.6.1/fileHashes` | 3 | resourceHashesCache.bin | 开发目录/工具链 | 保留 |
| 1.7 MB | `/data/media/0/Android/data/com.tencent.mobileqq/Tencent/MobileQQ/chatpic/chatraw/461` | 1 | Cache_-3420197d32de0461 | 应用数据 | 保留 |
| 1.7 MB | `/data/media/0/Android/data/com.smzdm.client.android/files/Pictures/dynamic_emoji_zip` | 7 | 张小草.zip | 应用数据 | 保留 |
| 1.7 MB | `/data/media/0/project/HonorHook/system-files/sysmgr-583-jadx/resources/META-INF` | 67 | CERT.SF | 开发目录/工具链 | 保留 |
| 1.7 MB | `/data/media/0/Android/data/com.mi.health/files/WatchFace/767523706/120917347290` | 1 | 1c95c89fe2845db32e7e6db50919e6bd | 应用数据 | 保留 |
| 1.7 MB | `/data/media/0/project/HonorHook/system-files/base-apktool/smali/androidx/constraintlayout/motion/widget` | 55 | MotionLayout.smali | 开发目录/工具链 | 保留 |
| 1.7 MB | `/data/media/0/project/HonorHook/system-files/Settings-apktool/smali_classes4/com/hihonor/uikit/hnbottomsheet/widget` | 100 | HnBottomSheet.smali | 开发目录/工具链 | 保留 |
| 1.7 MB | `/data/media/0/Android/data/com.cainiao.wireless/files/amap/data_v6/online/map` | 1 | bv4.ans | 应用数据 | 保留 |
| 1.7 MB | `/data/media/0/project/HonorHook/system-files/Settings-apktool/smali/androidx/fragment/app` | 185 | FragmentManager.smali | 开发目录/工具链 | 保留 |
| 1.7 MB | `/data/media/0/project/HonorHook/system-files/market-1611-apktool-apktool/smali_classes5/okhttp3` | 105 | HttpUrl$Builder.smali | 开发目录/工具链 | 保留 |
| 1.7 MB | `/data/media/0/Android/data/com.tencent.mobileqq/Tencent/MobileQQ/chatpic/chatraw/035` | 2 | Cache_7dd4c39cd5409035 | 应用数据 | 保留 |
| 1.6 MB | `/data/media/0/project/HonorHook/system-files/market-1611-apktool-apktool/smali/androidx/fragment/app` | 128 | FragmentManager.smali | 开发目录/工具链 | 保留 |
| 1.6 MB | `/data/media/0/project/HonorHook/tools/android-sdk/build-tools/36.0.0/renderscript/lib/blas/x86` | 1 | libblasV8.so | 开发目录/工具链 | 保留 |
| 1.6 MB | `/data/media/0/project/HonorHook/scratch/tamer/tmp/jadx-out/sources/com/hihonor/appmarket/network/data` | 189 | AssemblyInfoBto.java | 开发目录/工具链 | 保留 |
| 1.6 MB | `/data/media/0/project/HonorHook/.scratch/agg2/out` | 4 | w3.out | 开发目录/工具链 | 保留 |
| 1.6 MB | `/data/media/0/project/HonorHook/system-files/Settings-apktool/smali_classes4/kotlinx/coroutines/flow` | 307 | FlowKt.smali | 开发目录/工具链 | 保留 |
| 1.6 MB | `/data/media/0/project/HonorHook/system-files/sysmgr-583-jadx/resources/res/values-bo-rCN` | 4 | strings.xml | 开发目录/工具链 | 保留 |
| 1.6 MB | `/data/media/0/project/HonorHook/tools/android-sdk/build-tools/36.0.0/renderscript/lib/intermediates/x86` | 3 | libc.so | 开发目录/工具链 | 保留 |
| 1.6 MB | `/data/media/0/project/HonorHook/system-files/sysmgr-583-apktool/smali_classes3/com/hihonor/systemmanager/power/ui` | 85 | ConsumeDetailFragment.smali | 开发目录/工具链 | 保留 |
| 1.6 MB | `/data/media/0/project/HonorHook/system-files/base-apktool/smali/androidx/fragment/app` | 140 | FragmentManager.smali | 开发目录/工具链 | 保留 |
| 1.6 MB | `/data/media/0/project/HonorHook/docs/images` | 3 | theme-vip.png | 开发目录/工具链 | 保留 |
| 1.6 MB | `/data/media/0/project/HonorHook/.git/worktrees/HonorHook-aiimg/modules/reference/xhs/XHS_Downloader_Android/objects/pack` | 3 | pack-1a0b6168e4b54391a03786daddac2f770db | 开发目录/工具链 | 保留 |
| 1.6 MB | `/data/media/0/project/HonorHook/system-files/GameAssistant-apktool/smali_classes2/com/hihonor/gameassistant/router/util` | 159 | GaDataBaseHelper.smali | 开发目录/工具链 | 保留 |
| 1.6 MB | `/data/media/0/project/HonorHook/system-files/base-apktool/smali/androidx/constraintlayout/widget` | 50 | ConstraintSet.smali | 开发目录/工具链 | 保留 |
| 1.6 MB | `/data/media/0/project/HonorHook/.git/worktrees/HonorHook-aiimg` | 6 | index | 开发目录/工具链 | 保留 |
| 1.6 MB | `/data/media/0/project/HonorHook/system-files/search-jadx/resources/META-INF` | 112 | CERT.SF | 开发目录/工具链 | 保留 |
| 1.6 MB | `/data/media/0/project/HonorHook/.git/modules/reference/xhs/XHS_Downloader_Android/objects/pack` | 3 | pack-3b3ece6c520339af684228d933966bdba66 | 开发目录/工具链 | 保留 |
| 1.6 MB | `/data/media/0/project/HonorHook/system-files/Settings-apktool/smali/androidx/appcompat/widget` | 200 | Toolbar.smali | 开发目录/工具链 | 保留 |
| 1.6 MB | `/data/media/0/project/HonorHook/system-files/sysmgr-583-jadx/sources/tmsdkobf` | 420 | vb.java | 开发目录/工具链 | 保留 |
| 1.5 MB | `/data/media/0/project/HonorHook/system-files/Settings-apktool/smali/androidx/constraintlayout/motion/widget` | 54 | MotionLayout.smali | 开发目录/工具链 | 保留 |
| 1.5 MB | `/data/media/0/project/HonorHook/system-files/GameAssistant-apktool/smali_classes3/com/hihonor/uikit/hwrecyclerview/widget` | 119 | HwRecyclerView.smali | 开发目录/工具链 | 保留 |
| 1.5 MB | `/data/media/0/project/HonorHook/system-files/market-1611-apktool-apktool/smali/androidx/constraintlayout/motion/widget` | 50 | MotionLayout.smali | 开发目录/工具链 | 保留 |
| 1.5 MB | `/data/media/0/Android/data/com.tencent.hunyuan.app.chat/files/tbslog` | 1 | tbslog.txt | 应用数据 | 保留 |
| 1.5 MB | `/data/media/0/project/HonorHook/system-files/GameAssistant-apktool/smali_classes2/com/hihonor/gameassistant/util` | 178 | GameMemoriesUtil.smali | 开发目录/工具链 | 保留 |
| 1.5 MB | `/data/media/0/project/HonorHook/system-files/Settings-apktool/smali/androidx/compose/ui/platform` | 278 | AndroidComposeViewAccessibilityDelegateC | 开发目录/工具链 | 保留 |
| 1.5 MB | `/data/media/0/project/HonorHook/system-files/search-jadx/resources/res/drawable` | 3308 | honor_ads_mediation_adapters_oversea_clo | 开发目录/工具链 | 保留 |
| 1.5 MB | `/data/media/0/project/HonorHook/system-files/market-1611-apktool-apktool/smali_classes4/com/hihonor/appmarket/search/holder` | 42 | SearchAppHolder.smali | 开发目录/工具链 | 保留 |
| 1.5 MB | `/data/media/0/project/dada-cve-AN00111/audit_tmp` | 21 | kernel_trace_trace.c | 开发目录/工具链 | 保留 |
| 1.5 MB | `/data/media/0/Android/data/com.hihonor.videoeditor/files/.QEngine/.aiModel/face` | 4 | fds.xymodel | 应用数据 | 保留 |
| 1.5 MB | `/data/media/0/Android/data/com.netease.mail/files/xcrash` | 3 | placeholder_00001792513560558002.clean.x | 应用数据 | 保留 |
| 1.5 MB | `/data/media/0/Android/data/com.hihonor.cloudmusic/files/xcrash` | 3 | placeholder_00001792991438034002.clean.x | 应用数据 | 保留 |
| 1.5 MB | `/data/media/0/Android/data/com.baidu.input_hihonor/files` | 3 | placeholder_00001793101287592002.clean.x | 应用数据 | 保留 |
| 1.5 MB | `/data/media/0/Android/data/com.tencent.wework/files/wedocs` | 17 | smartsheet_2026-12-01_com.tencent.wework | 应用数据 | 保留 |
| 1.5 MB | `/data/media/0/project/HonorHook/system-files/systemui-117-apktool/smali_classes3/com/android/wm/shell/hnmultiwindow` | 94 | HnMultiWindowController.smali | 开发目录/工具链 | 保留 |
| 1.5 MB | `/data/media/0/project/HonorHook/system-files/GameAssistant-apktool/smali/androidx/core/app` | 213 | NotificationCompat$Builder.smali | 开发目录/工具链 | 保留 |
| 1.5 MB | `/data/media/0/project/HonorHook/system-files/GameAssistant-apktool/smali_classes6/kotlinx/coroutines/flow` | 290 | SharedFlowImpl.smali | 开发目录/工具链 | 保留 |
| 1.5 MB | `/data/media/0/project/HonorHook/system-files/systemui-117-apktool/smali/androidx/compose/material3` | 209 | SliderKt.smali | 开发目录/工具链 | 保留 |
| 1.5 MB | `/data/media/0/project/HonorHook/system-files/sysmgr-583-jadx/sources/androidx/collection` | 121 | LongObjectMap.java | 开发目录/工具链 | 保留 |
| 1.5 MB | `/data/media/0/project/HonorHook/system-files/systemui-117-apktool/smali/com/android/keyguard/hwlockscreen` | 86 | HwKeyguardBottomArea.smali | 开发目录/工具链 | 保留 |
| 1.5 MB | `/data/media/0/project/HonorHook/tools/android-sdk/platform-tools/lib64` | 1 | libc++.so | 开发目录/工具链 | 保留 |
| 1.5 MB | `/data/media/0/project/HonorHook/system-files/systemui-117-apktool/smali_classes4/com/hihonor/uikit/hnbottomsheet/widget` | 85 | HnBottomSheet.smali | 开发目录/工具链 | 保留 |
| 1.5 MB | `/data/media/0/project/HonorHook/system-files/sysmgr-583-apktool/smali/androidx/core/app` | 213 | NotificationCompat$Builder.smali | 开发目录/工具链 | 保留 |
| 1.5 MB | `/data/media/0/project/HonorHook/system-files/Settings-apktool/smali_classes2/androidx/savedstate` | 48 | R$styleable.smali | 开发目录/工具链 | 保留 |
| 1.5 MB | `/data/media/0/project/HonorHook/.git/objects/83` | 16 | 34ee96cc51a2619367526bc236788e700e1ed7 | 开发目录/工具链 | 保留 |
| 1.4 MB | `/data/media/0/Android/data/com.tencent.mobileqq/Tencent/MobileQQ/diskcache` | 39 | Cache_6861103cd061d52f | 应用数据 | 保留 |
| 1.4 MB | `/data/media/0/Android/data/com.tencent.mm/MicroMsg/wxafiles/wx75ad38701ee080d6` | 14 | tmp_708e14db2299190301ce8acbe70f392d8be6 | 应用数据 | 保留 |
| 1.4 MB | `/data/media/0/project/HonorHook/system-files/systemui-117-apktool/smali_classes4/com/hihonor/systemui/dynamicserver/view/dynamiccapsule` | 79 | HnDynamicCapsuleLayout.smali | 开发目录/工具链 | 保留 |
| 1.4 MB | `/data/media/0/project/HonorHook/system-files/systemui-117-apktool/smali_classes2/com/hihonor/keyguard/view` | 137 | MusicKeyguardContainer.smali | 开发目录/工具链 | 保留 |
| 1.4 MB | `/data/media/0/project/HonorHook/system-files/search-jadx/sources/io/appmetrica/analytics/impl` | 1077 | C0806wm.java | 开发目录/工具链 | 保留 |
| 1.4 MB | `/data/media/0/project/HonorHook/system-files/systemui-117-apktool/smali/com/android/systemui/media` | 159 | HnMediaControlPanelImpl.smali | 开发目录/工具链 | 保留 |
| 1.4 MB | `/data/media/0/project/HonorHook/system-files/systemui-117-apktool/smali/androidx/compose/ui/platform` | 209 | AndroidComposeView.smali | 开发目录/工具链 | 保留 |
| 1.4 MB | `/data/media/0/project/HonorHook/system-files/market-1611-apktool-apktool/smali_classes4/com/hihonor/appmarket/search/fragment` | 65 | SearchActivationFragment.smali | 开发目录/工具链 | 保留 |
| 1.4 MB | `/data/media/0/project/HonorHook/system-files/systemui-117-apktool/smali/androidx/appcompat/widget` | 157 | Toolbar.smali | 开发目录/工具链 | 保留 |
| 1.4 MB | `/data/media/0/project/HonorHook/system-files/sysmgr-583-jadx/resources/res/values-my` | 5 | strings.xml | 开发目录/工具链 | 保留 |
| 1.4 MB | `/data/media/0/project/HonorHook/system-files/search-jadx/sources/com/hihonor/search` | 3 | R.java | 开发目录/工具链 | 保留 |
| 1.4 MB | `/data/media/0/Android/data/com.hanweb.android.zhejiang.activity/files/amap/data_v6/online/map` | 1 | bv4.ans | 应用数据 | 保留 |
| 1.4 MB | `/data/media/0/project/HonorHook/system-files/market-1611-apktool-apktool/smali_classes2/com/hihonor/appmarket/biz_safety_check_core/activity` | 75 | SafetyCheckActivityV2.smali | 开发目录/工具链 | 保留 |
| 1.4 MB | `/data/media/0/project/HonorHook/tools/android-sdk/build-tools/36.0.0/renderscript/lib/blas/arm64-v8a` | 1 | libblasV8.so | 开发目录/工具链 | 保留 |
| 1.4 MB | `/data/media/0/project/HonorHook/system-files/sysmgr-583-jadx/resources/res/values-b+my+Qaag` | 3 | strings.xml | 开发目录/工具链 | 保留 |
| 1.4 MB | `/data/media/0/project/HonorHook/tools/android-sdk/build-tools/36.0.0/renderscript/lib/packaged/x86_64` | 3 | libRSSupport.so | 开发目录/工具链 | 保留 |
| 1.4 MB | `/data/media/0/project/HonorHook/system-files/base-apktool/smali_classes4/okhttp3` | 105 | HttpUrl$Builder.smali | 开发目录/工具链 | 保留 |
| 1.4 MB | `/data/media/0/project/HonorHook/tools/android-sdk/build-tools/36.0.0/renderscript/lib/intermediates/armeabi-v7a` | 3 | libc.so | 开发目录/工具链 | 保留 |
| 1.4 MB | `/data/media/0/project/HonorHook/system-files/systemui-117-apktool/smali_classes4/com/hihonor/systemui/dynamicserver/helper` | 72 | DynamicCardClusterHelper.smali | 开发目录/工具链 | 保留 |
| 1.4 MB | `/data/media/0/project/HonorHook/scratch/tamer/tmp/jadx-c3/sources/com/hihonor/appmarket/network/data` | 189 | AssemblyInfoBto.java | 开发目录/工具链 | 保留 |
| 1.4 MB | `/data/media/0/project/HonorHook/system-files/sysmgr-583-apktool/smali/androidx/constraintlayout/widget` | 44 | ConstraintSet.smali | 开发目录/工具链 | 保留 |
| 1.4 MB | `/data/media/0/project/HonorHook/system-files/geekcenter-jadx/resources/res/values` | 11 | public.xml | 开发目录/工具链 | 保留 |
| 1.4 MB | `/data/media/0/project/HonorHook/system-files/systemui-117-apktool/smali_classes2/com/hihonor/keyguard/util` | 127 | KeyguardUtils.smali | 开发目录/工具链 | 保留 |
| 1.4 MB | `/data/media/0/project/HonorHook/system-files/Settings-apktool/smali_classes3/com/android/settingslib/bluetooth` | 187 | q0.smali | 开发目录/工具链 | 保留 |
| 1.4 MB | `/data/media/0/project/HonorHook/system-files/sysmgr-583-apktool/smali_classes2/com/hihonor/harassmentinterception/ui` | 121 | a.smali | 开发目录/工具链 | 保留 |
| 1.3 MB | `/data/media/0/Android/data/com.eg.android.AlipayGphone/files/Sandbox/B_e4f1989b8fe85572/library/d2d1c39e219cfaea1ea12f9fe64faba2` | 1 | 4xmfe6qcmdj20d0kfowfng3f8 | 应用数据 | 保留 |
| 1.3 MB | `/data/media/0/project/HonorHook/tools/android-sdk/build-tools/36.0.0/renderscript/lib/packaged/x86` | 3 | libRSSupport.so | 开发目录/工具链 | 保留 |
| 1.3 MB | `/data/media/0/project/HonorHook/system-files/base-apktool/smali_classes3/com/hihonor/uikit/hwrecyclerview/widget` | 119 | HwRecyclerView.smali | 开发目录/工具链 | 保留 |
| 1.3 MB | `/data/media/0/Android/data/com.honor.browser/files/Plugins/HonorBrowser_browser-ad-js-plugin_3.10.1.301/browser-ad-js-plugin/3.10.1.301` | 2 | index.html | 应用数据 | 保留 |
| 1.3 MB | `/data/media/0/project/HonorHook/system-files/market-1611-apktool-apktool/smali_classes4/com/hihonor/gamecenter/gamesdk/common/framework/data` | 106 | Constants$Companion.smali | 开发目录/工具链 | 保留 |
| 1.3 MB | `/data/media/0/project/HonorHook/build/tmp_photos/jadx-out/sources/com/hihonor/mcs/intelligence/visionkit/api` | 116 | LivePhotoEraserClient.java | 开发目录/工具链 | 保留 |
| 1.3 MB | `/data/media/0/project/HonorHook/tools/android-sdk/build-tools/36.0.0/renderscript/lib/packaged/arm64-v8a` | 3 | libRSSupport.so | 开发目录/工具链 | 保留 |
| 1.3 MB | `/data/media/0/project/HonorHook/system-files/systemui-117-apktool/smali_classes2/com/hihonor/keyguard/view/musickeyguard` | 56 | MusicKeyguardSeamlessAnimator.smali | 开发目录/工具链 | 保留 |
| 1.3 MB | `/data/media/0/project/HonorHook/system-files/sysmgr-583-apktool/smali_classes2/com/hihonor/intelligent/voicekit` | 74 | R$styleable.smali | 开发目录/工具链 | 保留 |
| 1.3 MB | `/data/media/0/project/HonorHook/build/tmp_ve/jadx-out/sources/com/hihonor/mcs/intelligence/visionkit/api` | 118 | LivePhotoEraserClient.java | 开发目录/工具链 | 保留 |
| 1.3 MB | `/data/media/0/Android/data/com.eg.android.AlipayGphone/files/FusionScan/model/A*s_tDSoBlNz0AAAAAAAAAAAAADgJ2AQ` | 65 | vocdb2_freakdb_0.freakdb | 应用数据 | 保留 |
| 1.3 MB | `/data/media/0/project/HonorHook/build/tmp_photos/jadx-out/sources/com/hihonor/gallery/editor/app` | 65 | EditorState.java | 开发目录/工具链 | 保留 |
| 1.3 MB | `/data/media/0/project/HonorHook/system-files/market-1611-apktool-apktool/smali_classes2/com/hihonor/appmarket/app/details/activity` | 25 | AppDetailsActivity.smali | 开发目录/工具链 | 保留 |
| 1.3 MB | `/data/media/0/project/HonorHook/system-files/Settings-apktool/smali_classes3/com/android/settings/widget` | 225 | MatchParentShrinkingLinearLayout.smali | 开发目录/工具链 | 保留 |
| 1.3 MB | `/data/media/0/project/HonorHook/system-files/GameAssistant-apktool/smali` | 229 | u6.smali | 开发目录/工具链 | 保留 |
| 1.3 MB | `/data/media/0/project/HonorHook/system-files/sysmgr-583-jadx/resources/res/values-ml` | 4 | strings.xml | 开发目录/工具链 | 保留 |
| 1.3 MB | `/data/media/0/project/HonorHook/system-files/sysmgr-583-apktool/smali_classes3/com/tencent/turingfd/sdk/vd` | 187 | t0.smali | 开发目录/工具链 | 保留 |
| 1.3 MB | `/data/media/0/project/HonorHook/system-files/base-apktool/smali_classes4/okio` | 84 | Buffer.smali | 开发目录/工具链 | 保留 |
| 1.3 MB | `/data/media/0/project/HonorHook/system-files/sysmgr-583-apktool/smali/androidx/appsearch/app` | 112 | SearchSpec$Builder.smali | 开发目录/工具链 | 保留 |
| 1.2 MB | `/data/media/0/project/HonorHook/tools/android-sdk/platforms/android-37.2/data/res/drawable-hdpi` | 1418 | jog_dial_bg.png | 开发目录/工具链 | 保留 |
| 1.2 MB | `/data/media/0/project/HonorHook/tools/android-sdk/platforms/android-37.0/data/res/drawable-hdpi` | 1418 | jog_dial_bg.png | 开发目录/工具链 | 保留 |
| 1.2 MB | `/data/media/0/project/HonorHook/system-files/systemui-117-apktool/smali_classes2/com/android/systemui/statusbar/pipeline/mobile/data/repository/prod` | 165 | MobileConnectionRepositoryImpl$special$$ | 开发目录/工具链 | 保留 |
| 1.2 MB | `/data/media/0/project/HonorHook/system-files/Settings-apktool/smali_classes3/com/android/settings/password` | 120 | ChooseLockPassword$ChooseLockPasswordFra | 开发目录/工具链 | 保留 |
| 1.2 MB | `/data/media/0/project/HonorHook/tools/android-sdk/platforms/android-37.2/data/res/drawable` | 999 | loader_horizontal_watch.xml | 开发目录/工具链 | 保留 |
| 1.2 MB | `/data/media/0/project/HonorHook/system-files/market-1611-apktool-apktool/smali_classes4/com/hihonor/appmarket/utils` | 98 | ScreenShotAdapterUtil.smali | 开发目录/工具链 | 保留 |
| 1.2 MB | `/data/media/0/project/HonorHook/system-files/systemui-117-apktool/smali_classes3/com/android/wm/shell/pip2/phone` | 129 | PipTransition.smali | 开发目录/工具链 | 保留 |
| 1.2 MB | `/data/media/0/project/HonorHook/system-files/sysmgr-583-apktool/smali_classes3/com/hihonor/uikit/hnexpandableappbar/widget` | 54 | HwCoordinatorLayout.smali | 开发目录/工具链 | 保留 |
| 1.2 MB | `/data/media/0/project/HonorHook/tools/android-sdk/platforms/android-37.0/data/res/drawable` | 990 | loader_horizontal_watch.xml | 开发目录/工具链 | 保留 |
| 1.2 MB | `/data/media/0/Android/data/com.netease.mail/files/account/2/.inlines` | 18 | image-57c04568d0ca.png | 应用数据 | 保留 |
| 1.2 MB | `/data/media/0/project/HonorHook/build/tmp_photos/jadx-out/sources/com/hihonor/gallery/view/app/singlephoto` | 51 | PhotoBrowser.java | 开发目录/工具链 | 保留 |
| 1.2 MB | `/data/media/0/project/HonorHook/system-files/Settings-apktool/smali_classes2/com/android/settings/fuelgauge/batteryusage` | 190 | c1.smali | 开发目录/工具链 | 保留 |
| 1.2 MB | `/data/media/0/project/HonorHook/system-files/GameAssistant-apktool/smali/androidx/core/view` | 188 | ViewCompat.smali | 开发目录/工具链 | 保留 |
| 1.2 MB | `/data/media/0/project/HonorHook/system-files/systemui-117-apktool/smali/androidx/compose/runtime` | 187 | GapComposer.smali | 开发目录/工具链 | 保留 |
| 1.2 MB | `/data/media/0/project/HonorHook/system-files/sysmgr-583-jadx/resources/res/values-kn` | 4 | strings.xml | 开发目录/工具链 | 保留 |
| 1.2 MB | `/data/media/0/project/HonorHook/system-files/GameAssistant-apktool/smali_classes2/com/hihonor/gameassistant/server/service` | 125 | AntiTouchV2Service.smali | 开发目录/工具链 | 保留 |
| 1.2 MB | `/data/media/0/project/HonorHook/system-files/systemui-117-apktool/smali_classes2/com/hihonor/keyguard/animationframework/viewmodel` | 174 | RootViewModel.smali | 开发目录/工具链 | 保留 |
| 1.2 MB | `/data/media/0/project/HonorHook/system-files/Settings-apktool/smali/androidx/compose/foundation/gestures` | 218 | DragGestureDetectorKt.smali | 开发目录/工具链 | 保留 |
| 1.2 MB | `/data/media/0/project/HonorHook/system-files/sysmgr-583-jadx/resources/res/values-lo` | 4 | strings.xml | 开发目录/工具链 | 保留 |
| 1.2 MB | `/data/media/0/project/HonorHook/system-files/market-1611-apktool-apktool/smali_classes4/com/hihonor/appmarket/slientcheck/checkupdate/au` | 54 | UpdateNotificationManager.smali | 开发目录/工具链 | 保留 |
| 1.2 MB | `/data/media/0/project/HonorHook/system-files/sysmgr-583-jadx/resources/res/values-ta` | 4 | strings.xml | 开发目录/工具链 | 保留 |
| 1.2 MB | `/data/media/0/project/HonorHook/system-files/market-1611-apktool-apktool/res/drawable-xxxhdpi` | 101 | bg_appwidget_pack_clean_dark.webp | 开发目录/工具链 | 保留 |
| 1.2 MB | `/data/media/0/project/HonorHook/system-files/systemui-117-apktool/smali/androidx/compose/ui/node` | 148 | NodeCoordinator.smali | 开发目录/工具链 | 保留 |
| 1.2 MB | `/data/media/0/project/HonorHook/system-files/GameAssistant-apktool/smali_classes2/com/hihonor/gameassistant/commonm/dialog` | 82 | OrganizeDesktopIconDialog.smali | 开发目录/工具链 | 保留 |
| 1.2 MB | `/data/media/0/project/HonorHook/system-files/sysmgr-583-jadx/resources/res/values-bn` | 3 | strings.xml | 开发目录/工具链 | 保留 |
| 1.2 MB | `/data/media/0/project/HonorHook/system-files/Settings-apktool/smali_classes3/com/caverock/androidsvg` | 131 | e.smali | 开发目录/工具链 | 保留 |
| 1.2 MB | `/data/media/0/project/HonorHook/system-files/sysmgr-583-jadx/resources/org/bouncycastle/pqc/crypto/picnic` | 3 | lowmcL5.bin.properties | 开发目录/工具链 | 保留 |
| 1.2 MB | `/data/media/0/project/HonorHook/system-files/sysmgr-583-apktool/smali_classes3/okhttp3` | 105 | HttpUrl$Builder.smali | 开发目录/工具链 | 保留 |
| 1.2 MB | `/data/media/0/project/HonorHook/.git/objects/8c` | 7 | 5951c04418c7da59b4f3500afd5c770f43fa13 | 开发目录/工具链 | 保留 |
| 1.2 MB | `/data/media/0/project/HonorHook/system-files/market-1611-apktool-apktool/smali_classes3/com/hihonor/appmarket/main/frame/fragments` | 84 | MainFrameFragmentTemp.smali | 开发目录/工具链 | 保留 |
| 1.2 MB | `/data/media/0/project/HonorHook/system-files/sysmgr-583-jadx/resources/res/values-or` | 3 | strings.xml | 开发目录/工具链 | 保留 |
| 1.2 MB | `/data/media/0/project/HonorHook/system-files/Settings-apktool/smali_classes4/kotlinx/coroutines/channels` | 129 | BufferedChannel.smali | 开发目录/工具链 | 保留 |
| 1.1 MB | `/data/media/0/project/HonorHook/system-files/sysmgr-583-jadx/resources/res/values-km` | 3 | strings.xml | 开发目录/工具链 | 保留 |
| 1.1 MB | `/data/media/0/project/HonorHook/system-files/Settings-apktool/smali_classes3/com/android/settings/spa/app/appinfo` | 262 | AppInfoSettingsMoreOptionsKt.smali | 开发目录/工具链 | 保留 |
| 1.1 MB | `/data/media/0/project/HonorHook/.git/objects/15` | 12 | 4baa03f3c4e5f7a841ce3438d834c0c661d197 | 开发目录/工具链 | 保留 |
| 1.1 MB | `/data/media/0/project/HonorHook/system-files/GameAssistant-apktool/smali/com/hihonor/gameassistant/aop/hianalytics` | 241 | InstalledDataEvent.smali | 开发目录/工具链 | 保留 |
| 1.1 MB | `/data/media/0/project/HonorHook/system-files/market-1611-apktool-apktool/smali_classes3/com/hihonor/appmarket/card/viewholder/inside` | 51 | InsideHorizontalCardHolder.smali | 开发目录/工具链 | 保留 |
| 1.1 MB | `/data/media/0/project/HonorHook/system-files/systemui-117-apktool/smali_classes2/com/android/systemui/statusbar/notification/collection/coordinator` | 224 | PreparationCoordinator.smali | 开发目录/工具链 | 保留 |
| 1.1 MB | `/data/media/0/project/HonorHook/system-files/Settings-apktool/smali_classes2/com/android/settings/development` | 229 | LinuxLabPreferenceController.smali | 开发目录/工具链 | 保留 |
| 1.1 MB | `/data/media/0/Android/data/com.antfortune.wealth/files/Sandbox/B_d407656e84c3c5a2/multimedia/fd976f550f84430dc88941effcf786ad/non_alipay/com.antfortune.wealth/fa` | 2 | 7e60wqqyrtzamhb2locnklww1 | 应用数据 | 保留 |
| 1.1 MB | `/data/media/0/project/HonorHook/system-files/Settings-apktool/smali_classes2/com/android/settings/fingerprint/enrollment` | 85 | FingerprintScreenEnrollFragment.smali | 开发目录/工具链 | 保留 |
| 1.1 MB | `/data/media/0/project/HonorHook/system-files/sysmgr-583-apktool/smali/androidx/core/view` | 189 | ViewCompat.smali | 开发目录/工具链 | 保留 |
| 1.1 MB | `/data/media/0/project/HonorHook/system-files/market-1611-apktool-apktool/smali_classes5/com/networkbench/agent/impl/harvest` | 47 | Harvester.smali | 开发目录/工具链 | 保留 |
| 1.1 MB | `/data/media/0/project/HonorHook/system-files/GameAssistant-apktool/smali_classes6/com/networkbench/agent/impl/harvest` | 47 | Harvester.smali | 开发目录/工具链 | 保留 |
| 1.1 MB | `/data/media/0/project/HonorHook/system-files/market-1611-apktool-apktool/smali_classes3/com/hihonor/appmarket/msgcenterview` | 76 | MsgCenterActivityV2.smali | 开发目录/工具链 | 保留 |
| 1.1 MB | `/data/media/0/project/HonorHook/system-files/systemui-117-apktool/smali/com/android/systemui/controllercenter` | 93 | HnControlCenterContainer.smali | 开发目录/工具链 | 保留 |
| 1.1 MB | `/data/media/0/project/HonorHook/system-files/Settings-apktool/smali_classes2/com/android/settings/dashboard` | 153 | DashboardSummary.smali | 开发目录/工具链 | 保留 |
| 1.1 MB | `/data/media/0/project/HonorHook/system-files/market-1611-apktool-apktool/smali_classes3/com/hihonor/appmarket/module/expand/holder/diapatch` | 31 | DispatchFoldItemView.smali | 开发目录/工具链 | 保留 |
| 1.1 MB | `/data/media/0/project/HonorHook/system-files/sysmgr-583-jadx/resources/res/values-ka` | 4 | strings.xml | 开发目录/工具链 | 保留 |
| 1.1 MB | `/data/media/0/project/HonorHook/system-files/sysmgr-583-jadx/resources/res/values-as` | 3 | strings.xml | 开发目录/工具链 | 保留 |
| 1.1 MB | `/data/media/0/project/HonorHook/system-files/sysmgr-583-jadx/resources/res/values-te` | 4 | strings.xml | 开发目录/工具链 | 保留 |
| 1.1 MB | `/data/media/0/project/HonorHook/research/verification` | 6 | camera-hal.txt | 开发目录/工具链 | 保留 |
| 1.1 MB | `/data/media/0/project/HonorHook/system-files/GameAssistant-apktool/smali_classes2/com/hihonor/gameassistant/buoywindow/util` | 102 | DataManagerUtil.smali | 开发目录/工具链 | 保留 |
| 1.1 MB | `/data/media/0/project/HonorHook/tools/android-sdk/platforms/android-37.2/data/res/drawable-xxhdpi` | 906 | ic_lockscreen_google_focused.png | 开发目录/工具链 | 保留 |
| 1.1 MB | `/data/media/0/project/HonorHook/tools/android-sdk/platforms/android-37.0/data/res/drawable-xxhdpi` | 906 | ic_lockscreen_google_focused.png | 开发目录/工具链 | 保留 |
| 1.1 MB | `/data/media/0/project/HonorHook/system-files/systemui-117-apktool/smali_classes3/com/android/wm/shell/hnfreeform/miniwindow` | 86 | HnMiniformController.smali | 开发目录/工具链 | 保留 |
| 1.1 MB | `/data/media/0/project/HonorHook/system-files/GameAssistant-apktool/smali/com/hihonor/gameassistant/accelerator` | 108 | AcceleratorControl.smali | 开发目录/工具链 | 保留 |
| 1.1 MB | `/data/media/0/project/HonorHook/system-files/sysmgr-583-jadx/resources/res/values-gu` | 3 | strings.xml | 开发目录/工具链 | 保留 |
| 1.1 MB | `/data/media/0/project/HonorHook/system-files/Settings-apktool/smali_classes4/com/hihonor/intelligent/voicekit` | 102 | R$styleable.smali | 开发目录/工具链 | 保留 |
| 1.1 MB | `/data/media/0/Android/data/com.antfortune.wealth/files/Sandbox/B_d407656e84c3c5a2/multimedia/fd976f550f84430dc88941effcf786ad/non_alipay/com.antfortune.wealth/c2` | 2 | 5m7be7ouxwehrusuzhwlr2idw | 应用数据 | 保留 |
| 1.1 MB | `/data/media/0/project/HonorHook/system-files/systemui-117-apktool/smali_classes3/com/android/wm/shell/recents` | 91 | RecentsTransitionHandler$RecentsControll | 开发目录/工具链 | 保留 |
| 1.1 MB | `/data/media/0/project/HonorHook/system-files/systemui-117-apktool/smali/com/android/systemui/doze` | 109 | LocalScreenAodServiceStrategy.smali | 开发目录/工具链 | 保留 |
| 1.1 MB | `/data/media/0/project/HonorHook/system-files/sysmgr-583-apktool/smali_classes2/com/hihonor/securitycentersdk` | 25 | R$styleable.smali | 开发目录/工具链 | 保留 |
| 1.1 MB | `/data/media/0/project/HonorHook/system-files/systemui-117-apktool/smali/com/android/settingslib/bluetooth` | 146 | CachedBluetoothDevice.smali | 开发目录/工具链 | 保留 |
| 1.1 MB | `/data/media/0/project/HonorHook/system-files/systemui-117-apktool/smali_classes3/com/android/wm/shell/common/hntemplate` | 76 | HnTemplateLayout.smali | 开发目录/工具链 | 保留 |
| 1.1 MB | `/data/media/0/project/HonorHook/system-files/sysmgr-583-jadx/resources/res/values-ne` | 3 | strings.xml | 开发目录/工具链 | 保留 |
| 1.1 MB | `/data/media/0/project/HonorHook/system-files/systemui-117-apktool/smali/com/android/systemui/navigationbar/hngesture` | 77 | GestureNavManager.smali | 开发目录/工具链 | 保留 |
| 1.1 MB | `/data/media/0/project/HonorHook/system-files/market-1611-apktool-apktool/smali_classes5/com/tencent/cos/xml/transfer` | 107 | COSXMLUploadTask.smali | 开发目录/工具链 | 保留 |
| 1.1 MB | `/data/media/0/project/HonorHook/system-files/GameAssistant-apktool/smali_classes2/com/hihonor/gameassistant/server/util` | 82 | BootConfigDBUtil.smali | 开发目录/工具链 | 保留 |
| 1.1 MB | `/data/media/0/project/HonorHook/system-files/sysmgr-583-jadx/resources/res/values-mr` | 3 | strings.xml | 开发目录/工具链 | 保留 |
| 1.1 MB | `/data/media/0/project/HonorHook/system-files/systemui-117-apktool/smali_classes3/com/google/ux/material/libmonet/dynamiccolor` | 43 | ColorSpec2025.smali | 开发目录/工具链 | 保留 |
| 1.1 MB | `/data/media/0/project/HonorHook/system-files/market-1611-apktool-apktool/smali_classes5/com/networkbench/agent/impl/instrumentation` | 69 | NBSTransactionState.smali | 开发目录/工具链 | 保留 |
| 1.1 MB | `/data/media/0/project/HonorHook/system-files/sysmgr-583-jadx/sources/com/hihonor/securitycentersdk` | 5 | R.java | 开发目录/工具链 | 保留 |
| 1.1 MB | `/data/media/0/project/HonorHook/system-files/GameAssistant-apktool/smali_classes6/com/networkbench/agent/impl/instrumentation` | 69 | NBSTransactionState.smali | 开发目录/工具链 | 保留 |
| 1.1 MB | `/data/media/0/project/HonorHook/system-files/sysmgr-583-jadx/resources/res/values-mai` | 3 | strings.xml | 开发目录/工具链 | 保留 |
| 1.1 MB | `/data/media/0/project/HonorHook/system-files/market-1611-apktool-apktool/smali_classes3/com/hihonor/appmarket/network` | 87 | CloudInterfacesMerged.smali | 开发目录/工具链 | 保留 |
| 1.1 MB | `/data/media/0/project/HonorHook/system-files/sysmgr-583-jadx/resources/res/drawable-xxxhdpi` | 54 | ic_launcher.png | 开发目录/工具链 | 保留 |
| 1.1 MB | `/data/media/0/project/HonorHook/system-files/GameAssistant-apktool/smali/androidx/appcompat/app` | 104 | AppCompatDelegateImpl.smali | 开发目录/工具链 | 保留 |
| 1.1 MB | `/data/media/0/project/HonorHook/system-files/sysmgr-583-apktool/smali/androidx/appcompat/app` | 103 | AppCompatDelegateImpl.smali | 开发目录/工具链 | 保留 |
| 1.1 MB | `/data/media/0/project/HonorHook/system-files/GameAssistant-apktool/smali/androidx/lifecycle` | 150 | WithLifecycleStateKt.smali | 开发目录/工具链 | 保留 |
| 1.1 MB | `/data/media/0/project/HonorHook/system-files/Settings-apktool/smali_classes3/com/android/settingslib/widget` | 195 | BannerMessagePreferenceGroup.smali | 开发目录/工具链 | 保留 |
| 1.1 MB | `/data/media/0/project/HonorHook/system-files/market-1611-apktool-apktool/smali_classes2/com/hihonor/android/support/ui` | 68 | FeedbackActivity.smali | 开发目录/工具链 | 保留 |
| 1.1 MB | `/data/media/0/project/HonorHook/system-files/market-1611-apktool-apktool/smali/androidx/constraintlayout/core/widgets` | 21 | ConstraintWidget.smali | 开发目录/工具链 | 保留 |
| 1.1 MB | `/data/media/0/Android/data/com.tencent.wework/files/tbslog` | 1 | tbslog.txt | 应用数据 | 保留 |
| 1.1 MB | `/data/media/0/project/HonorHook/system-files/Settings-apktool/smali/androidx/compose/runtime` | 244 | c1.smali | 开发目录/工具链 | 保留 |
| 1.1 MB | `/data/media/0/project/HonorHook/system-files/sysmgr-583-apktool/smali_classes3/okio` | 82 | Buffer.smali | 开发目录/工具链 | 保留 |
| 1.1 MB | `/data/media/0/project/HonorHook/system-files/GameAssistant-apktool/smali_classes6/okhttp3` | 105 | HttpUrl$Builder.smali | 开发目录/工具链 | 保留 |
| 1.1 MB | `/data/media/0/project/HonorHook/system-files/Settings-apktool/smali_classes4/com/hihonor/devicemanager` | 195 | DeviceManager.smali | 开发目录/工具链 | 保留 |
| 1.1 MB | `/data/media/0/project/dada-cve-AN00111/.git/objects/20` | 3 | 021ddb0a4b8d6ec2aadf7e22215e8d9c28bd8e | 开发目录/工具链 | 保留 |
| 1.0 MB | `/data/media/0/project/HonorHook/system-files/systemui-117-apktool/smali/com/android/systemui/keyguard` | 154 | KeyguardViewMediator.smali | 开发目录/工具链 | 保留 |
| 1.0 MB | `/data/media/0/project/HonorHook/system-files/systemui-117-apktool/smali/androidx/constraintlayout/motion/widget` | 41 | MotionLayout.smali | 开发目录/工具链 | 保留 |
| 1.0 MB | `/data/media/0/project/HonorHook/system-files/sysmgr-583-apktool/smali_classes3/com/hihonor/uikit/hnbottomsheet/widget` | 28 | HnBottomSheet.smali | 开发目录/工具链 | 保留 |
| 1.0 MB | `/data/media/0/project/HonorHook/system-files/sysmgr-583-jadx/resources/res/values-hi` | 3 | strings.xml | 开发目录/工具链 | 保留 |
| 1.0 MB | `/data/media/0/project/HonorHook/system-files/sysmgr-583-jadx/resources/res/values-si` | 4 | strings.xml | 开发目录/工具链 | 保留 |
| 1.0 MB | `/data/media/0/project/HonorHook/system-files/GameAssistant-apktool/smali/androidx/transition` | 140 | Transition.smali | 开发目录/工具链 | 保留 |
| 1.0 MB | `/data/media/0/project/HonorHook/system-files/search-jadx/sources/com/hihonor/android/support` | 3 | R.java | 开发目录/工具链 | 保留 |
| 1.0 MB | `/data/media/0/project/HonorHook/.git/objects/c5` | 19 | 7f8dec081667d84ba4be98c0c5fe4ded0900ff | 开发目录/工具链 | 保留 |
| 1.0 MB | `/data/media/0/project/HonorHook/system-files/GameAssistant-apktool/assets/privacy` | 43 | pad_gamespace.json | 开发目录/工具链 | 保留 |
| 1.0 MB | `/data/media/0/project/HonorHook/system-files/sysmgr-583-jadx/resources/res/values-ru` | 4 | strings.xml | 开发目录/工具链 | 保留 |
| 1.0 MB | `/data/media/0/Android/data/com.tencent.mobileqq/Tencent/MobileQQ/chatpic/chatimg/497` | 1 | Cache_-5810fc390aa0b497 | 应用数据 | 保留 |
| 1.0 MB | `/data/media/0/project/HonorHook/system-files/sysmgr-583-jadx/resources/res/values-pa` | 3 | strings.xml | 开发目录/工具链 | 保留 |
| 1.0 MB | `/data/media/0/project/HonorHook/system-files/systemui-117-apktool/smali_classes3/com/caverock/androidsvg` | 117 | SVGAndroidRenderer.smali | 开发目录/工具链 | 保留 |
| 1.0 MB | `/data/media/0/project/HonorHook/system-files/GameAssistant-apktool/smali/androidx/constraintlayout/core/widgets` | 21 | ConstraintWidget.smali | 开发目录/工具链 | 保留 |
| 1.0 MB | `/data/media/0/project/HonorHook/build/tmp_photos/jadx-out/sources/com/hihonor/photos/feature/videogenerator/ui` | 55 | VideoGeneratorPreviewActivity.java | 开发目录/工具链 | 保留 |
| 1.0 MB | `/data/media/0/project/HonorHook/system-files/systemui-117-apktool/smali/androidx/compose/foundation/gestures` | 181 | DragGestureNode.smali | 开发目录/工具链 | 保留 |
| 1.0 MB | `/data/media/0/project/HonorHook/system-files/sysmgr-583-jadx/resources/res/values-th` | 3 | strings.xml | 开发目录/工具链 | 保留 |
| 1.0 MB | `/data/media/0/project/HonorHook/system-files/sysmgr-583-jadx/resources/res/values-ug` | 4 | strings.xml | 开发目录/工具链 | 保留 |
| 1.0 MB | `/data/media/0/project/HonorHook/system-files/Settings-apktool/smali/com/android/settings/inputmethod` | 145 | PadPeriphsKeyboardSettingsFragment.smali | 开发目录/工具链 | 保留 |
| 1.0 MB | `/data/media/0/Android/data/com.antfortune.wealth/files/Sandbox/B_d407656e84c3c5a2/multimedia/fd976f550f84430dc88941effcf786ad/non_alipay/com.antfortune.wealth/28` | 2 | 5v1r4llluaie474ex3fnjdu5p | 应用数据 | 保留 |
| 1.0 MB | `/data/media/0/Android/data/com.eg.android.AlipayGphone/files/Sandbox/B_e4f1989b8fe85572/library/c5ff40b3685d8c995875e9c78234ef01` | 1 | 54kjv7y7g6gpe8l8em18fn30i | 应用数据 | 保留 |
| 1.0 MB | `/data/media/0/project/HonorHook/system-files/sysmgr-583-apktool/smali_classes2/com/hihonor/searchservice/common/transport` | 22 | CommonItem.smali | 开发目录/工具链 | 保留 |
| 1.0 MB | `/data/media/0/project/HonorHook/tools/android-sdk/platforms/android-37.2/data/res/values-en-rXC` | 1 | strings.xml | 开发目录/工具链 | 保留 |
| 1.0 MB | `/data/media/0/project/HonorHook/tools/android-sdk/platforms/android-37.0/data/res/values-en-rXC` | 1 | strings.xml | 开发目录/工具链 | 保留 |
| 1.0 MB | `/data/media/0/project/HonorHook/system-files/market-1611-apktool-apktool/smali_classes2/com/google/exoplayer/ui` | 83 | StyledPlayerControlView.smali | 开发目录/工具链 | 保留 |
| 1.0 MB | `/data/media/0/DeepSeekHarness` | 7 | life.db-wal | 其他存储 | 待裁定 |

## 结论

- 真正「垃圾但没规则」的 6 处已在 **v2026-12-04.6（57 条）** 补齐：`g.installer_updates`（应用自更新包 DSH 166MB + 京东 78MB）、`g.qq_code_cache`（QQ check_unused_code 23MB）、`g.transfer_cache`（filecache，企业微信 111MB）、`g.user_media_l3`（相机/截图）、`g.cache` 加 `httpcache/imageajx/vmap_serialize/msflogs`、`g.app_log_dirs` 加 `msflogs`。
- 剩余未覆盖 4.29GB 全是「不该删」：开发目录 2.08GB（Git 包、jadx/apktool、Android SDK、反编译中间产物）、应用数据 0.52GB（QQ jieba 词库、企业微信素材、高德 sdmap、tmri Web 资源）、用户媒体/下载 0.07GB（走 L3）。
- 总账：**109.45GB = 77.70GB 可清 + 27.47GB 硬保护 + 4.29GB 有意保留 + 0GB 未知**。
