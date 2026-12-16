# 荣耀浏览器 com.honor.browser 逆向记录

## 一、现状（2026-11-30 更新，宿主 3.10.1.303）

- `HonorAdsHook("com.honor.browser")` 仍只挂 adsdk 渲染层 2 点
  （`com.hihonor.adsdk.base.widget.base.BaseAdView#notifyAllChildView` / `#onAttachedToWindow`）：
  真机 `installed 2/2`，但模块日志 `ads-hook` 判据行 **0 条** ⇒ 该版本广告不再经 BaseAdView 渲染。
- **开屏广告已收口（2026-11-30）**：`BrowserHook`（`browser.splash` 开关）拦 kx20 请求/分发枢纽，见 §五。
  信息流广告卡 / 搜索结果页广告仍开放未做。
- 全包 59 dex 共 133710 类；`com.hihonor.adsdk` 1985 类（唯一广告 SDK，无 GDT/穿山甲/快手类）；
  `com.honor.browser` 10854 类。

## 二、链路（3.10.1.303 静态实证）

浏览器自建 provider 层，再下探到 adsdk：

```
BrowserMainActivity 冷启动
 └ fv20（开屏调度，混淆）
    ├ l(cold)：把 splashView 垫进当前窗口（vv20.a.a(frameLayout)），不走 Activity
    ├ requestSplash（hot）
    └ m()/o()：current activity.startActivity(SplashAdvertisementActivity, NO_ANIMATION)
 └ rq0（AdManager，tag "AdManager"，源文件 com/honor/browser/advertisement/AdManager.kt:116）
    └ HnAds.get().init(application, HnAdConfig.Builder().setAppId(..).setAppKey(..).build())  ← 全包唯一 init 点
    └ h()：getAdManager().setAppActivateStrategy(..) / registerNotifyListener(..)
 └ ra1（源文件 com/honor/browser/advertisement/component/service/AdvertisementServiceImpl.kt，
        IAdvertisementService 唯一实现，混淆类）
    ├ initSdk(Application)：协程并发 r()/s() + rq0.c.g().i(application)
    ├ initAdEnvAndAppId(env, appId) → rq0.j(env, appId)
    ├ createSplashProvider(String) → qv0.h(scene)
    ├ createOperationSplashProvider(String) → BaseAdConfigData(adKey=slotId, adStatus=FALSE, ...) → qv0.h(n(slotId,cfg))
    └ qv0.h(scene) = scene.getConfigValues().getAdKey()=="ad_splash_operation" ? new p9t(scene) : new iv20(scene)
         ├ p9t：运营开屏（IOperationConfigService.loadOperationSplashRes → cards[0].bcImage + cardLink → bx20），**不走 adsdk**
         └ iv20：SplashAdProvider → com.hihonor.adsdk.splash.SplashAdLoad → base.AdLoadWrap.loadAd（SDK）
```

`SplashAdvertisementActivity`（应用自有类名未混淆，extends BaseBrowserActivity）：
onCreate 里 `setTheme(Translucent/SwipeBack)` → `FeedAdRootFrameLayout` 作 contentView →
未满足 `Z3()` 时垫 `ic_splash` 背景 → `ISplashAdProvider.obtainSplash$default(kx20.a, null, d(...))`；
拿到广告后展示，超时/失败走 `S3()` → `release()` + `finish()`。

`HnAds`（`com.hihonor.adsdk.base.HnAds`，@Keep）：`init(Context,HnAdConfig)` 写 `mContext/mAdConfig`；
`getAdManager()` 恒 `new com.hihonor.adsdk.base.init.a()`（不依赖 init）；`isInitialized()` = 两者非 null。

## 三、已证伪的收口点（**勿重走**，2026-11-26 真机实证）

1. **拦 `HnAds.init`（paramCount=2, void）→ 崩溃循环。**
   宿主 init 被跳过后照样去 `iv20.obtainSplashToCache` → `SplashAdLoad.loadAd` → `AdLoadWrap.loadAd`
   → `com.hihonor.adsdk.base.o.m.<init>` 直接 `HnAds.mContext.getApplicationContext()` ⇒
   `FATAL EXCEPTION: DefaultDispatcher-worker`，`java.lang.NullPointerException: Attempt to invoke virtual
   method 'android.content.Context android.content.Context.getApplicationContext()' on a null object reference`
   每 2~4 秒重启一次（pid 6018 → 6781 → 7365 → …）。**SDK 不 fail-safe，"isInitialized 恒 false" 只是把广告变成崩溃。**
2. **`SplashAdvertisementActivity.onCreate` 放行后立即 `finish()` → 冷启动被打断。**
   Activity 参与启动流程（finish 后浏览器退回桌面，进程仍活着但无前台 Activity、随后被 AppFastHibernation 冻结），
   不是可以随手关掉的纯广告覆盖层。

## 四、下一步候选（未验证）

- 浏览器侧广告 **View 容器**（`com.honor.browser.advertisement.widget.*`：FeedAdRootFrameLayout /
  DownLoadAdRootConstraintLayout / NovelAdRootConstraintLayout / VideoAdRootConstraintLayout、
  view/widget/AdPlayerRadiusContainer 等，类名均未混淆）做**渲染层**收口，而不是动 SDK 初始化或 Activity 生命周期。
  需要先用只读观察（UI dump / 观察钩子）确认哪类容器承载开屏/信息流/搜索广告，再决定"清子 View"还是"整卡 GONE"（后者可能留列表空位）。
- 注意 `FeedAdRootFrameLayout` 同时是开屏的 contentView，且开屏里它自己带 `ic_splash` 垫底子 View，
  直接 `removeAllViews()` 会把品牌底图一起去掉 ⇒ 若要清，需按子 View 类型过滤（adsdk view / `AdPlayerRadiusContainer`）。

## 五、开屏广告收口（2026-11-30 逆向闭环 + 代码落地）

kx20 链路全量实证（MT MCP 读 installed APK，smali 全文翻页）：**`kx20`（源 SplashProviderWrapper，
`com/honor/browser/services/advertisement/provider`，implements ISplashAdProvider，单例 `static a:Lkx20;`，
TAG `"BROWSER_SPLASH_SplashProviderWrapper"`×11）是开屏请求与分发的唯一枢纽**。

- `kx20.requestSplash(Intent,qug,qug)Z`：入口。体首行 beta-ROM 分支 `"requestSplash is beta rom, return
  false"` **原样返回 false 且不动任何状态**（= 伪造返回值的安全等价物）；随后 y() 去重门 → e.set(true)
  → 组 xv20 → yv20.c → zv20 密封结果：$b(OK)→N() 存 fx20 进 kx20.o 返 true；$a(fail)→kx20$f 失败协程
  → invoke p3 → 返 false。调用方仅两个（smali 搜证）：**BaseLauncherActivity**（唯一外部调用者）+ fv20.l(hot)。
- `kx20.obtainSplash(IObtainRequest,ISplashLoadListener)V`：把结果分发给 listener；等待 channel f
  （kx20$c 协程）。**唯一外部调用方 = SplashAdvertisementActivity.onCreate**（`obtainSplash$default(kx20.a,
  null,$d,1,null)`，L756）。activity 回调 `$d`：onAdLoadFailed(t)→`"splash activity load ad fail"`→U3→
  S3→finish()（宿主自带优雅退出）；onAdLoaded→`"obtainSplash onAdLoaded start"`→渲染进 FeedAdRoot。
- `fv20`（SplashAdManager，`com/honor/browser/advertisement/impl/splash/SplashAdManager.kt`）：
  `i(Z,I)="load and show splash"` 统一入口——kx20.O()(请求中) 或 M()(请求成功) 才
  o()→m()→startActivity(SplashAdvertisementActivity)；**否则 `"no request found or request failed,
  finish splash"`→e() 清场（零 splash）**。l(cold) 把品牌垫底 view 垫进当前窗口（不经 Activity）；
  l(hot) 调 requestSplash 后即返。e() = removeObserver+removeView+jci.P0(false)+hv20.d(false)+removeBlockWindow。

**收口设计（两点都落 kx20）**：

1. `browser:splash.request`：hook `kx20.requestSplash` → 恒返 false 不 proceed。等价 beta-rom 原生支路
   ⇒ O()/M() 恒 false ⇒ fv20.i 走"no request found"→e() 清场 ⇒ **开屏 Activity 根本不启动**
   （冷/热一致；冷启动品牌垫底 view 即刻被 e() 移除），等价宿主「服务端没广告」态。
2. `browser:splash.obtain`：hook `kx20.obtainSplash` → 不 proceed + 反射调 `arg1.onAdLoadFailed(
   IllegalStateException)`（回调在 ISplashLoadListener 接口上声明，public，Throwable 单参）——兜底万一
   Activity 还是起来了，走宿主自带失败链 S3→finish。listener 为 null（mask&1 合成调用）时只短路，
   Activity 走自身超时 → S3 同样退出；反射失败吞掉（最坏等价超时路径）。

选点纪律：刻意避开 §三 两条证伪路（HnAds.init NPE 崩溃、onCreate 直 finish 打断冷启动）——
本设计只在请求/分发层短路，零 SDK 生命周期干预。

DexHint 锚点（R8 不改字符串常量 / 接口成员名未混淆）：request 用方法体串
`"requestSplash is beta rom, return false"`（全包唯一）；obtain 用参数类型（两个未混淆服务接口
FQCN，天然区分 5 参合成 $default）+ 方法体串 `"obtain splash start, waiting for channel result"`。
kx20 类名混淆=版本绑定：OTA 改名后直连 miss → DexKit 严格/宽松轨按锚点找回；解析失败 =
NOT_RESOLVED = 开屏照常（失败安全）。

判据：`BrowserHook[...]: installed 2/2（宿主 3.10.1.303）` + `browser-hook 生效: browser:splash.request …`
判读补充：request 生效后 fv20.i 每次冷/热启动都走 e() 清场分支（宿主日志 `"no request found or
request failed, finish splash"` 可在 logcat 侧对照）。

**装机复判（2026-11-30 11:15，本机 KernelSU 直通 bash su 装机判据闭环）**：`BrowserHook
installed 2/2`（Ads 2/2 + Tracking 3/3 伴生全绿）；冷启动运行期生效行实证——`browser:splash.request
开屏广告请求总闸恒返 false … （requestSplash 短路，开屏广告请求不发起）`（modlog 11:15:30）。
行为层由用户日常使用确认（开屏页不再出现）。

## 六、3.9.1.303 适配（2026-12-14，system 版重装）

设备上浏览器由 3.10.1.303（应用市场更新版）回到 **3.9.1.303**（`/product_h/region_comm/china/app/HonorBrowser/HonorBrowser.apk`，
2026-12-12 重装；APK 327 MB / 43 个 dex）。开屏链路与 §二/§五 同构，**唯一漂移是 R8 混淆类名**：

| 项 | 3.10.1.303 | 3.9.1.303 |
|---|---|---|
| SplashProviderWrapper（implements `ISplashAdProvider`） | `kx20` | **`ny6`**（classes10.dex） |
| `requestSplash(Intent, 回调, 回调)` | `boolean`，3 参 | 同（`Z(Landroid/content/Intent;LUs2;LUs2;)`） |
| `obtainSplash(IObtainRequest, ISplashLoadListener)` | `void`，2 参 | 同 |
| DexHint 方法体锚点串 | 见 §五 | 均仍存在（`requestSplash is beta rom, return false` / `obtain splash start, waiting for channel result`） |

代码改动（本次）：`BrowserHook.CLS_SPLASH_WRAPPER` `kx20` → `ny6`；`FeatureCatalog` browser
baselineVersion `3.10.1.303` → `3.9.1.303`。DexHint 内容锚点保持不动 ⇒ 以后再改名仍走 DexKit 兜底
（直连 miss 会留「挂载点漂移命中」WARN）。接口成员名未混淆，是本链路跨版本最稳的锚。

取证通道（本次）：MT 管理器 MCP（`127.0.0.1:8523/mcp`，Home = `system-files/`）——
`mt_apk_workspace_open`（APK 先 cp 进 Home）→ `mt_apk_dex_list_classes prefix="Lny6;"` →
`mt_apk_dex_read_class_outline`。比整包 jadx 快，且能直接核对 smali 签名。
