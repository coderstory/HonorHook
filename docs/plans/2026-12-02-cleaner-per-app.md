# 逐应用垃圾位置分析（2026-12-02）

> 用户 m01221：「每个应用都要去分析一下，每个应用的垃圾位置都不太一样的」。数据源：`.scratch/inv/files.tsv` 全量文件表（677,987 文件），按包归并 `/data/media/0/Android/data/<pkg>/**` 与 `/data/data/<pkg>/**`。

## 结论

- 有 ≥512KB 数据的包共 **46 个**，合计 **14.43GB**；`/data/data` 侧只有 shell 与 GMS 两个目录（其他 350+ 包未落盘）。
- 逐包看下来，垃圾位置分三层：**① 目录名可通用**（cache/log/thumb/mapcache/imagecache 等，59% 体积）；**② SDK 固定目录名**（apolloCache/raw_swift_data/emojiFiles/sdm_adx_rp_files 等，可通用）；**③ 只有该应用才有的布局**（壁纸编辑器 `.hwt/icons_cache`、图库素材包、MT 会话工作区、Telegram 数据、Edge 下载）→ 这层才需要 per-app 规则。
- 规则资产 v2026-12-04.4 / 53 条：通用 `g.cache` 的 dirNames 扩到 25 个（新增 mapcache/texture_cache/poi_cache/imagecache/emojiFiles/raw_swift_data/edit_sessions/web_preload_image），per-app 规则 14 条（`packages` 字段绑定包名，UI 按应用分组展示）。

## 逐包表

| 包 | 体积 | 垃圾位置（实测） | 规则 |
|---|---:|---|---|
| `com.hihonor.android.thememanager` | 4713MB | `files/Download/Honor/Themes/.cache` 603MB；`files/Download/Honor/Themes/.cache/usst1_96df37074f0e4e0eb7f4d2301a8925e9_f8d31cb7b78240d494b091248d8cf0b1.hnt` 242MB；`files/Download/Honor/Themes/.cache/usst1_96df37074f0e4e0eb7f4d2301a8925e9_f8d31cb7b78240d494b091248d8cf0b1.hnt/wallpaper` 238MB | 通用规则覆盖 |
| `com.hihonor.wallpapereditor` | 2313MB | `files/themes_icons_cache` 88MB；`files/themes/ab_colorful_transparency.hwt/icons_cache` 11MB；`files/themes/aa_transparency.hwt/icons_cache` 10MB | pkg.honor.wallpaper_icon_cache |
| `bin.mt.plus` | 1843MB | `files/mcp/ptk02dsb/cache` 153MB；`files/mcp/ptk02dsb/cache/smali` 149MB；`files/mcp/rvb13kt9/cache` 108MB | 通用规则覆盖 |
| `com.xingin.xhs` | 923MB | `files/rescache` 507MB；`cache` 310MB；`cache/image_manager_disk_cache/v2.ols100.1` 181MB | pkg.xingin.xhs.cache |
| `com.tencent.mobileqq` | 898MB | `Tencent/QQfile_recv/.thumbnails` 72MB；`cache` 24MB；`cache/superplayer` 6MB | pkg.tencent.mobileqq.thumb |
| `org.telegram.plus` | 718MB | （无按名命中） | 通用规则覆盖 |
| `com.sohu.inputmethod.sogou.honor` | 433MB | （无按名命中） | 通用规则覆盖 |
| `com.tencent.wework` | 400MB | `files/src_log/java` 27MB；`files/src_log` 27MB；`files/src_log/java/xlog` 22MB | 通用规则覆盖 |
| `com.quark.browser` | 380MB | `files/dir_pic_camera_temp/1792513730520_common` 1MB；`files/dir_pic_camera_temp` 1MB | 通用规则覆盖 |
| `com.tencent.mm` | 340MB | `MicroMsg/6b14b81ede038d2a906baf4d57393ed0/web_preload_image` 128MB；`MicroMsg/wxanewfiles/b9e5263921a5a072ee92ff88a26907f6/__GAME_FILE_CACHE` 95MB；`MicroMsg/wxanewfiles/b9e5263921a5a072ee92ff88a26907f6/__GAME_FILE_CACHE/StreamingAssets` 85MB | pkg.tencent.mm.cache |
| `com.hihonor.cloudmusic` | 292MB | `files/Cache` 270MB；`files/Cache/Music3` 270MB；`files/Cache/Music3/2` 148MB | 通用规则覆盖 |
| `com.hihonor.mediamaterial` | 203MB | （无按名命中） | pkg.honor.mediamaterial |
| `com.autonavi.minimap` | 183MB | `files/autonavi/cache` 4MB；`files/render/cache_sql_config` 3MB；`files/render/cache_sql_font_v2` 1MB | 通用规则覆盖 |
| `com.microsoft.emmx` | 152MB | （无按名命中） | pkg.microsoft.emmx.downloads |
| `com.phoenix.read` | 147MB | `files/logs` 147MB | 通用规则覆盖 |
| `com.eg.android.AlipayGphone` | 123MB | `files/Sandbox/B_3d7a27c7f22ee683/library/nebulaCommon/h5/download/temp` 1MB；`files/Sandbox/B_3d7a27c7f22ee683/library/nebulaCommon/h5/download/temp/2018090361258298/c6c536efaf86c89c8219f47c0a7d6418` 1MB；`files/Sandbox/B_3d7a27c7f22ee683/library/nebulaCommon/h5/download/temp/2018090361258298` 1MB | 通用规则覆盖 |
| `com.jingdong.app.mall` | 102MB | （无按名命中） | 通用规则覆盖 |
| `com.cainiao.wireless` | 90MB | `files/amapcn/data_v6/mapcache/texture_cache` 4MB；`files/amapcn/data_v6/mapcache/poi_cache` 2MB；`files/amapcn/data_v6/mapcache/texture_cache/10006` 2MB | 通用规则覆盖 |
| `com.cs_credit_bank` | 88MB | （无按名命中） | 通用规则覆盖 |
| `tv.danmaku.bili` | 51MB | `cache` 10MB；`cache/ImagePipeLine/v2.ols100.1` 10MB；`cache/ImagePipeLine` 10MB | 通用规则覆盖 |
| `com.mi.health` | 46MB | `files/log` 27MB | 通用规则覆盖 |
| `com.tmri.app.main` | 44MB | （无按名命中） | 通用规则覆盖 |
| `com.hihonor.appmarket` | 40MB | `files/tencent/mobileqq/opensdk/logs` 3MB | 通用规则覆盖 |
| `com.taobao.taobao` | 38MB | `files/amap/render/cache_sql_font` 2MB；`files/amap/render/cache_sql_poi` 1MB | 通用规则覆盖 |
| `com.antfortune.wealth` | 37MB | （无按名命中） | 通用规则覆盖 |
| `com.coolapk.market` | 30MB | `cache` 2MB；`cache/com_qq_e_download/video` 2MB；`cache/com_qq_e_download` 2MB | 通用规则覆盖 |
| `com.mfcloudcalculate.networkdisk` | 25MB | `files/yltmbad/log` 1MB | 通用规则覆盖 |
| `com.dlxx.mam.Internal` | 18MB | `files/tencent/LocalWeixinWork/com.dlxx.mam.Internal/src_log` 11MB；`files/tencent/LocalWeixinWork/com.dlxx.mam.Internal/src_log/clog` 9MB；`files/tencent/LocalWeixinWork/com.dlxx.mam.Internal/src_log/clog_saas` 1MB | 通用规则覆盖 |
| `com.yitong.mbank.psbc` | 16MB | （无按名命中） | 通用规则覆盖 |
| `com.netease.mail` | 14MB | （无按名命中） | 通用规则覆盖 |
| `com.ss.android.ugc.aweme` | 14MB | `cache/picture` 12MB；`cache` 12MB；`cache/picture/fresco_cache/v2.ols100.1` 11MB | 通用规则覆盖 |
| `com.hihonor.collectcenter` | 10MB | `files/Download/.com.hihonor.collectcenter/cache/data/local/urlCollect` 3MB；`files/Download/.com.hihonor.collectcenter/cache/data/local` 3MB；`files/Download/.com.hihonor.collectcenter/cache/data` 3MB | 通用规则覆盖 |
| `com.smzdm.client.android` | 9MB | （无按名命中） | 通用规则覆盖 |
| `com.hihonor.gameassistant` | 9MB | `files/log` 9MB；`files/log/2026-11-11` 5MB；`files/log/2026-11-12` 4MB | 通用规则覆盖 |
| `com.hanweb.android.zhejiang.activity` | 7MB | `files/amap/data_v6/mapcache/texture_cache` 4MB；`files/amap/data_v6/mapcache/texture_cache/10003` 2MB；`files/amap/data_v6/mapcache/texture_cache/10001` 2MB | 通用规则覆盖 |
| `com.baidu.netdisk` | 6MB | （无按名命中） | 通用规则覆盖 |
| `com.xs.fm` | 5MB | （无按名命中） | 通用规则覆盖 |
| `com.baidu.input_hihonor` | 5MB | （无按名命中） | 通用规则覆盖 |
| `com.honor.browser` | 4MB | `files/tencent/mobileqq/opensdk/logs` 1MB | 通用规则覆盖 |
| `cn.wps.moffice_eng` | 3MB | `.cache/KingsoftOffice` 3MB；`.cache` 3MB；`.cache/KingsoftOffice/.docer_web_resource/new_mall_resource` 3MB | 通用规则覆盖 |
| `com.tencent.hunyuan.app.chat` | 2MB | （无按名命中） | 通用规则覆盖 |
| `com.hihonor.magicvoice` | 2MB | （无按名命中） | 通用规则覆盖 |
| `com.hihonor.videoeditor` | 2MB | （无按名命中） | 通用规则覆盖 |
| `com.hihonor.photos` | 1MB | `cache` 1MB | 通用规则覆盖 |
| `com.sankuai.meituan` | 1MB | （无按名命中） | 通用规则覆盖 |
| `com.hihonor.hiboard` | 1MB | `cache` 1MB | 通用规则覆盖 |

## 每包的未知大目录（需人工判定，已并入上表或标注）

- `com.hihonor.android.thememanager`：`/data/media/0/Android/data/com.hihonor.android.thememanager` 4713MB、`/data/media/0/Android/data/com.hihonor.android.thememanager/files` 4713MB、`/data/media/0/Android/data/com.hihonor.android.thememanager/files/Download` 4700MB
- `com.hihonor.wallpapereditor`：`/data/media/0/Android/data/com.hihonor.wallpapereditor/files` 2313MB、`/data/media/0/Android/data/com.hihonor.wallpapereditor` 2313MB、`/data/media/0/Android/data/com.hihonor.wallpapereditor/files/ThemeHistory` 1216MB、`/data/media/0/Android/data/com.hihonor.wallpapereditor/files/themes` 992MB、`/data/media/0/Android/data/com.hihonor.wallpapereditor/files/CloudTheme` 12MB
- `bin.mt.plus`：`/data/media/0/Android/data/bin.mt.plus/files/mcp` 1843MB、`/data/media/0/Android/data/bin.mt.plus/files` 1843MB、`/data/media/0/Android/data/bin.mt.plus` 1843MB
- `com.xingin.xhs`：`/data/media/0/Android/data/com.xingin.xhs` 923MB、`/data/media/0/Android/data/com.xingin.xhs/files` 613MB、`/data/media/0/Android/data/com.xingin.xhs/files/raw_swift_data` 64MB、`/data/media/0/Android/data/com.xingin.xhs/files/alpha` 15MB、`/data/media/0/Android/data/com.xingin.xhs/files/XHS` 12MB、`/data/media/0/Android/data/com.xingin.xhs/files/reactrescache` 8MB、`/data/media/0/Android/data/com.xingin.xhs/files/prefetchresource` 4MB
- `com.tencent.mobileqq`：`/data/media/0/Android/data/com.tencent.mobileqq` 898MB、`/data/media/0/Android/data/com.tencent.mobileqq/Tencent` 661MB、`/data/media/0/Android/data/com.tencent.mobileqq/Tencent/mini` 274MB、`/data/media/0/Android/data/com.tencent.mobileqq/files` 213MB、`/data/media/0/Android/data/com.tencent.mobileqq/Tencent/wxminiapp` 200MB、`/data/media/0/Android/data/com.tencent.mobileqq/files/tencent` 112MB、`/data/media/0/Android/data/com.tencent.mobileqq/Tencent/MobileQQ` 96MB、`/data/media/0/Android/data/com.tencent.mobileqq/Tencent/QQfile_recv` 91MB、`/data/media/0/Android/data/com.tencent.mobileqq/files/ae` 60MB、`/data/media/0/Android/data/com.tencent.mobileqq/files/check_unused_code` 23MB、`/data/media/0/Android/data/com.tencent.mobileqq/files/qqvip` 5MB、`/data/media/0/Android/data/com.tencent.mobileqq/files/vas_ad` 5MB
- `org.telegram.plus`：`/data/media/0/Android/data/org.telegram.plus/files/Telegram` 718MB、`/data/media/0/Android/data/org.telegram.plus/files` 718MB、`/data/media/0/Android/data/org.telegram.plus` 718MB
- `com.sohu.inputmethod.sogou.honor`：`/data/media/0/Android/data/com.sohu.inputmethod.sogou.honor/files` 433MB、`/data/media/0/Android/data/com.sohu.inputmethod.sogou.honor` 433MB、`/data/media/0/Android/data/com.sohu.inputmethod.sogou.honor/files/sogou` 335MB、`/data/media/0/Android/data/com.sohu.inputmethod.sogou.honor/files/GInputGraph` 99MB
- `com.tencent.wework`：`/data/media/0/Android/data/com.tencent.wework/files` 400MB、`/data/media/0/Android/data/com.tencent.wework` 400MB、`/data/media/0/Android/data/com.tencent.wework/files/filecache` 111MB、`/data/media/0/Android/data/com.tencent.wework/files/src_clog` 73MB、`/data/media/0/Android/data/com.tencent.wework/files/TmLogs` 66MB、`/data/media/0/Android/data/com.tencent.wework/files/imagecache` 56MB、`/data/media/0/Android/data/com.tencent.wework/files/wwse` 21MB、`/data/media/0/Android/data/com.tencent.wework/files/DCIM` 9MB、`/data/media/0/Android/data/com.tencent.wework/files/luggage` 5MB、`/data/media/0/Android/data/com.tencent.wework/files/emoji` 4MB、`/data/media/0/Android/data/com.tencent.wework/files/tempimagecache` 4MB、`/data/media/0/Android/data/com.tencent.wework/files/meeting` 4MB、`/data/media/0/Android/data/com.tencent.wework/files/VoipNNModel` 3MB、`/data/media/0/Android/data/com.tencent.wework/files/wxSearchExpressionImage` 3MB
- `com.quark.browser`：`/data/media/0/Android/data/com.quark.browser/files` 380MB、`/data/media/0/Android/data/com.quark.browser` 380MB、`/data/media/0/Android/data/com.quark.browser/files/.apolloCache` 323MB、`/data/media/0/Android/data/com.quark.browser/files/ulog` 55MB
- `com.tencent.mm`：`/data/media/0/Android/data/com.tencent.mm` 340MB、`/data/media/0/Android/data/com.tencent.mm/MicroMsg` 323MB、`/data/media/0/Android/data/com.tencent.mm/MicroMsg/6b14b81ede038d2a906baf4d57393ed0` 137MB、`/data/media/0/Android/data/com.tencent.mm/MicroMsg/wxanewfiles` 127MB、`/data/media/0/Android/data/com.tencent.mm/MicroMsg/xlog` 40MB、`/data/media/0/Android/data/com.tencent.mm/MicroMsg/wxafiles` 12MB、`/data/media/0/Android/data/com.tencent.mm/MicroMsg/mapsdk` 6MB
- `com.hihonor.cloudmusic`：`/data/media/0/Android/data/com.hihonor.cloudmusic` 292MB、`/data/media/0/Android/data/com.hihonor.cloudmusic/files` 284MB、`/data/media/0/Android/data/com.hihonor.cloudmusic/files/nblog` 7MB、`/data/media/0/Android/data/com.hihonor.cloudmusic/files/nmvideocreator` 3MB
- `com.hihonor.mediamaterial`：`/data/media/0/Android/data/com.hihonor.mediamaterial/files/materials` 203MB、`/data/media/0/Android/data/com.hihonor.mediamaterial/files` 203MB、`/data/media/0/Android/data/com.hihonor.mediamaterial` 203MB
- `com.autonavi.minimap`：`/data/media/0/Android/data/com.autonavi.minimap` 183MB、`/data/media/0/Android/data/com.autonavi.minimap/files` 183MB、`/data/media/0/Android/data/com.autonavi.minimap/files/autonavi` 121MB、`/data/media/0/Android/data/com.autonavi.minimap/files/render` 50MB、`/data/media/0/Android/data/com.autonavi.minimap/files/databases` 6MB、`/data/media/0/Android/data/com.autonavi.minimap/files/sharetrip.taxi` 5MB
- `com.microsoft.emmx`：`/data/media/0/Android/data/com.microsoft.emmx/files/Download` 152MB、`/data/media/0/Android/data/com.microsoft.emmx/files` 152MB、`/data/media/0/Android/data/com.microsoft.emmx` 152MB
- `com.phoenix.read`：`/data/media/0/Android/data/com.phoenix.read/files` 147MB、`/data/media/0/Android/data/com.phoenix.read` 147MB
- `com.eg.android.AlipayGphone`：`/data/media/0/Android/data/com.eg.android.AlipayGphone` 123MB、`/data/media/0/Android/data/com.eg.android.AlipayGphone/files` 123MB、`/data/media/0/Android/data/com.eg.android.AlipayGphone/files/emojiFiles` 87MB、`/data/media/0/Android/data/com.eg.android.AlipayGphone/files/Sandbox` 24MB、`/data/media/0/Android/data/com.eg.android.AlipayGphone/files/EmeraldEyesAssets` 4MB、`/data/media/0/Android/data/com.eg.android.AlipayGphone/files/FusionScan` 3MB
- `com.jingdong.app.mall`：`/data/media/0/Android/data/com.jingdong.app.mall/files` 102MB、`/data/media/0/Android/data/com.jingdong.app.mall` 102MB、`/data/media/0/Android/data/com.jingdong.app.mall/files/glasses3DDir` 23MB
- `com.cainiao.wireless`：`/data/media/0/Android/data/com.cainiao.wireless/files` 90MB、`/data/media/0/Android/data/com.cainiao.wireless` 90MB、`/data/media/0/Android/data/com.cainiao.wireless/files/amapcn` 62MB、`/data/media/0/Android/data/com.cainiao.wireless/files/amap` 23MB、`/data/media/0/Android/data/com.cainiao.wireless/files/tdata_v9` 5MB
- `com.cs_credit_bank`：`/data/media/0/Android/data/com.cs_credit_bank/files/nebulaDownload` 88MB、`/data/media/0/Android/data/com.cs_credit_bank/files` 88MB、`/data/media/0/Android/data/com.cs_credit_bank` 88MB
- `tv.danmaku.bili`：`/data/media/0/Android/data/tv.danmaku.bili` 51MB、`/data/media/0/Android/data/tv.danmaku.bili/files` 42MB
- `com.mi.health`：`/data/media/0/Android/data/com.mi.health/files` 46MB、`/data/media/0/Android/data/com.mi.health` 46MB、`/data/media/0/Android/data/com.mi.health/files/WatchFace` 18MB
- `com.tmri.app.main`：`/data/media/0/Android/data/com.tmri.app.main/files` 44MB、`/data/media/0/Android/data/com.tmri.app.main` 44MB、`/data/media/0/Android/data/com.tmri.app.main/files/tmridata` 44MB
- `com.hihonor.appmarket`：`/data/media/0/Android/data/com.hihonor.appmarket/files` 40MB、`/data/media/0/Android/data/com.hihonor.appmarket` 40MB、`/data/media/0/Android/data/com.hihonor.appmarket/files/AMLog` 37MB
- `com.taobao.taobao`：`/data/media/0/Android/data/com.taobao.taobao/files` 38MB、`/data/media/0/Android/data/com.taobao.taobao` 38MB、`/data/media/0/Android/data/com.taobao.taobao/files/tdata_v9` 21MB、`/data/media/0/Android/data/com.taobao.taobao/files/amap` 11MB、`/data/media/0/Android/data/com.taobao.taobao/files/babel_amapcn` 6MB
- `com.antfortune.wealth`：`/data/media/0/Android/data/com.antfortune.wealth` 37MB、`/data/media/0/Android/data/com.antfortune.wealth/files` 36MB、`/data/media/0/Android/data/com.antfortune.wealth/files/Sandbox` 31MB、`/data/media/0/Android/data/com.antfortune.wealth/files/AfwUbv` 5MB
- `com.coolapk.market`：`/data/media/0/Android/data/com.coolapk.market` 30MB、`/data/media/0/Android/data/com.coolapk.market/files` 27MB、`/data/media/0/Android/data/com.coolapk.market/files/sdm_adx_rp_files` 26MB
- `com.mfcloudcalculate.networkdisk`：`/data/media/0/Android/data/com.mfcloudcalculate.networkdisk/files` 25MB、`/data/media/0/Android/data/com.mfcloudcalculate.networkdisk` 25MB、`/data/media/0/Android/data/com.mfcloudcalculate.networkdisk/files/lmb_adx_rp_files` 14MB、`/data/media/0/Android/data/com.mfcloudcalculate.networkdisk/files/sdm_adx_rp_files` 10MB
- `com.dlxx.mam.Internal`：`/data/media/0/Android/data/com.dlxx.mam.Internal/files` 18MB、`/data/media/0/Android/data/com.dlxx.mam.Internal` 18MB、`/data/media/0/Android/data/com.dlxx.mam.Internal/files/tencent` 11MB、`/data/media/0/Android/data/com.dlxx.mam.Internal/files/luggage` 7MB
- `com.yitong.mbank.psbc`：`/data/media/0/Android/data/com.yitong.mbank.psbc/files` 16MB、`/data/media/0/Android/data/com.yitong.mbank.psbc` 16MB、`/data/media/0/Android/data/com.yitong.mbank.psbc/files/nebulaDownload` 16MB
- `com.netease.mail`：`/data/media/0/Android/data/com.netease.mail/files` 14MB、`/data/media/0/Android/data/com.netease.mail` 14MB、`/data/media/0/Android/data/com.netease.mail/files/account` 4MB
- `com.ss.android.ugc.aweme`：`/data/media/0/Android/data/com.ss.android.ugc.aweme` 14MB
- `com.hihonor.collectcenter`：`/data/media/0/Android/data/com.hihonor.collectcenter/files` 10MB、`/data/media/0/Android/data/com.hihonor.collectcenter` 10MB、`/data/media/0/Android/data/com.hihonor.collectcenter/files/ 我的文件` 7MB、`/data/media/0/Android/data/com.hihonor.collectcenter/files/Download` 3MB
- `com.smzdm.client.android`：`/data/media/0/Android/data/com.smzdm.client.android/files` 9MB、`/data/media/0/Android/data/com.smzdm.client.android` 9MB、`/data/media/0/Android/data/com.smzdm.client.android/files/edit_web_file` 4MB、`/data/media/0/Android/data/com.smzdm.client.android/files/Pictures` 3MB
- `com.hihonor.gameassistant`：`/data/media/0/Android/data/com.hihonor.gameassistant/files` 9MB、`/data/media/0/Android/data/com.hihonor.gameassistant` 9MB
- `com.hanweb.android.zhejiang.activity`：`/data/media/0/Android/data/com.hanweb.android.zhejiang.activity/files/amap` 7MB、`/data/media/0/Android/data/com.hanweb.android.zhejiang.activity/files` 7MB、`/data/media/0/Android/data/com.hanweb.android.zhejiang.activity` 7MB
- `com.baidu.netdisk`：`/data/media/0/Android/data/com.baidu.netdisk/files` 6MB、`/data/media/0/Android/data/com.baidu.netdisk` 6MB、`/data/media/0/Android/data/com.baidu.netdisk/files/scan` 4MB
- `com.xs.fm`：`/data/media/0/Android/data/com.xs.fm/files/fm_download` 5MB、`/data/media/0/Android/data/com.xs.fm/files` 5MB、`/data/media/0/Android/data/com.xs.fm` 5MB
- `com.baidu.input_hihonor`：`/data/media/0/Android/data/com.baidu.input_hihonor` 5MB、`/data/media/0/Android/data/com.baidu.input_hihonor/hihonor/ime` 3MB、`/data/media/0/Android/data/com.baidu.input_hihonor/hihonor` 3MB
- `com.honor.browser`：`/data/media/0/Android/data/com.honor.browser/files` 4MB、`/data/media/0/Android/data/com.honor.browser` 4MB
- `cn.wps.moffice_eng`：`/data/media/0/Android/data/cn.wps.moffice_eng` 3MB

## 未做/需真机确认

- `com.tencent.mm` / `com.tencent.mobileqq` 的聊天记录库（`MicroMsg/<hash>/…`、`Tencent/QQfile_recv` 非缩略图部分）**不判垃圾**，只清缩略图/小程序缓存/日志。
- Telegram `files/Telegram/**` 含缓存媒体，规则 L2 默认勾选；若用户在 Telegram 内设置了「保留媒体」需自行斟酌。
- 各家银行/政务 App 的 `Sandbox/**`（支付宝 24MB、国泰君安 30MB）是 WebView 沙箱资源，保留。
- 逐包体积为 `files.tsv` 累加值，父目录与子目录同时出现时上表取包根 total，垃圾列可能父子重复计数（仅用于定位）。

## 附：B站（tv.danmaku.bili）实测复核（2026-12-02）

全机只有 `tv.danmaku.bili` 一个 B站包（另有 Xposed 模块 `com.Bilibili_Innocent_Lab.xposedmodule`，无数据），数据**只在** `/data/media/0/Android/data/tv.danmaku.bili`，**没有** `/data/data/tv.danmaku.bili` 目录：

| 路径 | 体积 | 判定 | 规则 |
|---|---:|---|---|
| `files/bili_ad_jsons.log` | 41.6 MB（43,584,225 B，2026-11-08） | 广告下发流水，只增不滚，可删 | `pkg.bilibili.ad_log` L2 |
| `cache/ImagePipeLine/v2.ols100.1/**` | 11.7 MB / 500 文件 | 图片管道缓存，可再生 | `pkg.bilibili.webview` L1（亦被 `g.cache` 覆盖） |
| `files/player/*.json` `files/story/*.json` `files/inline/*.json` | 316 KB / 12 文件 | 进度条/章节 seek bar 缓存，随版本失效 | `pkg.bilibili.player_json` L1 |
| `files/heartbeat_report/**` | 小 | 播放上报待发队列 | `pkg.bilibili.telemetry` L1 |
| `files/game/**` `files/update/**` | 0 / 小 | 小游戏资源、热修包残留 | `pkg.bilibili.game_cache` / `pkg.bilibili.update` L2 |
| `download/` `files/download/` | **空** | 离线视频缓存（正常应在几百 MB~GB 级） | `pkg.bilibili.offline` L3 |
| `files/block-list/**` | 小 | 用户屏蔽词库，**保留** | `keep` |

合计 54.9MB，其中垃圾 53.6MB（97.6%）。总量小的原因就是 `download/` 为空：本机没下过离线视频。B站 走完整使用后垃圾大头会出现在 `download/`（离线视频）、`cache/`（图片与 WebView）、`files/update/`（增量包），三条规则都已就位。

## 附：电商/支付类实测复核（2026-12-02）

| 包 | 总数据 | 已覆盖可清 | 主要构成 | 新增规则 |
|---|---:|---:|---|---|
| `com.eg.android.AlipayGphone` 支付宝 | 122.8 MB | **119.5 MB** | `files/emojiFiles/**` 86.6MB（表情包缓存，1,135 文件）· `files/Sandbox/B_*` 24.2MB（小程序沙箱）· `FusionScan`/`xnn`/字体 8.7MB | `pkg.alipay.emoji_cache` L1、`pkg.alipay.sandbox` L2、`pkg.alipay.models` L2 |
| `com.jingdong.app.mall` 京东 | 101.9 MB | **101.6 MB** | `files/jingdong_16.2.25.apk` 78.6MB（应用内升级包）· `files/glasses3DDir/**` 22.8MB（AR 试戴 3D 模型）· `files/log/*.log` | `pkg.jd.upgrade_apk` L2、`pkg.jd.glasses_3d` L2 |
| `com.cainiao.wireless` 菜鸟 | 90.2 MB | **90.2 MB** | `files/amapcn/data_v6` 61.6MB + `files/amap/data_v6` 21.9MB（内嵌高德离线地图）· `tdata_v9` 5.2MB（TBS 内核日志） | `g.sdk_amap_data` L2、`g.tbs_logs` L2 |
| `com.taobao.taobao` 淘宝 | 37.8 MB | **37.7 MB** | `tdata_v9/**` 21.4MB（TBS 日志）· `amap`/`babel_amapcn` 16.3MB（高德资源） | `g.tbs_logs`、`g.sdk_amap_data`（原 `pkg.taobao.amap` L3 已删，同类数据统一 L2） |

结论：这两类应用的数据几乎全是一次性再生资源（升级包、表情缓存、3D 模型、离线地图、内核日志），支付宝/京东两家 224.7MB 里可清 221.1MB。`Sandbox` 归 L2（删后进小程序重下载，不动主功能）。
