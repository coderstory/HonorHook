package top.honorhook.xposed.target.appmarket

import io.github.libxposed.api.XposedModule
import io.github.libxposed.api.XposedModuleInterface
import top.honorhook.FeatureCatalog
import top.honorhook.xposed.core.MountEngine
import top.honorhook.xposed.core.MountSession
import top.honorhook.xposed.data.RemoteConfig
import top.honorhook.xposed.target.TargetHook
import top.honorhook.xposed.target.logDisabled
import io.github.libxposed.api.XposedInterface
import top.honorhook.xposed.target.appmarket.TamerUtil.callMethod
import top.honorhook.xposed.target.appmarket.TamerUtil.readField
import java.util.concurrent.atomic.AtomicInteger

/**
 * 底部页签裁剪（tamer 1.4.11 TabStripper 移植，2026-11-19）。
 *
 * 16.1.13.301（2026-12-16 补证）：MainFrameFragmentTemp$a 已成空壳；真正装配底栏菜单的是
 * MainFrameFragmentTemp.renderFrameData(pageList, firstPageIds, bottomSelectorDrawables,
 * animResources, pageFragments)，它在 pageList 上逐个 c.A(drawable, pageName) 添加入口。
 * 13.301 改挂回调类 MainFrameFragmentTemp$d#j(List) 与 #d(6)（p29.a.onRenderStart/onRenderEnd）：
 * j 在写 pageInfoList 前过滤，d 在 renderFrameData 前同步裁剪 pageList/drawables/animResources/
 * pageFragments（firstPageIds 不是平行数组，不动），保证菜单与 switchFragment 索引一致。
 * 注意 MainFrameViewModel#D(List) 只是 loadNavItemIcons 图标预加载，不是页定义过滤；MenuItem.isVisible
 * 对这种自绘底栏无效（BottomNavigationItemView 不读 isVisible）。
 * ≤16.1.12.303 仍走旧的 $a.g 数据源 + BO/T0/d 直挂。旧路径：d(≥6) 平行数组同步裁剪；g(≥2) List 直接删。
 * 规则：新版（≥16.1.13.301）只看合并开关 `KEY_MARKET_PURIFY_TABS`，游戏=pageType 6 / name 或 text "游戏"，
 * 排行榜=pageType 8 / name 或 text "排行榜"；旧版保留 HEAD 的三键规则（tab_game/tab_apps/tab_qiangxian）。
 * 版本读不到时按旧版挂（TamerVersions.isLegacy），不盲挂新的 R8 名。
 */
object TamerTabStripper : TargetHook {

    override val packageName = "com.hihonor.appmarket"

    private const val ANCHOR = "com.hihonor.appmarket.main.frame.fragments.MainFrameFragmentTemp\$a"

    /** 裁剪后的存活页签数（i() 用它改默认下标）。 */
    private val keptCount = AtomicInteger(-1)

    private fun ruleOn(key: String) = RemoteConfig.isEnabled(key)

    /** 页签命中规则即删（规则读远端开关，每次现取——本地 prefs 读廉价，且 BO getter 是高频口）。 */
    private fun isBlockedPage(page: Any?, legacy: Boolean): Boolean = runCatching {
        val type = (callMethod(page, "getPageType") ?: readField(page, "pageType")) as? Int
        val name = (callMethod(page, "getPageName") ?: readField(page, "pageName"))?.toString()
        // T0 路的元素是 BottomNavItemVO（jadx 实证：yu1.l(List<BottomNavItemVO>)，无 pageName，
        // 只有 text/pageType/index/showBig）；22:53 会话实证 VO 上 methods 里查不到 getText
        // （R8 改写），必须字段直读 text——text 即页签标题
        val text = (callMethod(page, "getText") ?: readField(page, "text"))?.toString()
        if (legacy) {
            (ruleOn(FeatureCatalog.KEY_MARKET_PURIFY_TAB_GAME) && (type == 6 || name == "游戏" || text == "游戏")) ||
                (ruleOn(FeatureCatalog.KEY_MARKET_PURIFY_TAB_APPS) && (type == 7 || name == "应用" || text == "应用")) ||
                (ruleOn(FeatureCatalog.KEY_MARKET_PURIFY_TAB_QIANGXIAN) &&
                    (name?.contains("抢鲜") == true || text?.contains("抢鲜") == true))
        } else {
            ruleOn(FeatureCatalog.KEY_MARKET_PURIFY_TABS) &&
                (type == 6 || type == 8 || name == "游戏" || text == "游戏" ||
                    name == "排行榜" || text == "排行榜")
        }
    }.getOrDefault(false)

    override fun install(module: XposedModule, param: XposedModuleInterface.PackageLoadedParam) {
        val legacy = TamerVersions.isLegacy(
            module, param.applicationInfo.sourceDir, packageName, "TamerTabStripper",
        )
        // 旧版沿用 HEAD 的三键规则（tab_game/tab_apps/tab_qiangxian）；新版只认合并后的 TABS。
        val blkTabs = if (legacy) {
            ruleOn(FeatureCatalog.KEY_MARKET_PURIFY_TAB_GAME) ||
                ruleOn(FeatureCatalog.KEY_MARKET_PURIFY_TAB_APPS) ||
                ruleOn(FeatureCatalog.KEY_MARKET_PURIFY_TAB_QIANGXIAN)
        } else {
            ruleOn(FeatureCatalog.KEY_MARKET_PURIFY_TABS)
        }
        if (!blkTabs) {
            logDisabled(
                module,
                if (legacy) FeatureCatalog.KEY_MARKET_PURIFY_TAB_GAME else FeatureCatalog.KEY_MARKET_PURIFY_TABS,
                "TamerTabStripper",
            )
            return
        }

        // 2026-11-19 页签收敛复盘（docs/retro-2026-11-19-tamer-tab.md）：16.1.11 的页签渲染有
        // 两条独立链——①$a.d 四平行列表装配路 ②T0 LiveData 路，都终结于逐项添加入口（A/K）。
        // 旧版曾挂 A/K sink 做标题兜底；2026-12-16 实证自绘底栏不读 MenuItem.isVisible，sink 已移除。
        // pending 表曾挂 d/i/vmB/vmF/j 五点：挂载报 OK 但回调零执行（MountEngine 对 $a 类方法的
        // 派发坑，tab.d/tab.t0 双实证），且 BO getter 证实 vm 路不在渲染链上。收敛后只保留：
        // g（tamer 原点，仍会触发，顺带绑定 BO）、直挂 t0direct/ddirect（数据层），供旧版使用。
        // 版本分发：13.301 起底栏由 MainFrameFragmentTemp$d 回调在 renderFrameData 前装配，
        // 旧版才用 $a.g；TamerVersions 读不到版本时按旧版挂（不盲挂新 R8 名）。
        val pending = if (!legacy) {
            listOf(
                MountEngine.SimpleTask(
                    id = "market-tamer:tab.j",
                    className = "com.hihonor.appmarket.main.frame.fragments.MainFrameFragmentTemp\$d",
                    methodName = "j", paramCount = 1, returnType = "void",
                    description = "13.301 页列表过滤（MainFrameFragmentTemp\$d#j(List)）",
                ),
                MountEngine.SimpleTask(
                    id = "market-tamer:tab.d6",
                    className = "com.hihonor.appmarket.main.frame.fragments.MainFrameFragmentTemp\$d",
                    methodName = "d", paramCount = 6, returnType = "void",
                    description = "13.301 页签数据对齐过滤（MainFrameFragmentTemp\$d#d）",
                ),
                MountEngine.SimpleTask(
                    id = "market-tamer:tab.c",
                    className = "com.hihonor.appmarket.main.frame.fragments.MainFrameFragmentTemp\$d",
                    methodName = "c", paramCount = 3, returnType = "void",
                    description = "13.301 动态替换页过滤（MainFrameFragmentTemp\$d#c）",
                ),
            )
        } else {
            listOf(
                MountEngine.SimpleTask(
                    id = "market-tamer:tab.g", className = ANCHOR, methodName = "g", paramCount = 2,
                    returnType = "void", description = "底部页签 List 直接删（MainFrameFragmentTemp\$a#g）",
                ),
            )
        }
        val session = MountEngine.open(
            "TamerTabStripper", packageName, param.applicationInfo.sourceDir,
            FeatureCatalog.baselineVersionOf(packageName), RemoteConfig,
        )
        session.attemptMount(pending, module, param.defaultClassLoader) { t ->
            session.mount(t, module, param.defaultClassLoader) { chain ->
                runCatching {
                    when (t.id) {
                        "market-tamer:tab.j" -> {
                            val args = chain.args?.toTypedArray() ?: return@runCatching chain.proceed()
                            val pages = args.getOrNull(0) as? List<*> ?: return@runCatching chain.proceed()
                            val keep = filterPages(pages, legacy)
                            if (keep == null) {
                                chain.proceed()
                            } else {
                                val removed = pages.size - keep.size
                                keptCount.set(keep.size)
                                module.log(android.util.Log.INFO, MountEngine.TAG,
                                    "market-tamer j 页列表过滤 $removed 项（余 ${keep.size}）")
                                session.judge(module, t, "market-tamer", "j 页列表删 $removed 项")
                                chain.proceedWith(chain.thisObject, arrayOf(keep))
                            }
                        }
                        "market-tamer:tab.d6" -> {
                            val args = chain.args?.toTypedArray() ?: return@runCatching chain.proceed()
                            val pages = args.getOrNull(1) as? List<*> ?: return@runCatching chain.proceed()
                            val drawables = args.getOrNull(3) as? List<*>
                            val anims = args.getOrNull(4) as? IntArray
                            val fragments = args.getOrNull(5) as? List<*>
                            if (drawables == null || anims == null || fragments == null ||
                                drawables.size != pages.size || anims.size != pages.size ||
                                fragments.size != pages.size
                            ) {
                                module.log(android.util.Log.WARN, MountEngine.TAG,
                                    "market-tamer d6 平行数组长度不齐，跳过裁剪: pages=${pages.size} " +
                                        "drawables=${drawables?.size} anim=${anims?.size} frag=${fragments?.size}")
                                chain.proceed()
                            } else {
                                val drop = pages.map { isBlockedPage(it, legacy) }
                                val removed = drop.count { it }
                                if (removed == 0 || removed == pages.size) {
                                    chain.proceed()
                                } else {
                                    val keep = pages.indices.filter { !drop[it] }
                                    args[1] = keep.map { pages[it] }
                                    args[3] = keep.map { drawables[it] }
                                    args[4] = IntArray(keep.size) { k -> anims[keep[k]] }
                                    args[5] = keep.map { fragments[it] }
                                    keptCount.set(keep.size)
                                    module.log(android.util.Log.INFO, MountEngine.TAG,
                                        "market-tamer d6 页签 ${pages.size}→${keep.size}")
                                    session.judge(module, t, "market-tamer", "d6 页签删 $removed 项")
                                    chain.proceedWith(chain.thisObject, args)
                                }
                            }
                        }
                        "market-tamer:tab.c" -> {
                            val page = chain.args?.getOrNull(2)
                            if (page != null && isBlockedPage(page, legacy)) {
                                module.log(android.util.Log.INFO, MountEngine.TAG,
                                    "market-tamer c 跳过被禁动态替换页")
                                null
                            } else {
                                chain.proceed()
                            }
                        }
                        "market-tamer:tab.g" -> {
                            val args = chain.args?.toTypedArray() ?: return@runCatching chain.proceed()
                            // tamer bindFrameBoHooks：页签 UI 读的是 frameData BO（ui4）的 List getter，
                            // 只删 g 的入参 List 不影响渲染 —— 首次进入时按 BO 类动态找 getter/setter 补挂
                            args.getOrNull(0)?.let { bindFrameBo(module, it.javaClass) }
                            val pages = args.getOrNull(1) as? MutableList<Any?> ?: return@runCatching chain.proceed()
                            val it = pages.iterator()
                            var removed = 0
                            while (it.hasNext()) {
                                val p = it.next()
                                if (isBlockedPage(p, legacy)) {
                                    it.remove()
                                    removed++
                                }
                            }
                            if (removed > 0) keptCount.set(pages.size)
                            if (removed > 0) session.judge(module, t, "market-tamer", "菜单删 $removed 项")
                            chain.proceed()
                        }
                    }
                }.getOrElse {
                    module.log(android.util.Log.WARN, MountEngine.TAG, "market-tamer tab 裁剪异常（已吞，放行原方法）: ${it.message}")
                    chain.proceed()
                }
            }
        }
    }

    /** BO 类的 List getter/setter 名（一次绑定，留审计）。 */
    @Volatile private var boGetter: String? = null
    @Volatile private var boSetter: String? = null
    @Volatile private var boBound = false
    private val boLock = Any()

    /**
     * tamer TabStripper.bindFrameBoHooks 移植（2026-11-19，g 分支补抄漏项）：
     * 页签数据真正的读写口是 frameData BO（ui4）的无参 List getter 与单 List 参 setter。
     * 16.1.11.302 上 g 只删了装配入参，UI 仍从 BO getter 读到原始 5 页签 ⇒「删了但还显示」。
     * 这里按 tamer 的动态签名法（0 参返 List = getter；1 参收 List = setter）用原始 module.hook 直挂
     * （绕过 MountEngine 统一闸门：类/方法名运行期才能确定，无法进 pending 表）。
     */
    private fun bindFrameBo(module: XposedModule, boClass: Class<*>) {
        if (boBound) return
        synchronized(boLock) {
            if (boBound) return
            runCatching { TamerTabStripper.installNavProbesOnce(module, boClass.classLoader) }
            val getter = boClass.declaredMethods.firstOrNull {
                it.parameterTypes.isEmpty() && kotlin.runCatching { List::class.java.isAssignableFrom(it.returnType) }.getOrDefault(false)
            }
            val setter = boClass.declaredMethods.firstOrNull {
                it.parameterTypes.size == 1 && kotlin.runCatching { List::class.java.isAssignableFrom(it.parameterTypes[0]) }.getOrDefault(false)
            }
            val getterName = getter?.name
            val setterName = setter?.name
            module.log(android.util.Log.INFO, MountEngine.TAG,
                "market-tamer frame-bo=${boClass.name} read=$getterName write=$setterName")
            runCatching {
                setter?.let { m ->
                    module.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .setId("market-tamer:tab.bo.W")
                        .intercept { chain ->
                            runCatching {
                                val list = chain.args?.getOrNull(0) as? List<*>
                                    ?: return@intercept chain.proceed()
                                val filtered = filterPages(list, true)
                                if (filtered != null) {
                                    keptCount.set(filtered.size)
                                    module.log(android.util.Log.INFO, MountEngine.TAG,
                                        "market-tamer tab BO setter 过滤 ${list.size}→${filtered.size}")
                                    chain.proceedWith(chain.thisObject, arrayOf(filtered))
                                } else chain.proceed()
                            }.getOrElse { chain.proceed() }
                        }
                }
                getter?.let { m ->
                    module.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .setId("market-tamer:tab.bo.R")
                        .intercept { chain ->
                            runCatching {
                                val result = chain.proceed()
                                val list = result as? List<*>
                                    ?: return@intercept result
                                val filtered = filterPages(list, true)
                                if (filtered != null) {
                                    keptCount.set(filtered.size)
                                    module.log(android.util.Log.INFO, MountEngine.TAG,
                                        "market-tamer tab BO getter 过滤 ${list.size}→${filtered.size}")
                                    filtered
                                } else result
                            }.getOrElse { it.printStackTrace(); null }
                        }
                }
            }.onFailure {
                module.log(android.util.Log.WARN, MountEngine.TAG, "market-tamer frame-bo 绑定失败（已吞）: ${it.message}")
            }
            boBound = true
        }
    }


    private var navProbeBound = false
    private val navProbeLock = Any()

    // T0 直挂：旧版（≤16.1.12.303）可见页签条数据源 T0→yu1.l/n→AgHwBottomNav.K；
    // 13.301 已改走 MainFrameFragmentTemp$d，这里只保留旧版路径。


    fun installNavProbesOnce(module: XposedModule, loader: ClassLoader) {
        if (navProbeBound) return
        synchronized(navProbeLock) {
            if (navProbeBound) return
            val boLoader = loader
            // T0 直挂（绕开 MountEngine 派发——pending 表那条 t0 挂上却从不进分支，59a8 会话实证
            // K 仍收到 5 项且无任何 t0 日志；这里独立 hook + 全量诊断日志一次到位）
            runCatching {
                loader.loadClass("com.hihonor.appmarket.main.frame.fragments.MainFrameFragmentTemp")
                    .declaredMethods.filter { it.name == "T0" && it.parameterTypes.size == 2 }
                    .forEach { m ->
                        module.hook(m)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .setId("market-tamer:tab.t0direct")
                            .intercept { chain ->
                                val args = chain.args?.toTypedArray()
                                runCatching {
                                    val pages = args?.getOrNull(1) as? List<Any?>
                                    if (pages != null) {
                                        val kept = pages.filter { !isBlockedPage(it, true) }
                                        val removed = pages.size - kept.size
                                        if (removed > 0) {
                                            keptCount.set(kept.size)
                                            args?.set(1, kept)
                                            module.log(android.util.Log.INFO, MountEngine.TAG,
                                                "market-tamer t0direct 删 $removed 项（余 ${kept.size}）")
                                        }
                                    }
                                }
                                chain.proceed(args ?: emptyArray())
                            }
                    }
            }.onFailure {
                module.log(android.util.Log.INFO, MountEngine.TAG,
                    "market-tamer navprobe 注册失败: ${it.message}")
            }
            // d 直挂（$a.d 六参：菜单/Fragment/图标/统计平行数组的统一交付点）。
            // 2026-11-20 真机症状：只滤菜单不滤 Fragment 数组 → 点「我的」实际打开「游戏」
            // （可见下标对上未过滤的 Fragment 下标错位）。必须在此做同索引一致删除，
            // 让所有下游读到同一份过滤后的数据——tamer v3 同款修法（其源码 v1 教训注释）。
            runCatching {
                loader.loadClass(ANCHOR).declaredMethods
                    .filter { it.name == "d" && it.parameterTypes.size == 6 }
                    .forEach { m ->
                        module.hook(m)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .setId("market-tamer:tab.ddirect")
                            .intercept { chain ->
                                val args = chain.args?.toTypedArray()
                                    ?: return@intercept chain.proceed()
                                runCatching {
                                    val pages = args.getOrNull(1) as? List<Any?>
                                    if (pages != null && pages.size > 1) {
                                        val drop = pages.map { isBlockedPage(it, true) || opaqueName(it?.toString(), true) }
                                        val removed = drop.count { it }
                                        if (removed > 0 && removed < pages.size) {
                                            val keep = pages.indices.filter { !drop[it] }
                                            args[1] = keep.map { pages[it] }
                                            (args.getOrNull(2) as? List<*>)?.takeIf { it.size == pages.size }
                                                ?.let { args[2] = keep.map { i -> it[i] } }
                                            (args.getOrNull(3) as? List<*>)?.takeIf { it.size == pages.size }
                                                ?.let { args[3] = keep.map { i -> it[i] } }
                                            (args.getOrNull(4) as? IntArray)?.takeIf { it.size == pages.size }
                                                ?.let { arr -> args[4] = IntArray(keep.size) { k -> arr[keep[k]] } }
                                            (args.getOrNull(5) as? List<*>)?.takeIf { it.size == pages.size }
                                                ?.let { args[5] = keep.map { i -> it[i] } }
                                            keptCount.set(keep.size)
                                            module.log(android.util.Log.INFO, MountEngine.TAG,
                                                "market-tamer ddirect 页签 ${pages.size}→${keep.size}")
                                        }
                                    }
                                }
                                chain.proceedWith(chain.thisObject, args)
                            }
                    }
            }.onFailure {
                module.log(android.util.Log.WARN, MountEngine.TAG, "market-tamer ddirect reg fail: ${it.message}")
            }
            // 市场进程冷启动会把 Settings.System 的 accelerometer_rotation 写成 1
            // （23:22 实测：值 0 → 冷启动 → 12s 后变 1），全局自动旋转被它打开——
            // 拦掉该键的非 0 写入（写 0 放行）
            runCatching {
                val sysCls = loader.loadClass("android.provider.Settings\$System")
                val rotKey = sysCls.getDeclaredField("ACCELEROMETER_ROTATION").get(null).toString()
                sysCls.declaredMethods.filter {
                    (it.name == "putInt" || it.name == "putIntForUser" || it.name == "putString" ||
                        it.name == "putStringForUser") && it.parameterTypes.size >= 3 &&
                        it.parameterTypes[1] == String::class.java
                }.forEach { m ->
                    module.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .setId("market-tamer:rotblock")
                        .intercept { chain ->
                            val key = chain.args?.getOrNull(1)?.toString()
                            if (key == rotKey && chain.args != null && chain.args.size >= 3 &&
                                chain.args[2]?.toString() != "0"
                            ) {
                                runCatching {
                                    module.log(android.util.Log.INFO, MountEngine.TAG,
                                        "market-tamer rotblock 拦截自动旋转写入 (${m.name})")
                                }
                                return@intercept null // void 方法
                            }
                            chain.proceed()
                        }
                }
            }.onFailure {
                module.log(android.util.Log.WARN, MountEngine.TAG,
                    "market-tamer rotblock 注册失败: ${it.message}")
            }
            navProbeBound = true
        }
    }

    /** 过滤页签列表；无需删或删空时返 null（放行原值，防宿主假定至少一页）。 */
    private fun filterPages(list: List<*>, legacy: Boolean): MutableList<Any?>? {
        if (list.isEmpty()) return null
        val out = ArrayList<Any?>(list.size)
        var removed = 0
        for (p in list) if (!isBlockedPage(p, legacy)) out.add(p) else removed++
        return if (removed > 0 && out.isNotEmpty()) out else null
    }

    /** 元素 toString（标题串等非 BO 元素）按页签名匹配——d 路平行列表装的是标题/Fragment */
    private fun opaqueName(s: String?, legacy: Boolean): Boolean {
        if (s == null) return false
        return if (legacy) {
            (RemoteConfig.isEnabled(FeatureCatalog.KEY_MARKET_PURIFY_TAB_GAME) && s.contains("游戏")) ||
                (RemoteConfig.isEnabled(FeatureCatalog.KEY_MARKET_PURIFY_TAB_APPS) && s.contains("应用")) ||
                (RemoteConfig.isEnabled(FeatureCatalog.KEY_MARKET_PURIFY_TAB_QIANGXIAN) && s.contains("抢鲜"))
        } else {
            RemoteConfig.isEnabled(FeatureCatalog.KEY_MARKET_PURIFY_TABS) &&
                (s.contains("游戏") || s.contains("排行榜"))
        }
    }
}
