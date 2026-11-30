package top.honorhook.xposed.target

import top.honorhook.FeatureCatalog
import top.honorhook.xposed.data.HookPoint
import top.honorhook.xposed.data.InstallerConfigTable

/**
 * 包管理器 14.0.39.301 专属挂载表（2026-11-30 反编译 installer-39 逐点重定位；手写表）。
 *
 * 与 38.301 表的 11 点对照（本版特征：**R8 逐点散漂**，没有整体重构，锚点串全部存活）：
 * - 广告请求：`p81.a(String)Z` → `v81.a(String)Z`（锚点串仍在；DexKit 漂移命中实证）。
 * - AB 请求：`kc1.u(Z)V` → `sc1.x(Z)V`（锚点串仍在；同为 static）。
 * - 云控 j/e、h/c：`CommonConfigManager.e(String)Z` / `c(Rsp)String` **完全未漂移**（直连复用）。
 * - 弹窗门 + 提示卡：38.301 的 `lc1.A1` / `lc1.D1` 两类**合并进 `tc1` 一类**
 *   （`z1(I,SafeModeRise,RbiTempBean,Z)Z` / `C1(CardTipsRecord,String,Z,String)Z`，
 *   参数序列与 37.301 基线逐位一致；注意 tc1 里另有 `A1(I)Z`/`D1(SettingMenuBadgeEntry)Z`
 *   是同名不同点，别按名字误选）。
 * - 底部推广卡：`PackageInstallerActivity.B0()V` → `C0()V`（同体内联，锚点串仍在）。
 * - 联网安全检测：HnAppCheckJob 再重构——manager `bd1` → `jd1`（isHn 字段 `a` + 静态工厂
 *   `a(Z)Lld1;` 未漂移），两管线 `ed1`/`id1` → `md1`(荣耀云)/`qd1`(通用)，入口仍为
 *   `b(Lsd1;Z)V`（回调 sd1 = PackageInstallerActivity$b 合成持有 Activity；其 `c(Lld1;Lde1;)V`
 *   = 38.301 的 `c(dd1, vd1)` 投递口）。**Activity 的 job 持有字段 `D0` → `H0`**
 *   （D0 现在是个 View），CHECK_BYPASS_JOB 准备段按候选名+结构匹配找 job。
 * - 指纹：`lt1.w0(Context, cv1)` → `vt1.x0(Context, nv1)`（大工具类整体改名；x0 体内仍是
 *   fusionAuth + 密码/图案/指纹标题资源 + TAG `PwdControlUtil`；回调接口 `cv1` → `nv1`
 *   （`a(Z)V` 结果 + `b()V` 清弹窗，拦截侧按签名反射不受改名影响）。同类的
 *   `y0(Context,nv1,String)` 是设置页入口（PackageInstallSettingActivity/SafeModeSettingActivity
 *   调用），不挂；安装链路只走 x0（PackageInstallerActivity/tc1 调用）。
 *
 * 逆向实证（MT MCP，2026-11-30）：jd1.<init> 按 isHn 二选一 new md1/qd1 存入字段 b；
 * md1.b 体首行日志 TAG 就是 "HnAppCheckJob" + "startCheck()"。
 * 运行判据：装机后 `installed 11/11`（两检测管线都计点，运行时只走其一）。
 */
internal val INSTALLER_POINTS_14_0_39_301: List<HookPoint> = listOf(
    HookPoint(
        id = "ad-request:AdCondition.checkIsSupportAdRequest",
        kind = "CONST",
        feature = FeatureCatalog.KEY_INSTALLER_AD,
        className = "v81",
        methodName = "a",
        paramCount = 1,
        returnType = "boolean",
        value = InstallerConfigTable.AD_REQUEST_NOT_SUPPORTED,
        dexStrings = listOf("checkIsSupportAdRequest() personalizedRecommendationSwitchOpen = false"),
        dexParamTypes = listOf("java.lang.String"),
        description = "R4 广告请求条件恒 false（p81.a → v81.a；V3/V4 两条链路都不发请求）",
    ),
    HookPoint(
        id = "ad-source:AdRespV4.getAdAppList",
        kind = "CONST",
        feature = FeatureCatalog.KEY_INSTALLER_AD,
        className = "com.hihonor.packageinstaller.entity.resp.AdRespV4",
        methodName = "getAdAppList",
        paramCount = 0,
        returnType = "java.util.List",
        value = emptyList<Any>(),
        description = "R1 安装页广告响应数据源恒空表（本版未漂移，保留直连）",
    ),
    HookPoint(
        id = "ab-request:AbExpUtils.updateAbExpStrategy",
        kind = "BLOCK",
        feature = FeatureCatalog.KEY_INSTALLER_AD,
        className = "sc1",
        methodName = "x",
        paramCount = 1,
        returnType = "void",
        dexStrings = listOf("updateAbExpStrategy() network close"),
        dexParamTypes = listOf("boolean"),
        description = "R4 AB 实验请求不发（kc1.u → sc1.x）",
    ),
    HookPoint(
        id = "installer:CommonConfig.isNewTaskStartInstallBySourcePkg",
        kind = "CONST",
        feature = FeatureCatalog.KEY_INSTALLER_NO_INTERCEPT,
        className = "com.hihonor.packageinstaller.hncust.commonconfig.CommonConfigManager",
        methodName = "e",
        paramCount = 1,
        returnType = "boolean",
        value = InstallerConfigTable.THIRD_PARTY_JUMP_NOT_INTERCEPTED,
        dexStrings = listOf("isNewTaskStartInstallBySourcePkg"),
        dexParamTypes = listOf("java.lang.String"),
        description = "R2 三方安装异常跳转拦截名单不命中（e 未漂移，恒 false）",
    ),
    HookPoint(
        id = "installer:CommonConfig.getSafeModeConfigJsonFromRsp",
        kind = "CONST",
        feature = FeatureCatalog.KEY_INSTALLER_NO_INTERCEPT,
        className = "com.hihonor.packageinstaller.hncust.commonconfig.CommonConfigManager",
        methodName = "c",
        paramCount = 1,
        returnType = "java.lang.String",
        value = InstallerConfigTable.SAFE_MODE_ALL_OFF_JSON,
        dexStrings = listOf("initGetSafeModeConfig"),
        dexParamTypes = listOf("com.hihonor.packageinstaller.entity.resp.CommonConfigResponse"),
        description = "R3 安全模式默认全关 JSON（c 未漂移，网络响应即时应用点）",
    ),
    HookPoint(
        id = "installer:SafeModeDialogGate.isShowGuideOpenSafeModeDialog",
        kind = "CONST",
        feature = FeatureCatalog.KEY_INSTALLER_NO_SAFE_PROMPT,
        className = "tc1",
        methodName = "z1",
        paramCount = 4,
        returnType = "boolean",
        value = InstallerConfigTable.SAFE_MODE_GUIDE_DIALOG_NOT_SHOWN,
        dexStrings = listOf("isShowGuideOpenSafeModeDialog input params not available. triggerType = "),
        dexParamTypes = listOf(
            "int",
            "com.hihonor.packageinstaller.entity.resp.SafeModeRise",
            "com.hihonor.packageinstaller.rbi.RbiTempBean",
            "boolean",
        ),
        description = "R5 安全模式引导弹窗不展示（lc1.A1 → tc1.z1，参数序列一致；lc1 两类合并进 tc1）",
    ),
    HookPoint(
        id = "installer:SafeModeCard.isSupportSafeModeCardShow",
        kind = "CONST",
        feature = FeatureCatalog.KEY_INSTALLER_NO_SAFE_PROMPT,
        className = "tc1",
        methodName = "C1",
        paramCount = 4,
        returnType = "boolean",
        value = InstallerConfigTable.SAFE_MODE_CARD_NOT_SHOWN,
        dexStrings = listOf("isSupportSafeModeCardShow() pageIndex="),
        dexParamTypes = listOf(
            "com.hihonor.packageinstaller.utils.CardTipsRecord",
            "java.lang.String",
            "boolean",
            "java.lang.String",
        ),
        description = "R5 安装页安全模式提示卡不展示（lc1.D1 → tc1.C1，参数序列一致）",
    ),
    HookPoint(
        id = "installer:SafeModeCard.setSafeModeBottomSheetShow",
        kind = "BLOCK",
        feature = FeatureCatalog.KEY_INSTALLER_NO_SAFE_PROMPT,
        className = "com.android.packageinstaller.PackageInstallerActivity",
        methodName = "C0",
        paramCount = 0,
        returnType = "void",
        dexStrings = listOf("setSafeModeBottomSheetShow() first return"),
        description = "R5 安全模式底部推广卡不展示（Activity.B0 → C0()V；空实现阻断）",
    ),
    HookPoint(
        id = "installer:SecurityCheck.bypass",
        kind = "CHECK_BYPASS_JOB",
        feature = FeatureCatalog.KEY_INSTALLER_SKIP_CHECK,
        className = "md1",
        methodName = "b",
        paramCount = 2,
        returnType = "void",
        value = true, // isHn 兜底值（正常路径读 jd1.a）
        dexStrings = listOf("startCheck()"),
        dexParamTypes = listOf("sd1", "boolean"),
        description = "R6 联网安全检测短路·荣耀云管线（HnAppCheckJob → md1.b；回调 jd1.a(true) 通过结果）",
    ),
    HookPoint(
        id = "installer:SecurityCheck.bypass.generic",
        kind = "CHECK_BYPASS_JOB",
        feature = FeatureCatalog.KEY_INSTALLER_SKIP_CHECK,
        className = "qd1",
        methodName = "b",
        paramCount = 2,
        returnType = "void",
        value = false,
        dexStrings = listOf("startCheck()"),
        dexParamTypes = listOf("sd1", "boolean"),
        description = "R6 联网安全检测短路·通用管线（HnAppCheckJob → qd1.b；回调 jd1.a(false) 通过结果）",
    ),
    HookPoint(
        id = "installer:FingerprintAuth.bypass",
        kind = "FINGERPRINT_BYPASS",
        feature = FeatureCatalog.KEY_INSTALLER_SKIP_CHECK,
        className = "vt1",
        methodName = "x0",
        paramCount = 2,
        returnType = "void",
        dexClassStrings = listOf("PwdControlUtil"),
        dexParamTypes = listOf("android.content.Context", "nv1"),
        description = "R6 安装指纹校验直接通过（lt1.w0 → vt1.x0；回调 b()+a(true)）",
    ),
)
