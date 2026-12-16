package top.honorhook.xposed.target.xhs

import android.util.Log
import com.neoruaa.xhsdn.core.model.ResolvedNote
import com.neoruaa.xhsdn.data.xhs.DefaultXhsContentRepository
import io.github.libxposed.api.XposedModule
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import top.honorhook.xposed.core.MountEngine
import java.util.concurrent.ConcurrentHashMap

/**
 * X5 保存管线适配层（2026-10-19 重构，X5 定案）：保存按钮 hook → 分享链接 → 上游下载器管线。
 *
 * 自有代码只有本文件的适配：分享链接单链 + fetchHtml 注入 + ResolvedNote 交付。
 * 解析/选档/下载逻辑全部在上游 `com.neoruaa.xhsdn.*`（XHS_Downloader_Android，AGPL-3.0）——**代码不在本仓**：
 * 经外部模块 :xhs-dn-core 引用（submodule 供给 + 7 文件白名单，见 libs/xhs-dn-core/build.gradle.kts），
 * 本文件不自创任何解析与选档语义。
 *
 * 分享链接**单链**（2026-10-19 拍板「地址就是分享链接，直接扔给下载器」；禁多轨叠补丁，前版
 * noteShares 直用/反射/剪贴板等多轨实现已删）：
 *  1. [XhsVideoSave.shareLinkOf]：noteShares 长链原文（okhttp 旁路采集 harvestNoteShare）
 *  2. [hostShortUrl]：反射调宿主 ShareService.getShortUrl(长链) → 短链（锚行
 *     "getShortUrlObservableIfNeed success"，u2c/y.java:70，9.50 实证）
 *  3. 上游 [DefaultXhsContentRepository.resolve](短链)：UrlParser 规范化 + [expandShortUrl]
 *     302 展开（展开链自带 fresh xsec_token，2026-10-19 本地实证）+ 上游 parser
 * 任一步失败：WARN + 记 [parsedEmptyNotes] + 返回 null（失败卡由 XhsBatchSave 弹；用户再点保存时
 * [availableShareLink] 对已记 noteId 返 null，放行宿主原生保存）。
 *
 * fetchHtml：HttpURLConnection GET，UA/头照抄 [XhsVideoSave.resolveOriginVideoUrl] 现有请求构造
 * （手机 UA 结尾 `xiaohongshu` 后缀实证必需），手动跟随 302（≤5 跳）。不用 上游
 * OkHttpXhsPageSource（okhttp3 compileOnly，运行期不加载该类）。
 */
object XhsSavePivot {

    private const val JUDGE_PREFIX = "XhsHook·X5"

    /** 24hex noteId 门（防错归属；a59.q 实证 note_id 形态，XhsBatchSave 同款）。 */
    private val HEX24 = Regex("^[0-9a-f]{24}$")

    /** [expandShortUrl] 连接/读取超时（与 XhsVideoSave.RESOLVE_TIMEOUT_MS 同值，private 不跨类）。 */
    private const val RESOLVE_TIMEOUT_MS = 15_000

    /**
     * 批量采集时等「分享链/裸 token 登记」的上限（2026-12-01 真机：慢加载时点开详情页后
     * imagefeed 响应还没回来，登记表此刻为空 ≠ 没凭据；立刻早退会把「还没到」判成「没有」，
     * 重试 3 次打的还是同一张空表 → 无谓失败）。500ms 一查；等到了走原链路，超时才置「无凭据」。
     */
    private const val BATCH_SHARE_LINK_WAIT_MS = 10_000L
    private const val BATCH_SHARE_LINK_POLL_MS = 500L

    /**
     * 解析失败/全空的 noteId（2026-10-19 单链定案）：[resolveByShareLink] 任一步失败记入，消费方 =
     * [availableShareLink]——命中返 null，XhsBatchSave 两分支既有回落路放行宿主原生保存。
     * 内存态（随进程消失），本会话有效即可。（val 引用不可 @Volatile——Kotlin 禁；
     * 集合为 ConcurrentHashMap 包装，自身已线程安全。）
     */
    internal val parsedEmptyNotes: MutableSet<String> =
        java.util.Collections.newSetFromMap(ConcurrentHashMap())

    /** 最近一次 fetchHtml 诊断（url 前 80 字符 + body 长度；-1 = null），供「媒体全空」行回溯。 */
    @Volatile private var lastFetchDiag: String = "无"

    /** hook 现场捕获的 NoteFeed 实例（[stashFeed]；单链定案后仅落表，暂无消费方）。 */
    @Volatile private var stashedFeed: Any? = null

    /** XhsBatchSave 两个点击轨在 proceed 前把现场拿到的 NoteFeed 存进来（调用点保留）。 */
    fun stashFeed(feed: Any?) {
        stashedFeed = feed
    }

    /**
     * kotlin.Lazy 包装解包（ji9/c.java:201 `this.m = Lazy...lazy(new ji9.b(this))` 属性委托实证——
     * NoteFeed 依赖装在 UnsafeLazyImpl 内部，不拆包预算内够不到）。
     * 接口判定 `obj is Lazy<*>` 在模块/宿主双 stdlib（不同 Class 对象）下 miss，兜：类图上任一接口
     * 名 == "kotlin.Lazy" 再反射 getValue()。非 Lazy / 解包失败返回 null（走原字段下钻兜底）。
     */
    private fun unwrapLazy(obj: Any): Any? {
        if (obj is Lazy<*>) return runCatching { obj.value }.getOrNull()
        var c: Class<*>? = obj.javaClass
        while (c != null) {
            if (c.interfaces.any { it.name == "kotlin.Lazy" }) {
                return runCatching {
                    obj.javaClass.getMethod("getValue").apply { isAccessible = true }.invoke(obj)
                }.getOrNull()
            }
            c = c.superclass
        }
        return null
    }

    /**
     * 从若干 hook 现场根对象（[roots]：thisObject **和** invoke 入参——ji9/b.java:55 链路 =
     * `cVar.Ta().u0()`，cVar 是入参 controller，只走 thisObject 字段图会 miss，2026-10-19 真机实证）
     * 向对象图下钻（≤5 层，IdentityHashMap 防环，跳过 java.* 与基本类型；kotlin.Lazy 包装解包后同层），
     * 找第一个带无参 String
     * `u0` 方法的对象 = NoteFeed（a59/q.java:53 `saveVideo(noteFeed.u0())`、ji9/b.java:55
     * `cVar.Ta().u0()` 双实证——u0 是 9.50 混淆名，随宿主版本漂移）。
     * 返回 (feed 实例, noteId)；noteId 过 24hex 门。全 miss：WARN 诊断（各根 + 首层字段类名，
     * 截 200 字符）并返回 null。
     */
    fun findFeedAndNoteId(module: XposedModule, vararg roots: Any?): Pair<Any, String>? {
        val rootList = roots.filterNotNull()
        val queue = ArrayDeque<Pair<Any, Int>>()   // 节点 + 层深（根 = 0）
        val seen = java.util.Collections.newSetFromMap(java.util.IdentityHashMap<Any, Boolean>())
        rootList.forEach { queue.addLast(it to 0) }
        var visited = 0
        while (queue.isNotEmpty() && visited < 64) {
            val (node, depth) = queue.removeFirst()
            if (!seen.add(node)) continue
            visited++
            // Lazy 包装：解包值同层入队（也过 u0 门、也下钻其字段），包装体内部字段不再下钻
            val inner = unwrapLazy(node)
            if (inner != null) {
                queue.addLast(inner to depth)
                continue
            }
            // 本节点直接是 NoteFeed？（a59.q：feed 是 lambda 捕获字段，一层即中）
            // noteId 取法（2026-11-02，9.52.1 实证改版）：不再锚混淆名 u0——9.52.1 上 NoteFeed.u0()
            // 已被 R8 改成语义无关的 GroupShare（名字复用，旧锚既 miss 又险些错取）。NoteFeed 本身
            // 未混淆（com.xingin.entities.notedetail.NoteFeed，跨版本稳定）⇒ 类型识别 + 在全部无参
            // String 方法里过 24hex 门（产物形如 6ad5d4d6000000002a00fa1b）。非 NoteFeed 节点保留
            // 旧路径（无参 String 且名 u0）以兼容旧现场。
            val isNoteFeed = runCatching {
                Class.forName("com.xingin.entities.notedetail.NoteFeed", false, node.javaClass.classLoader).isInstance(node)
            }.getOrDefault(false) == true
            val noteId = runCatching {
                val m = if (isNoteFeed) {
                    node.javaClass.declaredMethods.firstOrNull {
                        it.parameterCount == 0 && it.returnType == String::class.java &&
                            runCatching { it.isAccessible = true; (it.invoke(node) as? String)?.matches(HEX24) == true }.getOrDefault(false)
                    }
                } else {
                    node.javaClass.declaredMethods.firstOrNull {
                        it.name == "u0" && it.parameterCount == 0 && it.returnType == String::class.java
                    }
                }
                m?.isAccessible = true
                (m?.invoke(node) as? String)?.takeIf { it.matches(HEX24) }
            }.getOrNull()
            if (noteId != null) return node to noteId
            // 下钻字段值（root → controller → feed；ji9.b 入参链路 arg → Ta() 两层）
            if (depth >= 5 || node.javaClass.name.startsWith("java.")) continue
            val fields = runCatching { node.javaClass.declaredFields }.getOrNull() ?: continue
            for (f in fields) {
                if (f.type.isPrimitive) continue
                val v = runCatching { f.isAccessible = true; f.get(node) }.getOrNull() ?: continue
                if (!v.javaClass.name.startsWith("java.")) queue.addLast(v to depth + 1)
            }
        }
        // 诊断仪表：miss 时打根与首层字段类名清单，下次 miss 一眼定位断点
        val diag = buildString {
            append("roots=[")
            append(rootList.joinToString(", ") { it.javaClass.name.substringAfterLast('.') })
            append("] L1=[")
            append(rootList.flatMap { r ->
                runCatching { r.javaClass.declaredFields }.getOrDefault(emptyArray())
                    .mapNotNull { f ->
                        runCatching { f.isAccessible = true; f.get(r) }.getOrNull()
                            ?.javaClass?.name?.substringAfterLast('.')
                    }
            }.distinct().joinToString(", "))
            append("]")
        }
        module.log(Log.WARN, MountEngine.TAG, "$JUDGE_PREFIX u0 下钻 miss 诊断：${diag.take(200)}")
        return null
    }

    /**
     * NoteFeed noteId 直取（2026-11-10）：u0() 是混淆名随版本漂移——9.53.3 实证 u0() 已改返 GroupShare，
     * noteId getter 换成 J0()（NoteFeed.java:1143）。不再按名字找，扫「无参 + 返回 String + 产物过
     * 24hex 门」的方法（与 [findFeedAndNoteId] isNoteFeed 分支同款口径，版本无关）。
     */
    fun noteIdOf(feed: Any?): String? {
        if (feed == null) return null
        return runCatching {
            val m = feed.javaClass.declaredMethods.firstOrNull {
                it.parameterCount == 0 && it.returnType == String::class.java &&
                    runCatching { it.isAccessible = true; (it.invoke(feed) as? String)?.matches(HEX24) == true }
                        .getOrDefault(false)
            }
            m?.isAccessible = true
            (m?.invoke(feed) as? String)?.takeIf { it.matches(HEX24) }
        }.getOrNull()
    }

    /**
     * 接管判定（hook 线程同步、全内存、无网络）：解析失败/全空的 noteId 已被 [parsedEmptyNotes] 拉黑
     * → 返 null，XhsBatchSave 两分支既有回落路放行宿主原生保存；否则看 noteShares 长链可得性
     * （[XhsVideoSave.shareLinkOf]）。签名对齐旧版（module 留参）。
     */
    fun availableShareLink(noteId: String, module: XposedModule): String? {
        if (noteId in parsedEmptyNotes) return null
        // 优先 app 自己拼的整条 share link；列表响应只带裸 token 时合成一条（XhsVideoSave.synthShareLinkOf）
        return XhsVideoSave.shareLinkOf(noteId) ?: XhsVideoSave.synthShareLinkOf(noteId)
    }

    /**
     * 单链解析（2026-10-19 定案）：长链 → 宿主 getShortUrl 短链 → 上游 resolve。IO 在
     * Dispatchers.IO（上游 repository 默认 dispatcher）。任何失败（无长链 / getShortUrl 失败 /
     * 抓取 / 解析异常 / 图视频 live 全空）= WARN + 记 [parsedEmptyNotes] + 返 null——失败卡由
     * XhsBatchSave 弹，下次点击 [availableShareLink] 返 null 放行宿主。
     */
    /**
     * [fromBatch] = 批量采集调用：**不进 [parsedEmptyNotes] 黑名单**（2026-11-22 审计）。
     * 黑名单是给「用户点一次保存就失败」的交互路径用的（下次点击放行宿主原生保存）；
     * 批量采集时一篇只试一次，把网络抖动写成永久拉黑会让同一篇在本次会话里再也下不了。
     */
    /**
     * 最近一次解析失败的归类（`DownloadFailure` 的 toString，如 `RequiresWebView`）。
     * 驱动用它决定要不要为这一篇再走一次 [XhsWebFetch]（2026-11-22）。
     */
    @Volatile
    private var lastFailureDetail: String? = null

    /**
     * 是不是「服务端明确拒绝」：验证码跳转 / 403 / 429 / 461。
     * 2026-11-23 架构审计：壳页（模板没有 noteId）不是风控，只有这一类才算，避免误停。
     */
    internal fun lastFailureIsRisk(): Boolean {
        val d = lastFailureDetail ?: return false
        return d.contains("captcha", ignoreCase = true) || d.contains("website-login", ignoreCase = true) ||
            d.contains("403") || d.contains("429") || d.contains("461")
    }

    /** 清掉上一篇的失败原因（[lastFailureIsShell] 读的就是它，清掉才不会跨篇误判风控）。 */
    internal fun clearLastFailure() {
        lastFailureDetail = null
    }

    internal fun lastFailure(): String? = lastFailureDetail

    /**
     * 上一次失败是不是「拿到的是反爬壳页」。
     * 批量采集用它识别风控特征：连续几篇都是壳页 ⇒ 大概率被限流，继续只会越撞越死。
     */
    internal fun lastFailureIsShell(): Boolean =
        lastFailureDetail?.contains("RequiresWebView") == true || lastFailureDetail?.contains("网页渲染") == true

    suspend fun resolveByShareLink(
        noteId: String,
        module: XposedModule,
        fromBatch: Boolean = false,
        webViewFallback: Boolean = false,
    ): ResolvedNote? = withContext(Dispatchers.IO) {
        // 整条链优先；只有裸 xsec_token 时合成一条（2026-11-22：批量采集逐篇打开时响应多为 token-only）
        val longUrl = XhsVideoSave.shareLinkOf(noteId) ?: XhsVideoSave.synthShareLinkOf(noteId) ?: run {
            // 批量采集：登记可能是「慢加载还没到」而不是「没有」。有界等待登记出现（2026-12-01），
            // delay 可取消——暂停/收工时等待立刻结束，不会白等 10s。
            if (fromBatch) {
                val deadline = System.currentTimeMillis() + BATCH_SHARE_LINK_WAIT_MS
                while (System.currentTimeMillis() < deadline) {
                    delay(BATCH_SHARE_LINK_POLL_MS)
                    val late = XhsVideoSave.shareLinkOf(noteId) ?: XhsVideoSave.synthShareLinkOf(noteId)
                    if (late != null) {
                        module.log(Log.INFO, MountEngine.TAG,
                            "$JUDGE_PREFIX 凭据迟到：等待期内登记成功（慢加载）noteId=$noteId")
                        return@run late
                    }
                }
            }
            // 显式留因：这条早退既不抛异常也不写 lastFailureDetail，驱动侧只能显示「原因=未知」，
            // 用户看不出到底是风控、壳页还是没凭据（2026-11-24 真机截图「链=无凭据 原因=未知」）。
            lastFailureDetail = "无凭据"
            module.log(Log.WARN, MountEngine.TAG, "$JUDGE_PREFIX 无 share link noteId=$noteId，解析跳过")
            if (!fromBatch) parsedEmptyNotes.add(noteId)
            return@withContext null
        }
        val shortUrl = hostShortUrl(longUrl, module) ?: run {
            module.log(Log.WARN, MountEngine.TAG, "$JUDGE_PREFIX getShortUrl 失败 noteId=$noteId")
            if (!fromBatch) parsedEmptyNotes.add(noteId)
            return@withContext null
        }
        val first = resolveOnce(noteId, shortUrl, module, null, fromBatch)
        if (first != null) return@withContext first
        // [webViewFallback]：只有「分享页需要网页渲染」才值得开 WebView——那种笔记的分享页
        // 靠 JS 渲染，okhttp 拿到的 HTML 里没有 __INITIAL_STATE__（真机 22:22 一轮 76 篇里 24 篇）。
        // 网络/真没图之类的失败重试网页没有意义，直接算失败。
        // 手点保存与批量采集共用这一段（用户 2026-11-22：「代码不共享的？」）。
        if (!webViewFallback || lastFailureDetail?.contains("RequiresWebView") != true) return@withContext null
        module.log(Log.INFO, MountEngine.TAG,
            "$JUDGE_PREFIX 分享页需网页渲染，改用内置 WebView 重试 noteId=$noteId")
        resolveOnce(noteId, shortUrl, module,
            { url -> XhsWebFetch.html(XhsBatchSave.activityOrNull(), url) }, fromBatch)
    }

    /**
     * 单次解析（不换数据源）。[fetchOverride] 非空时用它替代默认的 okhttp 抓取
     * （WebView 兜底走这里）。
     */
    private suspend fun resolveOnce(
        noteId: String,
        shortUrl: String,
        module: XposedModule,
        fetchOverride: ((String) -> String?)?,
        fromBatch: Boolean,
    ): ResolvedNote? {
        lastFailureDetail = null
        return try {
            val note = repository(module, fetchOverride).resolve(shortUrl)
            if (note.videos.isEmpty() && note.images.isEmpty() && note.livePhotos.isEmpty()) {
                module.log(Log.WARN, MountEngine.TAG,
                    "$JUDGE_PREFIX 解析成功但图/视频/live 全空 noteId=$noteId $lastFetchDiag")
                if (!fromBatch) parsedEmptyNotes.add(noteId)
                return null
            }
            // 可下 N = 图片分支合并后 URL 数（images + livePhotos 静帧原图；videos 图片分支不消费，
            // 归 X4 HD 询问）。旧「候选」= 视频 candidates 总数，对纯实况图集恒 0、误判「无可用」时
            // 无诊断价值（2026-10-19 实况图集实证），改打可直接下载的文件数。
            val downloadable = note.images.size + note.livePhotos.size
            module.log(Log.INFO, MountEngine.TAG,
                "$JUDGE_PREFIX 分享链接解析成功 noteId=$noteId 图${note.images.size} 视频${note.videos.size} live${note.livePhotos.size} → 可下 $downloadable 个文件")
            note
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (t: Throwable) {
            // XhsResolveException 的 message 是 null（父类 Exception(cause) 且上游常传 null cause），
            // 真正的原因在 `failure` 字段里（DownloadFailure.Network/Parsing/RequiresWebView…）。
            val failure = runCatching {
                t.javaClass.getDeclaredField("failure").let { it.isAccessible = true; it.get(t)?.toString() }
            }.getOrNull() ?: runCatching {
                // 反射不到 failure（字段改名/换异常类型）时把实际字段列出来，否则永远只有「无 message」
                module.log(Log.WARN, MountEngine.TAG,
                    "$JUDGE_PREFIX 解析异常无 failure 字段：${t.javaClass.name} 字段=" +
                        t.javaClass.declaredFields.joinToString(",") { it.name })
                null
            }.getOrNull()
            lastFailureDetail = failure
                ?: t.cause?.run { "${javaClass.simpleName}: $message" }
                ?: t.message
                ?: "无 message"
            module.log(Log.WARN, MountEngine.TAG,
                "$JUDGE_PREFIX 分享链接解析异常 noteId=$noteId ${t.javaClass.simpleName}: $lastFailureDetail")
            // 第二选择：上游认不出「无 noteId 的移动分享壳」（RequiresWebView），自己按字段名兜一次。
            // 真机取证：壳里 noteDetailMap 为 0 处、imageList 1 处、noteId 只出现在无关配置里。
            if (lastFailureDetail?.contains("RequiresWebView") == true) {
                val html = runCatching {
                    fetchOverride?.invoke(shortUrl) ?: XhsVideoSave.fetchNotePageHtml(shortUrl)
                }.getOrNull()
                val fb = XhsShareFallback.resolve(html, noteId, shortUrl)
                if (fb != null) {
                    module.log(Log.INFO, MountEngine.TAG,
                        "$JUDGE_PREFIX 分享壳兜底解析成功 noteId=$noteId 图${fb.images.size} 视频${fb.videos.size}（上游认不出该模板）")
                    return fb
                }
                module.log(Log.WARN, MountEngine.TAG,
                    "$JUDGE_PREFIX 分享壳兜底也没解析出媒体 noteId=$noteId（html=${html?.length ?: 0} 字符）")
            }
            if (!fromBatch) parsedEmptyNotes.add(noteId)
            null
        }
    }

    private fun hostShortUrl(longUrl: String, module: XposedModule): String? = runCatching {
        val loader = XhsVideoSave.hostLoaderOrThrow()
        val serviceCls = Class.forName("com.xingin.sharesdk.api.ShareService", true, loader)
        // 服务定位器类名随 R8 漂移：9.50 = i3c.d（u2c/y.java:51 锚）；9.51 = z3c.d
        // （l3c/y smali 实证 sget z3c/d;->Companion 后 e(Class)→ShareService；l3c/y 自带锚串
        // getShortUrlObservableIfNeed success）。9.52.1 = zac.d（lac/y smali 实证
        // sget zac/d;->Companion 后 e(Class)→ShareService，2026-11-02）。9.53.3 = dcc.d（pbc/z smali
        // 实证 `sget-object v0, Ldcc/d;->Companion:Ldcc/d$a;` → `e(Ljava/lang/Class;)Ljava/lang/Object;`
        // → ShareService.getShortUrl；同族锚串 getShortUrlObservableIfNeed success/failure 落在
        // pbc/x·pbc/y，不含定位器调用点）。9.54.0 = bec.d（ndc/z smali 实证同形态；锚族落 ndc/x·y·z）。
        // 9.58.1 = chc.d（ogc/z smali 实证：`sget-object Lchc/d;->Companion` → `e(Class)→ShareService`
        // → `getShortUrl(String)`；锚串 getShortUrlObservableIfNeed 落在 ogc/x·y·z）。
        // 按序试探，新增版本往前追加即可
        val candidates = sequenceOf("chc.d", "bec.d", "dcc.d", "zac.d", "z3c.d", "i3c.d")
        val companion = candidates.firstNotNullOfOrNull { name ->
            runCatching {
                Class.forName(name, true, loader)
                    .getDeclaredField("Companion")
                    .apply { isAccessible = true }
                    .get(null)
            }.getOrNull()
        } ?: throw NoSuchFieldException("服务定位器 Companion 未找到（试过 ${candidates.joinToString(" / ")}）")
        val e = companion.javaClass.methods.firstOrNull {
            it.name == "e" && it.parameterCount == 1 && it.parameterTypes[0] == Class::class.java
        } ?: throw NoSuchMethodException(
            "定位器缺少 e(Class)：候选=" + companion.javaClass.methods.filter { it.name == "e" }
                .joinToString(" / ") { it.parameterTypes.joinToString(",", "e(") { p -> p.simpleName } + ")" },
        )
        e.isAccessible = true
        val service = e.invoke(companion, serviceCls)
        val getShortUrl = serviceCls.methods.firstOrNull { it.name == "getShortUrl" && it.parameterCount == 1 }
            ?: throw NoSuchMethodException(
                "ShareService 缺少 getShortUrl(String)：候选=" +
                    serviceCls.methods.filter { it.name == "getShortUrl" }
                        .joinToString(" / ") { it.parameterTypes.joinToString(",", "getShortUrl(") { p -> p.simpleName } + ")" },
            )
        getShortUrl.isAccessible = true
        val observable = getShortUrl.invoke(service, longUrl) ?: run {
            // 9.51 诊断（2026-10-24）：三处静默 null 曾无日志，getShortUrl 失败无法定位分支——各补一行
            module.log(Log.WARN, MountEngine.TAG,
                "$JUDGE_PREFIX getShortUrl 诊断：Observable=null（service=${service.javaClass.name}）")
            return@runCatching null
        }
        // 3s 超时：timeout(long, TimeUnit) 返回同型 Observable（仍 Object 持有，不落 rx 类型）
        val timed = runCatching {
            observable.javaClass
                .getMethod("timeout", java.lang.Long.TYPE, java.util.concurrent.TimeUnit::class.java)
                .apply { isAccessible = true }
                .invoke(observable, 3L, java.util.concurrent.TimeUnit.SECONDS)
        }.getOrElse { ex ->
            if (ex !is NoSuchMethodException) throw ex
            module.log(Log.WARN, MountEngine.TAG,
                "$JUDGE_PREFIX getShortUrl timeout(long,TimeUnit) 反射缺失，无超时直取: ${ex.message}")
            observable
        }
        // 同步收口：优先 blockingFirst(default)（空流返 default）；缺方法退 blockingLatest() 取首元素
        val emitted = runCatching {
            timed.javaClass.getMethod("blockingFirst", Any::class.java)
                .apply { isAccessible = true }
                .invoke(timed, null as Any?)
        }.getOrElse { ex ->
            if (ex !is NoSuchMethodException) throw ex
            module.log(Log.WARN, MountEngine.TAG,
                "$JUDGE_PREFIX getShortUrl blockingFirst(default) 缺失，退 blockingLatest: ${ex.message}")
            val iter = (timed.javaClass.getMethod("blockingLatest").apply { isAccessible = true }
                .invoke(timed) as? Iterable<*>)?.iterator()
            if (iter != null && iter.hasNext()) iter.next() else null
        }
        if (emitted == null) {
            module.log(Log.WARN, MountEngine.TAG,
                "$JUDGE_PREFIX getShortUrl 诊断：发射值=null（timed=${timed.javaClass.name}；" +
                    "9.51 疑 AutoDispose scope 空流——blockingFirst(default) 在无生命周期 scope 的 hook 线程拿不到发射）")
            return@runCatching null
        }
        // 发射值 = 短链包装（9.50 = q1c.q#a()；9.51 实证 Observable 直发 String，w2c/m check-cast 实证）
        if (emitted is String) return@runCatching emitted
        val a = emitted.javaClass.methods.firstOrNull {
            it.name == "a" && it.parameterCount == 0 && it.returnType == String::class.java
        } ?: run {
            module.log(Log.WARN, MountEngine.TAG,
                "$JUDGE_PREFIX getShortUrl 诊断：发射值非 String 且无 a():String 方法（emitted=${emitted.javaClass.name}）")
            return@runCatching null
        }
        a.isAccessible = true
        a.invoke(emitted) as? String
    }.onFailure {
        module.log(Log.WARN, MountEngine.TAG,
            "$JUDGE_PREFIX getShortUrl 异常 ${it.javaClass.simpleName}: ${it.message}")
    }.getOrNull()

    /**
     * xhslink 短链 302 展开（注入上游 [DefaultXhsContentRepository.resolveShortUrl] 的实现，
     * 单链第 3 步）：手动跟随 ≤5 跳取最终 URL（不读 body），连接构造与 [XhsVideoSave.fetchNotePageHtml]
     * 同款（手机 UA）；展开链自带 fresh xsec_token（2026-10-19 本地实证）。任何失败返 null
     * （上游侧回落短链原样进 fetchHtml，由其手动 302 兜底）。
     */
    private fun expandShortUrl(startUrl: String, module: XposedModule? = null): String? {
        var u = startUrl
        var redirects = 0
        while (true) {
            val conn = java.net.URL(u).openConnection() as java.net.HttpURLConnection
            conn.connectTimeout = RESOLVE_TIMEOUT_MS
            conn.readTimeout = RESOLVE_TIMEOUT_MS
            conn.instanceFollowRedirects = false
            conn.setRequestProperty("User-Agent", XhsVideoSave.XHS_WEB_UA)
            try {
                when (val code = conn.responseCode) {
                    in 300..399 -> {
                        if (++redirects > 5) {
                            module?.log(Log.WARN, MountEngine.TAG, "$JUDGE_PREFIX 短链展开失败：重定向超过 5 跳 url=${startUrl.take(60)}")
                            return null
                        }
                        val next = conn.getHeaderField("Location")
                        if (next == null) {
                            module?.log(Log.WARN, MountEngine.TAG, "$JUDGE_PREFIX 短链展开失败：302 无 Location code=$code")
                            return null
                        }
                        u = next
                    }
                    200 -> return u
                    else -> {
                        // 429/风控页/断网 与「真解析失败」在日志里必须分得开
                        module?.log(Log.WARN, MountEngine.TAG,
                            "$JUDGE_PREFIX 短链展开非预期响应 code=$code url=${startUrl.take(60)}")
                        return null
                    }
                }
            } finally {
                conn.disconnect()
            }
        }
    }

    /**
     * 注入给 上游 repository 的抓取实现（[DefaultXhsContentRepository.fetchHtml]）。
     * 连接/请求头与 [XhsVideoSave.fetchNotePageHtml] 同一构造（手机 UA + Accept + 手动 302 ≤5 跳，
     * xhslink 短链在此展开）；失败抛异常交 上游侧归类（XhsResolveException.Network）。
     * 上游侧把 fetch null/空与「解析出但无 noteId」同归 RequiresWebView，分不开——
     * 故在注入 lambda 处就地打 fetch 空/异常 WARN（url 前 80 字符 + body 长度/异常 message），
     * 并记 [lastFetchDiag] 供「媒体全空」行回溯。无状态 facade，按次构建。
     * resolveShortUrl 注入 [expandShortUrl]：上游 resolve 对 xhslink 短链先经此 canonical 化
     * （UrlParser 规范化设计路），展开链自带 fresh token 后 parser 才拿得到 expectedNoteId。
     */
    private fun repository(
        module: XposedModule,
        fetchOverride: ((String) -> String?)? = null,
    ): DefaultXhsContentRepository =
        DefaultXhsContentRepository(
            fetchHtml = { url ->
                withContext(Dispatchers.IO) {
                    try {
                        (fetchOverride?.invoke(url) ?: XhsVideoSave.fetchNotePageHtml(url)).also { body ->
                            lastFetchDiag = "url=${url.take(80)} bodyLen=${body?.length ?: -1}"
                            if (body.isNullOrEmpty()) {
                                module.log(Log.WARN, MountEngine.TAG,
                                    "$JUDGE_PREFIX fetchHtml 返回 null/空 url=${url.take(80)} bodyLen=-1")
                            }
                        }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (t: Throwable) {
                        module.log(Log.WARN, MountEngine.TAG,
                            "$JUDGE_PREFIX fetchHtml 抛异常 url=${url.take(80)}: ${t.javaClass.simpleName}: ${t.message}")
                        throw t
                    }
                }
            },
            resolveShortUrl = { url -> expandShortUrl(url, module) },
        )
}
