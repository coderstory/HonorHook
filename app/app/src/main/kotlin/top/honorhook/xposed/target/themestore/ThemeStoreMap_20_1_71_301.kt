package top.honorhook.xposed.target.themestore

import top.honorhook.xposed.data.HookPoint

/**
 * 宿主 20.1.71.301 精确套（2026-12-04，DexKit 运行期漂移判据 + MT MCP dex 直查 class outline 双证；
 * 设备 2026-12-04 实装版本）。
 *
 * 与基线 `THEME_POINTS_20_1_63_305` 的差异仍是**四个混淆类改名**（R8 重排；非混淆类/方法/签名全部原样）：
 * - `u15` → `zh5`（源名 SharepreferenceUtils；71.301 盲挂时 DexKit 宽松轨对
 *   `cloud:ShareprefUtils.getBoolean2/1` 报「期望 u15#getBoolean → 实际 zh5#getBoolean(String,boolean)/(String)」）
 * - `bz2` → `k73`（源名 LiveWallpaperHelper；漂移行「WallpaperPreview.decryptPaidWp 期望 bz2 →
 *   实际 static k73#createApplyWallPaper(WallPaperInfo):void」）
 * - `f71` → `ma1`（源名 DownloadItemIfVip；outline 实证 `downloadItem()V`、
 *   `productSendFinish(I,String,String,kotlin.Pair)V` 均在此类。盲挂时 `downloadItem` 被宽松轨解析到 ma1，
 *   但同类的 `productSendFinish` 点没有唯一胜出 ⇒ 失败清单第 3 条；本表按类名钉死后两点直连）
 * - `e26` → `y16`（源名 ThemeCheckTool；MT 全 dex 唯一持有 `getDecryptWallpaperFile(String,File)File`，
 *   outline 另含 `getDecryptTheme(String,String,String,Z)ThemeInfo`、`getDecryptFile(String,File)File`，
 *   失败清单第 1/2 条即缺这条改名）
 *
 * 与 69.311 套的关系：.311 是 yh5/j83/zb1/z16，.301 又一次构建、四个类名全变 ⇒ 本表**取代** 69.311 套
 * （后者保留给仍停在 .311 的设备）。手维护纪律同基线表（勿脚本生成）。
 */
internal val THEME_POINTS_20_1_71_301: List<HookPoint> = THEME_POINTS_20_1_63_305.map { point ->
    when (point.className) {
        CLS_SHAREPREF_UTILS_63 -> point.copy(className = CLS_SHAREPREF_UTILS_71_301)
        CLS_WALLPAPER_DECRYPT_63 -> point.copy(className = CLS_WALLPAPER_DECRYPT_71_301)
        CLS_DOWNLOAD_ITEM_VIP_63 -> point.copy(className = CLS_DOWNLOAD_ITEM_VIP_71_301)
        CLS_THEME_CHECK_TOOL_63 -> point.copy(className = CLS_THEME_CHECK_TOOL_71_301)
        else -> point
    }
}

/** 20.1.71.301 混淆名（2026-12-04 MT MCP dex outline 实证）。 */
internal const val CLS_SHAREPREF_UTILS_71_301 = "zh5"
internal const val CLS_WALLPAPER_DECRYPT_71_301 = "k73"
internal const val CLS_DOWNLOAD_ITEM_VIP_71_301 = "ma1"
internal const val CLS_THEME_CHECK_TOOL_71_301 = "y16"

/**
 * W2 付费壁纸解密要直调的宿主工具类混淆名（`getDecryptWallpaperFile(String,File)` 的宿主）。
 * 71.301 实证三方法仍在 ThemeCheckTool 本体（y16，全 dex 唯一持有者），无需走 Runtime 的 gl5 回落。
 */
internal const val THEME_DECRYPT_TOOL_71_301 = CLS_THEME_CHECK_TOOL_71_301
