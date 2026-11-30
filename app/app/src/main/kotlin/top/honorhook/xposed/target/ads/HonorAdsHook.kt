package top.honorhook.xposed.target.ads

import android.util.Log
import android.view.View
import android.view.ViewGroup
import io.github.libxposed.api.XposedModule
import io.github.libxposed.api.XposedModuleInterface
import top.honorhook.FeatureCatalog
import top.honorhook.xposed.core.MountEngine
import top.honorhook.xposed.core.MountSession
import top.honorhook.xposed.data.RemoteConfig
import top.honorhook.xposed.target.TargetHook
import top.honorhook.xposed.target.logDisabled

/**
 * 荣耀系统广告 SDK（com.hihonor.adsdk）通杀净化。
 *
 * 实证（browser 20.x 基线 jadx 反编译）：所有广告形态（信息流/横幅/开屏/插屏/激励）最终都落在
 * `com.hihonor.adsdk.base.widget.base.BaseAdView`（extends RelativeLayout）。
 * 广告内容唯一注入点是其私有方法 `notifyAllChildView()`（`addView(viewHnadsb, ...)`），
 * 挂载点为公开的 `onAttachedToWindow()`。
 *
 * 收口策略（渲染层短路，不抛异常；api 102 Chain：intercept 不调 proceed() = 原方法不执行）：
 *  - `notifyAllChildView()` 不执行：广告内容注入源头短路；`removeAllViews()` 兜底
 *    hook 生效前已注入的内容，覆盖同步与异步（bindAd 后再 attach）两种加载时序。
 *  - `onAttachedToWindow()` 不执行 + `removeAllViews()` + `visibility = GONE`：折叠占位，
 *    广告槽不显示、不闪。
 * 保留原 BaseAdView 实例（app 后续仍可能调 setDislikeItemClickListener 等），仅清内容。
 *
 * 类名/方法名均 @Keep 未混淆 → 直连反射即可命中（无 DexKit 锚点需求）。
 * 无 SDK 的包（如云音乐走 com.hihonor.hms.ads）解析失败 → NOT_RESOLVED，随类加载重试后放弃，不影响注入。
 *
 * 版本漂移风险：SDK 包名/类名稳定，但内部方法签名随 OTA 可能变；以真机 `installed N/M` 与失败清单为准。
 *
 * 2026-11-26 浏览器 3.10.1.303 实证（BaseAdView 两点仍 `installed 2/2` 但回调 0 次）：该版浏览器自建
 * `services.advertisement` provider 层（IAdvertisementService 实现类 = 混淆类 ra1），开屏/信息流/搜索广告
 * 都绕开了 BaseAdView 渲染层。两条"想当然"的收口点已同日真机证伪，勿重走：
 *  1) **`HnAds.init` 不能拦**：宿主 init 后照样 `iv20.obtainSplashToCache` → `SplashAdLoad.loadAd` →
 *     `AdLoadWrap.loadAd` → `com.hihonor.adsdk.base.o.m.<init>` 里 `HnAds.mContext.getApplicationContext()`，
 *     未初始化即 NPE ⇒ 浏览器 `DefaultDispatcher-worker` 崩溃循环（SDK 自身不 fail-safe）。
 *  2) **`SplashAdvertisementActivity.onCreate` 不能直接 finish**：该 Activity 参与冷启动流程（finish 后回桌面，
 *     进程仍活着但无前台 Activity），不是可随手关掉的纯覆盖层。
 * ⇒ 浏览器仍只有下面 2 点；开屏已由 [BrowserHook]（kx20 请求/分发枢纽短路，2026-11-30）收口，
 * 信息流/搜索广告的收口点待另找（见 docs/reverse/browser.md）。
 */
class HonorAdsHook(override val packageName: String) : TargetHook {


    /** 所有广告形态共用的真实广告 View 控件（广告内容经此渲染）。 */
    private val CLS_BASE_AD_VIEW = "com.hihonor.adsdk.base.widget.base.BaseAdView"

    override fun install(module: XposedModule, param: XposedModuleInterface.PackageLoadedParam) {
        val loader = param.defaultClassLoader
        if (!RemoteConfig.isEnabled(FeatureCatalog.KEY_ADS_BLOCK)) {
            logDisabled(module, FeatureCatalog.KEY_ADS_BLOCK, "HonorAdsHook")
            return
        }
        val session = MountEngine.open("HonorAdsHook", packageName, param.applicationInfo?.sourceDir)

        // 挂载表 2 项；以真机 installed N/M 的 M 为准。
        val pending = listOf(
            MountEngine.SimpleTask(
                className = CLS_BASE_AD_VIEW,
                methodName = "notifyAllChildView",
                paramCount = 0,
                returnType = "void",
                id = "ads:BaseAdView.notifyAllChildView",
                description = "广告内容注入收口：原逻辑跑完即 removeAllViews，信息流/横幅/开屏/插屏/激励广告内容清空（覆盖同步+异步加载）",
            ),
            MountEngine.SimpleTask(
                className = CLS_BASE_AD_VIEW,
                methodName = "onAttachedToWindow",
                paramCount = 0,
                returnType = "void",
                id = "ads:BaseAdView.onAttachedToWindow",
                description = "广告 View 挂载即清空内容+GONE，折叠占位（兜底，防异步加载在 attach 后才注入内容）",
            ),
        )
        session.attemptMount(pending, module, loader) { task -> mountOne(session, task, module, loader) }
    }

    private fun mountOne(session: MountSession, task: MountEngine.SimpleTask, module: XposedModule, loader: ClassLoader): MountEngine.Result =
        session.mount(task, module, loader) { chain ->
            // api 102 Chain：不调 proceed() = 原方法不执行（广告注入/原 attach 逻辑整体跳过）；
            // removeAllViews 只兜底 hook 生效前已注入的内容；不抛异常。
            (chain.thisObject as? ViewGroup)?.let { view ->
                view.removeAllViews()
                if (task.id == "ads:BaseAdView.onAttachedToWindow") {
                    view.visibility = View.GONE
                }
            }
            session.judge(module, task, JUDGE_PREFIX)
            null
        }

    /** 判据日志前缀（便于按前缀过滤真机日志）。 */
    private companion object {
        const val JUDGE_PREFIX = "ads-hook"
    }
}
