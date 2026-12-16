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
import top.honorhook.xposed.target.appmarket.TamerUtil.readField

/**
 * 推荐信息流拦截（tamer 1.4.11 RecommendFeedBlocker 移植，2026-11-19）。
 *
 * mine_feed（默认开）/search_feed（默认开）/update_feed（默认开）/detail_rec（默认开）。
 * 手法：改数据源（请求层 setResult null / 应答层 args[0] 换空 BaseResp / adapter 入参置 null），
 * detail 走 ViewModel#h→null 后反射 postValue(BaseResult.Success(空 BaseResp)) 收口。
 * 日志判据只走 session.judge（MountEngine 按 task.id 节流），不再自建计数器。
 */
object TamerFeedHooks : TargetHook {

    override val packageName = "com.hihonor.appmarket"

    private const val PKG = "com.hihonor.appmarket"
    private const val MINE_VM = "$PKG.mine.viewmodel.MarketManageViewModel"
    private const val MINE_FRAG = "$PKG.mine.MarketManageFragment"
    private const val SEARCH_VM = "$PKG.search.model.SearchActivationViewModel"
    private const val SEARCH_FRAG = "$PKG.search.fragment.SearchActivationFragment"
    private const val SEARCH_ADAPTER = "$PKG.search.adapter.AssSearchActivationAdapter"
    private const val UPDATE_ACT = "$PKG.appupdate.UpdateManagerActivity"
    // 16.1.13.301（2026-12-16 MT MCP resource xref 0x7f0d038c + smaliq）：原
    // appupdate.adapter.DiscoverMoreAdapter 被 R8 改名/挪到根包 fo4（.source "DiscoverMoreAdapter.kt"，
    // 构造器吃 UpdateManagerActivity，getItemCount 恒 1）；布局绑定类 ItemDiscoverMoreLayoutBinding
    // 只是骨架，实际 inflate 走 R.layout。R8 名字跨版本会漂，新版本必须按 source/smali 重定位。
    private const val UPDATE_DISCOVER = "fo4"
    private const val OLD_UPDATE_DISCOVER = "$PKG.appupdate.adapter.DiscoverMoreAdapter"
    private const val DETAIL_VM = "$PKG.base.details.recommend.AppDetailRecommendViewModel"
    // 12.303（2026-11-30 MT MCP）：requestMiddle$1$1 从 AppDetailsActivity 搬进
    // com.hihonor.appmarket.app.details.controller.RecommendDataController（类内部类清单已无 requestMiddle）。
    private const val DETAIL_BRIDGE = "$PKG.app.details.controller.RecommendDataController\$requestMiddle\$1\$1"
    private const val OLD_DETAIL_BRIDGE = "$PKG.app.details.activity.AppDetailsActivity\$requestMiddle\$1\$1"
    private const val BASE_RESP = "$PKG.network.base.BaseResp"

    private fun task(id: String, cls: String, method: String, argc: Int, ret: String, desc: String) =
        MountEngine.SimpleTask(
            id = id, className = cls, methodName = method, paramCount = argc, returnType = ret,
            description = desc,
        )

    override fun install(module: XposedModule, param: XposedModuleInterface.PackageLoadedParam) {
        val pending = mutableListOf<MountEngine.SimpleTask>()
        val gen = TamerVersions.generation(
            module, param.applicationInfo.sourceDir, packageName, "TamerFeedHooks",
        )
        val legacy = gen != TamerVersions.Generation.MODERN_16_1_13

        // 16.1.13.301 漂移（2026-12-14 MT MCP outline，逐类核签名）：
        //  mine 请求 I→K(wg9,I,String,Z)→kotlinx.coroutines.s；mine 应答 q2→setRecommendResponseData(BaseResp,ZZZ)V
        //  search 请求 p→q(J,I,I,String,String,Continuation)Object；应答 F1→loadActivationData(BaseResp,List,Z,I,wy3)Object
        //  search adapter I1→N1(List,Z)V
        if (RemoteConfig.isEnabled(FeatureCatalog.KEY_MARKET_PURIFY_MINE_FEED)) {
            pending += listOf(
                // 12.303（2026-11-30 MT MCP）：请求源 I(MutableLiveData,I,String,Z) 未漂（锚串
                // realRequestRecommend）；应答汇 m2(BaseResp,Z,Z,Z) → q2(BaseResp,Z,Z,Z)（私有 final，
                // 体内含 "setRecommendResponseData isCoroutineOptimize=…" 锚串；m2 被复用为 m2()V 0 参）。
                // 16.1.11.302 旧注：MarketManageViewModel#I 由 void 改成返回 kotlinx.coroutines.s（即 Job 形态的
                // 启动器）——返 null = 根本没起协程，正是「请求源拦掉」的原意；但 returnType 必须写对，
                // 否则解析阶段就被判 miss（真机 6/9 的三点之一）。
                task(
                    "market-tamer:feed.mine.I", MINE_VM, if (legacy) "I" else "K", 4,
                    "kotlinx.coroutines.s", "我的推荐流请求源→null",
                ),
                task(
                    "market-tamer:feed.mine.m2", MINE_FRAG,
                    when (gen) {
                        TamerVersions.Generation.OLD_16_1_11 -> "m2"
                        TamerVersions.Generation.MID_16_1_12 -> "q2"
                        TamerVersions.Generation.MODERN_16_1_13 -> "setRecommendResponseData"
                    },
                    4, "void", "我的推荐流应答汇（args[0]=空 BaseResp）",
                ),
            )
        } else {
            logDisabled(module, FeatureCatalog.KEY_MARKET_PURIFY_MINE_FEED, "TamerFeedHooks")
        }
        if (RemoteConfig.isEnabled(FeatureCatalog.KEY_MARKET_PURIFY_SEARCH_FEED)) {
            pending += listOf(
                // 12.303（2026-11-30 MT MCP，out-1203/savm-full.smali.txt）：o 被复用为 o()J，请求源 = p
                // (J,I,I,String,String,Continuation)Object public final suspend（体=构造 AppRecommendationReq
                // →q(8 参私有)→SearchRepository.z retrofit Call）；应答处理器同形 v(BaseResp,List,Z,I,wz2)。
                // Fragment 侧 C1(5) → F1(BaseResp,List,Z,int,wz2)Object（C1 现为 C1()HotSearchInfoBtos）；
                // adapter G1(2) → I1(List,Z)V（G1 被复用为 G1()V 0 参）。
                task(
                    "market-tamer:feed.src.o", SEARCH_VM,
                    when (gen) {
                        TamerVersions.Generation.OLD_16_1_11 -> "o"
                        TamerVersions.Generation.MID_16_1_12 -> "p"
                        TamerVersions.Generation.MODERN_16_1_13 -> "q"
                    },
                    6, "java.lang.Object", "搜索推荐流请求源→BaseResp(errorCode=-1)",
                ),
                task(
                    "market-tamer:feed.src.C1", SEARCH_FRAG,
                    when (gen) {
                        TamerVersions.Generation.OLD_16_1_11 -> "C1"
                        TamerVersions.Generation.MID_16_1_12 -> "F1"
                        TamerVersions.Generation.MODERN_16_1_13 -> "loadActivationData"
                    },
                    5, "java.lang.Object", "搜索推荐流应答 args[0]=null",
                ),
                task(
                    "market-tamer:feed.src.G1", SEARCH_ADAPTER,
                    when (gen) {
                        TamerVersions.Generation.OLD_16_1_11 -> "G1"
                        TamerVersions.Generation.MID_16_1_12 -> "I1"
                        TamerVersions.Generation.MODERN_16_1_13 -> "N1"
                    },
                    2, "void", "搜索推荐 adapter 入参→null",
                ),
            )
        } else {
            logDisabled(module, FeatureCatalog.KEY_MARKET_PURIFY_SEARCH_FEED, "TamerFeedHooks")
        }
        if (RemoteConfig.isEnabled(FeatureCatalog.KEY_MARKET_PURIFY_UPDATE_FEED)) {
            pending += listOf(
                // setRecommendResponseData(3) 旧形已并入 access$ 点（suspend 化），不重复挂。
                // 16.1.11.302 实测返回 Object（suspend lambda；jadx appupdate/UpdateManagerActivity.java:731）。
                task("market-tamer:feed.upd.bridge", UPDATE_ACT, "access\$setRecommendResponseData", 4, "java.lang.Object", "更新页推荐 bridge args[1]=null"),
                task(
                    "market-tamer:feed.upd.discover",
                    if (legacy) OLD_UPDATE_DISCOVER else UPDATE_DISCOVER,
                    "getItemCount", 0, "int", "更新页「发现更多」卡 after→0",
                ),
            )
        } else {
            logDisabled(module, FeatureCatalog.KEY_MARKET_PURIFY_UPDATE_FEED, "TamerFeedHooks")
        }
        if (RemoteConfig.isEnabled(FeatureCatalog.KEY_MARKET_PURIFY_DETAIL_REC)) {
            pending += listOf(
                // 16.1.11.302 仅剩 h(11) 重载（h(12) 已消失）。
                // 16.1.11.302：AppDetailRecommendViewModel#h 由 void 改成返回 kotlinx.coroutines.s。
                task("market-tamer:feed.det.h", DETAIL_VM, "h", 11, "kotlinx.coroutines.s", "详情页推荐请求（11 参形态）→null+空 Success"),
                task(
                    "market-tamer:feed.det.bridge",
                    if (gen == TamerVersions.Generation.OLD_16_1_11) OLD_DETAIL_BRIDGE else DETAIL_BRIDGE,
                    "invokeSuspend", 1, "java.lang.Object", "详情页推荐协程桥→null+空 Success",
                ),
            )
        } else {
            logDisabled(module, FeatureCatalog.KEY_MARKET_PURIFY_DETAIL_REC, "TamerFeedHooks")
        }
        if (pending.isEmpty()) return

        val loader = param.defaultClassLoader
        val session = MountEngine.open(
            "TamerFeedHooks", packageName, param.applicationInfo.sourceDir,
            FeatureCatalog.baselineVersionOf(packageName), RemoteConfig,
        )
        session.attemptMount(pending, module, loader) { t ->
            session.mount(t, module, loader) { chain ->
                runCatching {
                    when {
                        // 我的流：请求层 →null
                        t.id == "market-tamer:feed.mine.I" -> {
                            session.judge(module, t, "market-tamer", "推荐请求已拦")
                            null
                        }
                        // 我的流应答汇：args[0] 换空 BaseResp（构造失败退 null）
                        t.id == "market-tamer:feed.mine.m2" -> {
                            if (chain.args.getOrNull(0) != null) {
                                val args = chain.args.toTypedArray()
                                args[0] = emptySuccessResp(loader)
                                session.judge(module, t, "market-tamer", "应答已置空")
                                chain.proceedWith(chain.thisObject, args)
                            } else {
                                chain.proceed()
                            }
                        }
                        // 搜索请求源：返 BaseResp(errorCode=-1)
                        t.id == "market-tamer:feed.src.o" -> {
                            val resp = runCatching {
                                loader.loadClass(BASE_RESP).getDeclaredConstructor().apply { isAccessible = true }
                                    .newInstance().also { callMethod(it, "setErrorCode", -1) }
                            }.getOrNull()
                            session.judge(module, t, "market-tamer", "搜索推荐源已拦")
                            resp
                        }
                        // discover 卡片：after→0
                        t.id == "market-tamer:feed.upd.discover" -> {
                            val r = chain.proceed()
                            if ((r as? Int) != 0) session.judge(module, t, "market-tamer", "发现更多卡已清")
                            0
                        }
                        // 详情页推荐：→null 后 postValue(BaseResult.Success(空 BaseResp))
                        t.id.startsWith("market-tamer:feed.det.h") -> {
                            postEmptySuccess(loader, chain.thisObject)
                            session.judge(module, t, "market-tamer", "详情推荐已拦+空收口")
                            null
                        }
                        // 详情协程桥：→null + 经 this$0 拿 ViewModel 收口。
                        // 12.303：桥类搬进 RecommendDataController，this$0 = 控制器（不再是 Activity）；
                        // VM 链 = 控制器字段 a(Lwc3) → wc3.c()（public final，返 AppDetailsActivity）
                        // → getMAppDetailRecommendViewModel()（与桥自身 invokeSuspend 体内同链）。
                        // 11.302 旧链（this$0 即 Activity 直取 VM）保留在前，零版本分发成本。
                        t.id == "market-tamer:feed.det.bridge" -> {
                            val host = readField(chain.thisObject, "this\$0")
                            val vm = callMethod(host, "getMAppDetailRecommendViewModel")
                                ?: host?.let { readField(it, "a") }?.let { callMethod(it, "c") }
                                    ?.let { callMethod(it, "getMAppDetailRecommendViewModel") }
                            if (vm != null) postEmptySuccess(loader, vm)
                            session.judge(module, t, "market-tamer", "详情桥已拦+空收口")
                            null
                        }
                        // 其余（C1/G1/更新页 bridge）：目标入参置 null
                        else -> {
                            val idx = if (t.id == "market-tamer:feed.upd.bridge") 1 else 0
                            if (chain.args.getOrNull(idx) != null) {
                                val args = chain.args.toTypedArray()
                                args[idx] = null
                                session.judge(module, t, "market-tamer", "入参已置空")
                                chain.proceedWith(chain.thisObject, args)
                            } else {
                                chain.proceed()
                            }
                        }
                    }
                }.getOrElse {
                    module.log(android.util.Log.WARN, MountEngine.TAG, "market-tamer feed 拦截异常（已吞，放行原方法）: ${it.message}")
                    chain.proceed()
                }
            }
        }
    }

    /** tamer emptySuccessResp：BaseResp{errorCode=0, data=MultiAssemblyDataResp{空两表, offset=0}}。 */
    private fun emptySuccessResp(loader: ClassLoader): Any? = runCatching {
        val data = loader.loadClass("$PKG.network.response.MultiAssemblyDataResp")
            .getDeclaredConstructor().apply { isAccessible = true }.newInstance()
        val empty = ArrayList<Any>()
        callMethod(data, "setAssemblyList", empty)
        callMethod(data, "setAssemblyNewList", empty)
        callMethod(data, "setAssemblyOffset", 0)
        loader.loadClass(BASE_RESP).getDeclaredConstructor().apply { isAccessible = true }.newInstance()
            .also { callMethod(it, "setErrorCode", 0); callMethod(it, "setData", data) }
    }.getOrNull()

    /** tamer postEmptySuccess：vm.d()（LiveData）postValue(BaseResult.Success(空 BaseResp))。 */
    private fun postEmptySuccess(loader: ClassLoader, vm: Any?) {
        runCatching {
            val liveData = callMethod(vm, "d") ?: return
            val resp = loader.loadClass(BASE_RESP).getDeclaredConstructor().apply { isAccessible = true }.newInstance()
            callMethod(resp, "setErrorCode", 0)
            val success = loader.loadClass("$PKG.network.base.BaseResult\$Success")
                .getConstructor(Any::class.java).newInstance(resp)
            callMethod(liveData, "postValue", success)
        }
    }
}
