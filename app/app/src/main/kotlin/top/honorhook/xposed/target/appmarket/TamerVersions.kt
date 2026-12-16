package top.honorhook.xposed.target.appmarket

import io.github.libxposed.api.XposedModule
import top.honorhook.VersionName
import top.honorhook.xposed.core.HostVersion
import top.honorhook.xposed.core.MountEngine

/**
 * Tamer 家族的版本分发（2026-12-16 审计修复）。
 *
 * R8 改名按宿主版本分三档（docs/reverse/appmarket.md 有每档证据）：
 * - OLD：≤16.1.11.302（含 10.302/基线 9.302）——Feed/Push/Dialog/SearchAd 用 11.302 坐标；
 * - MID：16.1.12.303——该次 OTA 漂过的坐标（HEAD 基线）；
 * - MODERN：≥16.1.13.301——本任务适配的新坐标。
 * Mine/TabStripper 只有 MID/MODERN 差异，仍复用同一档位。
 *
 * 读不到版本时按 MID 挂并 WARN：MID 是上一个真机验证过的基线，盲挂最新 R8 名可能全线
 * NOT_RESOLVED；旧版宿主跑旧坐标也能正常工作。
 */
internal object TamerVersions {

    enum class Generation { OLD_16_1_11, MID_16_1_12, MODERN_16_1_13 }

    private const val MID_MIN = "16.1.12.303"
    private const val MODERN_MIN = "16.1.13.301"

    fun generation(
        module: XposedModule,
        apkPath: String?,
        packageName: String,
        hookName: String,
    ): Generation {
        val version = HostVersion.resolveHostVersion(apkPath, packageName)
        if (version == null) {
            module.log(
                android.util.Log.WARN, MountEngine.TAG,
                "market-tamer [$hookName] 宿主版本未知，按 $MID_MIN 版坐标挂载（不盲挂 $MODERN_MIN）",
            )
            return Generation.MID_16_1_12
        }
        return when {
            VersionName.compare(version, MODERN_MIN) >= 0 -> Generation.MODERN_16_1_13
            VersionName.compare(version, MID_MIN) >= 0 -> Generation.MID_16_1_12
            else -> Generation.OLD_16_1_11
        }
    }

    fun isLegacy(
        module: XposedModule,
        apkPath: String?,
        packageName: String,
        hookName: String,
    ): Boolean = generation(module, apkPath, packageName, hookName) != Generation.MODERN_16_1_13
}
