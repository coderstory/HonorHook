package top.honorhook.xposed.target.browser

import io.github.libxposed.api.XposedModule
import io.github.libxposed.api.XposedModuleInterface
import top.honorhook.FeatureCatalog
import top.honorhook.xposed.core.MountEngine
import top.honorhook.xposed.core.MountSession
import top.honorhook.xposed.data.RemoteConfig
import top.honorhook.xposed.target.TargetHook
import top.honorhook.xposed.target.logDisabled

/**
 * 荣耀浏览器 `com.honor.browser` 开屏广告收口（逆向实证见 `docs/reverse/browser.md` §五/§六，基线 3.9.1.303；3.10.1.303 同名接口仅混淆类名不同）。
 *
 * 3.10.1.303 起广告不再走 adsdk `BaseAdView`（HonorAdsHook 2/2 挂上但 0 命中），开屏自建 provider 层：
 * **`kx20`（SplashProviderWrapper，implements ISplashAdProvider）是请求与分发的唯一枢纽**——
 * `requestSplash(Intent,qug,qug)Z` 发起广告请求并驱动 `SplashAdvertisementActivity` 启动；
 * `obtainSplash(IObtainRequest,ISplashLoadListener)V` 把结果分发给该 Activity 的内部回调 `$d`。
 * 外部调用方各仅一个（3.10.1.303 smali 全文搜证）：requestSplash ← BaseLauncherActivity + fv20.l(hot)，
 * obtainSplash ← SplashAdvertisementActivity.onCreate（经 obtainSplash$default 派发）。
 *
 * 拦截设计（两点都落在 kx20，一处枢纽管冷/热启动全部形态）：
 * 1. **requestSplash → 恒返 false，不 proceed。** false 是宿主原生支路（beta ROM 分支原样返回 false，
 *    未动任何状态）：请求永不发起 ⇒ `kx20.O()/M()` 恒 false ⇒ `fv20.i` 走 "no request found or
 *    request failed, finish splash" → `e()` 清场（移除品牌垫底 view、解除窗口阻塞）——
 *    开屏 Activity 根本不启动，等价宿主「服务端没广告」态，非伪造行为。
 * 2. **obtainSplash → 不 proceed + 反射回调 `listener.onAdLoadFailed(Throwable)` 兜底。** 万一 Activity
 *    还是起来了（残余路径），走宿主自带失败链 `$d.onAdLoadFailed` → `U3` → `S3` → `finish()`——
 *    「广告加载失败」的原生退出路径（onCreate 直 finish 已真机证伪会打断冷启动，见 §三）。
 *    listener 为 null（$default mask&1 的合成调用）时只短路不回调：Activity 走自身超时 → `S3()` 同样退出。
 *    回调反射失败一律吞掉：最坏等价超时路径，不炸宿主进程。
 *
 * 前车之鉴（2026-11-26 真机证伪，勿重走）：拦 `HnAds.init` ⇒ SDK NPE 崩溃循环；
 * `SplashAdvertisementActivity.onCreate` 直 finish ⇒ 冷启动被打断回桌面。本设计刻意避开
 * SDK init 与 Activity 生命周期，只在请求/分发层短路。
 *
 * `kx20` 是 R8 混淆名（版本绑定）；`requestSplash`/`obtainSplash` 与参数类型是 ISplashAdProvider
 * **接口**成员（未混淆服务接口，跨版本大概率存活）；DexHint 用方法体日志串做内容锚点
 * （R8 不改字符串常量）——OTA 改名后直连 miss，DexKit 严格/宽松轨按锚点找回。
 * 解析失败 = NOT_RESOLVED = 开屏照常（失败安全，不 crash）。
 */
object BrowserHook : TargetHook {

    override val packageName = "com.honor.browser"

    /** 判据日志前缀（便于按前缀过滤真机日志）。 */
    private const val JUDGE_PREFIX = "browser-hook"

    /** SplashProviderWrapper（R8 混淆名，版本绑定：3.10.1.303 = kx20，3.9.1.303 = ny6）。
     *  直连按当前基线名；换版本改名时直连 miss 由下方 DexHint 内容锚点兜底（漂移 WARN 留痕）。 */
    private const val CLS_SPLASH_WRAPPER = "ny6"

    override fun install(module: XposedModule, param: XposedModuleInterface.PackageLoadedParam) {
        if (!RemoteConfig.isEnabled(FeatureCatalog.KEY_BROWSER_SPLASH)) {
            logDisabled(module, FeatureCatalog.KEY_BROWSER_SPLASH, "BrowserHook")
            return
        }
        val session = MountEngine.open(
            "BrowserHook", packageName,
            param.applicationInfo?.sourceDir,
            FeatureCatalog.baselineVersionOf(packageName),
        )
        val loader = param.defaultClassLoader

        // 挂载表 2 项（全在 kx20 上）；以真机 installed N/M 的 M 为准。
        val pending = listOf(
            object : MountEngine.Task {
                override val className = CLS_SPLASH_WRAPPER
                override val methodName = "requestSplash"   // 接口方法名，未混淆
                override val paramCount = 3
                override val returnType = "boolean"
                override val id = "browser:splash.request"
                override val description = "开屏广告请求总闸恒返 false（宿主 beta-rom 同款原生支路）：请求不发起，开屏 Activity 不启动"
                override val dex = MountEngine.DexHint(
                    // 方法体日志串（beta-rom 原生 false 支路那行）——全包唯一，R8 不改字符串
                    strings = listOf("requestSplash is beta rom, return false"),
                )
            },
            object : MountEngine.Task {
                override val className = CLS_SPLASH_WRAPPER
                override val methodName = "obtainSplash"   // 接口方法名，未混淆
                override val paramCount = 2
                override val returnType = "void"
                override val id = "browser:splash.obtain"
                override val description = "开屏广告分发兜底：短路并回调 onAdLoadFailed，走宿主自带失败链 finish"
                override val dex = MountEngine.DexHint(
                    // 参数是未混淆服务接口（5 参的 obtainSplash$default 合成方法按签名天然区分）
                    paramTypes = listOf(
                        "com.honor.browser.services.advertisement.model.IObtainRequest",
                        "com.honor.browser.services.advertisement.ISplashLoadListener",
                    ),
                    strings = listOf("obtain splash start, waiting for channel result"),
                )
            },
        )
        session.attemptMount(pending, module, loader) { task -> mountOne(session, task, module, loader) }
    }

    /** 单任务挂载：kind 分派（request 短路返值 / obtain 短路+失败回调），解析与分级交给共享 [MountSession.mount]。 */
    private fun mountOne(session: MountSession, task: MountEngine.Task, module: XposedModule, loader: ClassLoader): MountEngine.Result =
        session.mount(task, module, loader) { chain ->
            when (task.id) {
                // 请求总闸：不调 proceed（原方法不执行），恒返 false —— 宿主 beta-rom 原生支路的等价物
                "browser:splash.request" -> {
                    session.judge(module, task, JUDGE_PREFIX, "requestSplash 短路，开屏广告请求不发起")
                    java.lang.Boolean.FALSE
                }
                // 分发兜底：不调 proceed；listener 反射回调 onAdLoadFailed 走宿主失败链（S3 → finish）
                else -> {
                    val listener = chain.args?.getOrNull(1)
                    if (listener != null) {
                        runCatching {
                            listener.javaClass.methods.firstOrNull {
                                it.name == "onAdLoadFailed" && it.parameterCount == 1 &&
                                    Throwable::class.java == it.parameterTypes[0]
                            }?.invoke(listener, IllegalStateException("HonorHook: splash ad blocked"))
                        }   // 反射失败吞掉：最坏走宿主超时路径，同样 S3 退出
                    }
                    session.judge(module, task, JUDGE_PREFIX, if (listener != null) "obtainSplash 短路 + onAdLoadFailed 已回调" else "obtainSplash 短路（无 listener，走宿主超时退出）")
                    null   // void 方法：必须显式 null
                }
            }
        }
}
