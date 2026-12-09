# 动态壁纸引擎 `com.hihonor.livewallpaper.paradise` — 适配记录（W17/W19）

> 本文件只记**引擎侧受体坐标与版本适配**；整条壁纸管线（写链、W1–W8、W16/W18、放弃路线）
> 在 [`wallpaper-editor.md`](wallpaper-editor.md)。W17 桌面循环/W19 隐藏暂停的 hook 实现在
> `xposed/target/wallpaper/WallpaperLoopHook.kt`。

## 2026-12-09 · 11.0.0.330 适配（MT MCP dex 直查）

宿主 OTA 至 **11.0.0.330**（登记集合止于 300），未登记。`tools/mt-adapt-com.hihonor.livewallpaper.paradise.txt`
报 ALIVE 0/6 属**归属错配**：6 行里 3 行是 editor 的类（`adapt_mt.files_for_pkg` 的「同目录兄弟文件」
归属规则把 wallpaper/ 三个 hook 文件同时算给两个包），真实漂移只有 W17/W19 的静态代理受体 `z3.o`×3。

| 项 | 11.0.0.300 | **11.0.0.330** | 证据（MT MCP outline） |
|---|---|---|---|
| VisionControllerImpl 实现类 | `z3.o` | **`k6.o`** | `k6.o` implements `com.hihonor.wallpaperpluginsdk.capability.VisionController`，`start()V` / `pause()V` / `seekTo(I)V` / `isPlaying()Z` / `isPlayerReleased()Z` / `getCurrentPosition()J` / `getVideoDuration()J` 全在；旧 `z3.o` = Class not found |

W17/W19 真正依赖的 DexKit 串锚（运行时全挂，不写死混淆名）在 330 **原样存活**：

| 锚串 | 330 命中类 |
|---|---|
| `onPlayerCompleted goingToSleep = %b, which = %d ` | `n7.e0$a` / `n7.o$a` / `n7.y$a` |
| `onVisibilityChanged: v = %b, firstApply = %b` | `n7.e0` / `n7.k0` / `n7.y` |

包前缀 300 的 `b5/e4/f4` 漂到 330 的 `n7`，但 hook 只按串锚 + 「字段类型名含 `VisionController`」
反射找受体 ⇒ **代码零改动**。

## 落表动作

- `FeatureCatalog.extraVersions` 加 `11.0.0.330`（零代码改动）。
- `tools/adapt_new_version.py` 的 `WALLPAPER_STATIC` 三行 `z3.o` → `k6.o`（静态代理表，归 tools 写面），
  否则下轮 adapt 仍报假 CLASS_MISSING。
- 判据：`installed` 汇总 + W17/W19 judge 行（真机由用户/builder 采）。
