package top.honorhook.xposed.target.gamekit

import io.github.libxposed.api.XposedModule
import io.github.libxposed.api.XposedModuleInterface
import top.honorhook.xposed.target.TargetHook

/**
 * GameKit 的**宿主进程**别名目标（2026-11-30 真机实证）。
 *
 * `com.hihonor.game.kitserver` 自己没有进程：`GameService` 的 `processName` 是 `com.hihonor.iaware`
 * （`dumpsys activity services com.hihonor.game.kitserver` 可复现），LSPosed 只在进程以 kitserver
 * 身份 fork 时才会把 kitserver 的 scope 带进来——开机后 GameService 是随 iaware 起来/被游戏拉起，
 * 那一刻未必命中。所以 scope.list 同时声明 iaware，用本对象在同一进程里补挂同一套切点。
 *
 * 两个对象的挂载体共用 [GameKitHook.installGameKit]；同一进程只会命中其中一个包名，不会双挂。
 */
object IawareGameKitHook : TargetHook {

    override val packageName = "com.hihonor.iaware"

    override fun install(module: XposedModule, param: XposedModuleInterface.PackageLoadedParam) =
        GameKitHook.installGameKit(module, param)
}
