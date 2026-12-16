# 挂载点台账与审计决策

> **本文件只记代码里读不到的**：口径、已决的删除决策与理由、**勿删观察项**、真机回归教训。
> **逐点清单不在这里** —— 权威来源 = 数据表 `<Target>Map_<版本>.kt`（theme）与各 `*Hook.kt` 内挂载表（代码），
> 逐点逆向依据 = [`reverse/`](reverse/) 下对应 app 的记录，设计理由 = [`theme-store.md`](theme-store.md)。
> 复核点数（**全命名空间**，勿再漏 `cloud:` / `adsource:` / `btn-hide:` / `ad-request:` / `ad-source:` / `ab-request:`）：
> `grep -rhoE '"[a-zA-Z0-9-]+:[A-Za-z0-9_.$]+"' app/app/src/main/kotlin/top/honorhook/xposed/target/ | sort -u | wc -l`
> 当前结果（2026-11-08 复核）：合计 **168**。逐项目分解（10-27 旧账：分目录去重之和 105 + 顶层散件 56 = 161）已过期不再维护——**逐 hook 应 M 一律看 §五 判据快照**；theme 现为 52 点（`ThemeStoreMap_20_1_67_303`），ime 现为 12 点（`ImeHook` 12 个 `SimpleTask`）。
> ⚠️ 该命令是**全库去重**计数（逐文件去重之和 152；10 个 id 同时出现在源码与旧版表，如 `installer:SafeModeCard.*`，故分列之和 > 142）；且数的是**源码 id 字面量**（代理口径，与运行期任务非一一对应，例：mms 4 id ↔ `installed 2/2`）⇒ 逐 hook 的应 M 以 §五 判据快照为准。

## 一、口径与当前基线

- **作用域包数口径（2026-10-26，T11 统一）**：**24 包**（scope.list 全量）/ 22 个已注册 TargetHook 实现 / 33 个注册实例。`RegistryConsistencyTest` 只断言**成员一致性**（catalog⊆scope、catalog 有注册、SDK 包有注册、scope 有注册），**不钉 24/22/33 这三个数字**——计数由脚本/人工复核（此前 AGENTS.md「22/20」、测试注释「18 行」等漂移数字已清；另 MiHealthHook 已实现未注册，属死代码，不计入）。

### 版本对照（**别搞反**：代码基线是 hook 编写时反编译的那版，设备实际是跑在真机上的那版）

| 目标 | 代码基线（`HOST_VERSION_BASELINE`） | 设备实际（2026-10-11 快照） | 关系 |
|---|---|---|---|
| 主题商店 | `20.1.63.305` | `20.0.11.327` | 设备**更旧** |
| 包管理器 | `14.0.37.301` | `14.0.22.326` | 设备**更旧** |
| 设置 | `14.0.0.210` | `14.0.0.210` | 一致 |
| 系统桌面 | `18.0.0.234` | `18.0.0.234` | 一致 |
| 成考题库 | `5.9.0.0-release` | `5.9.0.0-release` | 一致 |
| SystemUI | `17.0.0.1` | `17.0.0.1` | 一致 |

> 包管理器现行代码除基线 `14.0.37.301` 外另维护两张额外版本表：`14.0.22.326`（8 点）/ `14.0.38.301`（11 点），随 `FeatureCatalog.extraVersions` 注册、由 `installerTables` 按精确版本分发。
> 38.301 表真机 `installed 11/11`（2026-10-20 16:33）；22.326 表**当前无真机判据**（设备未回退到该版本）。

**2026-10-24 复核（现行设备）**：主题商店 OTA 至 `20.1.65.302`——**`installed 49/49` 全绿**
（10:21 真机，两轮冷启一致，30 通路逐项满绿，「宿主版本与 hook 基线一致: 20.1.65.302」=
精确套命中；49 点 MT 核对 + 新精确套 `ThemeStoreMap_20_1_65_302`）；小红书 OTA 至 `9.51.0`
（`X1 3/3 · X2 3/3 · X4 1/1 · X5 5/5` 全绿，X2b 复活；videoClick 正式不挂载——yi9.f 证伪 + 功能被
noteSaveEntry 覆盖；图片保存主链修复 getShortUrl 服务定位器 i3c.d→z3c.d 后真机三连解析成功，
详见 `docs/reverse/xhs.md` 9.51 节）；短信 T4（AIM 推广按钮 GONE）挂载实证（22:42）；
其余与 10-20 快照一致（installer 14.0.38.301 / launcher 18.0.0.259 / sysmgr 17.0.0.455 /
settings 14.0.0.210 / ouc 18.0.3.230 / mms 19.0.9.306 / systemui 17.0.0.1）。

**2026-10-27 复核（现行设备）**：24 scope 包 dumpsys 全量直读（root `su -c`，adb 通道不在位时的等价只读取法）+ 当日冷启动判据（明细见 §五 重采注记）。变化项：**sysmgr 457（SysmgrHook 3/3）**、**京东 16.1.50（JdHook 1/1）**、日历 20.0.9.325（三 hook 全绿）、快游戏 16.0.34.320（用户停用无判据）、**appmarket 16.1.9.302（v1.2.2 新目标 `AppMarketHook` 7/7 首采，此前 §五 漏行已补）**；其余与 10-24 快照一致。

**2026-10-20 复核（现行设备）**：主题商店 `20.1.63.305`（`49/49` 全绿）；**包管理器 `14.0.38.301`**（代码基线 `14.0.37.301`；升级当时 `installed 1/11` → 同日 16:33 真机复测 **`installed 11/11`**，11 点**全部直连命中**——同一会话内无「挂载点漂移命中」行、无「宿主版本读取失败」行 ⇒ 38.301 精确表逐点正确；**挂载层 11/11 已达成，行为层 2026-10-20 由用户真机实测通过**）；**系统桌面 `18.0.0.259`**（`5/5` 挂载全活，仅版本自检 WARN）；**系统管家 `17.0.0.455`**（`3/3` 挂载全活，WARN）；其余与基线一致。

> **历史（2026-10-11；结论已作废，勿再引用这两个数字）**：当时 theme `4/43` / installer `0/11`，原因是代码基线比设备实际新；
> 设备升级后 theme 全绿（2026-10-12 起；表扩至 49 点后仍 `49/49`）。
> **现行（2026-10-20 16:33 真机）**：installer 设备已升至 `14.0.38.301`（代码基线 `14.0.37.301`）→ 升级当时 `installed 1/11`（历史快照）→ 同日复测 **`installed 11/11`**，无失败清单；该版适配代码（11 点表）判据**已达成**。
> 查设备版本：`tools/dev.sh exec adb shell dumpsys package <pkg> | grep versionName`。

- **版本适配决策（2026-10-11）**：theme 维持"不做旧版映射"（设备升级宿主到 `20.1.63.305` 即全绿——当时 43 点，2026-10-20 已扩至 49 点）；
  installer 因**设备无升级途径**恢复旧版适配——`InstallerMap_14_0_22_326.kt`（8 点）已建并接入
  `HostVersion.pick` 精确套，逐点漂移明细见该表头注；云控 3 点旧版无对应物（诚实跳过）。
  **2026-10-20 追加**：设备升至 `14.0.38.301` 后新增 `InstallerMap_14_0_38_301.kt`（11 点）并注册精确套，
  代码/构建/JVM 单测已过；**真机判据已于同日 16:33 达成 `installed 11/11`**（11 点全直连命中）。
  配套机制：宿主版本不再在 `install()` 里读，改由 `MountScheduler.postDelayed` 延后探版本（重试延迟表
  `0 / 200 / 600 ms`），读取走**全公开 API 双取法** `HostVersion.resolveHostVersion(apkPath, packageName)`
  （系统上下文 PM 直读 APK 磁盘 → 宿主 Application PM 查包名），选表 = `HostVersion.pick(installerTables, actual)`。
  旧取法 `ActivityThread.currentPackageManager` 在本 ROM **根本不存在**（详见 §四·6）⇒ 选表曾恒读不到版本。
  HostVersion 选表框架：未来适配其他版本 = 反编译 → 手写 `<Target>Map_<版本>.kt` → 注册精确套。
- **theme 4/43 的成功点构成（反编译 20.0.11.327 对照查实）**：T1
  `IncentiveData.getThemeDetailButtonType` 真命中；A11×3（`BaseResItemBean` 三读点）是
  **DexKit 兜底误打误撞**——基线统一基类在旧版不存在（旧版为 GetThemeRspBean$ThemeBean 等
  每资源独立 bean），直连失败后按"包名+方法名+返回类型"兜底 firstOrNull 命中其中一个 bean。
  命中哪个 bean 顺序不保证 ⇒ **不可依赖**，升级宿主后即恢复直连精确命中。

- **唯一权威 = 真机 `installed N/M` 的 M**（落 LSPosed 框架日志）。**口径已于 2026-10-11 对齐**：此前记录的"文档 40/43/39 与代码 37 不一致"是**复核命令写错**造成的假漂移——旧命令的正则只含 6 个命名空间，漏了 `cloud:` / `adsource:` / `btn-hide:` 等，报出的 theme 37 / installer 8 并非真实点数。用上方的全命名空间命令复查，代码计数与 README 的支持版本表一致（2026-11-08 复核：全库去重 168，theme 52 / installer 11）。
- 2026-10-10 晚真机基线：主题商店 `installed 43/43`、包管理器 `11/11`、设置 `1/1`。SystemUI / 桌面 / exam8 各 1 / 1 / 10。
- **system_server 守卫 hook = 放弃决策（2026-10-10）**：该 fork 只回调 `onSystemServerLoaded`，libxposed api 102 无此回调类型，合成 stub 成本 > 收益。**勿重新评估**。

## 二、已决清理（2026-10-10，含理由 —— 复删/复挂前先读）

| 项 | 决策 | 理由（实证） |
|---|---|---|
| `theme:TryOut.isSupportTrial` | **删** | 方法**零调用者**（死挂载，挂了永不生效） |
| `theme:o52.addDownloadItem`（H2） | **删** | 被 H2b 完全覆盖（详情页 builder 版链不经 4 参版） |
| `theme:ItemInfo.isVipResouce` | **改挂 `getVipOnly`** | 原方法覆盖不全，`getVipOnly` 是更本源的数据源（根源原则） |
| `SlotProbe.kt` / `VipDebugProbe.kt` / `KEY_HOOK_ENABLED` / 私有 `findMethod` | **删** | 调试残留物；`mountOne` 直走 `MethodResolver.resolveMethod` |
| P3 结构性（两套挂载基建重复 / 源码内历史注释 / `featureKey` 管道零输出） | **未执行** | 含回归风险，需单独一轮 + 真机验证 |
| `InstallerHook` 7 → 11 | **增** | +安全模式提示卡/推广卡 2 + 安全检测分发器短路 1 + 指纹直通 1 |

## 三、观察项（**勿删**，仅记录语义）

| 项 | 说明 |
|---|---|
| `theme:ItemInfo.isPayed`（1 消费点）/ `theme:VipState.getExpireTimeTimestamp`（1） | 消费点少但**可用**，保留 |
| 云控表 `help_consumer_support_online` / `redpoint_support_online` / `AICREATION_SHOWORHIDE_CONFIG` | 是**功能入口**（客服/红点/AI 创作），**不是广告**；来自用户给定清单，保留 |
| `ItemInfo.getPayed()` 与 `isPayed()` | 同读一个字段的两个**不同方法**（25 / 1 调用点），互不可替代 ⇒ **非重复** |
| `cloud:ShareprefUtils.getBoolean1` 与 `getBoolean2` | 单参版**不调**双参版（`u15.java:38` 直走 `SharedPreferences`）⇒ **必须都挂** |
| `ad-source:AdRespV4.getAdAppList` | 在请求门 `lt1.b` 生效后属**第二层防御**（正常链路永不触发），保留防缓存/旁路；要极简可删（11 → 10） |

## 四、真机回归教训（2026-10-10，删除与排查的判据）

1. **静态推理不足以作为删除依据，必须真机 A/B**。当日以"`VipState` 字段全 private ⇒ 只走 getter ⇒ getter 已短路 ⇒ 漏斗冗余"删掉双漏斗，真机横幅复活。两处漏洞：① `getVipState()` 可返 **null**（首查未落缓存），getter 短路对 null 实例无意义；② `equals/copy/writeToParcel/toString` 等**类内方法直读字段**，不经 getter。
2. **文案可能来自服务端字段**：「VIP 已过期」真实来源是服务端下发的 `secondTitle`（按真实购买记录生成，`MineVipCardView:1789-1792` 判 `secondTitle`+`linkUrl` 非空才渲染）⇒ 客户端伪造 getter 改不了，须单独挂 `getSecondTitle → ""`。
3. **同一配置可能有旁路读取**：底 tab 裁剪只覆盖 AMS 在线配置链不够——还有 MMKV 缓存链（`refreshBottomTabCacheConfigTask` 直解 `bottom_tab_config`）绕过；且 `createTabs` 的 fallback 分支（列表 null / size∉[3,5]）会**本地硬编码建 VIP tab**，单清缓存反而必然复活 ⇒ 处置 = 在 `createTabs` 前置就地裁剪（PRE_PROCESS）。
4. **jadx 产物 ≠ 设备运行包**：曾据 jadx 给 `VipState.getIsVipUser` 加挂载点，真机挂载失败——拉设备实机 APK 检索 dex 证实设备只有 `isVipUser()`。**规矩：目标方法存在性以设备实机 APK 的 dex 为准**（`adb shell pm path` 拉包 → dex 字符串检索），jadx 仅供阅读。
5. **重装即被停用**：`adb install -r` 覆盖安装后 LSPosed 会停用模块（表现为进程活着但零模块日志）⇒ 必须重新启用（`dev.sh enable-module` / `deploy-release` 已封装）；按需拉起的进程还要 force-stop 一次才以新身份注入。
6. **「成员不存在」与「被 hidden-API 黑名单拒绝」抛同一种异常类型**（ART 侧同为 `NoSuchMethodException`/`IllegalAccessException`）⇒ 反射探针拿到异常**不能**直接判成黑名单拦截。实证：`ActivityThread.currentPackageManager` 在 Android 14 AOSP 源码全文 0 命中，真机 `getMethod` 与 `getDeclaredMethod` 均 `NoSuchMethodException` 且成员清单里也没有 ⇒ 是**成员不存在**；早先误判为 hidden-API 拦截并差点引入绕过库（实为公开 API 即可解决，零新依赖）。**纪律：异常类型只说明「调用失败」，不说明「为什么失败」——下「被拦」的结论必须另找证据**（成员清单 / AOSP 源码 / 另一条不依赖该成员的公开路径能取到值）。

## 五、应验判据

### 判据快照（2026-12-09 OTA 复核：未适配清零 + 真机判据已采 15:51–16:25）

> **2026-12-09 11:40–11:50 MT MCP 实装扫描 + 12:15 复核**（`mt_apk_list_installed_apps` 逐包取 versionName，23 个 target = 22 个带版本集合 + `com.hihonor.iaware` 通杀）：**未适配 0 / 已适配 21 / 未安装 2**。11:50 首扫是 10 未适配；lead 先登记 launcher **18.0.0.363** / ouc **18.0.4.126** / mms **19.0.10.320** / sysmgr **17.0.0.620**（MT MCP `adapt_mt` ALIVE：launcher 5/5、ouc 11/11、sysmgr 3/3；mms base 2/2、另 4 点在插件包），12:15 前后 theme **20.1.72.301** / 壁纸编辑器 **153.0.0.637** / 动态壁纸 **11.0.0.330** / photos **153.0.0.646** / jd **16.2.27** / kitserver **12.0.0.028** 全部登记，未适配清零。
>
> **真机判据已采（2026-12-09 15:51–16:25）**：MT 装 1.4.1 后，用模块自带「重启目标应用」+ Shizuku shell `su -c 'am force-stop <pkg>'` 冷启，直接读 `/data/adb/lspd/log/modules_*.log` **文件**。⚠️ 不要用 LSPosed 2.2.2 自带「日志」页当证据：16:23 已读到 theme 55/55 时该页仍停在 12-08 旧快照。逐包见下表 N/M 列；未触发的保持「待触发」，不算失效。
>
> | 状态 | 宿主包 | 实装 versionName | 本轮实测 N/M |
> |---|---|---|---|
> | 已适配 | `com.hihonor.android.thememanager` | 20.1.72.301 | **ThemeStoreHook 55/55**（主进程 + `:data` 两进程各一行，16:23；新表 `ThemeStoreMap_20_1_72_301` 55 点全中，静态预期命中） |
> | 已适配 | `com.hihonor.wallpapereditor` | 153.0.0.637 | 待触发（无 launcher 入口；相册编辑壁纸 / 设置设动态壁纸时自然注入） |
> | 已适配 | `com.hihonor.livewallpaper.paradise` | 11.0.0.330 | 待触发（同上；受体 `z3.o`→`k6.o` 静态已核对） |
> | 已适配 | `com.hihonor.photos` | 153.0.0.646 | 无判据（无挂载点、无入口；visionkit 反射面 27/27 静态） |
> | 已适配 | `com.jingdong.app.mall` | 16.2.50 | **JdHook 1/1**（多进程，2026-12-16T09:23；零漂移纯登记） |
> | 已适配 | `com.hihonor.game.kitserver` | 12.0.0.028 | 无判据（无挂载点、无入口；静态 4 点全中） |
> | 已适配 | `com.android.packageinstaller` | 14.0.41.301 | **InstallerHook 11/11** |
> | 已适配 | `com.android.settings` | 14.0.0.210 | **SettingsHook 2/2** |
> | 已适配 | `com.android.systemui` | 17.0.0.1 | **SystemUiHook 5/5** |
> | 已适配 | `com.hihonor.android.launcher` | 18.0.0.364 | **LauncherHook 5/5**（2026-12-16T00:39:40；基线 WARN 属预期，零漂移纯登记） |
> | 已适配 | `com.hihonor.android.totemweather` | 18.1.8.318 | **HonorAds 2/2 + HonorTracking 3/3**（2026-12-16T03:42:44；零漂移纯登记） |
> | 已适配 | `com.hihonor.android.upgradeguide` | 16.0.0.005 | 待触发（引导页不出现即不注入） |
> | 已适配 | `com.hihonor.appmarket` | 16.1.13.301 | **AppMarketHook 7/7 + Tamer 全家**（Wake 9/9 / Push 8/8 / Dialog 5/5 / Splash 2/2 / SearchAd 6/6 / UiMisc 3/3 / TabStripper 3/3 / MineSection 9/9 / Feed 9/9 / ActivityBlocker 2/2；2026-12-16 13:31） |
> | 已适配 | `com.hihonor.mms` | 19.0.10.320 | **MmsHook 2/2**（15:51；基线 WARN 属预期。另 4 个 `com.ted.sms.*` 点在**插件**包内、不在 base APK） |
> | 已适配 | `com.hihonor.ouc` | 18.0.4.126 | **OucHook 11/11**（16:23，基线 WARN 属预期） |
> | 已适配 | `com.hihonor.search` | 10.0.38.300 | 待触发（本轮未冷启） |
> | 已适配 | `com.hihonor.systemmanager` | 17.0.0.620 | **SysmgrHook 3/3**（16:18，带「基线 414 不一致」WARN 属预期） |
> | 已适配 | `com.honor.browser` | 3.10.1.303 | **HonorAds 2/2 + HonorTracking 3/3 + BrowserHook 2/2** |
> | 已适配 | `com.sohu.inputmethod.sogou.honor` | 10.32.44.202610291747 | **ImeHook 11/11** |
> | 已适配 | `com.xingin.xhs` | 9.54.0 | 待触发（本轮未冷启） |
> | 已适配 | `com.hihonor.iaware` | 11.0.1.001 | 待触发（通杀类，本轮未冷启） |
> | 未安装 | `com.exam8.chengrenGK` | — | 无法采 |
> | 未安装 | `com.aimazhishi.mfa.authenticator` | — | 无法采 |
>
> **2026-12-16 新版本补登（纯登记，真机日志证据）**：launcher 18.0.0.364（`LauncherHook installed 5/5`，00:39:40，基线 WARN 属预期）、totemweather 18.1.8.318（`HonorAds 2/2 + HonorTracking 3/3`，03:42:44）、jd 16.2.50（`JdHook 1/1`，09:23:45–58，多进程）。均未改 hook 代码；`bash tools/dev.sh versions` 实测「已适配 21 / 未适配 0 / 未安装或未知 2」。
>
> **本轮判据补充（不在上表逐包内）**：日历（scope 包）**HonorAds 2/2 + HonorOpsAd 1/1 + HonorTracking 3/3**。所有 WARN 均为宿主版本超基线自检，不影响挂载 N。
>
> **用户验证清单（2026-12-09，装机后自执行）**：
> 1. `bash tools/dev.sh install-local` 装 debug/release 包；装完必跑 `bash tools/dev.sh enable-module`（覆盖安装后 LSPosed 会停用模块）。
> 2. 冷启动这 6 个宿主再采判据：主题商店、系统管家、文件管理/图库（photos）、京东、壁纸编辑器、动态壁纸；launcher/ouc/mms 也要各拉起一次（本轮登记的四包）。
> 3. 逐包看 `bash tools/dev.sh hook-status`，或 `bash tools/dev.sh modlog-grep 'installed'` 读 `/data/adb/lspd/log/modules_*.log`；判据行格式 `HookName[包名]: installed N/M`，N/M 对照本表逐 hook 行。
> 4. theme 72.301 已实测 **55/55**（16:23）；壁纸编辑器 / 动态壁纸无 launcher 入口——相册里编辑壁纸、系统设置里设动态壁纸时自然注入，之后按 `installed N/M` 复核。
> 5. 开关变更多在下轮注入生效：改完开关要 `bash tools/dev.sh stop-app <pkg>` 再冷启动。

### 判据快照（**逐 hook 应 M / 最近实测 N 的单一事实源**；最新 2026-11-30 三包适配，2026-11-22/11-07 段落保留为历史）

> **2026-11-30 三包 OTA 适配（已完成，判据全绿）**：11-26/27 OTA 带来 installer **14.0.39.301** / 天气 **18.1.7.324** / appmarket **16.1.12.303**。11-29 22:48 判据：installer **9/11**（两死点 ly1.h 联网安全检测、qf2.g 指纹校验；DexKit 宽松轨救回 6 点运行期漂移）；天气全绿（纯登记）；appmarket **掉 13 点**（AppMarket 4/7、TamerPush 6/8、TamerDialog 4/5、TamerSearchAd 4/6、TamerFeed 4/9，零救援）。当日适配：installer 建精确表 `InstallerMap_14_0_39_301`（11 点，vt1.x0 指纹 + md1/qd1.b 安全检测）；appmarket 13 点重定位（MARKET_POINTS 3 点走 versionTables 精确套 q0/m0/i + Tamer 家族 10 点原位改坐标：topZ→N、updnotify g4b.i、opdialog l0、srad G1/p1、feed q2/p/F1/I1、detail 桥搬进 `RecommendDataController$requestMiddle$1$1` + VM 链经控制器字段 a→wc3.c()→Activity）。**装机复判（11:15/11:17，本机 KernelSU 直通 bash su 装机+杀进程重注入）全绿**：installer **11/11**（宿主=基线，无失败清单）；appmarket **AppMarketHook 7/7、TamerPush 8/8、TamerDialog 5/5、TamerSearchAd 6/6、TamerFeed 9/9**、Wake 9/9、ActivityBlocker 2/2、Splash 2/2、UiMisc 3/3、TabStripper 1/1、MineSection 8/8（主/lite/service 三进程一致）；天气 Ads 2/2 + Tracking 3/3 + 运行期生效行。
>
> **2026-11-30 浏览器开屏收口（新目标 `BrowserHook`，2 点，判据已采）**：用户报告开屏广告未净化（HonorAdsHook 2/2 但 0 命中——3.10.1.303 自建 provider 层绕开 BaseAdView）。逆向闭环（`docs/reverse/browser.md` §五）：kx20 开屏请求/分发枢纽，`requestSplash` 恒返 false（宿主 beta-rom 原生支路 ⇒ 开屏 Activity 不启动）+ `obtainSplash` 短路回调 `onAdLoadFailed` 走宿主自带失败链；`browser.splash` 开关，基线 3.10.1.303 登记进 FeatureCatalog（第 20 个 target）。装机复判：**BrowserHook installed 2/2** + 冷启动运行期生效行 `browser:splash.request 开屏广告请求总闸恒返 false`（requestSplash 短路，11:15:30）。
>
> **U6 应 M 变更（2026-11-14 重采）**：DualSignalFeature 累计新增 4 挂载点——2026-11-11 加 2（`SignalStackPolicy.shouldShowStacked` /
> **U6 应 M 变更（2026-11-15 重采）**：DualSignalFeature 第 5 组挂载 `HwSignalClusterView.applyHonor(ZZ)V`
> after 语义（proceed 放行原生后把 trackedGroups 同帧回 GONE）——真机间谍栈定位的胶囊收缩期 SIM 叠影
> 真写手（noSims/飞行模式状态回调翻回 mMobileSignalGroup=mobile_combo，栈 5 次全部 applyHonor:48；
> 见 `docs/reverse/systemui.md` §十一）⇒ **U6 应 M = 8**。2026-11-15 10:09 实测 `installed 8/3`，
> judge「applyHonor 翻组收口已挂」命中，启动期同帧回藏 20 次。
>
> `isStackEnabled` 恒 false，掐断 117 版动态堆叠与 U6 互搏）+ 2026-11-14 加 2（`HwSystemIcons.updateWifiLeftViewAlphaByCapsule`
> **U6 应 M 变更（2026-11-15 三修）**：第 6 组挂载 `SignalStackAnimHelper.resetState(Z)V` no-op——
> 胶囊收缩/锁屏切换期翻组第二写手（栈实证 resetState:161 ← resetScaleStateWithoutAnim ←
> changeCapsuleVisibility；上轮静态死路结论系 awk 归属失败误判，运行期取证纠正；见
> `docs/reverse/systemui.md` §十一）⇒ **U6 应 M = 9**（另取证间谍 View.setVisibility 1 点临时在装，
> 定位后摘）。2026-11-15 10:52 实测 `installed 10/3`（含间谍），resetState judge 命中。
>
> no-op，掐断堆叠掐断后胶囊避让藏 WiFi 的兜底；`HwSystemIcons.notifySignalStackChange` no-op，掐断 false 分支
> 无条件翻回原生 SIM 组 VISIBLE 造成的胶囊期 SIM 叠影；见 `docs/reverse/systemui.md` §十一）⇒ **U6 应 M = 7**。
> 2026-11-14 20:27 实测 `installed 6/3`（第 4 组挂载后待复采 7/3）：N 全 OK，judge 均已命中；分母 3 是
> attemptMount 多批次下汇总 M 只认首轮 pending 表的历史口径（begin 只在 retryRounds==0 首批执行），非缺挂。
>
> **最近一次重采：2026-12-16 13:31**（模块 debug，宿主 appmarket **16.1.13.301**）：审计修复（Tamer 三档版本分发 + TABS legacyKeys + Mine bind3）重装后冷启动，appmarket 全家：AppMarketHook 7/7、TamerActivityBlocker 2/2、TamerWakeHooks 9/9、TamerPushHooks 8/8、TamerDialogHooks 5/5、TamerSplashHooks 2/2、TamerSearchAdHooks 6/6、TamerUiMiscHooks 3/3、TamerTabStripper 3/3、**TamerMineSectionBlocker 9/9**（新增 `mine.bind3` 3 参 payload 绑定）、TamerFeedHooks 9/9。日志确认 `market-tamer j 页列表过滤 2 项（余 3）`、`market-tamer d6 页签 5→3`、`market-tamer mine 卡剔除 2→1`；16.1.13.301 走 MODERN 三档，无版本未知 WARN。真机 UI（`scratch/mine1.png`/`mine2.png`/`mine3.png`）：底栏「首页/应用/我的」3 项；我的页顶部「更新/安装/卸载」卡片保留，进入即刻 0.5s/1.5s 均无常用服务/安全检测/清理加速卡片闪现。模块选项页：前次 11:32 截图已确认 9 个合并开关平铺（旧 32 个细项 hidden）；本轮审计修复另恢复旧 4 个 tab hidden Feature、TABS `legacyKeys` 兼容旧偏好；`FeatureStore` 成员/legacy 一次事务落盘与 `FeatureKeyCoverageTest` 新断言已由单测覆盖。注意 `CleanerMatchBenchmarkTest` 在高负载并发下偶发吞吐 flaky（首次失败、重跑通过），与本适配无关。
>
> **上一次重采：2026-12-16 02:55**（模块 debug，宿主 appmarket **16.1.13.301**）：冷启动后 `TamerTabStripper installed 3/3`（`$d#j`/`$d#d`/`$d#c`）、`market-tamer j 页列表过滤 2 项（余 3）`、`market-tamer d6 页签 5→3`；appmarket 全家：AppMarketHook 7/7、TamerActivityBlocker 2/2、TamerWakeHooks 9/9、TamerPushHooks 8/8、TamerDialogHooks 5/5、TamerSplashHooks 2/2、TamerSearchAdHooks 6/6、TamerUiMiscHooks 3/3、TamerTabStripper 3/3、TamerMineSectionBlocker 8/8、TamerFeedHooks 9/9。13.301 新宿主：DiscoverMoreAdapter→`fo4#getItemCount`、UpdateNotifyHandler→`rbd#i(2)`、MsgGroupViewModel→`msgcenterview.c#l(1)`、MarketManageTopAdapter→`mine.adapter.a`（字段 g / tu8 / u0）。真机 UI：底栏「首页/应用/我的」3 项，点「我的」进入我的页；我的页顶部「更新/安装/卸载」卡片保留，常用服务/安全检测/清理加速已隐藏。模块自身 UI：选项分组方案已被用户否决（m01536，2026-12-16）；appmarket 改为 9 个合并开关（旧 32 个细项 hidden 保留），`FeatureStore` 展开成员落盘。
>
> **最近一次重采：2026-11-22 21:00**（模块 1.3.6+，`bash tools/dev.sh hook-status`）：**appmarket tamer 三个 hook 从长期缺 6 点修到全绿**——`TamerWakeHooks` 7/9→**9/9**、`TamerPushHooks` 7/8→**8/8**、`TamerFeedHooks` 6/9→**9/9**（宿主 16.1.11.302，主进程判据行；push_remote 进程当日未拉起，下次自然唤起时同一判据复核）。根因是**挂载点声明的 returnType 与宿主真实签名不符**（returnType 是解析硬条件，不符即判「类/方法不存在」），不是类/方法真的没了：`boot.BootController#J` 实为 `Object`、`boot.provider.WakeMarketProvider#call` 实为 `Bundle`、`msgcenterview.repository.a#y` 实为 `Object`（suspend）、`MarketManageViewModel#I` / `AppDetailRecommendViewModel#h` 实为 `kotlinx.coroutines.s`、`UpdateManagerActivity.access$setRecommendResponseData` 实为 `Object`。同日其余判据：xhs X1 3/3·X2 3/3·X4 1/1·X5 5/5·Auto 1/1（9.54.0）、installer 11/11、settings 2/2、sysmgr 3/3；AppMarketHook 7/7（16.1.11.302）。
>
> **最近一次重采：2026-11-07 23:21**（模块 v1.2.8，`bash tools/dev.sh hook-status` 一条命令取，日志 `modules_2026-11-07T21:14:09.531743.log`）：**全绿**——ThemeStoreHook **52/52**（theme 20.1.67.303，新表 `ThemeStoreMap_20_1_67_303`）、MmsHook 2/2（插件 10.0.44.309，T3 双轨 b(4参)/c(5参) 命中 c）、xhs X1 3/3·X2 3/3·X4 1/1·X5 5/5（9.53.3）、AppMarket 7/7（16.1.10.302）、Sysmr 3/3（473，仅 WARN）、Ime 12/12、launcher 5/5、ouc 11/11、settings 2/2、systemui 4/4·U6 3/3·U7 3/3、天气 ads 2/2·tracking 3/3（18.1.7.314）。行为层：小红书保存全链、短信「打开应用」按钮隐藏均由用户真机确认（2026-11-07）。
>
> **查自己机器还差哪些版本 → `bash tools/dev.sh versions`**（实装 versionName vs `FeatureCatalog`，未适配则非 0 退出）。
>
> **最近一次重采（上一条）：2026-11-02 21:15–23:45**（模块 1.2.3+dev 多轮覆盖安装；LSPosed 框架日志直读，判据行格式同前）。
>
> **当日宿主版本变化**：**theme 20.1.65.302→20.1.67.302**（f71→wb1，精确表已建）、**小红书 9.51.0→9.52.1**（XhsPoints 9.52.1 覆盖套已建）、天气 tracking 旧账 Ex 工厂已修（SDK 删 HiAnalyticsInstanceEx$Builder，按类存在性二选一）。其余（installer 14.0.38.301 / launcher 18.0.0.259 / sysmgr 17.0.0.472 / settings / ouc / mms / systemui / ime / appmarket 16.1.9.302）与 10-27 快照一致或仅版本号微涨（WARN）。
>
> **结论（11-02 历史快照）：挂载层全绿**——theme 49/49（67.302，诊断点在时装 50/50、53/53 随诊断增减）、ImeHook 17/17（10.32.44）、XhsHook X1 3/3·X2 3/3·X4 1/1·X5 5/5（9.52.1，M 随版本分档：videoClick/h0/e0 三点 9.51 起显式缺席）、AppMarket 7/7、installer 11/11、launcher 5/5、settings 2/2、sysmgr 3/3（472，仅 WARN）、ouc 11/11、mms 2/2、systemui 4/4·U6 3/3·U7 3/3、日历 ads 2/2·ops 1/1·tracking 3/3、天气 ads 2/2·**tracking 3/3（旧账清零）**、云音乐 3/3、HonorAds 其它包 2/2。行为层：付费主题 100% 自动应用（PATH_MEND）、小红书保存全链（noteId/短链 zac.d）用户真机确认通过。
>
> **行为层遗留**：sysmgr 版本自检 WARN vs 基线 414（挂载全绿）；快游戏/浏览器仍用户停用无判据行。

### 判据快照（**逐 hook 应 M / 最近实测 N 的单一事实源**；2026-10-27 复核）

> **最近一次重采：2026-10-27 21:11–21:52**（模块 1.2.2 当日判据；adb 通道不在位，改走本机 KernelSU root `su -c dumpsys package <pkg>` 直读版本 + `monkey` 冷启动采判据，判据行仍从 LSPosed 框架日志抓）。
>
> **当日版本复核（24 scope 包全量）**：较 10-24 快照变化的宿主 = **系统管家 17.0.0.455→17.0.0.457**、**京东 16.1.0→16.1.50**（10-23 夜间更新还带来日历 20.0.9.325 / 快游戏 16.0.34.320 / 应用市场 16.1.9.302；小红书 9.51.0 同夜但 10-24 已核）；其余（theme 20.1.65.302 / installer 14.0.38.301 / launcher 18.0.0.259 / settings 14.0.0.210 / ouc 18.0.3.230 / mms 19.0.9.306 / systemui 17.0.0.1 / ime 10.32.44 / 天气 18.1.6.312 / 云音乐 3.7.30）与既有记录一致。
>
> **结论：更新后的宿主挂载层全绿**——SysmgrHook 3/3（457，仅版本自检 WARN）、JdHook 1/1（16.1.50，6 进程各一行，仅 WARN）、日历三 hook 2/2·1/1·3/3（20.0.9.325）、XhsHook X1 3/3·X2 3/3·X4 1/1·X5 5/5（9.51.0）、AppMarketHook 7/7（16.1.9.302 首采）；theme 49/49 / installer 11/11 / settings 2/2 / launcher 5/5 / systemui 4/4（v1.2.2 单行新口径）/ ouc 11/11 / mms 2/2 / ime 5/5 / 天气 ads 2/2·tracking 2/3（旧账）/ 云音乐 tracking 3/3 当日复测一致。**快游戏与荣耀浏览器 enabled=3（用户停用）无进程 ⇒ 无判据行**；壁纸三 hook / UpgradeGuideHook 无新判据；Exam8Hook / 健康/优酷未安装。行为层（京东开屏跳过、系统管家弹窗抑制）待用户下次自然使用时顺带确认。

> **最近一次重采：2026-10-20 18:41–18:43**（新判据行格式 `HookName[包名]: installed N/M`；模块 1.1.7 覆盖安装 + `enable-module` 后，逐目标 `tools/dev.sh relaunch <pkg>` 强停冷启动，判据行用 `tools/dev.sh modlog-grep 'installed'` 从 LSPosed 框架日志抓）。
>
> **重采结果与上一版快照逐值一致**（theme 49/49、launcher 5/5、settings 2/2、sysmgr 3/3、ime 5/5、ouc 11/11、ads 2/2、ops 1/1、tracking 3/3、jd 1/1、mfa 1/1、mms 2/2、xhs X1 3/3·X2 3/3·X4 1/1·X5 7/7）⇒ **功能开关过滤下沉（Task 6）与判据行带包名（Task 8）都没有改变 M/N 口径**（开关全开时 M 与过滤前相同）。
>
> **本轮未采到新格式判据行的目标**（冷启动未起 / 需人工触发，不等于失效）：ads+tracking 的 quickgame / browser / youku 三包、壁纸三 hook（Transcode / Loop / Timeline）、`UpgradeGuideHook`、`Exam8Hook`（最近已知 10/10）、`SystemUiHook·U6/U7`（force-stop SystemUI 有黑屏风险且本项目禁 reboot 无兜底 ⇒ 主动跳过，留人工）。`InstallerHook` 已于 18:51 用 `am start` 拉起进程补采（新格式 11/11），不在此列。

| hook | 最近实测 | 备注 |
|---|---|---|
| `ThemeStoreHook` | 54/54 → **M=55 待装机复核** | 宿主 20.1.69.311（69.311 套命中，2026-12-01 日志 54/54 全绿）；2026-12-01 增字体页 PATH_MEND 行（`OnlineFontPreviewActivity.updateProgress`，修复 69.311 付费资源「文件已损坏」回归，见 `docs/reverse/theme-store.md` §E.7）⇒ M 54→55；装机后预期 `installed 55/55` |
| `InstallerHook` | **11/11** | 宿主 `14.0.38.301`（2026-10-20 **18:51 真机，新判据行格式** `InstallerHook[com.android.packageinstaller]: installed 11/11`）：11 点**全直连命中**，无失败清单、无漂移命中行；随后 `宿主版本与 hook 基线一致: 14.0.38.301`（精确表命中 ⇒ 自检一致）。**M = 开关过滤后的点数，随选表路径变化**：22.326 = 8 / 37.301（基线源码路径）= 11 / 38.301 = 11。**挂载层 11/11 已达成，行为层 2026-10-20 由用户真机实测通过**。冷启动方式：`am start -n com.android.packageinstaller/com.android.packageinstaller.PackageInstallerActivity`（无需真实走安装流程） |
| `SettingsHook` | 2/2 | |
| `OucHook` | 11/11 | 三个宿主进程（ouc / dataupdateservice / pluginupdateservice）均命中 |
| `UpgradeGuideHook` | 无近期判据 | 引导页不出现即不注入 |
| `MmsHook` | 2/2 | 插件 `com.hihonor.intelligentmessage` 10.0.44.309（2026-11-07）：T3 由 `SimpleActionLayout#b(4参)` 改双轨，新插件命中 `c(5参)`（json 仍 args[1]） |
| `ImeHook` | 6/6 | T5 开屏总闸并入（2026-10-27，`ime:px5.b` 直连命中；feature=`ime.splash_ad_off`，M 随开关过滤；pitfall 见 `docs/reverse/sogou-ime.md` §一） |
| `Exam8Hook` | 设备未安装 | 最后已知 10/10 |
| `LauncherHook` | 5/5 | 宿主 `18.0.0.259`（超基线，仅 WARN）；同包 `HonorAdsHook` 2/2、`HonorTrackingHook` 2/3 |
| `SystemUiHook` | 4/4 | v1.2.2 起单行新口径（极客中心图标点并入，M 3→4）；宿主 17.0.0.1 未变，2026-10-27 实测 |
| `AppMarketHook` | 7/7 | 宿主 `16.1.13.301`（2026-12-16 02:55 实测；基线 16.1.9.302，13.301 已入 `extraVersions`） |
| `TamerWakeHooks` | **9/9** | 宿主 `16.1.13.301`（2026-12-16 02:55；修前长期 7/9，根因 = 两点 returnType 声明错） |
| `TamerPushHooks` | **8/8** | 宿主 `16.1.13.301`（2026-12-16 02:55；修前 7/8） |
| `TamerFeedHooks` | **9/9** | 宿主 `16.1.13.301`（2026-12-16 02:55；修前 6/9，三点 returnType 声明错） |
| `TamerTabStripper` | **3/3** | 宿主 `16.1.13.301`（2026-12-16 02:55；`MainFrameFragmentTemp$d#j`/`#d(6)`/`#c(3)`；旧版 `$a.g`） |
| `TamerMineSectionBlocker` | **9/9** | 宿主 `16.1.13.301`（2026-12-16 13:31；adapter=`mine.adapter.a`，字段 g / tu8 / u0；新增 `bind3` payload 重绑） |
| `JdHook` / `MfaAuthHook` | 1/1 / 1/1 | 京东宿主 `16.1.50`（2026-10-27 21:51，6 进程各一行 1/1；仅版本 WARN vs 基线 16.1.0）；MFA 1.0.5 未变 |
| `SysmgrHook` | 3/3 | 宿主 `17.0.0.473`（2026-11-07 实测；挂载全活，仅版本自检 WARN vs 基线 414） |
| `XhsHook` | X1 3/3 · X2 3/3 · X4 1/1 · X5 5/5 | 宿主 **9.53.3**（2026-11-07，`XhsPoints` 9.53.3 覆盖套：saveClick `gr9.b`、x2b `jm8.j`、noteSaveEntry `vj9.q1`、aigcEdit `gq4.b`、downloader `tg5.h`、videoStore `l79.s`；videoClick/h0/e0 起 9.51 显式缺席 ⇒ X5 M=5）。上一版口径： X5 的 4/5 已随 v1.1.6 修复；2026-10-20 16:48 换版本源（`resolveHostVersion`）后**复测逐字一致**（宿主 9.50.0，走基线坐标不变）。**M 按宿主版本分档**：9.50.0 = 上表数值；**9.49.1 覆盖套只有 X5 变 ⇒ X5 M=4**（noteSave / aigcEdit / downloader 三点该版本无此坐标 ⇒ 显式缺席，不是失效；X1/X2/X4 与版本无关，M 不变）——旧宿主自查时勿把 N<M 判成宿主版本错位 |
| `HonorAdsHook` / `HonorOpsAdHook` | 2/2 / 1/1 | 按 scope 逐包注册；**判据行按包分列**：`HonorAdsHook` 注册 5 个包（`com.hihonor.calendar` / `com.hihonor.android.totemweather` / `com.honor.browser` / `com.hihonor.quickgame` / `com.hihonor.youku.video`）⇒ 5 行 `installed 2/2`；`HonorOpsAdHook` 仅日历 ⇒ 1 行 `installed 1/1`。本行的 2/2、1/1 是**单包口径**（声明级共 3 点 = ads 2 + ops 1）；2026-10-27：日历 `20.0.9.325` 2/2·1/1、天气 `18.1.6.312` 2/2 实测一致；快游戏 `16.0.34.320` / 荣耀浏览器 `3.7.1.301` enabled=3（用户停用）无判据行，优酷未安装 |
| `HonorTrackingHook` | 日历 3/3；桌面·天气 2/3；云音乐 3/3 | 2/3 = 已知旧账「Ex 工厂收口」1 点（`_instance_ex_tag` 类不存在）；2026-10-20 18:41 重采仍 2/3，且**安装前的旧模块在 17:23 同样是 2/3** ⇒ **非回退**，历史同进程常态；对应 WARN「类/方法不存在，已重试 2 轮，放弃」；2026-10-27：日历 `20.0.9.325` 3/3、云音乐 `3.7.30` 3/3、天气 2/3（旧账未变） |
| 壁纸三 hook（Transcode / Loop / Timeline） | 无近期判据 | 需触发壁纸编辑或应用才注入 |

> M 随代码变更、N 随宿主版本：**改完 hook 回来更新本表**。

> **「应 M 值」脚本化评估结论（2026-10-26，T11）**：**不可脚本化，维持人工维护，勿再评估**。原因：源码 id 字面量与运行期任务非一一对应（mms 4 id ↔ `installed 2/2`）、M 随宿主版本分档（installer 22.326=8 / 37.301=11 / 38.301=11）且受开关过滤影响、MERGED/MERGED_CONFLICT 合并口径需人工判读——脚本只能数声明 id，推不出运行期 M。

> **判据行格式（2026-10-20 起）**：`HookName[宿主包名]: installed N/M`（如 `HonorAdsHook[com.hihonor.calendar]: installed 2/2`）—— 同一 hook 名按包注册多次（HonorAds 5 个包）时靠包名区分归属；`installed N/M` 子串本身不变，按它抓的脚本不受影响。

> **两种粒度（2026-10-20 补）**：本表的点数是**声明级**（一个挂载点声明一次，跨包共用），判据行是**按包**（按包注册的 hook 每个包各出一行）。二者不可直接相加：HonorAds 声明级 2 点，判据行则是 5 个包各 `2/2`。对照时先按 `HookName[包名]` 对齐到本表的**单包**口径，再比 N。

> **合并口径（2026-10-20 起）**：两个挂载点落到同一方法时**只挂一次**（`MERGED`）⇒ 计成功、不扣 N、不进失败清单；若**占用方的功能开关与本点不同**（`MERGED_CONFLICT`）⇒ 挂上去的是别人的拦截器，本点意图未生效 ⇒ **计失败不计 N**（该点会出现在失败清单里）。判读时看到 `N<M` 且失败清单里躺着「合并」条目，先看是不是这个口径，别当成宿主版本错位去改实现。

- 各目标 `installed N/M` 全命中、无 `failed` 清单；
- 详情页付费主题仍走 VIP 通道下载（日志 `theme-download-chain 路由触发` H1/H2b 两条，不再有 H2）；
- 列表/浏览页无 VIP 专属角标（覆盖 `getVipOnly` 直连消费点后）。
