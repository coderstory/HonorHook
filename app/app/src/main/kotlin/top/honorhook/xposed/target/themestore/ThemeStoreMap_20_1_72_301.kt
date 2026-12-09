package top.honorhook.xposed.target.themestore

import top.honorhook.xposed.data.HookPoint

/**
 * 宿主 20.1.72.301 精确套（2026-12-09，MT MCP dex 直查 + source/串锚定证，见
 * `docs/reverse/theme-store.md` §「2026-12-09 · 20.1.72.301 适配」；设备 2026-12-09 OTA 实装）。
 *
 * 与基线 `THEME_POINTS_20_1_63_305` 的差异仍是**四个混淆类改名**（R8 重排；非混淆类/方法/签名全部原样）：
 * - `u15` → `ii5`（源名 SharepreferenceUtils；`getBoolean(String)Z` / `getBoolean(String,Z)Z` 双重重载，
 *   outline source=SharepreferenceUtils.java）
 * - `bz2` → `a83`（源名 LiveWallpaperHelper；`createApplyWallPaper(WallPaperInfo)V` /
 *   `getDecryWallpaperPath(String)String`，串锚 `applyWallpaper path = ` 全 dex 唯一宿主）
 * - `f71` → `ta1`（源名 DownloadItemIfVip；`downloadItem()V` /
 *   `productSendFinish(I,String,String,kotlin.Pair)V`，串锚 `Start to download vip product` 全 dex 唯一宿主）
 * - `e26` → `k26`（源名 ThemeCheckTool；`getDecryptTheme(String,String,String,Z)ThemeInfo` /
 *   `getDecryptFile(String,File)File` / `getDecryptWallpaperFile(String,File)File`，
 *   方法名 getDecryptWallpaperFile 全 dex 唯一持有者）
 *
 * ⚠️ 本版**旧混淆名被无关类复用**（不能按方法名判存活，必须按 source/串锚核对）：
 * `zh5`=ShapePathParser、`k73`=ListViewAutoScrollHelper、`ma1`=DownloadItemIfAudit
 * （**同名 downloadItem()V / productSendFinish(...) 仍在**，只按方法名核对必得假 ALIVE）、`y16`=TextureAttribute。
 *
 * 与 71.301 套的关系：四个源名类再次全部改名（zh5/k73/ma1/y16 → ii5/a83/ta1/k26）⇒ 本表**取代** 71.301 套
 * （后者保留给仍停在 .301 的设备）。手维护纪律同基线表（勿脚本生成）。
 */
internal val THEME_POINTS_20_1_72_301: List<HookPoint> = THEME_POINTS_20_1_63_305.map { point ->
    when (point.className) {
        CLS_SHAREPREF_UTILS_63 -> point.copy(className = CLS_SHAREPREF_UTILS_72_301)
        CLS_WALLPAPER_DECRYPT_63 -> point.copy(className = CLS_WALLPAPER_DECRYPT_72_301)
        CLS_DOWNLOAD_ITEM_VIP_63 -> point.copy(className = CLS_DOWNLOAD_ITEM_VIP_72_301)
        CLS_THEME_CHECK_TOOL_63 -> point.copy(className = CLS_THEME_CHECK_TOOL_72_301)
        else -> point
    }
}

/** 20.1.72.301 混淆名（2026-12-09 MT MCP dex outline + source 实证；旧名已被无关类复用）。 */
internal const val CLS_SHAREPREF_UTILS_72_301 = "ii5"
internal const val CLS_WALLPAPER_DECRYPT_72_301 = "a83"
internal const val CLS_DOWNLOAD_ITEM_VIP_72_301 = "ta1"
internal const val CLS_THEME_CHECK_TOOL_72_301 = "k26"

/**
 * W2 付费壁纸解密要直调的宿主工具类混淆名（`getDecryptWallpaperFile(String,File)` 的宿主）。
 * 72.301 实证三方法仍在 ThemeCheckTool 本体（k26，全 dex 唯一持有者），无需走 Runtime 的 gl5 回落。
 */
internal const val THEME_DECRYPT_TOOL_72_301 = CLS_THEME_CHECK_TOOL_72_301
