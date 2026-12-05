package top.honorhook.ui.cleaner

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * 扫描的后台宿主。
 *
 * 首扫要 1~2 分钟（一轮 find 全盘 + 规则判定），如果扫描挂在页面 composition 上，
 * 用户切走/回到工具箱就会 cancel，进度白跑（2026-12-03 实证：切后台后索引事务回滚）。
 * 所以扫描放在进程级 scope 里，页面只订阅 [state]；离开再回来能接着看进度与结果。
 *
 * 不常驻：没有扫描任务时没有协程在跑；进程被杀时扫描自然结束（下次重新扫）。
 */
object CleanerRuntime {

    data class State(
        val running: Boolean = false,
        val progress: ScanProgress? = null,
        val snapshot: ScanSnapshot? = null,
        val error: String? = null,
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state

    private var job: Job? = null

    @Volatile
    private var appContext: Context? = null

    fun start(context: Context, rules: CleanRules.RuleSet) {
        if (job?.isActive == true) return
        _state.value = State(running = true)
        val app = context.applicationContext
        appContext = app
        // 前台服务只负责防 freezer，失败也不影响扫描本身（只是可能又被冻结）
        CleanerScanService.start(app)
        job = scope.launch {
            try {
                val snap = CleanerEngine.scan(app, rules) { p -> _state.update { it.copy(progress = p) } }
                if (snap.cancelled) {
                    _state.value = State()
                } else {
                    _state.value = State(snapshot = snap)
                }
            } catch (e: Exception) {
                _state.value = State(error = e.message ?: e.javaClass.simpleName)
            } finally {
                CleanerScanService.stop(app)
            }
        }
    }

    fun cancelScan() {
        CleanerEngine.cancel()
        job?.cancel()
        _state.value = State()
        appContext?.let { CleanerScanService.stop(it) }
    }

    /** 删除后页面自己维护了清单：清掉运行时快照，避免离开再回来把已删的项复活。 */
    fun dropSnapshot() {
        _state.update { it.copy(snapshot = null) }
    }
}
