package top.honorhook.ui.toolbox

import android.content.Context
import top.honorhook.tools.ghostlock.shizuku.ShizukuExploitRunner

/**
 * 临时 Root 执行器（2026-11-03 建；2026-11-27 加回多漏洞版本选择；2026-11-28 按上游
 * `dada-cve-AN00` 的最终裁定收口；2026-11-29 用户指令「源码复制过来 … 其余的都不要了」
 * 只留两条实机验证过的链）。
 *
 * - CVE-2026-98260（fake cred + ksud late-load）：UAF 把 task->cred 换成全 caps 的 fake
 *   cred、清掉 selinux enforcing，再交 ksud late-load 拉起 KernelSU —— 不重启设备；
 *   单 boot 有效，重启即失效。判据是 /proc/modules 出现 kernelsu，不是探针 uid 0。
 * - CVE-2026-99491（Aoki）：cred-only root + 进程内 finit_module 加载 kernelsu，
 *   su 可用（上游 2026-11-29 实证 `KSU_DONE rc=0`、`su -c id` = uid 0），不重启设备。
 *
 * 已删：64560（上游 stage0 0/32 判死，`27ad777` 整链删除）、43499/89633/99233/98499/
 * 53361/98937/99163（未验证或会重启设备，按用户指令不要）。
 * 成功判据 = onComplete(0)；2 = 未命中且设备完好（源码常量 EXIT_NO_MATCH）。
 *
 * 内核适配：两条链的内核相关数据都在 assets 里（载荷、profile、ko 符号表），换内核
 * 只换资产，不改这里。
 */
object GhostLockRunner {

    /** 漏洞版本清单，顺序 = 展示顺序。 */
    enum class Backend(
        val label: String,
        val summary: String,
        /** 这条链会不会真的给 root：两条都会（98260 是临时 root，99491 会拉起 KernelSU）。 */
        val gainsRoot: Boolean,
    ) {
        Cve202698260("CVE-2026-98260", "拉起 KernelSU 的临时 root，重启设备就失效", true),
        Cve202699491Aoki("CVE-2026-99491", "加载 KernelSU，su 可用，不用重启设备", true),
    }

    private const val PAYLOAD_98260 = "cve98260/cve-2026-98260-zerocred"

    /* 99491 的三件套与 98499 的 slide leak 都在 assets 里：换内核 = 换这几个文件。 */
    private const val PAYLOAD_99491 = "cve99491-aoki/cve-2026-99491-exp"
    private const val PROFILE_99491 = "cve99491-aoki/profile"
    private const val SYMS_99491 = "cve99491-aoki/syms.txt"

    @Volatile
    private var runner: ShizukuExploitRunner? = null

    fun runnerOf(context: Context): ShizukuExploitRunner =
        runner ?: synchronized(this) {
            runner ?: ShizukuExploitRunner(context.applicationContext).also { runner = it }
        }

    private fun asset(context: Context, path: String): ByteArray =
        context.assets.open(path).use { it.readBytes() }

    /** 完整执行。返回 (成功, 摘要)；IO 线程调用。 */
    suspend fun run(
        context: Context,
        backend: Backend,
        onLog: (String) -> Unit,
        onStatus: ((step: String, status: String) -> Unit)?,
    ): Pair<Boolean, String> {
        val code = when (backend) {
            Backend.Cve202698260 -> {
                val payload = runCatching { asset(context, PAYLOAD_98260) }.getOrElse {
                    return Pair(false, "载荷读取失败：${it.message ?: "unknown"}")
                }
                runnerOf(context).runCve98260(payload, onLog = onLog, onStatus = onStatus)
            }
            Backend.Cve202699491Aoki -> {
                val loaded = runCatching {
                    Triple(
                        asset(context, PAYLOAD_99491),
                        asset(context, PROFILE_99491),
                        asset(context, SYMS_99491),
                    )
                }.getOrElse { return Pair(false, "载荷读取失败：${it.message ?: "unknown"}") }
                runnerOf(context).runCve99491Aoki(
                    payload = loaded.first,
                    profile = loaded.second,
                    syms = loaded.third,
                    onLog = onLog,
                    onStatus = onStatus,
                )
            }
        }
        return when (code) {
            0 -> when (backend) {
                Backend.Cve202698260 -> Pair(true, "ROOT_SUCCESS · KernelSU 已 late-load（重启失效）")
                Backend.Cve202699491Aoki -> Pair(true, "KSU_DONE · KernelSU 已加载，su 可用")
            }
            2 -> Pair(false, "未命中（设备完好，无需重启）")
            12 -> Pair(false, "需要重启后才能再试（exit=12）")
            else -> Pair(false, "执行失败（exit=$code）")
        }
    }
}
