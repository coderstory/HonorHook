package top.honorhook.xposed.target.appmarket

import io.github.libxposed.api.XposedModule
import io.github.libxposed.api.XposedModuleInterface
import top.honorhook.FeatureCatalog
import top.honorhook.xposed.core.MountEngine
import top.honorhook.xposed.core.MountSession
import top.honorhook.xposed.data.RemoteConfig
import top.honorhook.xposed.target.TargetHook
import top.honorhook.xposed.target.logDisabled
import top.honorhook.xposed.target.appmarket.TamerUtil.className

/**
 * 悬浮窗/小部件/个性化广告弹窗拦截（tamer 1.4.11 DialogBlocker 移植，2026-11-19）。
 *
 * op_dialog：主开关占渲染入口（q0/m0/n0/j0 逐版换名，见 AppMarketHook versionTables），本 hook 挂
 * 同弹窗族的空闲展示链方法（12.303 为 l0(4)）——见 install() 与主开关表，同点复挂会 MERGED_CONFLICT。
 * widget_tip：BaseUikitDialogFragment#show(2) thisObject 类名门控 AddWidgetDialogFragment
 * （16.1.11.302 上 c0/e0 形状已变，argc 过滤自然失活，不挂）。
 * pers_ad：PersonalizedAdsDialogFragment 类已删——新链路 DialogPriorityManager#d(DialogType,Function0,Z)
 * （未混淆），args[0] 枚举名 == PERSONALIZED_ADS 才拦（枚举名跨版本稳）。
 */
object TamerDialogHooks : TargetHook {

    override val packageName = "com.hihonor.appmarket"

    private const val PKG = "com.hihonor.appmarket"
    private const val ADD_WIDGET_DIALOG = "$PKG.base.widget.card.dialog.AddWidgetDialogFragment"

    private fun task(id: String, cls: String, method: String, argc: Int, desc: String) =
        MountEngine.SimpleTask(
            id = id, className = cls, methodName = method, paramCount = argc, returnType = "void",
            description = desc,
        )

    override fun install(module: XposedModule, param: XposedModuleInterface.PackageLoadedParam) {
        val gen = TamerVersions.generation(
            module, param.applicationInfo.sourceDir, packageName, "TamerDialogHooks",
        )
        val widgetTipOn = RemoteConfig.isEnabled(FeatureCatalog.KEY_MARKET_PURIFY_WIDGET_TIP)
        val persAdOn = RemoteConfig.isEnabled(FeatureCatalog.KEY_MARKET_PURIFY_PERS_AD)
        val pending = mutableListOf<MountEngine.SimpleTask>()

        if (RemoteConfig.isEnabled(FeatureCatalog.KEY_MARKET_PURIFY_OP_FLOAT)) {
            pending += listOf(
                task("market-tamer:opfloat.mgr.b", "$PKG.main.features.operfloating.OperationFloatingWindowManager", "b", 2, "悬浮推广窗管理入口→null"),
                task("market-tamer:opfloat.win.k", "$PKG.operation.widget.floatingwindow.window.a", "k", 6, "悬浮窗构建（混淆 a#k）→null"),
            )
        } else {
            logDisabled(module, FeatureCatalog.KEY_MARKET_PURIFY_OP_FLOAT, "TamerDialogHooks")
        }
        // op_dialog 专属点：OperationDialog 静态 4 参链。12.303 为 l0（旧 i0 现被复用为 2 参），
        // 13.301 为 e(View,OperationDialog,View,View)——渲染入口已被主开关 AppMarketHook 占用
        // （挂同方法会 MERGED_CONFLICT），这条空闲链补上（2026-11-20 核对发现 op_dialog 此前零引用）。
        if (RemoteConfig.isEnabled(FeatureCatalog.KEY_MARKET_PURIFY_OP_DIALOG)) {
            pending += task(
                "market-tamer:opdialog.i0", "$PKG.operation.ui.OperationDialog",
                when (gen) {
                    TamerVersions.Generation.OLD_16_1_11 -> "i0"
                    TamerVersions.Generation.MID_16_1_12 -> "l0"
                    TamerVersions.Generation.MODERN_16_1_13 -> "e"
                }, 4,
                "运营弹窗展示链（新旧版 4 参入口）→null",
            )
        } else {
            logDisabled(module, FeatureCatalog.KEY_MARKET_PURIFY_OP_DIALOG, "TamerDialogHooks")
        }
        if (widgetTipOn) {
            pending += task(
                "market-tamer:dlg.base.show", "$PKG.widgets.dialog.BaseUikitDialogFragment", "show", 2,
                "BaseUikitDialogFragment#show(2) 类名门控（小部件推广）",
            )
        } else {
            logDisabled(module, FeatureCatalog.KEY_MARKET_PURIFY_WIDGET_TIP, "TamerDialogHooks")
        }
        if (persAdOn) {
            pending += task(
                "market-tamer:dlg.prio.d", "$PKG.main.util.DialogPriorityManager", "d", 3,
                "弹窗优先级分发（DialogType==PERSONALIZED_ADS→null）",
            )
        } else {
            logDisabled(module, FeatureCatalog.KEY_MARKET_PURIFY_PERS_AD, "TamerDialogHooks")
        }
        if (pending.isEmpty()) return

        val session = MountEngine.open(
            "TamerDialogHooks", packageName, param.applicationInfo.sourceDir,
            FeatureCatalog.baselineVersionOf(packageName), RemoteConfig,
        )
        session.attemptMount(pending, module, param.defaultClassLoader) { t ->
            session.mount(t, module, param.defaultClassLoader) { chain ->
                if (t.id == "market-tamer:dlg.base.show") {
                    // 回调期开关门控：仅 AddWidget 子类拦，其余放行
                    if (className(chain.thisObject) == ADD_WIDGET_DIALOG) {
                        session.judge(module, t, "market-tamer", "弹窗已拦")
                        null
                    } else {
                        chain.proceed()
                    }
                } else if (t.id == "market-tamer:dlg.prio.d") {
                    // DialogType.PERSONALIZED_ADS 枚举名比较（枚举 toString() = name）
                    if (chain.args.getOrNull(0)?.toString() == "PERSONALIZED_ADS") {
                        session.judge(module, t, "market-tamer", "个性化广告弹窗已拦")
                        null
                    } else {
                        chain.proceed()
                    }
                } else {
                    session.judge(module, t, "market-tamer", "悬浮窗已拦")
                    null
                }
            }
        }
    }
}
