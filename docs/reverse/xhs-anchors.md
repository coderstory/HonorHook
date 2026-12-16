# 小红书挂载点锚点登记表（唯一事实源）

> **用途**：宿主版本适配时**不从零逆向**——拿本表锚行去新版本反编译产物 grep，命中即定位，
> 混淆名必漂、锚行不改（锚行规范见 memory `hook-anchor-line-convention`）。
> **维护纪律**：新选点/换点必须同步本表 + `xhs.md` §八对照表；adapt 脚本校验以本表为准。
> 表内 `锚行` = 方法体内识别性最高的原文（jadx java 形态，jadx 版本差异可能改排版，grep 用引号内子串）。

## 数据表（2026-10-19 基线 9.50.0）

| 挂载点 | 类#方法 | 锚行（grep 子串） | 产物位置 | 验证版本 |
|---|---|---|---|---|
| X1b 解锁 | `kd.c` getter（`@kd.c("enable")` 注解族） | `"enable"` 注解 + FunctionSwitch 语义（注解锚非串锚） | classes2 | 9.49/9.50 零漂移 |
| X2b 水印 | `nd8.j#b(Context,boolean)` | `"andr_image_save_white_bg_optimized"`（DexHint 同串）；b() 特征 = inflate layout→view→Bitmap，alpha 0.56 | classes6 | 9.50（旧 qc8.j） |
| X3 原图 | `nd8.i#i`（11 参，args[3]=图 url） | `"saveImageBitmapNull"` / `"getBitmapFromFEPlatform failed"` / `"fetch image failed"` / tag `"SaveImagesHelper"` 四串锚；`Uri.parse(str3)`（nd8/i.java:245） | classes6 | 9.50（旧 qc8.i） |
| X4 直链 | `okhttp3.OkHttpClient$Builder#build`（未混淆） | 不需要锚（公开 API）；判据 = `X4: installed 1/1` + 拦截日志 | — | 全版本 |
| X5 图片保存（**仅笔记级 feedback 面板路径**，findings-2026-10-19-x5img：图片长按不走此点） | `ji9.b#invoke(Object)` | `"onDownloadClick, noteId="`（ji9/b.java:55）；`"download blocked, disableSaveMedia=true"`（:63） | classes7 | 9.50（旧 mh9.b） |
| X5 视频保存 | `a59.q#invoke(Object)` | 方法体无串常量 ⇒ `saveVideo(noteFeed.u0())` 调用形（a59/q.java:53）+ 字段 `(int, com.xingin.entities.notedetail.NoteFeed)`；`u0()`=noteId（`"onDownloadClick, noteId=" + cVar.Ta().u0()` 旁证，ji9/b.java:55） | classes9 | 9.50（旧 d49.q 误绑教训） |
| X5 面板收口 | `ji9.c#i`（面板 dismiss） | ji9/c.java:28,200（面板构造） | classes7 | 9.50 |
| 图片长按入口（未挂，X5 触发候选④） | `AsyncImageGalleryController#e3`（未混淆） | `"onImageLongClick, currentIndex="`（AsyncImageGalleryController.java:2321） | classes20 | 9.50 |
| 图片批量编排总闸（未挂，候选③） | `ek9.j#a`（NoteImageSaveHelper 接口实现，未混淆） | `"imageListSave start, count="`（ek9/a0.java:57） | classes9 | 9.50 |
| 图片落盘成功回调（未挂，候选②） | `nd8.e`（写相册收口） | `"save file to Album success: "`（nd8/e.java:39） | classes6 | 9.50 |
| 图片保存权限门（未挂，候选⑤） | `nd8.i#g`（:232，jadx 失败体） | `ib2.q.a.a()` 条件 + `ib2.m.f(...)`（权限申请 helper，hx8/m.java:360 同签名实证） | classes6 | 9.50 |
| 笔记级面板门（X1c 同族） | `ji9.e` / `ji9.g` | `"DownloadLinkerProvider", "enable: type="`（ji9/g.java:70） | classes7 | 9.50 |
| 视频落盘收口（未挂，V-5 清理锚） | `idc.w`（:730-760 区域） | 宿主视频 MediaStore insert 收口，三处调用 `r01/p.java:27` 等 | classes2 | 9.49.1 定位 |
| 视频落盘拷贝断根 | `xec.w#h0` + `xec.w#e0`（未混淆 public final 公共工具，直连挂无 DexHint） | 无需串锚（未混淆跨版本稳，w.java:730/619 签名实证）；调方留档：`w.h0(file, DCIM, "Camera/"+name, false, "video/mp4")`（b75/n.java:35）、`w.e0(file, DCIM, "Camera/"+name, "video/mp4")`（fs2/b.java:51；e0 内部委托 h0 w.java:621） | xec.w 本体 dex 未记；调方 classes2（b75/n）/ classes20（fs2/b） | 9.50 |
| 短链生成（分享链接单链） | `u2c.y`（ShareService 实现内） | `"getShortUrlObservableIfNeed success"`（u2c/y.java:70）；服务定位反射 `i3c.d` → `ShareService.getShortUrl` | 未记（运行时反射定位，类名经 `i3c.d` 服务表取） | 9.50 |
| 保存下载总入口（v3 主断点） | `b75.h#e`（static void 13 参 Kotlin 顶层函数，h.java:227；CommercialHorizonBridge_VideoDownloader） | DexHint 串锚 `"addDownloadTask 强制下载"`（h.java:288）；链路 `e→k→j→m(CommonVideoDownload)→XYDownloader→l.onFinished→n(save_to_album)`（静态审计 2026-10-19 全程核实）。**Java 调用点为 0**（跨平台桥 JS 侧分发）——重定位只能靠 DexKit 串锚。拦截判据：url 精确匹配 savePending 登记 + xhscdn.com 域 | classes2（b75/h.java:227） | 9.50 |

## 版本坐标快照（覆盖套，见 `XhsPoints.kt`）

| 点 | 9.50.0（基线） | 9.51.0 | 9.52.1 | 9.53.3 | **9.54.0**（2026-11-11 实装） |
|---|---|---|---|---|---|
| saveClick | ji9.b | yi9.b | xq9.b | gr9.b | **ss9.b** |
| x2b | nd8.j | ce8.j | bm8.j | jm8.j | **on8.j** |
| noteSaveEntry | ab9.r1 | pb9.o1 | nj9.o1 | vj9.q1 | **gl9.q1** |
| aigcEditLaunch | — | rg4.b | cq4.b | gq4.b | **xq4.b** |
| downloaderEntry | b75.h | g75.h | pg5.h | tg5.h | **mh5.h** |
| albumCopy.videoStore | xec.w 系 | dz8.t | d79.s | l79.s | **u89.s** |
| videoClick / h0 / e0 | — / xec.w / xec.w | null | null | null | **null**（仍无家） |

9.53.3 实测手法：全程走 MT MCP（`tools/mtmcp.py strings <pkg> <锚>` → 唯一宿主类），
再用 outline 核对方法名 + 参数数；`noteSaveEntry` 的锚串落在内部类 `vj9.q1$a`，真身取外层 `vj9.q1#b`（9 参）。
⚠ 2026-11-10：`NoteFeed.u0()` 本版改返 GroupShare，noteId getter = `J0()`（NoteFeed.java:1143，classes5.dex）
——模块 noteId 直取一律走 `XhsSavePivot.noteIdOf`（24hex 门扫描），勿按名找（findings-2026-11-10-noteid-u0-drift）。
同名类被 R8 重用是常态（9.51 的 b75.h 就是同名 SuspendLambda）⇒ 一律以串锚唯一宿主为准，不得按类名存在性判存活。

9.54.0 补充（findings-2026-11-11-xhs-9540）：
- x2b 同类出现**同锚异方法**：on8.j 既有 b(Context,Z)Bitmap（真身）又有 a(Bitmap×4,Z,Z)（白底合成，
  AI 水标是参数 r20，挂 a 返 null 会整图变 null）⇒ 挂点前必须 outline 全类核对方法表。
- **JSON 注解类会 R8 挪包**：`kd.c` → `md.c`（X2c 运行时定位唯一死因；ImageBean 本体无恙）⇒
  XhsWatermark 改候选制 `["md.c","kd.c"]`。锚点表「已知结构」节的 `@kd.c(...)` 锚行同理在新版读作 `@md.c(...)`。

## 已知非挂载但关键的宿主结构（业务图谱见 xhs.md §九）

| 结构 | 锚 | 用途 |
|---|---|---|
| note 详情 gson 模型 | `gsa/i.java`：`@kd.c("video_info_v2")`（:164）、`@kd.c("images_list")`（:88）、`@kd.c("function_switch")` | 载荷字段名漂移探测 |
| note 详情模型（另一套） | `jn9/e.java`：`function_switch`（:95）、`media_save_config`（:107） | 同上 |
| arch kotlinx 媒体模型 | `com/xingin/arch/model/note/media/video/MediaParser.java`：`getFirstStreamUrl`（`stream.h264[0].master_url`） | 新一代容器（AIGC 笔记疑走此路） |
| 视频保存 API | `NoteDetailService.java:209` `@f("/api/sns/v10/note/video/save")` | 端点漂移探测 |
| 视频流端点 | `VideoFeedNetService.java:25` `@f("/api/sns/v4/note/videofeed")`（宿主 rec.xiaohongshu.com） | 同上 |

## 适配流程（浓缩版，全流程见 skill `xhs-recon`）

**自动化（2026-11-11 起）**：`bash tools/dev.sh xhs-adapt` —— 按本表锚串逐点搜索 + outline 核签名，
输出 XhsPoints 覆盖行草稿（锚点机器可读投影在 `tools/xhs_adapt.py` ANCHORS，**新增挂载点两处同步**）。
exit 1 = 有冲突需人工；落表前必审 diff——锚命中 ≠ 点正确（9.54 x2b 同锚异方法反例）。

1. 读本表 → 2. 按 xhs.md §八头部定向反编译命令出产物 → 3. 逐锚 grep →
   4. 命中=核对签名零漂；miss=按锚行语义找新包名 → 5. 更新本表两处（表+验证版本列）
   6. `adapt_new_version.py` 只做辅助（xhs 点会被误归 thememanager 包，报告仅供人读，见 2026-10-19 实证）

## 9.58.1 坐标（2026-12-14，MT MCP 实证；findings-2026-12-14-xhs-9581）

| 点 | 9.58.1 | 备注 |
|---|---|---|
| saveClick | `pt9.b` | `invoke(Object)→Object` 不变 |
| x2b | `bo8.j` | `b(Context,Z)Bitmap`；同类 `a(Bitmap×4,ZZ)` 是白底合成勿挂 |
| noteSaveEntry | `dm9.s1` | 锚落 `$a`，真身外层 `#b` 9 参不变 |
| downloaderEntry | `cj5.h` | static `e` 13 参不变 |
| albumCopy.videoStore | `n99.s` | static `a(self,String,String,Uri,Z)V` 不变 |
| 短链定位器（非表内） | `chc.d` | ogc/z smali `sget Lcompanion` → e(Class)→ShareService |
| 注解类 kd.c（非表内） | `od.c` | ImageBean smali `.annotation runtime Lod/c; disable_ai` |
| aigcEditLaunch | **null** | `tag_video_edit_download_loading` 全 dex 未见（该通路下线/改名） |
| videoClick / albumCopy.h0 / albumCopy.e0 | null | 仍无家，勿回落基线 |

工具链：MT MCP 0.2.0 移除 `mt_apk_search` 后 `tools/mtmcp.py` 已改 `mt_apk_search_structured`/outline 新参数。
