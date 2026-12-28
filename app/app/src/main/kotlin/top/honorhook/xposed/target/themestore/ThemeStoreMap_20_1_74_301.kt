package top.honorhook.xposed.target.themestore

import top.honorhook.xposed.data.HookPoint

/**
 * 宿主 20.1.74.301 精确套（2026-12-28，MT MCP dex_names/串锚/outline 三重实证，#36）。
 *
 * 与基线 `THEME_POINTS_20_1_63_305` 的差异仍是**四个混淆类改名**（R8 重排；方法/签名全部原样）：
 * - `u15`→`ii5`→`mj5`（源名 SharepreferenceUtils；`getBoolean(String)Z` / `getBoolean(String,Z)Z` 双重载，
 *   dex_strings "SharepreferenceUtils" 全 dex 唯一命中）
 * - `bz2`→`a83`→`f93`（源名 LiveWallpaperHelper；`createApplyWallPaper(WallPaperInfo)V` /
 *   `getDecryWallpaperPath(String)String`）
 * - `f71`→`ta1`→`db1`（源名 DownloadItemIfVip；`downloadItem()V` /
 *   `productSendFinish(I,String,String,kotlin.Pair)V`，串锚 `Start to download vip product` 全 dex 唯一宿主
 *   ——同签名另有 bb1/cb1/ya1/d$g/d$h 五个持有者，只有串锚能定）
 * - `e26`→`k26`→`j36`（源名 ThemeCheckTool；`getDecryptTheme(4)` / `getDecryptFile(String,File)` /
 *   `getDecryptWallpaperFile(String,File)` 三方法全在且全 dex 唯一持有者）
 *
 * ⚠️ 本版核对的一个假阴性教训（判据口径）：`OnlinePreviewBaseActivity#shouldBlockDetailAd(0)` 被
 * adapt_mt 的 outline 报 METHOD_MISSING，但 dex_names 直查两处都在（OnlinePreviewBaseActivity 与
 * OnlineThemePreviewActivity 各一个同名方法）——outline 漏列大方法 + smali 4 万字符截断双重坑；
 * 该点实际 ALIVE，无需任何处理。
 *
 * 与 72.301 套的关系：四个源名类再次全部改名（ii5/a83/ta1/k26 → mj5/f93/db1/j36）⇒ 本表**取代** 72.301 套
 * （后者保留给仍停在 .301 的设备）。手维护纪律同基线表（勿脚本生成）。
 */
internal val THEME_POINTS_20_1_74_301: List<HookPoint> = THEME_POINTS_20_1_63_305.map { point ->
    when (point.className) {
        CLS_SHAREPREF_UTILS_63 -> point.copy(className = CLS_SHAREPREF_UTILS_74_301)
        CLS_WALLPAPER_DECRYPT_63 -> point.copy(className = CLS_WALLPAPER_DECRYPT_74_301)
        CLS_DOWNLOAD_ITEM_VIP_63 -> point.copy(className = CLS_DOWNLOAD_ITEM_VIP_74_301)
        CLS_THEME_CHECK_TOOL_63 -> point.copy(className = CLS_THEME_CHECK_TOOL_74_301)
        else -> point
    }
}

/** 20.1.74.301 混淆名（2026-12-28 MT MCP dex outline + 串锚实证；旧名已被无关类复用）。 */
internal const val CLS_SHAREPREF_UTILS_74_301 = "mj5"
internal const val CLS_WALLPAPER_DECRYPT_74_301 = "f93"
internal const val CLS_DOWNLOAD_ITEM_VIP_74_301 = "db1"
internal const val CLS_THEME_CHECK_TOOL_74_301 = "j36"

/**
 * W2 付费壁纸解密要直调的宿主工具类混淆名（`getDecryptWallpaperFile(String,File)` 的宿主）。
 * 74.301 实证三方法仍在 ThemeCheckTool 本体（j36，全 dex 唯一持有者），无需走 Runtime 的 gl5 回落。
 */
internal const val THEME_DECRYPT_TOOL_74_301 = CLS_THEME_CHECK_TOOL_74_301
