package top.honorhook.xposed.target.videoeditor

import io.github.libxposed.api.XposedModule
import io.github.libxposed.api.XposedModuleInterface
import top.honorhook.FeatureCatalog
import top.honorhook.xposed.core.MountEngine
import top.honorhook.xposed.core.MountSession
import top.honorhook.xposed.data.RemoteConfig
import top.honorhook.xposed.target.TargetHook
import top.honorhook.xposed.target.logDisabled

/**
 * 荣耀视频编辑器 `com.hihonor.videoeditor` VIP 导出解锁（逆向实证见 `docs/reverse/videoeditor.md`，#37）。
 *
 * 宿主是相册跳转的独立编辑组件（底层小影 QuVideo `com.quvideo.sdk2b` templatesdk）。导出门控链
 * （smali 实证 153.0.0.253）：
 * `EditorManager.clickAction(Action)` → `VipStateManager.isALLPurchasedVipMaterial()Z`
 *   true → 走 SAVE_RIGHT（正常导出）；false → `showVipJumpDialog()` 弹「开通 VIP 会员」拦截弹窗。
 *
 * 判定体直译：`mVipState==1 || 草稿无 VIP 素材 || VIP 素材全在已购清单`。hookBefore 恒返 true =
 * 判定层放行。消费方全查证过（4 个：EditorManager.clickAction / AutoEditorManager.onActionSave /
 * LiveMusicUiController.isVipExportBlocked / VipStateManager.getFlagShowVipSaveButton），
 * **全部是导出/保存门控**，无其他语义误伤；顺带消除导出按钮的 VIP 角标。
 *
 * 锚点选择：类未混淆（`com.hihonor.videoeditor.vip.VipStateManager` 公开结构）、方法名是语义名
 * （非 R8 混淆）⇒ 直连反射轨按名匹配即可，不需要 DexHint 签名锚点。
 *
 * 已知边界（真机实测项，#37）：本地渲染导出放行即全通；若某模板特效走云端合成
 * （SDK `startCloudCompose` 路径），服务端仍会校验权益——端侧放行绕不过服务器，
 * 用一个 VIP 特效实测导出结果分辨。
 */
object VideoEditorVipHook : TargetHook {

    override val packageName = "com.hihonor.videoeditor"

    /** 判据日志前缀（沿用各 hook 历史口径，便于真机日志过滤）。 */
    private const val JUDGE_PREFIX = "videoeditor-vip-hook"

    override fun install(module: XposedModule, param: XposedModuleInterface.PackageLoadedParam) {
        if (!RemoteConfig.isEnabled(FeatureCatalog.KEY_VIDEOEDITOR_VIP_UNLOCK)) {
            logDisabled(module, FeatureCatalog.KEY_VIDEOEDITOR_VIP_UNLOCK, "VideoEditorVipHook")
            return
        }
        val session = MountEngine.open(
            "VideoEditorVipHook", packageName,
            param.applicationInfo?.sourceDir, FeatureCatalog.baselineVersionOf(packageName)
        )
        val loader = param.defaultClassLoader
        val task = object : MountEngine.Task {
            override val className = "com.hihonor.videoeditor.vip.VipStateManager"
            override val methodName = "isALLPurchasedVipMaterial"
            override val paramCount = 0
            override val returnType = "boolean"
            override val id = "vip:VipStateManager.isALLPurchasedVipMaterial"
            override val description = "导出门控恒放行（isALLPurchasedVipMaterial → true，VIP 弹窗不再触发）"
        }
        session.attemptMount(listOf(task), module, loader) { t -> mountVipGate(session, t, module, loader) }
    }

    private fun mountVipGate(session: MountSession, task: MountEngine.Task, module: XposedModule, loader: ClassLoader): MountEngine.Result =
        session.mount(task, module, loader) { _ ->
            // 纯查询方法（无副作用）：短路恒返 true。原判定走 mVipState/已购清单，全查证为导出门控。
            session.judge(module, task, JUDGE_PREFIX, "isALLPurchasedVipMaterial=true，导出已放行")
            java.lang.Boolean.TRUE
        }
}
