package top.honorhook.xposed.target.appmarket

import io.github.libxposed.api.XposedModule
import io.github.libxposed.api.XposedModuleInterface
import top.honorhook.FeatureCatalog
import top.honorhook.xposed.core.MountEngine
import top.honorhook.xposed.core.MountSession
import top.honorhook.xposed.data.RemoteConfig
import top.honorhook.xposed.target.TargetHook
import top.honorhook.xposed.target.logDisabled
import top.honorhook.xposed.target.appmarket.TamerUtil.callMethod

/**
 * 搜索/联搜页广告展位/「装机必备」清洗（tamer 1.4.11 SearchAdBlocker 移植，2026-11-19）。
 * 数据装载入口（12.303 实测名，2026-11-30 MT MCP outline）args[0] List 原地剔除
 * FocusBoothAppListInfo（展位）与 title 含「装机必备」的项——改数据源而非改 UI。
 * AssSearchResultAdapter G1/O0（12.303 形状 (List,Z)V；11.302 为 E1/O0）；
 * CommAssAdapter 4 个 List 入口全挂（多页共用，类型清洗对无展位页面无副作用）。
 */
object TamerSearchAdHooks : TargetHook {

    override val packageName = "com.hihonor.appmarket"

    private const val PKG = "com.hihonor.appmarket"
    private const val BOOTH_BEAN = "$PKG.card.bean.FocusBoothAppListInfo"
    private const val SEARCH_ADAPTER = "$PKG.search.adapter.AssSearchResultAdapter"
    private const val COMM_ASS_ADAPTER = "$PKG.module.main.adapter.CommAssAdapter"

    private fun task(id: String, cls: String, method: String, argc: Int, desc: String) =
        MountEngine.SimpleTask(
            id = id, className = cls, methodName = method, paramCount = argc, returnType = "void",
            description = desc,
        )

    override fun install(module: XposedModule, param: XposedModuleInterface.PackageLoadedParam) {
        val gen = TamerVersions.generation(
            module, param.applicationInfo.sourceDir, packageName, "TamerSearchAdHooks",
        )
        val boothOn = RemoteConfig.isEnabled(FeatureCatalog.KEY_MARKET_PURIFY_SEARCH_AD_BOOTH)
        val mustOn = RemoteConfig.isEnabled(FeatureCatalog.KEY_MARKET_PURIFY_SEARCH_MUST)
        if (!boothOn && !mustOn) {
            logDisabled(module, FeatureCatalog.KEY_MARKET_PURIFY_SEARCH_AD_BOOTH, "TamerSearchAdHooks")
            return
        }
        val pending = listOf(
            // 16.1.13.301 漂移（2026-12-14 MT MCP outline）：AssSearchResultAdapter 仅剩
            // L1(List,Z)/T0(List,Z)（G1/O0 两个旧名已消失）；CommAssAdapter 变为
            // N0(List)/S0(List)/T0(List,Z)/u1(List,Z,Z)（I0/N0/O0/p1 旧名消失）。
            // 两适配器都只清 args[0] 的 List，无展位页面命中不到目标项 ⇒ 多挂无副作用。
            task(
                "market-tamer:srad.as.E1", SEARCH_ADAPTER,
                when (gen) {
                    TamerVersions.Generation.OLD_16_1_11 -> "E1"
                    TamerVersions.Generation.MID_16_1_12 -> "G1"
                    TamerVersions.Generation.MODERN_16_1_13 -> "L1"
                },
                2, "搜索结果装载数据清洗",
            ),
            task(
                "market-tamer:srad.as.O0", SEARCH_ADAPTER,
                when (gen) {
                    TamerVersions.Generation.OLD_16_1_11 -> "O0"
                    TamerVersions.Generation.MID_16_1_12 -> "O0"
                    TamerVersions.Generation.MODERN_16_1_13 -> "T0"
                },
                2, "搜索结果装载数据清洗",
            ),
            task(
                "market-tamer:srad.comm.I0", COMM_ASS_ADAPTER,
                when (gen) {
                    TamerVersions.Generation.OLD_16_1_11 -> "I0"
                    TamerVersions.Generation.MID_16_1_12 -> "I0"
                    TamerVersions.Generation.MODERN_16_1_13 -> "N0"
                },
                1, "联搜装载数据清洗",
            ),
            task(
                "market-tamer:srad.comm.N0", COMM_ASS_ADAPTER,
                when (gen) {
                    TamerVersions.Generation.OLD_16_1_11 -> "N0"
                    TamerVersions.Generation.MID_16_1_12 -> "N0"
                    TamerVersions.Generation.MODERN_16_1_13 -> "S0"
                },
                1, "联搜装载数据清洗",
            ),
            task(
                "market-tamer:srad.comm.O0", COMM_ASS_ADAPTER,
                when (gen) {
                    TamerVersions.Generation.OLD_16_1_11 -> "O0"
                    TamerVersions.Generation.MID_16_1_12 -> "O0"
                    TamerVersions.Generation.MODERN_16_1_13 -> "T0"
                },
                2, "联搜装载数据清洗",
            ),
            task(
                "market-tamer:srad.comm.n1", COMM_ASS_ADAPTER,
                when (gen) {
                    TamerVersions.Generation.OLD_16_1_11 -> "n1"
                    TamerVersions.Generation.MID_16_1_12 -> "p1"
                    TamerVersions.Generation.MODERN_16_1_13 -> "u1"
                },
                3, "联搜装载数据清洗",
            ),
        )
        val session = MountEngine.open(
            "TamerSearchAdHooks", packageName, param.applicationInfo.sourceDir,
            FeatureCatalog.baselineVersionOf(packageName), RemoteConfig,
        )
        session.attemptMount(pending, module, param.defaultClassLoader) { t ->
            session.mount(t, module, param.defaultClassLoader) { chain ->
                val list = chain.args.getOrNull(0) as? MutableList<Any?>
                if (list == null) {
                    chain.proceed()
                } else {
                    runCatching {
                        val it = list.iterator()
                        var removed = 0
                        while (it.hasNext()) {
                            val item = it.next() ?: continue
                            val drop = (boothOn && TamerUtil.className(item) == BOOTH_BEAN) ||
                                (mustOn && titleOf(item)?.contains("装机必备") == true)
                            if (drop) {
                                it.remove()
                                removed++
                            }
                        }
                        if (removed > 0) session.judge(module, t, "market-tamer", "搜索广告已清 $removed 项")
                    }.getOrElse {
                        module.log(android.util.Log.WARN, MountEngine.TAG, "market-tamer 搜索清洗异常（已吞）: ${it.message}")
                    }
                    chain.proceed()
                }
            }
        }
    }

    /** tamer 取 title：getTitleName()/getDynamicTitle() 非空 String。 */
    private fun titleOf(item: Any): String? =
        callMethod(item, "getTitleName") as? String ?: callMethod(item, "getDynamicTitle") as? String
}
