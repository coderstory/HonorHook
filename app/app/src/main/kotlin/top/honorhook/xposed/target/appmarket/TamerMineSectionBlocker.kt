package top.honorhook.xposed.target.appmarket

import android.view.View
import io.github.libxposed.api.XposedModule
import io.github.libxposed.api.XposedModuleInterface
import top.honorhook.FeatureCatalog
import top.honorhook.xposed.core.MountEngine
import top.honorhook.xposed.data.RemoteConfig
import top.honorhook.xposed.target.TargetHook
import top.honorhook.xposed.target.logDisabled
import top.honorhook.xposed.target.appmarket.TamerUtil.readField

/**
 * 「我的」页区块隐藏（tamer MineSectionBlocker 移植；2026-11-20 按 16.1.11.302 重适配）。
 *
 * 16.1.13.301 改版事实（2026-12-16 MT MCP outline/smaliq）：
 * - Fragment/Adapter 类仍存在，但 adapter 被 R8 改名/挪到 `mine.adapter.a`
 *   （.source "MarketManageTopAdapter.kt"，不是删除）；装配模型也随版本换名：
 *   构造器吃 (MarketManageFragment, MarketManageFragment, Z, Z, rz0)，模型列表字段是 g（ArrayList，
 *   旧 11.302 的 f 现在装 rz0），viewType 2003/2004/2005/2006/2007/2009/2010 仍是各卡；
 *   常用服务卡模型类简单名 = tu8（旧 qo6），云控补剔方法 = u0(Ltu8;)V（旧 p0）。
 * - 13.301 adapter 另有 `onBindViewHolder(holder,int,List)` payload 重载；只挂 2 参会让
 *   局部刷新（payload 重绑）漏过隐藏，只能等 600ms sweep 兜底，表现为「卡片先显示后隐藏」。
 * - 16.1.12.303 及以前（TamerVersions.isLegacy）继续使用旧坐标与旧隐藏行为：
 *   MarketManageTopAdapter / p0 / 字段 f / qo6；隐藏整卡（hideCardOf）。
 * - 签到按钮 = com.hihonor.appmarket.widgets.SignInActivityButton（未混淆），配置下发
 *   b(MyPageActivityLoginConfigVO) / c()。
 *
 * 挂载点（MountEngine 派发）：
 * - adapter.<init>(Fragment,Fragment,Z,Z,rz0) after：按 services 开关从模型列表剔除服务卡模型。
 * - adapter.onBindViewHolder(holder,int)（+13.301 的 3 参重载）after：按文本隐藏（13.301：
 *   只藏安全检测/清理加速所在行，保留同卡「应用更新」；旧版：整卡隐藏）。
 * - SignInActivityButton#b(1参)/#c(0参) after：签到开关开 → 按钮本体 GONE。
 * - sweep 三入口（MarketManageFragment，未混淆）：文案兜底（滑一滑/签到残余/三卡）。
 */
object TamerMineSectionBlocker : TargetHook {

    override val packageName = "com.hihonor.appmarket"

    private const val PKG = "com.hihonor.appmarket"
    // 16.1.13.301：MarketManageTopAdapter 被 R8 改名为 mine.adapter.a（.source 同名）。
    private const val ADAPTER_CLS = "$PKG.mine.adapter.a"
    private const val LEGACY_ADAPTER_CLS = "$PKG.mine.adapter.MarketManageTopAdapter"
    private const val FRAGMENT_CLS = "$PKG.mine.MarketManageFragment"
    private const val SIGNIN_CLS = "$PKG.widgets.SignInActivityButton"
    private val SWEEP_DELAYS = longArrayOf(600, 1500, 3000, 5000)

    private fun on(key: String) = RemoteConfig.isEnabled(key)

    override fun install(module: XposedModule, param: XposedModuleInterface.PackageLoadedParam) {
        val legacy = TamerVersions.isLegacy(
            module, param.applicationInfo.sourceDir, packageName, "TamerMineSectionBlocker",
        )
        val adapterCls = if (legacy) LEGACY_ADAPTER_CLS else ADAPTER_CLS
        val listField = if (legacy) "f" else "g"
        val servicesModel = if (legacy) "qo6" else "tu8"
        val clean = on(FeatureCatalog.KEY_MARKET_PURIFY_MINE_CLEAN)
        val safety = on(FeatureCatalog.KEY_MARKET_PURIFY_MINE_SAFETY)
        val services = on(FeatureCatalog.KEY_MARKET_PURIFY_MINE_SERVICES)
        val signin = on(FeatureCatalog.KEY_MARKET_PURIFY_MINE_SIGNIN)
        val slide = on(FeatureCatalog.KEY_MARKET_PURIFY_MINE_SLIDE)
        val feedLoading = on(FeatureCatalog.KEY_MARKET_PURIFY_MINE_FEED)
        if (!clean && !safety && !services && !signin && !slide && !feedLoading) {
            logDisabled(module, FeatureCatalog.KEY_MARKET_PURIFY_MINE_SIGNIN, "TamerMineSectionBlocker")
            return
        }

        // 服务八宫格卡（旧 qo6 / 新 tu8，viewType 2004）只随 services 开关剔除——不再掺 feedLoading：
        // feedLoading 的骨架转圈走 sweep 文本兜底（L193 正在加载/加载中），两开关语义必须独立
        // （2026-11-20 核对：services||feedLoading 导致服务卡默认被剔、关 services 无法恢复）。
        val dropServices = services

        val session = MountEngine.open(
            "TamerMineSectionBlocker", packageName, param.applicationInfo.sourceDir,
            FeatureCatalog.baselineVersionOf(packageName), RemoteConfig,
        )
        val loader = param.defaultClassLoader
        val pending = mutableListOf<MountEngine.SimpleTask>()

        if (dropServices || clean || safety) {
            pending += listOf(
                MountEngine.SimpleTask(
                    id = "market-tamer:mine.init", className = adapterCls, methodName = "<init>",
                    paramCount = 5, returnType = "void",
                    description = "「我的」卡列表装配后剔除（服务八宫格含骨架转圈）",
                ),
                MountEngine.SimpleTask(
                    id = "market-tamer:mine.cloud", className = adapterCls,
                    methodName = if (legacy) "p0" else "u0",
                    paramCount = 1, returnType = "void",
                    description = "云控常用服务到达后补剔（服务八宫格）",
                ),
                MountEngine.SimpleTask(
                    id = "market-tamer:mine.bind", className = adapterCls, methodName = "onBindViewHolder",
                    paramCount = 2, returnType = "void",
                    description = "卡渲染后按文本隐藏子块（安全检测/清理加速，保留同卡应用更新）",
                ),
            )
            if (!legacy) {
                pending += MountEngine.SimpleTask(
                    id = "market-tamer:mine.bind3", className = adapterCls, methodName = "onBindViewHolder",
                    paramCount = 3, returnType = "void",
                    description = "payload 局部刷新后同样隐藏（防清理加速卡片闪现）",
                )
            }
        }
        if (signin) {
            pending += listOf(
                MountEngine.SimpleTask(
                    id = "market-tamer:mine.signinCfg", className = SIGNIN_CLS, methodName = "b",
                    paramCount = 1, returnType = "void", description = "签到按钮配置下发后隐藏",
                ),
                MountEngine.SimpleTask(
                    id = "market-tamer:mine.signinSelf", className = SIGNIN_CLS, methodName = "c",
                    paramCount = 0, returnType = "void", description = "签到按钮自渲染后隐藏",
                ),
            )
        }
        // 13.301 sweep：任一「我的」开关开就挂（新增的服务/清理/安全卡也兜底）；
        // 旧版保持 HEAD 条件（只跟 signin/slide/feedLoading 挂），不改变旧版挂载数。
        if (!legacy || slide || signin || feedLoading) {
            pending += listOf(
                MountEngine.SimpleTask(
                    id = "market-tamer:mine.sweep", className = FRAGMENT_CLS, methodName = "onResume",
                    paramCount = 0, returnType = "void", description = "「我的」页可见后延时扫文本隐藏",
                ),
                MountEngine.SimpleTask(
                    id = "market-tamer:mine.sweepHidden", className = FRAGMENT_CLS, methodName = "onHiddenChanged",
                    paramCount = 1, returnType = "void", description = "「我的」页 tab 切回可见后 sweep",
                ),
                MountEngine.SimpleTask(
                    id = "market-tamer:mine.sweepCreated", className = FRAGMENT_CLS, methodName = "onViewCreated",
                    paramCount = 2, returnType = "void", description = "「我的」页首次创建后 sweep",
                ),
            )
        }
        if (pending.isEmpty()) return

        session.attemptMount(pending, module, loader) { t ->
            session.mount(t, module, loader) { chain ->
                runCatching {
                    when (t.id) {
                        "market-tamer:mine.init", "market-tamer:mine.cloud" -> {
                            chain.proceed()
                            val adapter = chain.thisObject
                            val list = readField(adapter, listField) as? MutableList<Any?>
                            if (list != null) {
                                val before = list.size
                                list.removeAll { item ->
                                    dropServices && item?.javaClass?.simpleName == servicesModel
                                }
                                if (list.size != before) {
                                    module.log(
                                        android.util.Log.INFO, MountEngine.TAG,
                                        "market-tamer mine 卡剔除 ${before}→${list.size}（${t.id}）",
                                    )
                                }
                            }
                        }
                        "market-tamer:mine.bind", "market-tamer:mine.bind3" -> {
                            chain.proceed()
                            val holder = chain.args?.getOrNull(0) ?: return@mount null
                            val view = TamerUtil.readField(holder, "itemView") as? View
                                ?: return@mount null
                            if (legacy) {
                                val vt = TamerUtil.callMethod(holder, "getItemViewType") as? Int
                                // 旧版只处理含安全检测/清理加速的卡（2007 旧核心卡 / 2009·2010 新双卡），整卡隐藏
                                if (vt == 2007 || vt == 2009 || vt == 2010) {
                                    hideByText(view, "安全检测", safety, wholeCard = true)
                                    hideByText(view, "清理加速", clean, wholeCard = true)
                                }
                            } else {
                                // 13.301：payload 重绑也走这里；不按 viewType 门控，所有 holder 都扫一遍
                                hideByText(view, "安全检测", safety, wholeCard = false)
                                hideByText(view, "清理加速", clean, wholeCard = false)
                            }
                        }
                        "market-tamer:mine.signinCfg", "market-tamer:mine.signinSelf" -> {
                            chain.proceed()
                            (chain.thisObject as? View)?.takeIf { it.visibility != View.GONE }?.visibility = View.GONE
                        }
                        else -> {
                            // sweep 三入口共用延时逻辑（onHiddenChanged 仅 hidden=false 即变可见时扫）
                            val visible = t.id != "market-tamer:mine.sweepHidden" || chain.args.getOrNull(0) == false
                            chain.proceed()
                            if (visible) {
                                val frag = chain.thisObject
                                val handler = android.os.Handler(android.os.Looper.getMainLooper())
                                for (d in SWEEP_DELAYS) {
                                    handler.postDelayed({
                                        runCatching {
                                            sweep(
                                                frag, signin, slide, feedLoading, clean, safety,
                                                dropServices, legacy,
                                            )
                                        }
                                    }, d)
                                }
                            }
                        }
                    }
                }.getOrElse {
                    module.log(android.util.Log.WARN, MountEngine.TAG, "market-tamer mine 异常（已吞）: ${it.message}")
                    chain.proceed()
                }
                null
            }
        }
    }

    // —— 文本兜底 sweep（滑动引导/签到残余） ——

    /** 卡内按标题文本定位子块隐藏；13.301 只藏可点击行（保留同卡「应用更新」），旧版整卡隐藏。 */
    private fun hideByText(root: View, title: String, on: Boolean, wholeCard: Boolean) {
        if (!on) return
        val texts = ArrayList<android.widget.TextView>()
        collectTexts(root, texts)
        texts.filter { it.text?.toString()?.contains(title) == true }.forEach {
            hideRowOf(it, wholeCard = wholeCard)
        }
    }

    private fun sweep(
        frag: Any?, signin: Boolean, slide: Boolean, feedLoading: Boolean,
        clean: Boolean, safety: Boolean, services: Boolean, legacy: Boolean,
    ) {
        val root = TamerUtil.callMethod(frag, "getView") as? View ?: return
        val texts = ArrayList<android.widget.TextView>()
        collectTexts(root, texts)
        for (tv in texts) {
            val s = tv.text?.toString() ?: continue
            val hit = (signin && s.contains("签到")) ||
                (slide && (s.contains("滑一滑") || s.contains("发现更多精彩"))) ||
                (feedLoading && (s.contains("正在加载") || s == "加载中…" || s == "加载中")) ||
                // 13.301：三张卡按文案兜底（adapter 已按新签名恢复 bind 路，sweep 防云控/新卡漏网）
                // 旧版不读这三项（HEAD 语义），保持原有行为。
                (!legacy && safety && s.contains("安全检测")) ||
                (!legacy && clean && s.contains("清理加速")) ||
                (!legacy && services && s.contains("常用服务"))
            if (!hit) continue
            // 旧版：HEAD 语义全部整卡隐藏；13.301 只有安全检测/清理加速是卡内条目（行级隐藏，
            // 保留同卡「应用更新」），签到/滑一滑/加载/常用服务仍整卡隐藏。
            val rowLevel = !legacy && (s.contains("安全检测") || s.contains("清理加速"))
            hideRowOf(tv, wholeCard = !rowLevel)
        }
    }

    private fun collectTexts(view: View, out: MutableList<android.widget.TextView>) {
        if (view is android.widget.TextView) {
            out.add(view)
        } else if (view is android.view.ViewGroup) {
            for (i in 0 until view.childCount) view.getChildAt(i)?.let { collectTexts(it, out) }
        }
    }

    /**
     * 只隐藏「标签所在的那一行」：向上找最近的可点击祖先（条目根），没有就退回父级。
     * 不能直接用 hideCardOf——13.301 的安全检测/清理加速与「应用更新」同卡，藏整卡会误伤兄弟项。
     */
    private fun hideRowOf(tv: android.widget.TextView, wholeCard: Boolean) {
        if (wholeCard) {
            hideCardOf(tv)
            return
        }
        var cur: View? = tv
        repeat(8) {
            val v = cur ?: return
            if (v.isClickable && v !== tv) {
                if (v.visibility != View.GONE) v.visibility = View.GONE
                return
            }
            cur = v.parent as? View
        }
        (tv.parent as? View)?.let { if (it.visibility != View.GONE) it.visibility = View.GONE }
    }

    /** 向上找 RecyclerView 父级，取其直接子层 hide；找不到退回直接父级。 */
    private fun hideCardOf(tv: android.widget.TextView) {
        var cur: View = tv
        var target: View? = null
        repeat(30) {
            val parent = cur.parent as? View ?: return
            if (parent.javaClass.name.contains("RecyclerView")) {
                target = cur
                return
            }
            cur = parent
        }
        val v = target ?: (tv.parent as? View) ?: tv
        if (v.visibility != View.GONE) v.visibility = View.GONE
    }
}
