package top.honorhook.ui

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import androidx.compose.runtime.mutableStateMapOf
import top.honorhook.FeatureCatalog
import top.honorhook.ui.scope.ScopeRestarter

/**
 * 功能开关存储（宿主侧）——本地镜像 + 远端下发双写（照 LSPFRIDA ScriptStore 通道模型）。
 *
 * - 本地 SharedPreferences：UI 即时读取显示（框架未连接也可用）；
 * - 远端 prefs（FeatureCatalog.REMOTE_GROUP）：hook 侧在目标进程只读此通道。
 * 默认随 FeatureCatalog（2026-10-15 产品规则：默认开，四个例外关）；开关改动需目标进程重启（下次注入读取）才生效（远端 prefs 语义）。
 */
object FeatureStore {

    private const val PREFS = "honorhook_features"

    private const val TAG = "HonorHook"

    @Volatile
    private var prefs: SharedPreferences? = null

    /** 目录索引：key → Feature（默认值 / 互斥查表用；targets 声明后不可变，lazy 建一次）。 */
    private val featureIndex: Map<String, FeatureCatalog.Feature> by lazy {
        FeatureCatalog.targets.flatMap { it.features }.associateBy { it.key }
    }

    /**
     * 开关状态的 **Compose 可观察镜像**（[init] 时从本地 prefs 灌入）。
     *
     * 直接读 `SharedPreferences` 不是 snapshot state，改开关不会让读它的组合失效——
     * 「已启用 N/M」「待启用」这类计数就会一直停在旧值。所有读写都走这张表，
     * 一处改动可同时刷新二级开关、二级页计数与一级列表标签。
     */
    private val states = mutableStateMapOf<String, Boolean>()

    /**
     * 未连接期间改过、还没下发的 key（重连后补发）。
     *
     * 之前的行为是「本地写保留、远端不写、也不补发」⇒ 用户看到开关已关，hook 下次注入仍读旧值（默认开），
     * 安全类开关会静默保持开启，只能靠设置页「同步开关并重启应用」人工补救。这里把缺口补上：
     * 记脏 → 服务绑上时补发一次。
     */
    private val pendingKeys = mutableSetOf<String>()

    /** applicationContext（init 注入；同步生效 Toast 用）。 */
    private var appContext: Context? = null

    fun init(context: Context) {
        appContext = context.applicationContext
        prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        FeatureCatalog.targets.forEach { target ->
            target.features.forEach { feature ->
                // 合并开关没有独立状态（isEnabled 由成员聚合），不往 states 里灌自身镜像。
                if (feature.memberKeys.isNotEmpty()) return@forEach
                states[feature.key] =
                    prefs?.getBoolean(feature.key, feature.defaultEnabled) ?: feature.defaultEnabled
            }
        }
    }

    /**
     * 读开关（Compose 可观察；默认随 FeatureCatalog——2026-10-15 产品规则：默认开，四个例外关）。
     * 合并开关（memberKeys 非空）没有自己的状态，按「成员全开」聚合；成员本身仍是 hook 读取的 key。
     */
    fun isEnabled(key: String): Boolean = valueIn(states, key)

    /**
     * 单次开关写入的结果。失败两态**分立**（2026-10-26 T4 拍板）——UI 反馈按模式各归其位：
     * 未连接由 FeaturesScreen 常驻 banner 叙述（既有行为），写异常才做行内「未生效：下发失败」标注。
     */
    enum class SetEnabledResult { OK, NOT_CONNECTED, WRITE_FAILED }

    data class PushResult(val sent: Int, val total: Int, val connected: Boolean)

    /**
     * 强停前调用：远端 prefs 不随模块卸载清除，重装后本地被清空而远端残留旧值，
     * 会出现"界面显示开、hook 读到关"（SystemUI 曾因此静默失效）。
     */
    fun pushAllToRemote(): PushResult {
        val all = FeatureCatalog.targets.flatMap { it.features }
        val service = FrameworkState.current()
            ?: return PushResult(0, all.size, false)
        return runCatching {
            val editor = service.getRemotePreferences(FeatureCatalog.REMOTE_GROUP).edit()
            var sent = 0
            all.forEach { feature ->
                editor.putBoolean(feature.key, isEnabled(feature.key))
                sent++
            }
            editor.apply()
            PushResult(sent, all.size, true)
        }.getOrElse { t ->
            Log.w(TAG, "远端 prefs 批量下发失败（hook 侧仍按上次远端值运行）", t)
            // connected=false 让 UI 走失败文案：此前这里返回 true，异常被显示成「已同步 0/N」。
            PushResult(0, all.size, false)
        }
    }

    /** 互斥对方（开 A 关 B 时被联动的那个 key）；无则 null。 */
    private fun featuresExcludingSelf(key: String, enabled: Boolean): String? {
        if (!enabled) return null
        val other = featureIndex[key]?.excludesWith ?: return null
        return other.takeIf { it != key && valueIn(states, it) }
    }

    /**
     * 把 [pendingKeys] 里未下发的开关补写到远端 prefs；服务未绑定时直接返回 0。
     * 由 [FrameworkState.onServiceBind] 在绑定成功后调用一次（幂等：集合清空后无事可做）。
     */
    fun flushPending(): Int {
        val keys = synchronized(pendingKeys) { pendingKeys.toList() }
        if (keys.isEmpty()) return 0
        val service = FrameworkState.current() ?: return 0
        return runCatching {
            val editor = service.getRemotePreferences(FeatureCatalog.REMOTE_GROUP).edit()
            keys.forEach { editor.putBoolean(it, isEnabled(it)) }
            editor.apply()
            synchronized(pendingKeys) { pendingKeys -= keys.toSet() }
            Log.i(TAG, "补发未下发的开关 ${keys.size} 项: ${keys.joinToString()}")
            keys.size
        }.getOrElse { t ->
            Log.w(TAG, "补发未下发的开关失败（保留待补发）", t)
            0
        }
    }

    /**
     * 写开关：本地镜像 + 远端下发，事务本体在 [applySwitchWrite]。
     *
     * @return [SetEnabledResult]。失败两态的行为差异（T4 拍板）：
     * - [SetEnabledResult.NOT_CONNECTED]——本地写入**保留**（框架未激活既有行为不变，
     *   该场景由 FeaturesScreen 常驻 banner 叙述，UI 不另做行内标注）；
     * - [SetEnabledResult.WRITE_FAILED]——**整笔回滚**（含互斥对方）：states 与本地 prefs
     *   一并回到旧值，开关位置经 states 镜像自动弹回，如实反映 hook 侧仍是旧值。本地 prefs
     *   同步回滚防「视觉回滚了、prefs 还是新值」的漂移——否则下次 [pushAllToRemote] 会把
     *   从未生效的值当用户意图下发。
     */
    fun setEnabled(key: String, enabled: Boolean): SetEnabledResult {
        val service = FrameworkState.current()
        var writeError: Throwable? = null
        val result = applySwitchWrite(
            key, enabled,
            // null service = 未连接；lambda 仅在 service 非空时构造，事务内免空断言
            service?.let { svc ->
                { mutations: Map<String, Boolean> ->
                    val editor = svc.getRemotePreferences(FeatureCatalog.REMOTE_GROUP).edit()
                    mutations.forEach { (k, v) -> editor.putBoolean(k, v) }
                    editor.apply()
                }
            },
            states, prefs,
        ) { t -> writeError = t }
        when (result) {
            SetEnabledResult.OK -> syncApply(key)
            SetEnabledResult.NOT_CONNECTED -> {
                // 合并开关必须先记成员：hook 侧读的是成员 key，补发只发合并 key 等于没发。
                pendingKeys += affectedKeysOf(key)
                featuresExcludingSelf(key, enabled)?.let { pendingKeys += it }
                Log.w(TAG, "LSPosed 未连接，开关只写入本地，已记待补发: $key")
            }
            SetEnabledResult.WRITE_FAILED ->
                Log.w(TAG, "远端 prefs 下发失败（本地已回滚，hook 侧保持上次远端值）: $key", writeError)
        }
        return result
    }

    /**
     * 开关「同步生效」（tamer 同步功能的等价实现，2026-11-20 用户拍板 A 方案）：
     * 远端下发成功后自动 root 强杀所属目标应用——hook 侧开关只在进程注入时读一次，
     * 杀掉后用户下次打开即是新配置，不再需要手动强行停止。
     *
     * root 不可用（用户未给 su）或击杀失败时**必须提醒**（2026-11-20 用户要求）：
     * Toast 告知「重启 <应用名> 后生效」，手动强杀路径保留为兜底。
     * 应用本来就没在跑时静默跳过（下次启动自然读到新值，无需打扰）。
     * 后台线程执行，Toast 切主线程，不阻塞开关 UI。
     */
    private fun syncApply(key: String) {
        val pkg = FeatureCatalog.ownerPackageOf(key) ?: return
        Thread {
            val (shouldRemind, reason) = runCatching {
                val report = ScopeRestarter.restart(listOf(pkg))
                when {
                    report.stopped.isNotEmpty() -> {
                        Log.i(TAG, "同步生效：已重启 $pkg（开关 $key 下次启动生效）")
                        false to ""
                    }
                    // 进程没在跑：下次启动自然生效，不打扰
                    report.failed.isEmpty() && report.failure == null -> false to ""
                    else -> true to ""
                }
            }.getOrDefault(true to "")
            if (shouldRemind) {
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    runCatching {
                        val ctx = appContext ?: return@runCatching
                        android.widget.Toast.makeText(
                            ctx,
                            "未授权 root，无法自动重启应用；本次修改需热重启或手动重启目标应用后生效",
                            android.widget.Toast.LENGTH_LONG,
                        ).show()
                    }
                }
            }
        }.start()
    }

    /**
     * 开关写入事务（JVM 可测缝，T4）：本地 states/prefs 双写 + 互斥联动 + 远端下发 + 失败回滚。
     * 从 [setEnabled] 抽出——FrameworkState（<clinit> 起 Handler/Looper）与 android.util.Log
     * 在 JVM 单测均不可加载，故远端写入以 [remoteWrite] 注入（null = 未连接），states/prefs
     * 也由调用方传入（生产传实参，测试注入 fakes）。
     *
     * 顺序判据：本地先写（视觉即时反馈）→ 远端失败再**整笔**回滚。回滚范围含互斥对方——
     * 互斥联动（开 A 强制关 B）与主写入同一 editor 原子下发，失败即同批作废；用户没碰过
     * 对方，视觉若停在「被联动关」即为谎报。
     */
    internal fun applySwitchWrite(
        key: String,
        enabled: Boolean,
        remoteWrite: ((Map<String, Boolean>) -> Unit)?,
        states: MutableMap<String, Boolean>,
        prefs: SharedPreferences?,
        onWriteError: (Throwable) -> Unit = {},
    ): SetEnabledResult {
        // 合并开关（2026-12-16）：真正写入的是成员 key，单开关在 UI 上聚合展示。
        // 事务展开到全部成员：本地 states/prefs + 远端 mutations 同批，失败整笔回滚；
        // 行为与普通 key 一致（普通 key 的 affectedKeys = [key]）。
        val affectedKeys = affectedKeysOf(key)
        // 旧值先取（回滚依据）；valueIn 与 isEnabled 同语义——镜像缺项回目录默认
        val oldValues = affectedKeys.associateWith { valueIn(states, it) }
        // 互斥功能（2026-10-14 产品规则：清后台「直杀 / 管家广播」只能开一个）：开 A 强制关 B，关 A 不触发。
        // 互斥对方同样本地 + 远端双写；直接写 states/prefs（不递归调 setEnabled，避免对方再触发互斥成环）。
        // UI 各开关入口都经此处单点生效；对方行读 states（Compose 可观察镜像）→ 自动重组合刷新。
        val excluded = if (enabled) {
            featureIndex[key]?.excludesWith?.takeIf { it != key && valueIn(states, it) }
        } else {
            null
        }
        val oldExcluded = excluded != null && valueIn(states, excluded)
        val localEditor = prefs?.edit()
        affectedKeys.forEach { k ->
            states[k] = enabled
            localEditor?.putBoolean(k, enabled)
        }
        if (excluded != null) {
            states[excluded] = false
            localEditor?.putBoolean(excluded, false)
        }
        localEditor?.apply()
        if (remoteWrite == null) return SetEnabledResult.NOT_CONNECTED
        val mutations = buildMap {
            affectedKeys.forEach { put(it, enabled) }
            excluded?.let { put(it, false) }
        }
        return runCatching {
            remoteWrite(mutations)
            SetEnabledResult.OK
        }.getOrElse { t ->
            val rollbackEditor = prefs?.edit()
            affectedKeys.forEach { k ->
                val old = oldValues.getValue(k)
                states[k] = old
                rollbackEditor?.putBoolean(k, old)
            }
            if (excluded != null) {
                states[excluded] = oldExcluded
                rollbackEditor?.putBoolean(excluded, oldExcluded)
            }
            rollbackEditor?.apply()
            onWriteError(t)
            SetEnabledResult.WRITE_FAILED
        }
    }

    /**
     * 合并开关展开成成员 key；带 legacyKeys 的开关（TABS）同时写自身与旧别名 key；
     * 普通 key 就是它自己。hook 侧永远只读展开后的 key。
     */
    private fun affectedKeysOf(key: String): List<String> {
        val feature = featureIndex[key] ?: return listOf(key)
        if (feature.memberKeys.isNotEmpty()) return feature.memberKeys
        if (feature.legacyKeys.isEmpty()) return listOf(key)
        return listOf(key) + feature.legacyKeys
    }

    /**
     * [states] 镜像中 key 的当前值；缺项回目录默认（与 [isEnabled] 同语义，事务内取回滚旧值用）。
     * 合并开关没有独立状态：所有成员都为开才算开。
     */
    private fun valueIn(states: Map<String, Boolean>, key: String): Boolean {
        val feature = featureIndex[key]
        val members = feature?.memberKeys.orEmpty()
        if (members.isNotEmpty()) return members.all { valueIn(states, it) }
        return states[key] ?: feature?.defaultEnabled ?: false
    }
}
