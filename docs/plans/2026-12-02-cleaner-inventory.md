# /data 全量目录画像（2026-12-02）

> 目的：为用户 m00908「一点点遍历，生成最终的画像」与 m01139「保护区压根没分析」提供**逐目录事实**。

## 方法与口径

- 全量 `find /data -xdev -type f -printf '%s\t%T@\t%p\n'`，实测 **677,987 个文件 / 107,496 个目录**，原始转储 `.scratch/inv/files.tsv`（95MB，不入库）。
- 按父目录逐级累加得到「目录含子目录体积」；取 **≥50MB 且没有被单个子目录吃掉一半体积**的目录作为判定单元，共 **309 个，合计 206.7 GB**（其余为容器目录或明细已被单元覆盖）。
- 判定维度：体积、文件数、主扩展名、最新/最旧 mtime、最大文件名采样；分类口径见文末「口径说明」。
- 脚本：`.scratch/inv/`（dump.sh 采集 / 聚合与分类为本次会话内联 Python），设备 root 执行。

## 分类汇总

| 类别 | 单元数 | 体积 | 判定 |
|---|---:|---:|---|
| 容器 | 2 | 81.29 GB | 容器目录，明细见子行 |
| 用户媒体 | 10 | 39.01 GB | 需确认 L3：用户自己的图片/视频/文档 |
| 应用本体 | 130 | 32.50 GB | 不可删：apk+so+oat，删了应用损坏，省空间应卸载应用 |
| 临时文件 | 4 | 14.14 GB | 可清 L2：/data/local/tmp 等 |
| 构建产物 | 49 | 13.65 GB | 可清 L3：gradle/build 中间产物，可重建 |
| 应用数据 | 40 | 7.48 GB | 需确认 L3：应用 files 目录，部分是真数据 |
| 主题下载包 | 5 | 6.36 GB | 可清 L3：主题商店下载的 .hnt 包 |
| 项目源码/工具 | 27 | 3.12 GB | 保留：用户项目与工具链 |
| 相册缩略图 | 6 | 1.88 GB | 可清 L1：可再生缩略图 |
| 应用缓存 | 10 | 1.87 GB | 可清 L1：cache/rescache/.apolloCache |
| 系统必需 | 7 | 1.37 GB | 不可删 |
| 壁纸主题包 | 2 | 1.05 GB | 可清 L3：壁纸编辑器主题包 |
| 日志 | 7 | 0.84 GB | 可清 L2 |
| 小程序/游戏缓存 | 6 | 0.83 GB | 可清 L2：小程序/小游戏缓存，可重新下载 |
| 系统备份 | 1 | 0.59 GB | 可清 L3：blobstore，删后该应用系统备份链失效 |
| ART 编译缓存 | 1 | 0.36 GB | 可清 L3：删除后自动重编译 |
| 主题数据 | 2 | 0.34 GB | 可清 L3：/data/themes 用户主题 |

## 逐目录明细（≥50MB，按体积降序）

| 体积 | 目录 | 文件 | 主扩展名 | 最新 | 判定 | 类别 | 最大的几个文件 |
|---:|---|---:|---|---|---|---|---|
| 66.9 GB | `/data/media/0` | 661474 | .xml:0 .bin:0 | 2026-12-01 | — | 容器 | .ui.xml(0M) / .android_data_hn_sec.bin(0M) / coverage.ec(0M) |
| 28.9 GB | `/data/media/0/Pictures/小红书` | 12128 | .png:19799 .jpg:7325 | 2026-12-02 | 需确认 L3 | 用户媒体 | xhs_1794724557609_8.jpg(39M) / xhs_6a392f0a000000002103ea1d_1795524215595_0.png( |
| 14.4 GB | `/data/media/0/Android/data` | 43195 | .nomedia:0 | 2026-10-11 | — | 容器 | .nomedia(0M) |
| 13.4 GB | `/data/local/tmp` | 760 | .log:11699 .apk:805 | 2026-12-02 | 可清 L2 | 临时文件 | sogou-debug.log(11692M) / browser-3.10.1.303.apk(167M) / tvm.img(132M) |
| 6.8 GB | `/data/media/0/Movies/小红书` | 125 | .mp4:6852 .mov:123 | 2026-12-02 | 需确认 L3 | 用户媒体 | xhs_6addaae0000000003102746a_hd.mp4(462M) / xhs_6ae33e94000000000f026544_hd.mp4( |
| 5.8 GB | `/data/media/0/project/HonorHook/tools/gradle-home/caches/9.6.1` | 101804 | .properties:0 | 2026-11-30 | 可清 L3 | 构建产物 | gc.properties(0M) |
| 4.6 GB | `/data/media/0/Android/data/com.hihonor.android.thememanager/files/Download/Honor/Themes` | 1470 | .hnt:2478 | 2026-12-02 | 可清 L3 | 主题下载包 | usst1_96df37074f0e4e0eb7f4d2301a8925e9_f8d31cb7b78240d494b091248d8cf0b1.hnt(259M |
| 2.3 GB | `/data/media/0/Android/data/com.hihonor.wallpapereditor/files` | 7031 | .jpg:0 | 2026-12-02 | 需确认 L3 | 应用数据 | historyThumbnailImage.jpg(0M) |
| 2.1 GB | `/data/media/0/project/HonorHook/.buildtmp` | 168075 | .txt:7 .png:3 | 2026-11-26 | 可清 L3 | 构建产物 | search-res.txt(7M) / xhs-index.js(2M) / shot2.png(2M) |
| 1.9 GB | `/data/app/~~n_4f2T1i1wYhbqR_EI137A==/com.dlxx.mam.Internal--s4AVZ26BE4nMlzi8RK4Zg==` | 283 | .apk:623 .prof:0 | 2026-11-27 | 不可删 | 应用本体 | base.apk(623M) / baseline.prof(0M) |
| 1.8 GB | `/data/media/0/Pictures/小红书/moranmoai00` | 1019 | .jpg:1831 | 2026-11-11 | 需确认 L3 | 用户媒体 | 6a9e947c0000000029013403-3.jpg(3M) / 6a71c81d000000003202249d-1.jpg(3M) / 6a900f |
| 1.4 GB | `/data/media/0/Android/data/com.hihonor.android.thememanager/files/Download/Honor/Themes/.payed` | 64 | .hnt:1129 .2#101048690:5 | 2026-12-01 | 可清 L3 | 主题下载包 | a27f1e54cbc24088b2ae3a4fa1280001.hnt(89M) / 7e0ea635d10f43a5a028bfa2edb67b23.hnt |
| 1.3 GB | `/data/media/0/.photoShare/thumb/thumb/PhotoShareDb` | 6 | .db:1344 .db-wal:2 | 2026-12-02 | 可清 L1 | 相册缩略图 | thumbnail.db(732M) / photoshare.db(612M) / photoshare.db-wal(1M) |
| 1.3 GB | `/data/app/~~oGDAqM9Rs-2DwKoydjweaA==/com.hihonor.voiceengine-nGE88OC_09QWKIYgnmCg6Q==` | 31 | .apk:1301 .prof:0 | 2026-11-09 | 不可删 | 应用本体 | base.apk(452M) / central-control-nlu-superfull.apk(259M) / split_voice.apk(245M) |
| 1.1 GB | `/data/app/~~HL-HYskI8GYp1kN3EFoyEg==/com.hihonor.visionengine-VjTvPZ0ShMWfx6TFnAr22Q==` | 135 | .apk:1076 .prof:0 | 2026-11-28 | 不可删 | 应用本体 | featureextract-sm8750.apk(351M) / split_vlm.apk(316M) / imagesegment-full-sm8750 |
| 1.0 GB | `/data/app/~~FTgVflroYH3chLAdyTJEjw==/com.tencent.mobileqq-fn6EZBOMhTaAJPjUslktaA==` | 193 | .apk:384 .prof:0 | 2026-12-01 | 不可删 | 应用本体 | base.apk(384M) / baseline.prof(0M) |
| 1.0 GB | `/data/media/0/Android/data/com.hihonor.wallpapereditor/files/themes` | 1609 | .hnt:928 .json:0 | 2026-12-01 | 可清 L3 | 壁纸主题包 | 1804423019d548679ed8a326c281df1c.hnt(79M) / 727805f3eb70461d85b89cfad5dea58d.hnt |
| 0.9 GB | `/data/app/~~n_4f2T1i1wYhbqR_EI137A==/com.dlxx.mam.Internal--s4AVZ26BE4nMlzi8RK4Zg==/lib/arm64` | 280 | .so:878 | 2026-08-20 | 不可删 | 应用本体 | libwework_framework.so(171M) / libweworklocal_framework.so(55M) / libXNet.so(39M |
| 0.9 GB | `/data/app/~~Av5xkRupizyEQvG7P4UZWA==/com.hihonor.magicvoice-vJokBrwqgAxGVKLLItLaqQ==` | 98 | .apk:489 | 2026-12-02 | 不可删 | 应用本体 | base.apk(489M) |
| 0.8 GB | `/data/app/~~zZqEhMAjDeoqh3gaiNi3vw==/com.tencent.mm-jIhd_CdP-pX0inynQOrxjA==` | 206 | .apk:273 | 2026-11-06 | 不可删 | 应用本体 | base.apk(273M) |
| 0.8 GB | `/data/app/~~bD5oQvGMNz7HdHNia4_TsQ==/com.tencent.wework-zhTywbGvfGpr9TXYPRf5_A==/lib/arm64` | 206 | .so:769 | 2026-11-18 | 不可删 | 应用本体 | libwework_framework.so(174M) / libapp.so(50M) / libm_mail.so(40M) |
| 0.7 GB | `/data/media/0/Pictures/B图` | 21 | .mp4:747 .jpg:1 | 2026-12-01 | 需确认 L3 | 用户媒体 | 简单粗暴 量大管饱 技術討論區 草榴社區_309494056.mp4(351M) / VID_20261104_205136_830.mp4(115M) / V |
| 0.7 GB | `/data/app/~~JN3fhZIq-wLXBD2H17E-ZA==/com.baidu.netdisk-UxISi-wx3GzOXvC-Zkcs6w==` | 159 | .apk:402 .prof:0 | 2026-11-27 | 不可删 | 应用本体 | base.apk(401M) / baseline.prof(0M) |
| 0.7 GB | `/data/app/~~oWRmN3bweEIHVYkH0LTuIA==/com.eg.android.AlipayGphone-BhTBbk_6T1DDarlZsrZMPA==` | 223 | .apk:178 .prof:0 | 2026-11-27 | 不可删 | 应用本体 | base.apk(178M) / baseline.prof(0M) |
| 0.6 GB | `/data/app/~~jI__DQjFnitcQ-vcov-eaw==/com.alibaba.android.rimet-r6XfPrdi25K_F-Wca-rHqg==` | 147 | .apk:366 .prof:0 | 2026-11-27 | 不可删 | 应用本体 | base.apk(365M) / baseline.prof(0M) |
| 0.6 GB | `/data/media/0/Android/data/org.telegram.plus/files/Telegram/Telegram Video` | 51 | .mp4:525 .mov:108 | 2026-11-29 | 需确认 L3 | 应用数据 | 1_5044400687849408838.mp4(104M) / 1_5044263278960707572.mp4(70M) / 1_50467343669 |
| 0.6 GB | `/data/local/tmp/fm` | 18 | .txt:534 .dex:21 | 2026-11-28 | 可清 L2 | 临时文件 | svcmagic_classes.dex.txt(163M) / classes.dex.txt(108M) / classes2.dex.txt(89M) |
| 0.6 GB | `/data/app/~~UIhowbD8zI3hUta_72CaDg==/com.ss.android.ugc.aweme-HTwQKxCPzdIyKnOZ5GSMYw==/oat/arm64` | 3 | .vdex:455 .odex:135 | 2026-12-02 | 不可删 | 应用本体 | base.vdex(454M) / base.odex(134M) / base.art(14M) |
| 0.6 GB | `/data/system/blobstore/blobs` | 88 | (none):600 | 2026-12-02 | 可清 L3 | 系统备份 | 4554024744132095533(48M) / 5101970069071901681(48M) / 3354088121664545733(30M) |
| 0.6 GB | `/data/app/~~vZMJYSIdTV8gY_R_APnh8w==/com.ugreen.pro-_YsPrIgqKr0Km5fPrrua5A==` | 49 | .apk:306 .prof:0 | 2026-11-27 | 不可删 | 应用本体 | base.apk(306M) / baseline.prof(0M) |
| 0.5 GB | `/data/adb` | 394 | (none):5 .lock:0 | 2026-12-02 | 不可删 | 系统必需 | ksud(4M) / .AD_Killer_By_NFQUEUE.operations.lock(0M) / .AD_Killer_By_NFQUEUE.ins |
| 0.5 GB | `/data/media/0/Android/data/bin.mt.plus/files/mcp/ptk02dsb` | 447 | .apk:168 .json:0 | 2026-11-30 | 需确认 L3 | 应用数据 | original.apk(167M) / metadata.json(0M) |
| 0.5 GB | `/data/app/~~anbf-xcwq75wk-tObXWQhA==/com.honor.browser-VqBBITd5LZgrGh4sfCUZOQ==` | 57 | .apk:168 .prof:0 | 2026-11-27 | 不可删 | 应用本体 | base.apk(167M) / baseline.prof(0M) |
| 0.5 GB | `/data/media/0/project/HonorHook/tools/gradle-home/caches/build-cache-1` | 935 | (none):508 .part:2 | 2026-12-02 | 可清 L3 | 构建产物 | 188947f30bdf576350125d4055266c0a(19M) / 74831c4f3f4cee68d9940f619ea0ffb5(5M) / 1 |
| 0.5 GB | `/data/media/0/Android/data/com.xingin.xhs/files/rescache` | 666 | .mp3:413 .m4a:51 | 2026-12-02 | 可清 L1 | 应用缓存 | e0971bb75d1e30cf911be01f4f906da882619505.mp3(13M) / 38a663b9-eade-4327-a90e-c83a |
| 0.5 GB | `/data/media/0/project/HonorHook/tools/gradle-home/caches/modules-2` | 1459 | .lock:0 .properties:0 | 2026-12-02 | 可清 L3 | 构建产物 | modules-2.lock(0M) / gc.properties(0M) |
| 0.5 GB | `/data/app/~~SjhWewvwm9rlVHmFvJNizg==/cn.wps.moffice_eng-wiIsAnH0L-DHFLT9FOqjQw==` | 58 | .apk:167 .prof:0 | 2026-11-27 | 不可删 | 应用本体 | base.apk(167M) / baseline.prof(0M) |
| 0.5 GB | `/data/app/~~qbCXW7oLe87gDRhmhxjWhg==/com.cs_credit_bank-Z7c8pyz8JJiFLbnGJL5Ozw==` | 108 | .apk:199 | 2026-10-11 | 不可删 | 应用本体 | base.apk(198M) |
| 0.5 GB | `/data/app/~~JjcIB3sjx0NZZwOXS1E6vA==/com.tencent.hunyuan.app.chat-9c3snI__n4LbvRms1qtFQw==` | 66 | .apk:135 .prof:0 | 2026-12-01 | 不可删 | 应用本体 | base.apk(135M) / baseline.prof(0M) |
| 0.5 GB | `/data/app/~~rsGCvXWCYy8HXHXR2Y_d2w==/com.antfortune.wealth-ojIO3-r8Itl7qCZvLjGc3g==` | 158 | .apk:131 .prof:0 | 2026-11-27 | 不可删 | 应用本体 | base.apk(130M) / baseline.prof(0M) |
| 0.4 GB | `/data/media/0/project/HonorHook/.buildtmp/search-smali-38` | 61892 | .arsc:9 .xml:0 | 2026-11-18 | 可清 L3 | 构建产物 | resources.arsc(9M) / AndroidManifest.xml(0M) / apktool.yml(0M) |
| 0.4 GB | `/data/app/~~FTgVflroYH3chLAdyTJEjw==/com.tencent.mobileqq-fn6EZBOMhTaAJPjUslktaA==/oat/arm64` | 3 | .vdex:429 .odex:12 | 2026-11-30 | 不可删 | 应用本体 | base.vdex(428M) / base.odex(11M) / base.art(2M) |
| 0.4 GB | `/data/app/~~_QuCT1jY5mFZtOKpzxP0tg==/com.tmri.app.main-EIUuBsCXBpd3NuJgiqNRtw==` | 68 | .apk:214 .prof:0 | 2026-12-01 | 不可删 | 应用本体 | base.apk(214M) / baseline.prof(0M) |
| 0.4 GB | `/data/app/~~n_4f2T1i1wYhbqR_EI137A==/com.dlxx.mam.Internal--s4AVZ26BE4nMlzi8RK4Zg==/oat/arm64` | 1 | .vdex:432 | 2026-10-11 | 不可删 | 应用本体 | base.vdex(431M) |
| 0.4 GB | `/data/app/~~facyA5om2D37pxuSVkEFiw==/cmb.pb-aWBO6C-kdt37A67zPROIZg==` | 110 | .apk:161 .prof:0 | 2026-11-27 | 不可删 | 应用本体 | base.apk(160M) / baseline.prof(0M) |
| 0.4 GB | `/data/app/~~slRA_lQ0XafSAqgXOsiL6w==/com.icbc-2Bc6xavYP1XvhXmRNz3yAw==` | 100 | .apk:167 | 2026-11-11 | 不可删 | 应用本体 | base.apk(167M) |
| 0.4 GB | `/data/app/~~mKD7BXbjUZnEmLqd8Eb1fg==/com.autonavi.minimap-kQts6E7wgt7KTP7CybjM0A==` | 81 | .apk:172 .prof:0 | 2026-12-01 | 不可删 | 应用本体 | base.apk(172M) / baseline.prof(0M) |
| 0.4 GB | `/data/app/~~ZdR_T58EmeIaLfslAfcq_g==/com.taobao.idlefish-uDowVMzRbH10s_T5u409lw==` | 132 | .apk:128 | 2026-12-01 | 不可删 | 应用本体 | base.apk(127M) |
| 0.4 GB | `/data/media/0/project/HonorHook/tools/android-sdk` | 22975 | .knownpackages:0 | 2026-11-27 | 保留 | 项目源码/工具 | .knownPackages(0M) |
| 0.4 GB | `/data/media/0/Android/data/com.tencent.wework/files` | 2623 | .db:5 | 2026-12-02 | 需确认 L3 | 应用数据 | wwdbperf.db(4M) |
| 0.4 GB | `/data/app/~~Y15Ds5Ut0iyGBst7HitblQ==/com.cmbchina.ccd.pluto.cmbActivity-62hnembGgaEynFIeISuOjw==` | 73 | .apk:124 | 2026-10-23 | 不可删 | 应用本体 | base.apk(123M) |
| 0.4 GB | `/data/media/0/project/HonorHook/.buildtmp/search-smali` | 53414 | .arsc:9 .xml:0 | 2026-11-18 | 可清 L3 | 构建产物 | resources.arsc(8M) / AndroidManifest.xml(0M) / apktool.yml(0M) |
| 0.4 GB | `/data/dalvik-cache/arm64` | 338 | .dex:165 .vdex:163 | 2026-11-27 | 可清 L3 | ART 编译缓存 | system@app@BaiduInput_for_Honor@BaiduInput_for_Honor.apk@classes.vdex(53M) / sys |
| 0.4 GB | `/data/media/0/project/HonorHook/.buildtmp/stuckcap` | 588 | .png:301 .txt:58 | 2026-11-20 | 可清 L3 | 构建产物 | s_204631.png(4M) / s_204627.png(3M) / s_204414.png(3M) |
| 0.3 GB | `/data/app/~~GX7aCvaLmGTQRCaFWXwwRA==/tv.danmaku.bili-Pex8JLOW6JS4DMu-0sZE5w==` | 96 | .apk:230 .prof:0 | 2026-11-27 | 不可删 | 应用本体 | base.apk(230M) / baseline.prof(0M) |
| 0.3 GB | `/data/app/~~sf-RuF9-VUyA_qYUKDOAlQ==/com.hihonor.aipluginengine-rH2Dxu-HqvtlvXqqus8nKg==` | 8 | .apk:349 .prof:0 | 2026-11-27 | 不可删 | 应用本体 | base.apk(162M) / split_nlu.apk(81M) / semantic-encoding.apk(56M) |
| 0.3 GB | `/data/log` | 197 | .db:130 | 2026-12-02 | 可清 L2 | 日志 | log.db(129M) / ue_log.db(0M) |
| 0.3 GB | `/data/app/~~PXifbNHa56TewsNEBs0gew==/com.xingin.xhs-15aF1tadq7P5hMwWoInPNA==/oat/arm64` | 3 | .vdex:218 .odex:67 | 2026-11-30 | 不可删 | 应用本体 | base.vdex(218M) / base.odex(66M) / base.art(57M) |
| 0.3 GB | `/data/app/~~JN3fhZIq-wLXBD2H17E-ZA==/com.baidu.netdisk-UxISi-wx3GzOXvC-Zkcs6w==/lib/arm64` | 157 | .so:339 | 2026-11-25 | 不可删 | 应用本体 | libimage_edit_foundation.so(45M) / libjni-kservice.so(33M) / libapp.so(26M) |
| 0.3 GB | `/data/app/~~vKL6Iervwsfur25TrwCvSw==/com.xs.fm-xIUdVUNVUnG0dqPbfdJPCQ==` | 151 | .apk:109 .prof:0 | 2026-11-27 | 不可删 | 应用本体 | base.apk(108M) / baseline.prof(0M) |
| 0.3 GB | `/data/media/0/Android/data/bin.mt.plus/files/mcp/rvb13kt9` | 247 | .apk:97 .json:0 | 2026-12-01 | 需确认 L3 | 应用数据 | original.apk(96M) / metadata.json(0M) |
| 0.3 GB | `/data/app/~~zZqEhMAjDeoqh3gaiNi3vw==/com.tencent.mm-jIhd_CdP-pX0inynQOrxjA==/lib/arm64` | 202 | .so:333 | 2026-11-04 | 不可删 | 应用本体 | libaff_biz.so(43M) / libmmv8.so(25M) / libXNet.so(25M) |
| 0.3 GB | `/data/media/0/project/HonorHook/app/app` | 4134 | .kts:0 .pro:0 | 2026-11-30 | 保留 | 项目源码/工具 | build.gradle.kts(0M) / proguard-rules.pro(0M) / version.properties(0M) |
| 0.3 GB | `/data/media/0/Android/data/com.quark.browser/files/.apolloCache` | 79 | (none):310 | 2026-11-29 | 可清 L1 | 应用缓存 | 7d8c7da8b562bf35559757b172d6b6f7(23M) / faf748100001f102f9ef96d51aab1e29(16M) /  |
| 0.3 GB | `/data/app/~~oWRmN3bweEIHVYkH0LTuIA==/com.eg.android.AlipayGphone-BhTBbk_6T1DDarlZsrZMPA==/oat/arm64` | 3 | .vdex:263 .odex:46 | 2026-11-18 | 不可删 | 应用本体 | base.vdex(263M) / base.odex(45M) / base.art(7M) |
| 0.3 GB | `/data/app/~~jI__DQjFnitcQ-vcov-eaw==/com.alibaba.android.rimet-r6XfPrdi25K_F-Wca-rHqg==/lib/arm64` | 145 | .so:288 | 2026-11-16 | 不可删 | 应用本体 | libWebViewCore_7z_uc_5.5.0.0_new.so(40M) / libapp.so(28M) / libjingle_peerconnec |
| 0.3 GB | `/data/app/~~4BUWVRpQAN2l9351IAVXeQ==/com.netease.mail-7y7J4KUnKFz3_LoUJqCOtQ==` | 96 | .apk:130 .prof:0 | 2026-11-27 | 不可删 | 应用本体 | base.apk(130M) / baseline.prof(0M) |
| 0.3 GB | `/data/app/~~6LSUWcM8F373C6xGH8N46A==/com.hanweb.android.zhejiang.activity-5fJQS5nIXy3aqv2RL_PmrQ==` | 72 | .apk:128 | 2026-12-01 | 不可删 | 应用本体 | base.apk(128M) |
| 0.3 GB | `/data/app/~~0UkZr04JKc3PgItBilsPkw==/com.MobileTicket-mGalV5pu4V4xt-mRPt9L3A==` | 68 | .apk:171 .prof:0 | 2026-11-27 | 不可删 | 应用本体 | base.apk(171M) / baseline.prof(0M) |
| 0.3 GB | `/data/media/0/Android/data/com.tencent.mobileqq/Tencent/mini/files/6A3BB7D3D4349E2050E7B701AAD51600/8D7FFCDBB22423B2589B6F96EC2BA891/usr/gamecaches` | 7118 | .json:1 .bin:0 | 2026-12-02 | 可清 L2 | 小程序/游戏缓存 | cacheList.json(1M) / 17917223985701542.bin(0M) / 1795584459588145.bin(0M) |
| 0.2 GB | `/data/swapback` | 1 | (none):256 | 2026-12-02 | 不可删 | 系统必需 | eswapfile(256M) |
| 0.2 GB | `/data/app/~~ecPmHG8C5zF6jGx6Ne-Y3w==/com.jingdong.app.mall--OHw3zzpXQ5fd-tj0h0TFw==` | 114 | .apk:79 .prof:0 | 2026-11-27 | 不可删 | 应用本体 | base.apk(79M) / baseline.prof(0M) |
| 0.2 GB | `/data/media/0/Android/data/com.sohu.inputmethod.sogou.honor/files/sogou/sga/.sync` | 44 | .ssf:254 | 2026-11-20 | 需确认 L3 | 应用数据 | 20260911163904_1131219185_all_repack_sxNa.ssf(33M) / 20260928175411_1131582715_a |
| 0.2 GB | `/data/media/0/project/HonorHook/system-files/GameAssistant-apktool` | 29476 | .xml:0 .yml:0 | 2026-11-09 | 保留 | 项目源码/工具 | AndroidManifest.xml(0M) / apktool.yml(0M) |
| 0.2 GB | `/data/media/0/Pictures/.Gallery2/recycle/bins` | 108 | .hnbk:205 | 2026-11-21 | 可清 L1 | 相册缩略图 | xhs_1794964162811_0.png.hnbk(12M) / xhs_1794232442455_2.png.hnbk(10M) / xhs_1794 |
| 0.2 GB | `/data/app/~~UIhowbD8zI3hUta_72CaDg==/com.ss.android.ugc.aweme-HTwQKxCPzdIyKnOZ5GSMYw==/lib/arm64` | 248 | .so:243 | 2026-12-01 | 不可删 | 应用本体 | libeffect.so(32M) / librtclive.so(29M) / libttvesdk.so(18M) |
| 0.2 GB | `/data/app/~~EZIGOYMuZH7lhSPNp4Nxqw==/com.smzdm.client.android-Xp5XNjChp4Wa3xqBgaafVA==` | 48 | .apk:97 .prof:0 | 2026-12-02 | 不可删 | 应用本体 | base.apk(96M) / baseline.prof(0M) |
| 0.2 GB | `/data/app/~~Av5xkRupizyEQvG7P4UZWA==/com.hihonor.magicvoice-vJokBrwqgAxGVKLLItLaqQ==/oat/arm64` | 2 | .vdex:239 .odex:1 | 2026-12-02 | 不可删 | 应用本体 | base.vdex(239M) / base.odex(1M) |
| 0.2 GB | `/data/app/~~FTgVflroYH3chLAdyTJEjw==/com.tencent.mobileqq-fn6EZBOMhTaAJPjUslktaA==/lib/arm64` | 188 | .so:236 | 2026-11-25 | 不可删 | 应用本体 | libkernel.so(52M) / libXNet.so(25M) / libv8jni.so(23M) |
| 0.2 GB | `/data/app/~~tqkM8XVU0Jt2HZYpLDDTyw==/com.microsoft.emmx-vrZEYdqbXQ50dmJpMf913g==/lib/arm64` | 11 | .so:234 | 1981-01-01 | 不可删 | 应用本体 | libchrome.so(214M) / libmip_core_gn.so(6M) / libOneAuth.so(5M) |
| 0.2 GB | `/data/app/~~zZqEhMAjDeoqh3gaiNi3vw==/com.tencent.mm-jIhd_CdP-pX0inynQOrxjA==/oat/arm64` | 3 | .vdex:172 .art:32 | 2026-11-23 | 不可删 | 应用本体 | base.vdex(172M) / base.art(32M) / base.odex(26M) |
| 0.2 GB | `/data/media/0/project/HonorHook/.buildtmp/xhs9533/dex` | 23 | .dex:228 | 2026-11-04 | 可清 L3 | 构建产物 | classes8.dex(11M) / classes6.dex(11M) / classes20.dex(11M) |
| 0.2 GB | `/data/app/~~JjcIB3sjx0NZZwOXS1E6vA==/com.tencent.hunyuan.app.chat-9c3snI__n4LbvRms1qtFQw==/lib/arm64` | 61 | .so:226 | 1981-01-01 | 不可删 | 应用本体 | libmp_appcommon.so(84M) / libdtmp.so(57M) / libxcast.so(18M) |
| 0.2 GB | `/data/media/0/Honor/Themes/.cache/usst1_96df37074f0e4e0eb7f4d2301a8925e9_f8d31cb7b78240d494b091248d8cf0b1.hnt/wallpaper/plugin_rw/Animation` | 1 | .mp4:226 | 2026-05-25 | 可清 L1 | 应用缓存 | XingYouYou.mp4(225M) |
| 0.2 GB | `/data/media/0/Android/data/com.hihonor.android.thememanager/files/Download/Honor/Themes/.cache/usst1_96df37074f0e4e0eb7f4d2301a8925e9_f8d31cb7b78240d494b091248d8cf0b1.hnt/wallpaper/plugin_rw/Animation` | 1 | .mp4:226 | 2026-10-12 | 可清 L1 | 应用缓存 | XingYouYou.mp4(225M) |
| 0.2 GB | `/data/app/~~EkvNqWjtqaLbIjG3SJOgAg==/com.mi.health-BGLe9gNtlkyPyVve2OMJUQ==` | 67 | .apk:144 .prof:0 | 2026-11-27 | 不可删 | 应用本体 | base.apk(143M) / baseline.prof(0M) |
| 0.2 GB | `/data/media/0/Android/data/bin.mt.plus/files/mcp/ptk02dsb/entries` | 59 | .dex:207 .arsc:9 | 2026-11-30 | 需确认 L3 | 应用数据 | resources.arsc(9M) / classes.dex(9M) / classes53.dex(8M) |
| 0.2 GB | `/data/app/~~v2X9U9SAeBgaj-mPjUj9Rg==/com.yitong.mbank.psbc-ezqzE35NqJmOVdYIp_lutA==/lib/arm64` | 97 | .so:211 | 2026-11-27 | 不可删 | 应用本体 | libdatajar.so(67M) / libWebViewCore_3.22.2.72.240709175818_7z_uc.so(13M) / libdu |
| 0.2 GB | `/data/app/~~anbf-xcwq75wk-tObXWQhA==/com.honor.browser-VqBBITd5LZgrGh4sfCUZOQ==/oat/arm64` | 2 | .vdex:209 .odex:1 | 2026-11-26 | 不可删 | 应用本体 | base.vdex(209M) / base.odex(1M) |
| 0.2 GB | `/data/app/~~Qe1__LnjgrAo6Ufv8M-fgA==/com.phoenix.read-bJM6bv1fDvyUFkfrf2NIEA==` | 125 | .apk:153 .prof:0 | 2026-11-27 | 不可删 | 应用本体 | base.apk(152M) / baseline.prof(0M) |
| 0.2 GB | `/data/media/0/Android/data/com.hihonor.android.thememanager/files/Download/Honor/Themes/.payed/HNFonts` | 17 | .ttf:193 .3#401039644:17 | 2026-12-01 | 可清 L3 | 主题下载包 | 9f2eb23ded694a51aaec2e8377b7a6aa.ttf(17M) / 82f23f8b565a40e6aa6d2533a872ad93.ttf |
| 0.2 GB | `/data/app/~~facyA5om2D37pxuSVkEFiw==/cmb.pb-aWBO6C-kdt37A67zPROIZg==/lib/arm64` | 104 | .so:210 | 2026-10-26 | 不可删 | 应用本体 | libdatajar.so(60M) / libagora-rtc-sdk.so(18M) / libopencv_java4.so(16M) |
| 0.2 GB | `/data/app/~~bD5oQvGMNz7HdHNia4_TsQ==/com.tencent.wework-zhTywbGvfGpr9TXYPRf5_A==/oat/arm64` | 3 | .vdex:194 .odex:10 | 2026-11-22 | 不可删 | 应用本体 | base.vdex(194M) / base.odex(10M) / base.art(2M) |
| 0.2 GB | `/data/media/0/project/HonorHook/.buildtmp/browserdex` | 58 | .dex:207 | 2026-11-26 | 可清 L3 | 构建产物 | classes.dex(9M) / classes53.dex(8M) / classes12.dex(8M) |
| 0.2 GB | `/data/app/~~1WfEcWtQi7tK4I5n3fBalQ==/com.hihonor.hiboard-85k2Jy_MbqH0pV4DPZVfqg==` | 39 | .apk:77 .prof:0 | 2026-11-27 | 不可删 | 应用本体 | base.apk(77M) / baseline.prof(0M) |
| 0.2 GB | `/data/app/~~iNd5vEM0v6Q9kEmHLIKjrA==/com.coolapk.market-UZJVlia_7DYR2wKJqvMKBw==` | 4 | .apk:108 .prof:0 | 2026-11-27 | 不可删 | 应用本体 | base.apk(108M) / baseline.prof(0M) |
| 0.2 GB | `/data/app/~~SjhWewvwm9rlVHmFvJNizg==/cn.wps.moffice_eng-wiIsAnH0L-DHFLT9FOqjQw==/oat/arm64` | 3 | .vdex:183 .odex:16 | 2026-11-24 | 不可删 | 应用本体 | base.vdex(183M) / base.odex(15M) / base.art(2M) |
| 0.2 GB | `/data/app/~~qbCXW7oLe87gDRhmhxjWhg==/com.cs_credit_bank-Z7c8pyz8JJiFLbnGJL5Ozw==/lib/arm64` | 106 | .so:201 | 2026-09-20 | 不可删 | 应用本体 | libAMapSDK_NAVI_v10_1_600.so(57M) / libmtc.so(20M) / libWebViewCore_3.22.2.72.24 |
| 0.2 GB | `/data/media/0/Android/data/com.tencent.mobileqq/Tencent/wxminiapp/df` | 4 | .zip:200 | 2026-11-30 | 可清 L2 | 小程序/游戏缓存 | wxa_dynamic_pkg_release_arm64-v8a-4.3.0-99-release.zip(55M) / wxa_dynamic_pkg_re |
| 0.2 GB | `/data/app/~~oWRmN3bweEIHVYkH0LTuIA==/com.eg.android.AlipayGphone-BhTBbk_6T1DDarlZsrZMPA==/lib/arm64` | 218 | .so:195 | 2026-11-13 | 不可删 | 应用本体 | libmerged-slink-bundles-res.so(25M) / libmyv8_2.12.261102132715.so(23M) / libnat |
| 0.2 GB | `/data/app/~~rsGCvXWCYy8HXHXR2Y_d2w==/com.antfortune.wealth-ojIO3-r8Itl7qCZvLjGc3g==/oat/arm64` | 3 | .vdex:172 .odex:21 | 2026-11-18 | 不可删 | 应用本体 | base.vdex(171M) / base.odex(21M) / base.art(0M) |
| 0.2 GB | `/data/app/~~1vTIxl9qOtRi-OsYr0uJcw==/com.quark.browser-3y-Wq_98JAO3iaB5HRh7ZA==/lib/arm64` | 72 | .so:194 | 2026-11-27 | 不可删 | 应用本体 | libapp.so(69M) / libwebviewuc.so(61M) / libflutter.so(11M) |
| 0.2 GB | `/data/app/~~_QuCT1jY5mFZtOKpzxP0tg==/com.tmri.app.main-EIUuBsCXBpd3NuJgiqNRtw==/lib/arm64` | 64 | .so:189 | 2026-11-27 | 不可删 | 应用本体 | libDingRtc.so(33M) / libAMapSDK_MAP_v10_1_600.so(29M) / libopencv_java4.so(18M) |
| 0.2 GB | `/data/app/~~pwCyFocuZEEwRKwaOvRJVA==/com.mfcloudcalculate.networkdisk-lSl_q_cFv7BkrzRc_-44KA==` | 60 | .apk:109 .prof:0 | 2026-12-02 | 不可删 | 应用本体 | base.apk(109M) / baseline.prof(0M) |
| 0.2 GB | `/data/media/0/project/HonorHook/tools/gradle-home/caches/9.6.1/generated-gradle-jars` | 2 | .jar:182 .lock:0 | 2026-12-02 | 可清 L3 | 构建产物 | gradle-api-9.6.1.jar(181M) / generated-gradle-jars.lock(0M) |
| 0.2 GB | `/data/app/~~EV7ktqeDwxsK66ypi6Gr9w==/com.dsharnessmobile.shell-JH9FWgbHz1X9PR-uDC0FKQ==` | 9 | .apk:166 .prof:0 | 2026-11-27 | 不可删 | 应用本体 | base.apk(166M) / baseline.prof(0M) |
| 0.2 GB | `/data/adb/custom_font_lib` | 83 | .ttf:181 .log:0 | 2026-12-02 | 不可删 | 系统必需 | builtin_flair.ttf(60M) / builtin_colon.ttf(60M) / builtin_none.ttf(60M) |
| 0.2 GB | `/data/adb/modules/porsche_font_multi/builtin` | 4 | .ttf:181 .txt:0 | 2026-11-09 | 不可删 | 系统必需 | flair.ttf(60M) / colon.ttf(60M) / none.ttf(60M) |
| 0.2 GB | `/data/app/~~FwGCkQyaw8GyxScnOna2hQ==/com.hihonor.cloudmusic-gKAsFaYY9m9KJbYH1QuQgg==` | 146 | .apk:113 .prof:0 | 2026-11-27 | 不可删 | 应用本体 | base.apk(113M) / baseline.prof(0M) |
| 0.2 GB | `/data/app/~~Q1znoO-0aXeTrVfD2Cv9yw==/com.cainiao.wireless-sHyiOwpPgjr2LdGtua7-Ew==` | 102 | .apk:93 | 2026-11-27 | 不可删 | 应用本体 | base.apk(92M) |
| 0.2 GB | `/data/media/0/Android/data/bin.mt.plus/files/mcp/jcazngiq` | 172 | .apk:52 .json:0 | 2026-11-30 | 需确认 L3 | 应用数据 | original.apk(52M) / metadata.json(0M) |
| 0.2 GB | `/data/themes/user/0/theme/theme_b` | 122 | (none):130 .contacts:1 | 2026-12-02 | 可清 L3 | 主题数据 | icons(69M) / icons_backup(60M) / com.hihonor.contacts(1M) |
| 0.2 GB | `/data/app/~~ZdR_T58EmeIaLfslAfcq_g==/com.taobao.idlefish-uDowVMzRbH10s_T5u409lw==/lib/arm64` | 128 | .so:170 | 2026-11-30 | 不可删 | 应用本体 | libapp.so(52M) / libflutter.so(9M) / libaim.so(8M) |
| 0.2 GB | `/data/app/~~vZMJYSIdTV8gY_R_APnh8w==/com.ugreen.pro-_YsPrIgqKr0Km5fPrrua5A==/lib/arm64` | 43 | .so:170 | 1981-01-01 | 不可删 | 应用本体 | libapp.so(39M) / libnasplayer.so(29M) / libopencv_java4.so(20M) |
| 0.2 GB | `/data/themes/user/0/theme/theme_a` | 122 | (none):125 .contacts:1 | 2026-12-02 | 可清 L3 | 主题数据 | icons(64M) / icons_backup(60M) / com.hihonor.contacts(1M) |
| 0.2 GB | `/data/app/~~yqWclmsa83-YBeGWfKGJiA==/com.hihonor.photos-EpvfENi7Cb8m6ibmoiDBXw==` | 4 | .apk:165 .prof:0 | 2026-12-01 | 不可删 | 应用本体 | base.apk(165M) / baseline.prof(0M) |
| 0.2 GB | `/data/media/0/Documents/dshdata/updates` | 1 | .apk:166 | 2026-11-25 | 需确认 L3 | 用户媒体 | dsh-mobile-apk-v0.15.0-preview-arm64.apk(166M) |
| 0.2 GB | `/data/app/~~brHqkyFQVB9PlWs2LjH-nA==/com.sinovatech.unicom.ui-swMgX7qJ4GzW5iU_sBkVEw==/lib/arm64` | 75 | .so:165 | 2026-11-04 | 不可删 | 应用本体 | liblemon.so(22M) / libBARDumix.so(20M) / libBaiduMapSDK_map_v7_6_3.so(11M) |
| 0.2 GB | `/data/media/0/DCIM/Camera/202611` | 47 | .jpg:154 .mp4:10 | 2026-11-29 | 需确认 L3 | 用户媒体 | VID_20261103_211406.mp4(8M) / IMG_20261122_142944.jpg(6M) / IMG_20261128_171106. |
| 0.2 GB | `/data/app/~~DH-vHbVs4SeVN3VEwTiLFg==/com.sankuai.meituan-vgd7TO5HFEZugYGKbVzf7A==/oat/arm64` | 3 | .vdex:113 .odex:42 | 2026-12-02 | 不可删 | 应用本体 | base.vdex(112M) / base.odex(41M) / base.art(5M) |
| 0.2 GB | `/data/app/~~Y15Ds5Ut0iyGBst7HitblQ==/com.cmbchina.ccd.pluto.cmbActivity-62hnembGgaEynFIeISuOjw==/lib/arm64` | 68 | .so:156 | 2026-10-09 | 不可删 | 应用本体 | libmtc.so(20M) / libagora-rtc-sdk.so(18M) / libonnxruntime.so(17M) |
| 0.2 GB | `/data/media/0/project/HonorHook/system-files/sysmgr-583-jadx/resources` | 8009 | .dex:28 .xml:0 | 2026-11-09 | 保留 | 项目源码/工具 | classes2.dex(9M) / classes3.dex(9M) / classes.dex(8M) |
| 0.1 GB | `/data/app/~~vKL6Iervwsfur25TrwCvSw==/com.xs.fm-xIUdVUNVUnG0dqPbfdJPCQ==/oat/arm64` | 3 | .vdex:142 .odex:9 | 2026-11-11 | 不可删 | 应用本体 | base.vdex(141M) / base.odex(9M) / base.art(1M) |
| 0.1 GB | `/data/media/0/Android/data/com.microsoft.emmx/files/Download` | 24 | .9pvape:44 .09nifb:35 | 2026-12-02 | 需确认 L3 | 用户媒体 | .com.microsoft.Edge.9pvapE(43M) / .com.microsoft.Edge.09nIfb(35M) / .com.microso |
| 0.1 GB | `/data/app/~~rsGCvXWCYy8HXHXR2Y_d2w==/com.antfortune.wealth-ojIO3-r8Itl7qCZvLjGc3g==/lib/arm64` | 153 | .so:150 | 2026-11-12 | 不可删 | 应用本体 | libmyv8_2.12.260828234912.so(23M) / libmerged-slink-bundles-res.so(18M) / libnat |
| 0.1 GB | `/data/media/0/project/HonorHook/.git/objects/pack` | 10 | .pack:149 .idx:1 | 2026-12-02 | 保留 | 项目源码/工具 | pack-d81a383fa31fe960ded70fbad798bd061d95650f.pack(133M) / pack-926f59a8eec8d00f |
| 0.1 GB | `/data/media/0/project/HonorHook/tools/gradle-home/wrapper/dists/gradle-9.6.1-bin/acdzlsu8y4usa2hnpoh1egy6f/gradle-9.6.1/lib` | 695 | .jar:111 .properties:0 | 2026-10-23 | 可清 L3 | 构建产物 | kotlin-compiler-embeddable-2.3.21.jar(56M) / groovy-4.0.32.jar(7M) / kotlin-refl |
| 0.1 GB | `/data/media/0/Android/data/bin.mt.plus/files/mcp/ptk02dsb/cache/smali` | 293 | (none):149 .json:0 | 2026-11-30 | 可清 L1 | 应用缓存 | x(5M) / 235(0M) / 39(0M) |
| 0.1 GB | `/data/media/0/Android/data/com.hihonor.cloudmusic/files/Cache/Music3/2` | 80 | .nmsf:148 .nmsfi:0 | 2026-12-02 | 可清 L1 | 应用缓存 | 28482946_256012_e5cc08834bbfa099259dae5863c56a30_0.nmsf(11M) / 29401433_256007_a |
| 0.1 GB | `/data/media/0/Pictures/Screenshots` | 200 | .jpg:147 | 2026-12-01 | 需确认 L3 | 用户媒体 | Screenshot_20261024_100122_com_android_keyguard_.jpg(1M) / Screenshot_20261111_1 |
| 0.1 GB | `/data/app/~~slRA_lQ0XafSAqgXOsiL6w==/com.icbc-2Bc6xavYP1XvhXmRNz3yAw==/lib/arm64` | 96 | .so:147 | 2026-10-26 | 不可删 | 应用本体 | libzegoliveroom.so(17M) / libuprnjsc.so(10M) / libjsc.so(10M) |
| 0.1 GB | `/data/media/0/Android/data/com.phoenix.read/files/logs` | 246 | .hot:147 | 2026-12-02 | 可清 L2 | 日志 | 2026_12_02_1796181521556__com.phoenix.read__default.alog.hot(1M) / 2026_11_30_17 |
| 0.1 GB | `/data/media/0/Android/data/com.hihonor.android.thememanager/files/Download/Honor/Themes/HNFonts` | 8 | .ttf:146 | 2026-11-24 | 可清 L3 | 主题下载包 | 3d8794aa29a046a9be9dae63d398b9d6.ttf(24M) / 08f369652f3848239d2245eb399977d6.ttf |
| 0.1 GB | `/data/app/~~Av5xkRupizyEQvG7P4UZWA==/com.hihonor.magicvoice-vJokBrwqgAxGVKLLItLaqQ==/lib/arm64` | 95 | .so:144 | 2009-01-01 | 不可删 | 应用本体 | libAMapSDK_MAP_v10_0_800.so(19M) / libRuleEngine.so(16M) / libvolcenginertc.so(1 |
| 0.1 GB | `/data/media/0/project/HonorHook/tools/android-sdk/build-tools/36.0.0` | 169 | (none):13 .txt:1 | 2026-11-27 | 保留 | 项目源码/工具 | aapt2(5M) / dexdump(3M) / aapt(1M) |
| 0.1 GB | `/data/media/0/project/dada-cve-AN00111/app` | 2481 | (none):0 .kts:0 | 2026-11-28 | 保留 | 项目源码/工具 | LICENSE(0M) / gradlew(0M) / build.gradle.kts(0M) |
| 0.1 GB | `/data/app/~~anbf-xcwq75wk-tObXWQhA==/com.honor.browser-VqBBITd5LZgrGh4sfCUZOQ==/lib/arm64` | 53 | .so:140 | 2009-01-01 | 不可删 | 应用本体 | libwebviewchromium.so(104M) / libhnwv.so(13M) / libUiControl.so(4M) |
| 0.1 GB | `/data/media/0/project/HonorHook/scratch/tamer/tmp` | 22638 | .xml:0 .py:0 | 2026-11-19 | 保留 | 项目源码/工具 | ui.xml(0M) / verify.py(0M) / jadx.log(0M) |
| 0.1 GB | `/data/media/0/.transforms` | 126 | .nomedia:0 | 2026-10-11 | 可清 L1 | 相册缩略图 | .nomedia(0M) |
| 0.1 GB | `/data/media/0/Android/data/bin.mt.plus/files/mcp/rvb13kt9/entries` | 21 | .dex:117 .arsc:14 | 2026-12-01 | 需确认 L3 | 应用数据 | resources.arsc(14M) / classes19.dex(10M) / classes10.dex(10M) |
| 0.1 GB | `/data/media/0/Android/data/bin.mt.plus/files/mcp/y0jmgzuk/entries` | 22 | .dex:116 .arsc:14 | 2026-11-12 | 需确认 L3 | 应用数据 | resources.arsc(14M) / classes21.dex(11M) / classes13.dex(9M) |
| 0.1 GB | `/data/media/0/Android/data/bin.mt.plus/files/mcp/3xn6ag2l` | 55 | .apk:75 .json:0 | 2026-11-30 | 需确认 L3 | 应用数据 | original.apk(74M) / metadata.json(0M) |
| 0.1 GB | `/data/media/0/Android/data/com.tencent.mm/MicroMsg/6b14b81ede038d2a906baf4d57393ed0/web_preload_image` | 314 | (none):128 | 2026-12-02 | 可清 L2 | 小程序/游戏缓存 | pic_99bbda9a2ebaa8e2af19dc5f42317bfe(2M) / pic_d4b0e66b99afd0e4182019feb18b3265( |
| 0.1 GB | `/data/media/0/project/HonorHook/.buildtmp/theme69` | 40 | .apk:100 .log:25 | 2026-12-01 | 可清 L3 | 构建产物 | theme69311.apk(96M) / live.log(23M) / installed.apk(3M) |
| 0.1 GB | `/data/app/~~-OrrdpC-TWsJnqpvqULUeA==/com.hihonor.systemmanager-Ytv6CWApLIMKGuauqveQcg==` | 4 | .apk:126 .prof:0 | 2026-11-27 | 不可删 | 应用本体 | base.apk(125M) / baseline.prof(0M) |
| 0.1 GB | `/data/app/~~SjhWewvwm9rlVHmFvJNizg==/cn.wps.moffice_eng-wiIsAnH0L-DHFLT9FOqjQw==/lib/arm64` | 53 | .so:126 | 1980-01-01 | 不可删 | 应用本体 | libkwopdf.so(37M) / libapp.so(12M) / libvolcenginertcaudio.so(11M) |
| 0.1 GB | `/data/app/~~mKD7BXbjUZnEmLqd8Eb1fg==/com.autonavi.minimap-kQts6E7wgt7KTP7CybjM0A==/lib/arm64` | 76 | .so:125 | 2026-11-26 | 不可删 | 应用本体 | libamapr.so(32M) / libamaptbt.so(15M) / libamaphorus.so(14M) |
| 0.1 GB | `/data/media/0/Android/data/com.eg.android.AlipayGphone/files` | 1589 | .7rd:2 .6rd:0 | 2026-11-28 | 需确认 L3 | 应用数据 | 10000007.7rd(2M) / 10000007.6rd(0M) |
| 0.1 GB | `/data/media/0/Android/data/com.hihonor.wallpapereditor/files/ThemeHistory/bae9455586006bf5bf4a4a0ec015f16c/2b0eb846-2596-4bb3-a36f-ac3fcf892c08` | 141 | (none):69 .mms:1 | 2026-10-18 | 需确认 L3 | 应用数据 | icons(68M) / com.hihonor.mms(0M) / com.android.systemui.status(0M) |
| 0.1 GB | `/data/app/~~WIsvY0HHtYw4bJrurgL2_g==/com.taobao.taobao-iaG6Mzf6TtNcwGlE1pTYJg==` | 65 | .apk:75 .prof:0 | 2026-11-27 | 不可删 | 应用本体 | base.apk(74M) / baseline.prof(0M) |
| 0.1 GB | `/data/app/~~GX7aCvaLmGTQRCaFWXwwRA==/tv.danmaku.bili-Pex8JLOW6JS4DMu-0sZE5w==/lib/arm64` | 94 | .so:119 | 1981-01-01 | 不可删 | 应用本体 | libkntr.so(16M) / libijkffmpeg.so(11M) / libbilirtclibrary.so(8M) |
| 0.1 GB | `/data/media/0/Android/data/com.hihonor.wallpapereditor/files/ThemeHistory/fb86201a78ddcee0dc1cb57d1e4a74ce/8e205468-9b10-467b-85cb-56e085a4d82c` | 412 | (none):71 .mms:0 | 2026-11-01 | 需确认 L3 | 应用数据 | icons_backup(35M) / icons(35M) / com.hihonor.mms(0M) |
| 0.1 GB | `/data/app/~~yPKmNFClNuNwqLE3j3XAIg==/com.hihonor.android.thememanager-K5GWZANsHu0UYDuPMKpufQ==/oat/arm64` | 2 | .vdex:116 .odex:1 | 2026-12-01 | 不可删 | 应用本体 | base.vdex(116M) / base.odex(0M) |
| 0.1 GB | `/data/app/~~mKD7BXbjUZnEmLqd8Eb1fg==/com.autonavi.minimap-kQts6E7wgt7KTP7CybjM0A==/oat/arm64` | 3 | .vdex:103 .odex:11 | 2026-12-01 | 不可删 | 应用本体 | base.vdex(103M) / base.odex(10M) / base.art(2M) |
| 0.1 GB | `/data/app/~~ecPmHG8C5zF6jGx6Ne-Y3w==/com.jingdong.app.mall--OHw3zzpXQ5fd-tj0h0TFw==/oat/arm64` | 3 | .vdex:95 .odex:16 | 2026-11-24 | 不可删 | 应用本体 | base.vdex(94M) / base.odex(16M) / base.art(3M) |
| 0.1 GB | `/data/media/0/Android/data/com.hihonor.wallpapereditor/files/ThemeHistory/761db0c20fe60c693ea58d555301eab4/9f6056c9-86df-4f50-8468-6808c7118eaf` | 412 | (none):71 .mms:0 | 2026-11-01 | 需确认 L3 | 应用数据 | icons_backup(35M) / icons(35M) / com.hihonor.mms(0M) |
| 0.1 GB | `/data/media/0/project/HonorHook/tools/jadx/lib` | 108 | .jar:114 | 2026-11-07 | 保留 | 项目源码/工具 | kotlin-compiler-embeddable-2.0.21.jar(55M) / r8-8.5.35.jar(15M) / bundletool-1.1 |
| 0.1 GB | `/data/app/~~JjcIB3sjx0NZZwOXS1E6vA==/com.tencent.hunyuan.app.chat-9c3snI__n4LbvRms1qtFQw==/oat/arm64` | 3 | .vdex:75 .odex:35 | 2026-12-01 | 不可删 | 应用本体 | base.vdex(74M) / base.odex(35M) / base.art(4M) |
| 0.1 GB | `/data/log/jank/logCached` | 5 | .zip:113 | 2026-12-02 | 可清 L2 | 日志 | JankCachedLog_20261202-105147.zip(27M) / JankCachedLog_20261202-115053.zip(25M)  |
| 0.1 GB | `/data/res/SPM/SPM-SM8750-NPU-1B-CM-RSC 1.0.0.21/assets/models` | 4 | .bin:113 | 2026-10-21 | 不可删 | 系统必需 | depth_sm8750_v4.1_882-518.bin(41M) / depth_sm8750_v4.1_518-882.bin(41M) / rgbInp |
| 0.1 GB | `/data/media/0/Android/data/com.tencent.mobileqq/files/tencent/msflogs/com/tencent/mobileqq` | 372 | .qqxlog:109 .mmap3:3 | 2026-12-02 | 需确认 L3 | 应用数据 | QQXlog_com.tencent.mobileqq_2026.11.27.21.qqxlog(5M) / QQXlog_com.tencent.mobile |
| 0.1 GB | `/data/media/0/Android/data/com.tencent.wework/files/filecache` | 87 | .nomedia:0 | 2026-10-11 | 需确认 L3 | 应用数据 | .nomedia(0M) |
| 0.1 GB | `/data/app/~~vZMJYSIdTV8gY_R_APnh8w==/com.ugreen.pro-_YsPrIgqKr0Km5fPrrua5A==/oat/arm64` | 4 | .vdex:85 .odex:22 | 2026-11-09 | 不可删 | 应用本体 | base.vdex(85M) / base.odex(21M) / base.art(3M) |
| 0.1 GB | `/data/media/0/Android/data/com.hihonor.wallpapereditor/files/ThemeHistory/795a7f7df900ce49442df9d46c9bef7d/98bb7cb8-3b7d-4287-857d-df608f666cab` | 411 | (none):71 .mms:0 | 2026-10-31 | 需确认 L3 | 应用数据 | icons_backup(35M) / icons(35M) / com.hihonor.mms(0M) |
| 0.1 GB | `/data/app/~~ZdR_T58EmeIaLfslAfcq_g==/com.taobao.idlefish-uDowVMzRbH10s_T5u409lw==/oat/arm64` | 3 | .vdex:103 .odex:5 | 2026-12-01 | 不可删 | 应用本体 | base.vdex(103M) / base.odex(5M) / base.art(0M) |
| 0.1 GB | `/data/app/~~4BUWVRpQAN2l9351IAVXeQ==/com.netease.mail-7y7J4KUnKFz3_LoUJqCOtQ==/lib/arm64` | 90 | .so:109 | 2026-10-27 | 不可删 | 应用本体 | libj2v8.so(30M) / libflutter.so(9M) / libynote_lib_img.so(8M) |
| 0.1 GB | `/data/app/~~6LSUWcM8F373C6xGH8N46A==/com.hanweb.android.zhejiang.activity-5fJQS5nIXy3aqv2RL_PmrQ==/lib/arm64` | 69 | .so:109 | 2026-11-27 | 不可删 | 应用本体 | libcallmodule_balanar.so(18M) / libAMapSDK_MAP_v9_6_0.so(13M) / libssid_liveness |
| 0.1 GB | `/data/app/~~st5ODRDONV0ODvnb-zQmug==/com.nexgen.cokecloud-TaecUbfYJqOHKsbHZO0cpQ==` | 8 | .apk:54 .prof:0 | 2026-11-27 | 不可删 | 应用本体 | base.apk(54M) / baseline.prof(0M) |
| 0.1 GB | `/data/app/~~0UkZr04JKc3PgItBilsPkw==/com.MobileTicket-mGalV5pu4V4xt-mRPt9L3A==/lib/arm64` | 66 | .so:108 | 2026-07-15 | 不可删 | 应用本体 | libalipaywebview_0.11.0.250728104400_7z.so(28M) / libmyweb_sdk_0.11.0.2507281044 |
| 0.1 GB | `/data/app/~~slRA_lQ0XafSAqgXOsiL6w==/com.icbc-2Bc6xavYP1XvhXmRNz3yAw==/oat/arm64` | 3 | .vdex:105 .odex:2 | 2026-11-11 | 不可删 | 应用本体 | base.vdex(104M) / base.odex(1M) / base.art(0M) |
| 0.1 GB | `/data/app/~~Y15Ds5Ut0iyGBst7HitblQ==/com.cmbchina.ccd.pluto.cmbActivity-62hnembGgaEynFIeISuOjw==/oat/arm64` | 4 | .vdex:105 .odex:1 | 2026-11-08 | 不可删 | 应用本体 | base.vdex(104M) / base.odex(0M) / base.art(0M) |
| 0.1 GB | `/data/media/0/project/HonorHook/system-files/base-apktool` | 14491 | .xml:0 .yml:0 | 2026-11-09 | 保留 | 项目源码/工具 | AndroidManifest.xml(0M) / apktool.yml(0M) |
| 0.1 GB | `/data/app/~~PXifbNHa56TewsNEBs0gew==/com.xingin.xhs-15aF1tadq7P5hMwWoInPNA==/lib/arm64` | 161 | .so:105 | 2026-11-09 | 不可删 | 应用本体 | libj2v8.so(17M) / libares.so(10M) / libtiny.so(8M) |
| 0.1 GB | `/data/media/0/Android/data/bin.mt.plus/files/mcp/rvb13kt9/cache/smali` | 204 | (none):104 .json:0 | 2026-12-01 | 可清 L1 | 应用缓存 | x(4M) / 35(0M) / 28(0M) |
| 0.1 GB | `/data/media/0/Android/data/bin.mt.plus/files/mcp/y0jmgzuk/cache/smali` | 204 | (none):104 .json:0 | 2026-11-12 | 可清 L1 | 应用缓存 | x(4M) / 120(0M) / 195(0M) |
| 0.1 GB | `/data/app/~~Ew-804aYulkTZ1TotpPT4A==/cn.gov.tax.its-H_LHPZrsU3oXqRebwcsCzQ==` | 17 | .apk:73 | 2026-11-30 | 不可删 | 应用本体 | base.apk(73M) |
| 0.1 GB | `/data/media/0/Android/data/com.jingdong.app.mall/files` | 128 | .apk:79 | 2026-11-29 | 需确认 L3 | 应用数据 | jingdong_16.2.25.apk(78M) |
| 0.1 GB | `/data/media/0/Android/data/bin.mt.plus/files/mcp/z6ksjsd6/entries` | 5 | .arsc:71 .dex:30 | 2026-11-12 | 需确认 L3 | 应用数据 | resources.arsc(70M) / classes2.dex(7M) / classes.dex(7M) |
| 0.1 GB | `/data/local/tmp/fw` | 3 | .jar:100 | 2026-11-28 | 可清 L2 | 临时文件 | framework.jar(53M) / services.jar(31M) / services-magic.jar(15M) |
| 0.1 GB | `/data/media/0/Android/data/com.sohu.inputmethod.sogou.honor/files/GInputGraph` | 99 | .0:99 (none):0 | 2026-11-27 | 需确认 L3 | 应用数据 | dea7e1a592caac2727773c88b349b1ab2e3a1ff22bdc248caeb75bdd5fbaa415.0(3M) / 80fcff9 |
| 0.1 GB | `/data/media/0/Android/data/com.autonavi.minimap/files/autonavi/httpcache/imageajx` | 1030 | (none):98 | 2026-12-02 | 需确认 L3 | 应用数据 | 4tox4qeghvk0fe06e01p96jbc0(5M) / 5jws3ffb4v8z9rdvlt34tl4pq0(5M) / 6pz8ny1t1m2ilm |
| 0.1 GB | `/data/app/~~1WfEcWtQi7tK4I5n3fBalQ==/com.hihonor.hiboard-85k2Jy_MbqH0pV4DPZVfqg==/oat/arm64` | 2 | .vdex:95 .odex:1 | 2026-11-22 | 不可删 | 应用本体 | base.vdex(95M) / base.odex(0M) |
| 0.1 GB | `/data/app/~~geRn6EKtFhJ-FBxIQ5KsYw==/org.telegram.plus-t_9lACTYs8jlmp7GjGwbig==` | 6 | .apk:67 .prof:0 | 2026-11-27 | 不可删 | 应用本体 | base.apk(66M) / baseline.prof(0M) |
| 0.1 GB | `/data/app/~~iNd5vEM0v6Q9kEmHLIKjrA==/com.coolapk.market-UZJVlia_7DYR2wKJqvMKBw==/oat/arm64` | 2 | .vdex:94 .odex:0 | 2026-11-11 | 不可删 | 应用本体 | base.vdex(93M) / base.odex(0M) |
| 0.1 GB | `/data/media/0/project/HonorHook/.scratch/inv` | 2 | .tsv:93 .sh:0 | 2026-12-02 | 保留 | 项目源码/工具 | files.tsv(93M) / dump.sh(0M) |
| 0.1 GB | `/data/media/0/project/HonorHook/system-files/search-jadx/resources` | 7161 | .dex:52 .xml:0 | 2026-11-18 | 保留 | 项目源码/工具 | classes3.dex(11M) / classes.dex(9M) / classes9.dex(9M) |
| 0.1 GB | `/data/app/~~wI48kpIGktxJQlX3eHnSJA==/com.hihonor.id-no4Cu62CCofWRVw3GvNGFA==` | 2 | .apk:91 .prof:0 | 2026-11-27 | 不可删 | 应用本体 | base.apk(90M) / baseline.prof(0M) |
| 0.1 GB | `/data/media/0/project/HonorHook/system-files/sysmgr-583-apktool/smali_classes2` | 9935 | .smali:38 | 2026-11-09 | 保留 | 项目源码/工具 | v36.smali(0M) / yp0.smali(0M) / hp5.smali(0M) |
| 0.1 GB | `/data/media/0/Android/data/com.hihonor.wallpapereditor/files/themes_icons_cache` | 1965 | .png:87 | 2026-12-02 | 可清 L3 | 壁纸主题包 | cn.cyberIdentity.certification.png(0M) / com.hihonor.satellite.png(0M) / com.gre |
| 0.1 GB | `/data/media/0/Android/data/com.cs_credit_bank/files/nebulaDownload/downloads` | 146 | (none):88 | 2026-11-30 | 需确认 L3 | 应用数据 | 2020090200000001-46ce2f34d565d99e66c30338b0a11e28(2M) / 2012170000010001-e01fd18 |
| 0.1 GB | `/data/app/~~-YYjlx8OAz6xDHJwXzQNrA==/com.hihonor.collectcenter-LE0rEo4IZ1T50DfQlUecRA==` | 2 | .apk:88 .prof:0 | 2026-11-27 | 不可删 | 应用本体 | base.apk(87M) / baseline.prof(0M) |
| 0.1 GB | `/data/media/0/project/HonorHook/system-files/sysmgr-583-apktool/smali_classes3` | 10195 | .smali:39 | 2026-11-09 | 保留 | 项目源码/工具 | rl0.smali(0M) / u75.smali(0M) / ai9.smali(0M) |
| 0.1 GB | `/data/app/~~Q1znoO-0aXeTrVfD2Cv9yw==/com.cainiao.wireless-sHyiOwpPgjr2LdGtua7-Ew==/lib/arm64` | 101 | .so:85 | 2026-11-25 | 不可删 | 应用本体 | libAMapSDK_MAP_v10_0_1000.so(19M) / libjsc.so(10M) / libgaea.so(7M) |
| 0.1 GB | `/data/app/~~qbCXW7oLe87gDRhmhxjWhg==/com.cs_credit_bank-Z7c8pyz8JJiFLbnGJL5Ozw==/oat/arm64` | 1 | .vdex:85 | 2026-10-11 | 不可删 | 应用本体 | base.vdex(85M) |
| 0.1 GB | `/data/media/0/project/HonorHook/.buildtmp/search-smali/smali_classes3` | 8413 | .smali:33 | 2026-11-18 | 可清 L3 | 构建产物 | uza.smali(0M) / rz.smali(0M) / nk8.smali(0M) |
| 0.1 GB | `/data/media/0/Android/data/com.tencent.mobileqq/Tencent/mini/files/6A3BB7D3D4349E2050E7B701AAD51600/8D7FFCDBB22423B2589B6F96EC2BA891/usr/gamecaches/extraRes` | 2992 | .astc:56 .json:15 | 2026-12-02 | 可清 L2 | 小程序/游戏缓存 | 17917223918611196.png(5M) / 17917223918291193.png(3M) / 17960940343001.json(0M) |
| 0.1 GB | `/data/media/0/Android/data/com.tencent.mm/MicroMsg/wxanewfiles/b9e5263921a5a072ee92ff88a26907f6/__GAME_FILE_CACHE/StreamingAssets/data` | 480 | .unity3d:85 | 2026-11-14 | 可清 L2 | 小程序/游戏缓存 | luapackage_bd1f27ee218d8bfaa58a6b060e28eeb6.unity3d(30M) / ui_font_droidsansfall |
| 0.1 GB | `/data/app/~~EZIGOYMuZH7lhSPNp4Nxqw==/com.smzdm.client.android-Xp5XNjChp4Wa3xqBgaafVA==/oat/arm64` | 2 | .vdex:83 .odex:1 | 2026-12-01 | 不可删 | 应用本体 | base.vdex(83M) / base.odex(0M) |
| 0.1 GB | `/data/media/0/project/HonorHook/tools/gradle-home/caches/9.6.1/transforms/e8580a9d8acd96fb231d7ad3516865df/transformed` | 1 | .jar:84 | 2026-11-08 | 可清 L3 | 构建产物 | material-icons-extended-release-api.jar(83M) |
| 0.1 GB | `/data/media/0/project/HonorHook/tools/gradle-home/caches/9.6.1/transforms/e409073fde793511dd4a4a3e6d7b1aea/transformed` | 1 | .jar:84 | 2026-11-27 | 可清 L3 | 构建产物 | material-icons-extended-release-api.jar(83M) |
| 0.1 GB | `/data/media/0/project/HonorHook/tools/gradle-home/caches/9.6.1/transforms/c39afd4dab167daf8506c76e18795517/transformed` | 1 | .jar:84 | 2026-10-23 | 可清 L3 | 构建产物 | material-icons-extended-release-api.jar(83M) |
| 0.1 GB | `/data/media/0/project/HonorHook/tools/gradle-home/caches/9.6.1/transforms/87beb9da20b0e8ea208dc6a85a000757/transformed` | 1 | .jar:84 | 2026-11-18 | 可清 L3 | 构建产物 | material-icons-extended-release-api.jar(83M) |
| 0.1 GB | `/data/media/0/project/HonorHook/tools/gradle-home/caches/9.6.1/transforms/863d215d71b3484133b467ab0e8ea5cd/transformed` | 1 | .jar:84 | 2026-11-09 | 可清 L3 | 构建产物 | material-icons-extended-release-api.jar(83M) |
| 0.1 GB | `/data/media/0/project/HonorHook/tools/gradle-home/caches/9.6.1/transforms/6703adda583c45562a2b2323dd2babc8/transformed` | 1 | .jar:84 | 2026-10-27 | 可清 L3 | 构建产物 | material-icons-extended-release-api.jar(83M) |
| 0.1 GB | `/data/media/0/project/HonorHook/tools/gradle-home/caches/9.6.1/transforms/4309c234ca086f7b83efa95f96664f7e/transformed` | 1 | .jar:84 | 2026-11-09 | 可清 L3 | 构建产物 | material-icons-extended-release-api.jar(83M) |
| 0.1 GB | `/data/media/0/project/HonorHook/tools/gradle-home/caches/9.6.1/transforms/3cbbbfab465db9335c106e839ca5ea3d/transformed` | 1 | .jar:84 | 2026-11-03 | 可清 L3 | 构建产物 | material-icons-extended-release-api.jar(83M) |
| 0.1 GB | `/data/media/0/project/HonorHook/tools/gradle-home/caches/9.6.1/transforms/2f5dffe03289b157cb018e0d18753c64/transformed` | 1 | .jar:84 | 2026-11-09 | 可清 L3 | 构建产物 | material-icons-extended-release-api.jar(83M) |
| 0.1 GB | `/data/media/0/project/HonorHook/tools/gradle-home/caches/9.6.1/transforms/1ad7959f7178f5ed467da25df78dc997/transformed` | 1 | .jar:84 | 2026-11-03 | 可清 L3 | 构建产物 | material-icons-extended-release-api.jar(83M) |
| 0.1 GB | `/data/media/0/project/HonorHook/tools/gradle-home/caches/9.6.1/transforms/f6c5710d6a4ac3a08230388c61c25a89/transformed` | 1 | .jar:83 | 2026-11-03 | 可清 L3 | 构建产物 | material-icons-extended-release-runtime.jar(83M) |
| 0.1 GB | `/data/media/0/project/HonorHook/tools/gradle-home/caches/9.6.1/transforms/b6f5b16d4abe91d51e4d7b885a29130c/transformed` | 1 | .jar:83 | 2026-11-27 | 可清 L3 | 构建产物 | material-icons-extended-release-runtime.jar(83M) |
| 0.1 GB | `/data/media/0/project/HonorHook/tools/gradle-home/caches/9.6.1/transforms/7feb9dc5897b7cadac5eea629771695c/transformed` | 1 | .jar:83 | 2026-11-08 | 可清 L3 | 构建产物 | material-icons-extended-release-runtime.jar(83M) |
| 0.1 GB | `/data/media/0/project/HonorHook/tools/gradle-home/caches/9.6.1/transforms/7f15569d5ad988d255485796cd9f0ede/transformed` | 1 | .jar:83 | 2026-11-09 | 可清 L3 | 构建产物 | material-icons-extended-release-runtime.jar(83M) |
| 0.1 GB | `/data/media/0/project/HonorHook/tools/gradle-home/caches/9.6.1/transforms/7ee677a630b9fbb4237202b7efc61903/transformed` | 1 | .jar:83 | 2026-11-09 | 可清 L3 | 构建产物 | material-icons-extended-release-runtime.jar(83M) |
| 0.1 GB | `/data/media/0/project/HonorHook/tools/gradle-home/caches/9.6.1/transforms/793ebe0dd6a0c4f0b00d4be1f3658afa/transformed` | 1 | .jar:83 | 2026-11-18 | 可清 L3 | 构建产物 | material-icons-extended-release-runtime.jar(83M) |
| 0.1 GB | `/data/media/0/project/HonorHook/tools/gradle-home/caches/9.6.1/transforms/672c4c4d83ac481638748aaeff506ebe/transformed` | 1 | .jar:83 | 2026-10-23 | 可清 L3 | 构建产物 | material-icons-extended-release-runtime.jar(83M) |
| 0.1 GB | `/data/media/0/project/HonorHook/tools/gradle-home/caches/9.6.1/transforms/3b2f505b3a67b80ff1ac384689a3c257/transformed` | 1 | .jar:83 | 2026-10-27 | 可清 L3 | 构建产物 | material-icons-extended-release-runtime.jar(83M) |
| 0.1 GB | `/data/media/0/project/HonorHook/tools/gradle-home/caches/9.6.1/transforms/22cd10eb0e3da8496e7a2c18690681f0/transformed` | 1 | .jar:83 | 2026-11-03 | 可清 L3 | 构建产物 | material-icons-extended-release-runtime.jar(83M) |
| 0.1 GB | `/data/media/0/project/HonorHook/tools/gradle-home/caches/9.6.1/transforms/200dd2c1a0893285bbd13010de39515a/transformed` | 1 | .jar:83 | 2026-11-09 | 可清 L3 | 构建产物 | material-icons-extended-release-runtime.jar(83M) |
| 0.1 GB | `/data/media/0/DCIM/Camera/202610` | 39 | .jpg:83 | 2026-10-29 | 需确认 L3 | 用户媒体 | IMG_20261017_112111.jpg(6M) / IMG_20261017_112053.jpg(6M) / IMG_20261017_112056. |
| 0.1 GB | `/data/app/~~cVkUzMg-1NUziP6f3WBCCQ==/com.hihonor.gameassistant-NrQVwX6X3RrxBRKyZL0GTQ==` | 20 | .apk:39 .prof:0 | 2026-11-27 | 不可删 | 应用本体 | base.apk(38M) / baseline.prof(0M) |
| 0.1 GB | `/data/app/~~5tXVQOv6CqleKli-D4Fsog==/com.hihonor.quickgame-xGPrMEDsFVCRt0Arl3inVQ==` | 3 | .apk:81 .prof:0 | 2026-11-27 | 不可删 | 应用本体 | base.apk(81M) / baseline.prof(0M) |
| 0.1 GB | `/data/media/0/project/HonorHook/system-files/market-1611-apktool-apktool/smali_classes3` | 6922 | .smali:7 | 2026-11-19 | 保留 | 项目源码/工具 | gp0.smali(0M) / gr3.smali(0M) / fz5.smali(0M) |
| 0.1 GB | `/data/media/0/project/HonorHook/system-files/GameAssistant-apktool/smali` | 9175 | .smali:1 | 2026-11-09 | 保留 | 项目源码/工具 | u6.smali(0M) / eg.smali(0M) / tl.smali(0M) |
| 0.1 GB | `/data/media/0/Android/data/com.hihonor.wallpapereditor/files/ThemeHistory/027b212f14cd88517f0b77e9b5754420/c16efcd3-62b1-4608-9e84-b85b51923547` | 141 | (none):22 .launcher:0 | 2026-10-21 | 需确认 L3 | 应用数据 | icons(21M) / com.hihonor.android.launcher(0M) / com.android.systemui(0M) |
| 0.1 GB | `/data/app/~~_7OgMDjlzyh35qvVFtlWOg==/com.hihonor.assistant-9FUHDEBfNoj8v2t2JPytqA==` | 2 | .apk:80 .prof:0 | 2026-11-27 | 不可删 | 应用本体 | base.apk(80M) / baseline.prof(0M) |
| 0.1 GB | `/data/media/0/project/HonorHook/system-files/GameAssistant-apktool/smali_classes2` | 8477 | .smali:2 | 2026-11-09 | 保留 | 项目源码/工具 | t4.smali(0M) / lk.smali(0M) / xd.smali(0M) |
| 0.1 GB | `/data/app/~~85fkNSVHMU9oxmAIV2SuYQ==/com.hihonor.android.launcher-OBipNRKQQCfJonMhT0yQKg==` | 9 | .apk:80 .prof:0 | 2026-11-27 | 不可删 | 应用本体 | HnLauncher6.apk(65M) / YOYOCardStackPlugin.apk(7M) / AppMarketFolderPlugin.apk(4 |
| 0.1 GB | `/data/media/0/project/HonorHook/system-files/sysmgr-583-apktool/smali` | 9213 | .smali:10 | 2026-11-09 | 保留 | 项目源码/工具 | af4.smali(0M) / po8.smali(0M) / gj4.smali(0M) |
| 0.1 GB | `/data/app/~~EkvNqWjtqaLbIjG3SJOgAg==/com.mi.health-BGLe9gNtlkyPyVve2OMJUQ==/lib/arm64` | 65 | .so:79 | 1981-01-01 | 不可删 | 应用本体 | libAMapSDK_MAP_v10_1_302.so(29M) / libv8android.so(12M) / libbarhopper_v3.so(4M) |
| 0.1 GB | `/data/media/0/Android/data/com.hihonor.wallpapereditor/files/ThemeHistory/ceece5b7de9020c7548339884e5daf75/29f34372-21c4-48db-bffe-5c0ba5970210` | 141 | (none):22 .launcher:0 | 2026-10-21 | 需确认 L3 | 应用数据 | icons(21M) / com.hihonor.android.launcher(0M) / com.android.systemui(0M) |
| 0.1 GB | `/data/app/~~vKL6Iervwsfur25TrwCvSw==/com.xs.fm-xIUdVUNVUnG0dqPbfdJPCQ==/lib/arm64` | 146 | .so:78 | 2026-11-09 | 不可删 | 应用本体 | libaudioeffect.so(7M) / libsscronet.so(5M) / libttffmpeg.so(5M) |
| 0.1 GB | `/data/media/0/Android/data/com.hihonor.wallpapereditor/files/ThemeHistory/6dad2bd55a52d5168a1dde2df64c2b1c/9579f4a4-8940-4a2a-8f56-b2480ebf2c0e` | 130 | (none):22 .launcher:0 | 2026-10-21 | 需确认 L3 | 应用数据 | icons(21M) / com.hihonor.android.launcher(0M) / com.android.systemui(0M) |
| 0.1 GB | `/data/app/~~pwCyFocuZEEwRKwaOvRJVA==/com.mfcloudcalculate.networkdisk-lSl_q_cFv7BkrzRc_-44KA==/lib/arm64` | 56 | .so:77 | 1981-01-01 | 不可删 | 应用本体 | libmpv.so(23M) / libapp.so(17M) / libflutter.so(10M) |
| 0.1 GB | `/data/media/0/project/dada-cve-AN00111/work` | 485 | .png:0 | 2026-11-28 | 保留 | 项目源码/工具 | s89633-1.png(0M) |
| 0.1 GB | `/data/media/0/project/HonorHook/.git/objects/07` | 8 | (none):77 | 2026-11-22 | 保留 | 项目源码/工具 | tmp_obj_dsh7jO(76M) / cc869b2376a11f28ed6b53ed47429cf8ed2b43(0M) / 4dc1cc90be415 |
| 0.1 GB | `/data/media/0/Android/data/com.tencent.mobileqq/Tencent/mini/files/6A3BB7D3D4349E2050E7B701AAD51600/8D7FFCDBB22423B2589B6F96EC2BA891/usr/gamecaches/delayRes` | 854 | .astc:52 .png:12 | 2026-12-01 | 可清 L2 | 小程序/游戏缓存 | 1794061628566115.astc(3M) / 1792331488817185.astc(3M) / 1791722377372373.astc(3M |
| 0.1 GB | `/data/media/0/Android/data/com.hihonor.cloudmusic/files/Cache/Music3/3` | 57 | .nmsf:76 .nmsfi:0 | 2026-12-02 | 可清 L1 | 应用缓存 | 3408342593_256006_9086079b154092a9c0e4a126b6249240_0.nmsf(7M) / 3387903253_25602 |
| 0.1 GB | `/data/media/0/Android/data/com.hihonor.wallpapereditor/files/ThemeHistory/832c0c277a79dad3a612c27f387c6dc0/31b24a6f-daba-4cd3-b591-7a1f5126fb29` | 134 | (none):22 .launcher:0 | 2026-10-21 | 需确认 L3 | 应用数据 | icons(21M) / com.hihonor.android.launcher(0M) / com.android.systemui(0M) |
| 0.1 GB | `/data/media/0/project/HonorHook/system-files/systemui-117-apktool/smali_classes3/com/android/wm/shell` | 6922 | .smali:1 | 2026-11-11 | 保留 | 项目源码/工具 | ShellTaskOrganizer.smali(0M) / TasksSaveLaunchUtils.smali(0M) / RootTaskDisplayA |
| 0.1 GB | `/data/app/~~1UTgejv6AyS9rBGFFWLPmg==/com.hihonor.android.totemweather-zh2jOTQBRuEAd-v1Bfm2rQ==` | 2 | .apk:75 .prof:0 | 2026-11-27 | 不可删 | 应用本体 | base.apk(74M) / baseline.prof(0M) |
| 0.1 GB | `/data/adb/ksu/log` | 8 | .log:74 .old:0 | 2026-12-02 | 不可删 | 系统必需 | logcat.log(38M) / logcat.old.log(32M) / dmesg.old.log(1M) |
| 0.1 GB | `/data/media/0/project/HonorHook/app/app/build/intermediates/dex/debug/mergeExtDexDebug` | 3 | .dex:74 | 2026-11-27 | 可清 L3 | 构建产物 | classes.dex(29M) / classes2.dex(27M) / classes3.dex(16M) |
| 0.1 GB | `/data/media/0/project/HonorHook/system-files/market-1611-apktool-apktool/smali_classes4` | 6736 | .smali:10 | 2026-11-19 | 保留 | 项目源码/工具 | dr2.smali(0M) / bz2.smali(0M) / ao8.smali(0M) |
| 0.1 GB | `/data/media/0/Android/data/com.tencent.wework/files/src_clog` | 15 | .log:72 .buffer:1 | 2026-12-02 | 可清 L2 | 日志 | 20261130_encrypt.log(19M) / 20261126_encrypt.log(18M) / 20261202_encrypt.log(10M |
| 0.1 GB | `/data/media/0/project/HonorHook/.buildtmp/search-smali-38/smali_classes4` | 6500 | .smali:27 | 2026-11-18 | 可清 L3 | 构建产物 | h2b.smali(0M) / tb0.smali(0M) / uub.smali(0M) |
| 0.1 GB | `/data/media/0/Android/data/com.tencent.mobileqq/Tencent/QQfile_recv/.thumbnails` | 21 | .png:70 .jpg:2 | 2026-12-02 | 可清 L1 | 相册缩略图 | e8a80dee09c04dce870a7c059328cf04_750.png(70M) / a295902d2a6afee63c7a41a587e70831 |
| 0.1 GB | `/data/media/0/Download` | 13 | .apk:66 .zip:6 | 2026-12-02 | 需确认 L3 | 用户媒体 | honorhook-reprobe.apk(27M) / honorhook-99f1324b-debug.apk(26M) / LSPosed-v2.2.2. |
| 0.1 GB | `/data/media/0/Android/data/com.hihonor.wallpapereditor/files/ThemeHistory/c2d0bb97ffb832d8f7b0e928bb2eea45/5e719a6b-bfd1-44f1-9e7c-7958b261cfc4` | 131 | (none):22 .launcher:0 | 2026-10-21 | 需确认 L3 | 应用数据 | icons(21M) / com.hihonor.android.launcher(0M) / com.android.systemui(0M) |
| 0.1 GB | `/data/media/0/project/HonorHook/build/tmp_photos/dex` | 14 | .dex:71 | 2009-01-01 | 可清 L3 | 构建产物 | classes6.dex(10M) / classes9.dex(9M) / classes10.dex(8M) |
| 0.1 GB | `/data/media/0/project/HonorHook/.buildtmp/gallery_dex` | 14 | .dex:71 | 2009-01-01 | 可清 L3 | 构建产物 | classes6.dex(10M) / classes9.dex(9M) / classes10.dex(8M) |
| 0.1 GB | `/data/app/~~X35XwyyY4rBXY8Bd57g9Tg==/com.hihonor.recordassistant-JKAZIrTd1Sud4a7LPgKAow==` | 4 | .apk:70 .prof:0 | 2026-11-27 | 不可删 | 应用本体 | base.apk(70M) / baseline.prof(0M) |
| 0.1 GB | `/data/media/0/project/HonorHook/.buildtmp/search-smali-38/smali_classes10` | 12400 | .smali:21 | 2026-11-18 | 可清 L3 | 构建产物 | em7.smali(0M) / efa.smali(0M) / pa1.smali(0M) |
| 0.1 GB | `/data/media/0/project/HonorHook/.buildtmp/search-smali-38/smali` | 10685 | .smali:17 | 2026-11-18 | 可清 L3 | 构建产物 | su5.smali(0M) / tv4.smali(0M) / sy4.smali(0M) |
| 0.1 GB | `/data/media/0/project/HonorHook/.buildtmp/search-smali/smali_classes9` | 11459 | .smali:12 | 2026-11-18 | 可清 L3 | 构建产物 | r0f.smali(0M) / wwe.smali(0M) / uff.smali(0M) |
| 0.1 GB | `/data/media/0/project/HonorHook/.buildtmp/search-smali/smali` | 10453 | .smali:29 | 2026-11-18 | 可清 L3 | 构建产物 | orf.smali(0M) / ja9.smali(0M) / mmb.smali(0M) |
| 0.1 GB | `/data/media/0/Android/data/bin.mt.plus/files/mcp/jcazngiq/entries` | 7 | .dex:51 .arsc:17 | 2026-11-30 | 需确认 L3 | 应用数据 | resources.arsc(17M) / classes3.dex(10M) / classes5.dex(9M) |
| 0.1 GB | `/data/media/0/project/HonorHook/tools/android-sdk/platforms/android-37.2/data` | 11228 | .xml:6 .txt:1 | 2026-11-27 | 保留 | 项目源码/工具 | api-versions.xml(5M) / NOTICE.txt(0M) / annotations.zip(0M) |
| 0.1 GB | `/data/app/~~KB333C8c57Jao5zlO8758Q==/com.duokan.phone.remotecontroller-8OCvw_5E0EKcKl2zMg9mwg==` | 9 | .apk:33 .prof:0 | 2026-11-27 | 不可删 | 应用本体 | base.apk(33M) / baseline.prof(0M) |
| 0.1 GB | `/data/app/~~DH-vHbVs4SeVN3VEwTiLFg==/com.sankuai.meituan-vgd7TO5HFEZugYGKbVzf7A==/lib/arm64` | 69 | .so:66 | 1981-01-01 | 不可删 | 应用本体 | libreactnative_newarch.so(10M) / libv8.mt.so(10M) / libmtmap-combine-backup.so(7 |
| 0.1 GB | `/data/media/0/Android/data/com.tencent.wework/files/TmLogs` | 1153 | .log:65 .zip:1 | 2026-12-02 | 可清 L2 | 日志 | wmp_2026102018.log(2M) / xcast_2026110920.log(1M) / xcast_2026102018.log(1M) |
| 0.1 GB | `/data/local/tmp/apkchk-89633` | 26 | .dex:65 | 2026-11-28 | 可清 L2 | 临时文件 | classes.dex(41M) / classes14.dex(12M) / classes15.dex(9M) |
| 0.1 GB | `/data/media/0/Android/data/com.hihonor.wallpapereditor/files/ThemeHistory/f34c6f72ee7089ab104ed16432c0ad04/363afdd5-16bf-42f3-a816-b50caaa9e87e` | 131 | (none):22 .launcher:0 | 2026-10-21 | 需确认 L3 | 应用数据 | icons(21M) / com.hihonor.android.launcher(0M) / com.android.systemui(0M) |
| 0.1 GB | `/data/app/~~FwGCkQyaw8GyxScnOna2hQ==/com.hihonor.cloudmusic-gKAsFaYY9m9KJbYH1QuQgg==/lib/arm64` | 144 | .so:65 | 2009-01-01 | 不可删 | 应用本体 | libffmpeg.so(6M) / libWCDB.so(4M) / libxyvodsdk.so(4M) |
| 0.1 GB | `/data/media/0/project/HonorHook/tools/android-sdk/platforms/android-37.0/data` | 11208 | .xml:6 .txt:1 | 2026-10-23 | 保留 | 项目源码/工具 | api-versions.xml(5M) / NOTICE.txt(0M) / annotations.zip(0M) |
| 0.1 GB | `/data/media/0/.transforms/recovery/leveldb-external_primary` | 42 | .ldb:64 .log:1 | 2026-12-02 | 可清 L1 | 相册缩略图 | 001649.ldb(2M) / 001746.ldb(2M) / 001754.ldb(2M) |
| 0.1 GB | `/data/media/0/project/dada-cve-AN00111/app/build/app/intermediates/dex/debug/mergeExtDexDebug` | 3 | .dex:64 | 2026-11-27 | 可清 L3 | 构建产物 | classes.dex(41M) / classes2.dex(12M) / classes3.dex(9M) |
| 0.1 GB | `/data/media/0/Android/data/com.xingin.xhs/files/raw_swift_data` | 347 | (none):64 | 2026-12-02 | 需确认 L3 | 应用数据 | 9f164e55d1ce1dca6de68bb46b478cd0(1M) / 97a32144769b71aaa9f109c5030fa60e(1M) / 51 |
| 0.1 GB | `/data/app/~~eK89uRBxekpkkQQGLgck2w==/com.hihonor.filemanager-3Td2bReKaFRTEs7KfVhyQg==` | 5 | .apk:63 .prof:0 | 2026-11-27 | 不可删 | 应用本体 | base.apk(62M) / baseline.prof(0M) |
| 0.1 GB | `/data/media/0/Android/data/com.hihonor.wallpapereditor/files/ThemeHistory/1ef4bb98b67dffc0e98496bc302cdb9c/073a1b39-b024-4908-8017-b3da6fc55955` | 132 | (none):22 .launcher:0 | 2026-10-21 | 需确认 L3 | 应用数据 | icons(21M) / com.hihonor.android.launcher(0M) / com.android.systemui(0M) |
| 0.1 GB | `/data/media/0/Android/data/com.hihonor.wallpapereditor/files/ThemeHistory/069ac6b3d43a8a59b9fdc8f8ece8f36f/91799938-c205-4487-85cf-1042b5977bbd` | 130 | (none):22 .launcher:0 | 2026-10-20 | 需确认 L3 | 应用数据 | icons(21M) / com.hihonor.android.launcher(0M) / com.android.systemui(0M) |
| 0.1 GB | `/data/media/0/Android/data/com.hihonor.wallpapereditor/files/ThemeHistory/37652648cf59d5159bc12b0d37947cb7/c5f301ae-6e8e-4f2a-a2ab-d5632896d946` | 130 | (none):22 .launcher:0 | 2026-10-20 | 需确认 L3 | 应用数据 | icons(21M) / com.hihonor.android.launcher(0M) / com.android.systemui(0M) |
| 0.1 GB | `/data/app/~~EZIGOYMuZH7lhSPNp4Nxqw==/com.smzdm.client.android-Xp5XNjChp4Wa3xqBgaafVA==/lib/arm64` | 44 | .so:62 | 1981-01-01 | 不可删 | 应用本体 | libliteavsdk.so(14M) / libaudioeffect.so(11M) / libImSDK.so(3M) |
| 0.1 GB | `/data/app/~~ecPmHG8C5zF6jGx6Ne-Y3w==/com.jingdong.app.mall--OHw3zzpXQ5fd-tj0h0TFw==/lib/arm64` | 109 | .so:62 | 2026-11-23 | 不可删 | 应用本体 | libTaroHost.so(10M) / libaura_resources.so(4M) / libtaro_native_bridge.so(3M) |
| 0.1 GB | `/data/app/~~Ay0o7enHo02dkJnWB4QuKg==/com.hihonor.search-ow7weyAgPpFg9-vvohvTug==/oat/arm64` | 2 | .vdex:61 .odex:0 | 2026-11-27 | 不可删 | 应用本体 | base.vdex(61M) / base.odex(0M) |
| 0.1 GB | `/data/media/0/Android/data/com.hihonor.android.thememanager/files/Download/Honor/Themes/.payed/HNWallpapers` | 9 | .mp4:59 .jpg:2 | 2026-11-24 | 可清 L3 | 主题下载包 | c9641aadf41246b881f6887e42b45c64.mp4(17M) / 0ea7f54d5c364749bba4cae99928011a.mp4 |
| 0.1 GB | `/data/media/0/project/HonorHook/app/app/build/outputs/mapping/release` | 6 | .txt:56 .prt:5 | 2026-11-24 | 可清 L3 | 构建产物 | mapping.txt(50M) / usage.txt(5M) / mapping.prt(5M) |
| 0.1 GB | `/data/app/~~facyA5om2D37pxuSVkEFiw==/cmb.pb-aWBO6C-kdt37A67zPROIZg==/oat/arm64` | 4 | .vdex:58 .odex:1 | 2026-11-08 | 不可删 | 应用本体 | base.vdex(58M) / base.odex(1M) / base.otaf(0M) |
| 0.1 GB | `/data/media/0/Android/data/com.hihonor.wallpapereditor/files/ThemeHistory/a0eb57996bd38fc2903052899d64ec80/29f7d3d0-6c48-4cb7-9893-9cde69616a92` | 139 | .mms:1 .recorder:0 | 2026-10-18 | 需确认 L3 | 应用数据 | com.hihonor.mms(0M) / com.hihonor.phone.recorder(0M) / com.android.server.teleco |
| 0.1 GB | `/data/app/~~iA_0wS-rbmGOrVNhSPKlWQ==/com.neoruaa.xhsdn-f-mengOGxJJFx80SY8WOfg==/oat/arm64` | 3 | .vdex:42 .odex:16 | 2026-11-21 | 不可删 | 应用本体 | base.vdex(41M) / base.odex(15M) / base.art(1M) |
| 0.1 GB | `/data/media/0/project/HonorHook/tools/gradle-home/caches/9.6.1/transforms/86812a6f7752d171b3b0619ce506f993/transformed/instrumented` | 1 | .jar:59 | 2026-10-23 | 可清 L3 | 构建产物 | instrumented-kotlin-gradle-plugin-2.3.21-gradle813.jar(59M) |
| 0.1 GB | `/data/media/0/Android/data/bin.mt.plus/files/mcp/jznuglcd/entries` | 6 | .dex:42 .arsc:17 | 2026-11-19 | 需确认 L3 | 应用数据 | resources.arsc(16M) / classes3.dex(9M) / classes.dex(9M) |
| 0.1 GB | `/data/log/dropbox` | 117 | .txt:59 | 2026-12-02 | 可清 L2 | 日志 | system_app_anr@1796021237385.txt(0M) / system_app_anr@1796021242064.txt(0M) / sy |
| 0.1 GB | `/data/app/~~WGibZmDXwI_yFbf3Nx8Ttw==/com.hihonor.calendar-T2cU9H6gimGf6by9U3cBLA==` | 4 | .apk:57 .prof:0 | 2026-11-27 | 不可删 | 应用本体 | base.apk(57M) / baseline.prof(0M) |
| 0.1 GB | `/data/app/~~N0U1rQptsmtDCl35IMb3_w==/com.xunmeng.pinduoduo-BGSETQpiBf-ylL3E8zaIIA==/oat/arm64` | 3 | .vdex:44 .odex:12 | 2026-12-01 | 不可删 | 应用本体 | base.vdex(43M) / base.odex(11M) / base.art(2M) |
| 0.1 GB | `/data/media/0/Android/data/com.hihonor.wallpapereditor/files/ThemeHistory/cc393aa984278f44b7fac8c66597c5cf/e0a4aa08-18f4-4691-976d-33b26b68aad8` | 652 | (none):6 .settings:1 | 2026-11-08 | 需确认 L3 | 应用数据 | icons_backup(3M) / icons(3M) / com.android.settings(0M) |
| 0.1 GB | `/data/app/~~Qe1__LnjgrAo6Ufv8M-fgA==/com.phoenix.read-bJM6bv1fDvyUFkfrf2NIEA==/lib/arm64` | 123 | .so:57 | 2026-11-26 | 不可删 | 应用本体 | libhost.so(7M) / libsscronet.so(5M) / libttffmpeg.so(5M) |
| 0.1 GB | `/data/media/0/project/HonorHook/tools/gradle-home/caches/modules-2/files-2.1/org.jetbrains.kotlin/kotlin-compiler-embeddable/2.3.21/c4b47f8e33cdbeedd8c1415ab9f9ade870388162` | 1 | .jar:57 | 2026-10-23 | 可清 L3 | 构建产物 | kotlin-compiler-embeddable-2.3.21.jar(56M) |
| 0.1 GB | `/data/media/0/Android/data/org.telegram.plus/files/Telegram/Telegram Files` | 13 | .apk:42 .zip:14 | 2026-12-01 | 需确认 L3 | 应用数据 | Modisk_1.3.8_arm64-v8a.apk(18M) / KernelSU_v3.3.1-64-g6e2a78db_32744-release.apk |
| 0.1 GB | `/data/media/0/project/HonorHook/.buildtmp/search-smali-38/smali_classes3` | 6741 | .smali:14 | 2026-11-18 | 可清 L3 | 构建产物 | ie9.smali(0M) / wz.smali(0M) / y20.smali(0M) |
| 0.1 GB | `/data/app/~~AHJp7pZ0z84c1O5KNWslgg==/com.hihonor.detectrepair-vfK_29NY7sxPjGse0-PDkQ==` | 3 | .apk:56 | 2026-12-01 | 不可删 | 应用本体 | base.apk(55M) |
| 0.1 GB | `/data/media/0/.transforms/synthetic/picker/0/com.android.providers.media.photopicker/media` | 63 | .jpg:42 .png:13 | 2026-12-01 | 可清 L1 | 相册缩略图 | 1096560.png(6M) / 1008212.png(5M) / 1013244.jpg(2M) |
| 0.1 GB | `/data/media/0/project/HonorHook/system-files/systemui-117-apktool/smali/com/android/systemui` | 6483 | .smali:2 | 2026-11-11 | 保留 | 项目源码/工具 | HonorModuleImpl.smali(0M) / Dependency.smali(0M) / HwSystemUIFactory.smali(0M) |
| 0.1 GB | `/data/media/0/project/HonorHook/tools/gradle-home/caches/modules-2/files-2.1/org.jetbrains.kotlin/kotlin-compiler-embeddable/2.0.21/79346ed53db48b18312a472602eb5c057070c54d` | 1 | .jar:56 | 2026-11-07 | 可清 L3 | 构建产物 | kotlin-compiler-embeddable-2.0.21.jar(55M) |
| 0.1 GB | `/data/media/0/Android/data/com.quark.browser/files/ulog` | 40 | .ulog:55 .meta:0 | 2026-12-01 | 可清 L2 | 日志 | MAIN_20261128.ulog(5M) / MAIN_20261127.ulog(5M) / MAIN_20261128_3.ulog(5M) |
| 0.1 GB | `/data/app/~~jh7Nj9LAa_eUf5sB3D_ihQ==/com.hihonor.hncloud-sRjT0wRm23uKuUnJXQ-XVw==` | 2 | .apk:55 .prof:0 | 2026-11-27 | 不可删 | 应用本体 | base.apk(54M) / baseline.prof(0M) |
| 0.1 GB | `/data/app/~~PINAg4KPHtGEkXFUomN_PQ==/com.hihonor.brain-25ytyC8fmMnPhb1JxI2e3A==` | 3 | .apk:55 .prof:0 | 2026-11-27 | 不可删 | 应用本体 | base.apk(54M) / split_scenebusiness.apk(0M) / baseline.prof(0M) |
| 0.1 GB | `/data/media/0/project/HonorHook/tools/gradle-home/caches/9.6.1/javaCompile` | 3 | .bin:54 .lock:0 | 2026-12-02 | 可清 L3 | 构建产物 | classAnalysis.bin(29M) / jarAnalysis.bin(24M) / javaCompile.lock(0M) |
| 0.1 GB | `/data/media/0/Android/data/bin.mt.plus/files/mcp/jcazngiq/cache/smali` | 107 | (none):54 .json:0 | 2026-11-30 | 可清 L1 | 应用缓存 | x(2M) / 59(0M) / 70(0M) |
| 0.1 GB | `/data/media/0/project/HonorHook/tools/android-sdk/build-tools/36.0.0/lib64` | 6 | .so:53 .1:1 | 2026-10-23 | 保留 | 项目源码/工具 | libLLVM_android.so(30M) / libclang_android.so(20M) / libc++.so(1M) |
| 0.1 GB | `/data/app/~~jYQabG6TUu4vBEXlUlIAAg==/com.hihonor.contacts-paA517ASmafPRBB9KWCLYA==` | 5 | .apk:28 .prof:0 | 2026-11-27 | 不可删 | 应用本体 | base.apk(27M) / baseline.prof(0M) |
| 0.1 GB | `/data/media/0/Android/data/bin.mt.plus/files/mcp/u01e9fc5/entries` | 8 | .dex:29 .arsc:24 | 2026-11-19 | 需确认 L3 | 应用数据 | resources.arsc(24M) / classes2.dex(9M) / classes.dex(9M) |
| 0.1 GB | `/data/app/~~st5ODRDONV0ODvnb-zQmug==/com.nexgen.cokecloud-TaecUbfYJqOHKsbHZO0cpQ==/lib/arm64` | 3 | .so:53 | 1981-01-01 | 不可删 | 应用本体 | libclash.so(44M) / libnexgen_client_react_lib.so(7M) / libnexgen_core.so(0M) |
| 0.1 GB | `/data/app/~~AjSKqm2ocpQA7Y4l_cI4jQ==/com.hihonor.appmarket-eoMJVVx2DbTIhiALuNx47A==` | 2 | .apk:52 .prof:0 | 2026-11-27 | 不可删 | 应用本体 | base.apk(52M) / baseline.prof(0M) |
| 0.1 GB | `/data/app/~~C81UGG6DEpn4TLHq8IjRAQ==/com.hihonor.searchservice-nm9ANkaWOOVqVbRqh4TA4A==` | 3 | .apk:51 | 2026-11-18 | 不可删 | 应用本体 | base.apk(51M) |
| 0.1 GB | `/data/media/0/project/HonorHook/tools/gradle-home/caches/modules-2/files-2.1/com.android.tools.external.com-intellij/kotlin-compiler/32.2.1/ff401b82ed77d3d8471217f7d0e594f1a3fbb340` | 1 | .jar:51 | 2026-10-27 | 可清 L3 | 构建产物 | kotlin-compiler-32.2.1.jar(51M) |
| 0.0 GB | `/data/media/0/Android/data/com.cainiao.wireless/files/amapcn/data_v6/online/vmap_serialize` | 1 | .v0:51 | 2026-11-22 | 需确认 L3 | 应用数据 | roads.v0(51M) |
| 0.0 GB | `/data/media/0/project/HonorHook/system-files/market-1611-apktool-apktool/smali` | 6798 | .smali:0 | 2026-11-19 | 保留 | 项目源码/工具 | a50.smali(0M) / a02$a.smali(0M) / am8.smali(0M) |
| 0.0 GB | `/data/adb/AD_Killer_By_NFQUEUE/source_cache` | 63 | .current:0 | 2026-11-26 | 不可删 | 系统必需 | f4efabae8c978d4f33fbbdc1cc5f1e5a05e55e55e6d6505c09bc5c172da94b61.current(0M) / 9 |
| 0.0 GB | `/data/app/~~kvezGhdSjkfEZKd_LaXAhQ==/bin.mt.plus-iBjEEmgKYl65fjWGJFmTyw==/oat/arm64` | 3 | .vdex:36 .odex:11 | 2026-11-28 | 不可删 | 应用本体 | base.vdex(36M) / base.odex(11M) / base.art(3M) |

## 口径说明

- 「不可删」= 删除会破坏应用/系统功能；「可清」= 删除后可由系统或应用重新生成，代价已在判定列注明；「需确认」= 用户内容，规则只标级不默认勾选。
- 体积为含子目录累加值（`find -type f` 求和），与 `du` 的块开销口径略有差异（du 计 4KB 块），偏差 <3%。
- 未在表中的目录 = 体积 <50MB 或已被上层单元覆盖。
