package top.honorhook.tools.ghostlock

import android.os.Build

/**
 * 临时Root 的入口闸门（2026-11-29 用户要求「只有机型对的情况下显示」）。
 *
 * 为什么必须按机型/内核过滤，而不是「进去再优雅失败」：
 * - 98260 载荷是按 **HONOR AAK-AN00 + 6.6.118** 编死的静态可执行文件（自带
 *   `[+] target: CVE-2026-98260 uid-0 (Honor AAK-AN00, 6.6.118)` 横幅）；
 * - 99491 的 `profile` + `syms.txt` 绑 6.6.118 家族的内核符号/偏移；
 * - 不符的机器上跑，最好情况是 no-match 退出，坏情况是内核态崩在别的地址上（验尸成本高）。
 *
 * 所以磁贴入口先过滤，不给「点进去试试」的机会。换机/OTA 后要放开，改这里的两组常量
 * 并同步重编 `app/native` 的载荷（见 app/native/README.md 的适配 4 步）。
 */
object GhostLockSupport {
    /** 载荷只对本机（HONOR AAK-AN00 / ro.product.device=HNAAK）做过实测。 */
    private val SUPPORTED_MODELS = setOf("AAK-AN00")

    /** 内核前缀：98260 静态载荷与 99491 的 profile/syms 都是这一族上测的。 */
    private const val SUPPORTED_KERNEL_PREFIX = "6.6.118"

    val model: String get() = Build.MODEL.orEmpty()

    /** `System.getProperty("os.version")` = `uname -r`，例如 6.6.118-android15-8-…-4k。 */
    val kernelRelease: String get() = System.getProperty("os.version").orEmpty()

    val isSupported: Boolean
        get() = model in SUPPORTED_MODELS && kernelRelease.startsWith(SUPPORTED_KERNEL_PREFIX)

    /** 机型/内核不符时的说明文案（当前只在需要解释时用，入口本身直接不显示）。 */
    val unsupportedReason: String
        get() = "当前机型 $model（内核 $kernelRelease）不在适配列表"
}
