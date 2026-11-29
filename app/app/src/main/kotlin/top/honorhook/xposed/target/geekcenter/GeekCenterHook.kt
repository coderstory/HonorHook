package top.honorhook.xposed.target.geekcenter

import android.content.Context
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
 * 荣耀极客中心 `com.hihonor.geekcenter`（基线 12.0.0.001，`system-files/geekcenter-jadx` 反编译实证）。
 *
 * 宿主结构（12.0.0.001，2399 类，只 4 个组件）：
 * - `GeekService`（`com.hihonor.geekcenter.geekService.GeekService`）：前台服务，`EXTRA_ID` 分派——
 *   100 开、1000 关、1001/1002 撤通知；**101=温度告警、102=电量告警** 到来时关通知 + `f1.a.d()` 记账 + `b()` 下发关停。
 * - 状态存 **`Settings.Global`**：`geek_status`(0/1)、`custom_mode_index`、`is_enabled_temp_protect`、
 *   `is_enabled_bat_protect`；写入走 GameService binder（`V0.a.c("Global:geek_status:1")`，`V0/a.java:113`）。
 * - `f1.a`（`GeekAutoRecovery`，日志标签同名）：
 *   `c(Context,int)` = 该保护开关是否仍开启（读 `is_enabled_{temp,bat}_protect`）；
 *   `d(Context,int)` = 收到 101/102 后记录 close_reason 并注册 flag 观察者；
 *   `g(Context,int,boolean)` = 真正的「自动恢复」——写 `Global:geek_status:1`、重发极客参数、重开前台服务；
 *   前置条件是 `c(reason)==false` 且 `c(other)==false`（即两种保护都被关掉）。
 *
 * 三个功能的落点（全部复用宿主自己的恢复逻辑，不自己拼写状态）：
 * 1) 禁温度自动关闭：让 `c(ctx,1)` 恒返回 false ⇒ 宿主认为温度保护已关，`g()` 走恢复分支；
 * 2) 禁电量自动关闭：同上，`c(ctx,2)` 恒 false；
 * 3) 重启后保持上次设置：`GeekService.onCreate` 里若 `geek_auto_recovery.user_switch_intent=true`
 *    但 `geek_status==0`（重启被清），把 close_reason 置 1 后调 `f1.a.g(ctx,1,false)` 走宿主恢复路径。
 *
 * 版本适配：`f1.a` 是 R8 混淆名（包名单字母），OTA 后按日志标签 `GeekAutoRecovery`
 * 或字符串 `protect flag still enabled, allowRetry=` 重新定位；`GeekService` 未混淆，跨版本稳。
 */
object GeekCenterHook : TargetHook {

    override val packageName = "com.hihonor.geekcenter"

    private const val TAG = "HonorHook"
    private const val CLS_AUTO_RECOVERY = "f1.a"
    private const val CLS_SERVICE = "com.hihonor.geekcenter.geekService.GeekService"

    private const val PREF_AUTO_RECOVERY = "geek_auto_recovery"
    private const val KEY_USER_INTENT = "user_switch_intent"
    private const val KEY_CLOSE_REASON = "close_reason"
    private const val KEY_GEEK_STATUS = "geek_status"

    override fun install(module: XposedModule, param: XposedModuleInterface.PackageLoadedParam) {
        val tempOn = RemoteConfig.isEnabled(FeatureCatalog.KEY_GEEKCENTER_DISABLE_TEMP_AUTO_CLOSE)
        val battOn = RemoteConfig.isEnabled(FeatureCatalog.KEY_GEEKCENTER_DISABLE_LOW_BATT_AUTO_CLOSE)
        val restoreOn = RemoteConfig.isEnabled(FeatureCatalog.KEY_GEEKCENTER_RESTART_PERSISTENT)
        if (!tempOn && !battOn && !restoreOn) {
            logDisabled(module, FeatureCatalog.KEY_GEEKCENTER_DISABLE_TEMP_AUTO_CLOSE, "GeekCenterHook")
            return
        }
        val loader = param.defaultClassLoader
        hookProtectFlag(module, loader, tempOn, battOn, restoreOn)
        if (restoreOn) hookBootRestore(module, loader)
    }

    /**
     * `f1.a.c(Context,int)Z`：保护开关是否仍开启。
     * 命中对应功能时返回 false ⇒ 宿主 `g()` 认为保护已解除，从而执行自动恢复（温度/电量关闭后重新开极客模式）。
     * 说明：`restoreOn` 也让它返回 false——重启恢复复用同一条 `g()`，其前置检查包含两个保护位；
     * 否则「只开重启保持、不开禁自动关闭」时恢复会因保护位仍在而被宿主自己跳掉。
     */
    private fun hookProtectFlag(
        module: XposedModule,
        loader: ClassLoader,
        tempOn: Boolean,
        battOn: Boolean,
        restoreOn: Boolean,
    ) {
        val method = runCatching {
            Class.forName(CLS_AUTO_RECOVERY, false, loader)
                .getDeclaredMethod("c", Context::class.java, Int::class.javaPrimitiveType)
        }.onFailure {
            module.log(Log.WARN, TAG, "GeekCenterHook: f1.a.c(Context,int) 未找到（混淆名漂移？${it.message}）")
        }.getOrNull() ?: return
        method.isAccessible = true
        runCatching {
            module.hook(method)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .setId("geekcenter:protect.flag")
                .intercept { chain ->
                    val reason = chain.args.getOrNull(1) as? Int
                    val forcedOff = restoreOn || (reason == 1 && tempOn) || (reason == 2 && battOn)
                    if (forcedOff) {
                        false
                    } else {
                        chain.proceed()
                    }
                }
        }.onFailure {
            module.log(Log.WARN, TAG, "GeekCenterHook: 保护位 hook 失败（${it.message}）")
        }
    }

    /**
     * `GeekService.onCreate()`：每次服务进程起来（含开机 sticky 重启）跑一次。
     * 若用户上次是「开」但 `geek_status` 已被重置为 0，把 close_reason 置 1 后调用宿主 `f1.a.g(ctx,1,false)`
     * ——即宿主自己的自动恢复路径（写回 geek_status=1 + 重发极客参数 + 重开前台服务 + 重发 100 通知）。
     */
    private fun hookBootRestore(module: XposedModule, loader: ClassLoader) {
        val serviceClass = runCatching { Class.forName(CLS_SERVICE, false, loader) }.getOrNull()
        val onCreate = serviceClass?.getDeclaredMethod("onCreate")
        if (onCreate == null) {
            module.log(Log.WARN, TAG, "GeekCenterHook: GeekService.onCreate 未找到，重启恢复跳过")
            return
        }
        val recoveryClass = runCatching { Class.forName(CLS_AUTO_RECOVERY, false, loader) }.getOrNull()
        val recover = runCatching {
            recoveryClass?.getDeclaredMethod(
                "g",
                Context::class.java,
                Int::class.javaPrimitiveType,
                Boolean::class.javaPrimitiveType,
            )
        }.getOrNull()
        if (recover == null) {
            module.log(Log.WARN, TAG, "GeekCenterHook: f1.a.g(Context,int,boolean) 未找到，重启恢复跳过")
            return
        }
        recover.isAccessible = true
        runCatching {
            module.hook(onCreate)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .setId("geekcenter:boot.restore")
                .intercept { chain ->
                    val result = chain.proceed()
                    runCatching { restoreIfNeeded(module, chain.thisObject as Context, recover) }
                        .onFailure { module.log(Log.WARN, TAG, "GeekCenterHook: 重启恢复失败（${it.message}）") }
                    result
                }
        }.onFailure {
            module.log(Log.WARN, TAG, "GeekCenterHook: onCreate hook 失败（${it.message}）")
        }
    }

    private fun restoreIfNeeded(module: XposedModule, context: Context, recover: java.lang.reflect.Method) {
        val prefs = context.getSharedPreferences(PREF_AUTO_RECOVERY, Context.MODE_PRIVATE)
        if (!prefs.getBoolean(KEY_USER_INTENT, false)) return
        val status = Settings.Global.getInt(context.contentResolver, KEY_GEEK_STATUS, 0)
        if (status != 0) return
        // 宿主 g() 要求 close_reason == reason，重启丢状态时 close_reason 可能为 0 ⇒ 先落一个「温度关闭」原因。
        prefs.edit().putInt(KEY_CLOSE_REASON, 1).apply()
        val restored = recover.invoke(null, context, 1, false) as? Boolean ?: false
        module.log(
            Log.INFO,
            TAG,
            "GeekCenterHook: 重启后恢复极客模式（user_switch_intent=true, geek_status=0）→ ${if (restored) "已恢复" else "宿主拒绝（保护位仍开？）"}",
        )
    }
}
