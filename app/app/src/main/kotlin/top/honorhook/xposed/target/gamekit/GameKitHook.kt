package top.honorhook.xposed.target.gamekit

import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.util.Log
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedModule
import io.github.libxposed.api.XposedModuleInterface
import top.honorhook.FeatureCatalog
import top.honorhook.xposed.data.RemoteConfig
import top.honorhook.xposed.target.TargetHook
import top.honorhook.xposed.target.logDisabled

/**
 * 荣耀游戏套件 `com.hihonor.game.kitserver`（GameKit.apk，基线 12.0.0.023，
 * `system-files/gamekit-jadx` 反编译实证）。极客模式「温度/电量过高自动关闭」的**真正源头**在这里，
 * 不在 `com.hihonor.geekcenter`——极客中心只是接收 101/102 告警后记账、重开。
 *
 * 触发链（实证）：
 * - 电量：`defpackage.Y0`（`BroadcastReceiver`，构造参数 `a` 为分支号，2=电池）在
 *   `onReceive` 里读 `ACTION_BATTERY_CHANGED` 的 level/scale，阈值 `C0009c0.f = 30`（%）。
 *   低于阈值写 `is_enabled_bat_protect=1`，若 `c`（=geek_status 已开）则写 `geek_status=0`、
 *   `C0009c0.e()`、`d(102)`（`startForegroundService` 通知极客中心）。
 * - 温度：`com.hihonor.game.kitserver.gameService.GameServiceImpl` 的 binder `case 209`
 *   → `defpackage.C0007b0.g(String)`（毫摄氏度字符串），阈值 `g=48℃` 触发、`h=46℃` 复位；
 *   触发同样写 `is_enabled_temp_protect=1` + `geek_status=0` + `e()` + `d(101)`。
 * - `C0009c0.e()` 把 `{"geek_status":0}` 交给 `C0013e0`（GueService）落设置；
 *   `C0009c0.d(int)` 发 `com.hihonor.geekcenter.ACTION_GEEK_FOR_SERVICE` + `EXTRA_ID=101/102`。
 *
 * 两处切点（都在判定入口，切断后保护位/通知/记账全不发生，宿主日志仍会打印判定过程）：
 * 1) `C0007b0.g(String)` 直接吞掉温度值 —— 温度再高也不会降级；
 * 2) `Y0.onReceive` 只在电池分支（字段 `a == 2`）早退 —— 不影响同类里的音量/ NFC 分支。
 *
 * 版本适配：三个类都是 R8 混淆名（`defpackage.*`），OTA 后按日志标签 `GeekSafeProtect` /
 * `GeekManager`（`setGeekTempValue`）重新定位；`GameServiceImpl` 未混淆，可作锚点反查 209 分支。
 */
object GameKitHook : TargetHook {

    override val packageName = "com.hihonor.game.kitserver"

    private const val TAG = "HonorHook"
    // jadx 把这些默认包名类重命名成 `defpackage.C0007b0` 这类假名（源码注释 `renamed from: b0`），
    // 运行时真名是 `b0` / `c0` / `Y0`。两个都试一遍，避免被反编译工具的命名骗到。
    private val CLS_MANAGER = listOf("b0", "defpackage.C0007b0")        // GeekManager
    private val CLS_PROTECT = listOf("c0", "defpackage.C0009c0")        // GeekSafeProtect
    private val CLS_RECEIVER = listOf("Y0", "defpackage.Y0")            // 电池/音量/NFC 共用 receiver
    private const val BATTERY_BRANCH = 2
    private const val KEY_GEEK_STATUS = "geek_status"

    override fun install(module: XposedModule, param: XposedModuleInterface.PackageLoadedParam) =
        installGameKit(module, param)

    /** 真正的挂载体：kitserver 与 iaware 两个宿主包共用（见 IawareGameKitHook）。 */
    internal fun installGameKit(module: XposedModule, param: XposedModuleInterface.PackageLoadedParam) {
        val tempOn = RemoteConfig.isEnabled(FeatureCatalog.KEY_GAMEKIT_DISABLE_TEMP_AUTO_CLOSE)
        val battOn = RemoteConfig.isEnabled(FeatureCatalog.KEY_GAMEKIT_DISABLE_LOW_BATT_AUTO_CLOSE)
        val keepOn = RemoteConfig.isEnabled(FeatureCatalog.KEY_GAMEKIT_RESTART_PERSISTENT)
        if (!tempOn && !battOn && !keepOn) {
            logDisabled(module, FeatureCatalog.KEY_GAMEKIT_DISABLE_TEMP_AUTO_CLOSE, "GameKitHook")
            return
        }
        val loader = param.defaultClassLoader
        if (tempOn) hookTempValue(module, loader)
        if (battOn) hookBatteryBranch(module, loader)
        if (keepOn) hookInitKeepState(module, loader)
    }

    /** `C0007b0.g(String)`：温度值入口（毫摄氏度）。命中「禁温度自动关闭」时整段吞掉。 */
    private fun hookTempValue(module: XposedModule, loader: ClassLoader) {
        val method = runCatching {
            loadClass(loader, CLS_MANAGER)
                .getDeclaredMethod("g", String::class.java)
        }.onFailure {
            module.log(Log.WARN, TAG, "GameKitHook: C0007b0.g(String) 未找到（${it.message}）")
        }.getOrNull() ?: return
        method.isAccessible = true
        runCatching {
            module.hook(method)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .setId("gamekit:temp.value")
                .intercept { chain ->
                    val temp = chain.args.getOrNull(0) as? String
                    module.log(Log.INFO, TAG, "GameKitHook: 忽略温度值 temp=$temp（禁止高温自动关闭）")
                    null
                }
        }.onFailure {
            module.log(Log.WARN, TAG, "GameKitHook: 温度 hook 失败（${it.message}）")
        }
    }

    /**
     * `Y0.onReceive(Context,Intent)`：该类同时承担音量（分支 0）、NFC（分支 1）、电池（分支 2），
     * 所以只在 `a == 2` 时早退；字段名 `a` 是混淆后的构造参数，取不到就照常放行（不影响其它分支）。
     */
    private fun hookBatteryBranch(module: XposedModule, loader: ClassLoader) {
        val method = runCatching {
            loadClass(loader, CLS_RECEIVER)
                .getDeclaredMethod("onReceive", Context::class.java, Intent::class.java)
        }.onFailure {
            module.log(Log.WARN, TAG, "GameKitHook: Y0.onReceive 未找到（${it.message}）")
        }.getOrNull() ?: return
        method.isAccessible = true
        val branchField = runCatching {
            loadClass(loader, CLS_RECEIVER).getDeclaredField("a").apply { isAccessible = true }
        }.getOrNull()
        if (branchField == null) {
            module.log(Log.WARN, TAG, "GameKitHook: Y0.a 分支字段未找到，电量 hook 跳过（避免影响音量/NFC）")
            return
        }
        runCatching {
            module.hook(method)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .setId("gamekit:battery.branch")
                .intercept { chain ->
                    val branch = runCatching { branchField.getInt(chain.thisObject) }.getOrDefault(-1)
                    if (branch == BATTERY_BRANCH) {
                        module.log(Log.INFO, TAG, "GameKitHook: 忽略电量广播（禁止低电自动关闭）")
                        null
                    } else {
                        chain.proceed()
                    }
                }
        }.onFailure {
            module.log(Log.WARN, TAG, "GameKitHook: 电量 hook 失败（${it.message}）")
        }
    }

    /**
     * `C0009c0.c(Context)`：kitserver 每次启动（含开机）的 GeekSafeProtect 初始化，内部三连写
     * `h("Global", 0, "geek_status"/"is_enabled_temp_protect"/"is_enabled_bat_protect")`
     * ——**这就是"重启后极客模式全关"的真正原因**（`GameKitServerImpl.java:1390` → `B.c(context)`）。
     *
     * 做法：proceed 前后各读一次，开机前是开（1）就写回 1。两个保护位保持宿主自己清零（无害：
     * 保护位只表示"是否刚被保护关停"，geek_status 才是用户状态）。`custom_mode_index` 宿主不清，
     * 所以写回后等价于"恢复上次的设置"。用户主动关停走的是 `211` 消息 → `C0007b0.c/h`，不经过这里，不受影响。
     */
    private fun hookInitKeepState(module: XposedModule, loader: ClassLoader) {
        val method = runCatching {
            loadClass(loader, CLS_PROTECT).getDeclaredMethod("c", Context::class.java)
        }.onFailure {
            module.log(Log.WARN, TAG, "GameKitHook: C0009c0.c(Context) 未找到（${it.message}）")
        }.getOrNull() ?: return
        method.isAccessible = true
        runCatching {
            module.hook(method)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .setId("gamekit:init.keep_state")
                .intercept { chain ->
                    val context = chain.args.getOrNull(0) as? Context
                    val wasOn = context != null &&
                        Settings.Global.getInt(context.contentResolver, KEY_GEEK_STATUS, 0) == 1
                    val result = chain.proceed()
                    if (wasOn && context != null) {
                        runCatching {
                            Settings.Global.putInt(context.contentResolver, KEY_GEEK_STATUS, 1)
                            module.log(Log.INFO, TAG, "GameKitHook: 初始化后写回 geek_status=1（重启保持）")
                        }.onFailure {
                            module.log(Log.WARN, TAG, "GameKitHook: 写回 geek_status 失败（${it.message}）")
                        }
                    }
                    result
                }
        }.onFailure {
            module.log(Log.WARN, TAG, "GameKitHook: 初始化保持 hook 失败（${it.message}）")
        }
    }

    /** 按候选名依次尝试加载（jadx 假名 vs 运行时真名）。 */
    private fun loadClass(loader: ClassLoader, candidates: List<String>): Class<*> {
        var last: Throwable? = null
        for (name in candidates) {
            val cls = runCatching { Class.forName(name, false, loader) }.getOrElse {
                last = it
                null
            }
            if (cls != null) return cls
        }
        throw last ?: ClassNotFoundException(candidates.first())
    }
}
