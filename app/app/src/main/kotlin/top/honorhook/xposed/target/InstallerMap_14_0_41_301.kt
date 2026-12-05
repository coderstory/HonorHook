package top.honorhook.xposed.target

import top.honorhook.FeatureCatalog
import top.honorhook.xposed.data.HookPoint
import top.honorhook.xposed.data.InstallerConfigTable

/**
 * 包管理器 14.0.41.301 专属挂载表（2026-12-04 jadx 反编译 installer-41 逐点重定位；手写表）。
 * 11 点全部直连钉死，不再依赖 DexKit 兜底（适配前盲挂判据 `installed 9/11`）。
 *
 * 逐点（`→` 左为 39.301 名，右为本版名；锚点串见各行 dexStrings，全部存活）：
 * - 广告请求：`v81.a(String)Z` → **`b91.a(String)Z`**（类 TAG AdRequestConditionImpl）。
 * - 广告响应数据源：`AdRespV4.getAdAppList()` 未漂移（实体类不混淆）。
 * - AB 请求：`sc1.x(Z)V` → **`fd1.x(Z)V`**（类 TAG AbExpUtils，方法名 x 未变）。
 * - 三方跳转 / 安全模式配置：`CommonConfigManager.e(String)Z` / `c(CommonConfigResponse)String`
 *   未漂移（`c` 的实参类型是实体类，非混淆）。
 * - 弹窗门 / 提示卡：39.301 的 `tc1.z1(I,SafeModeRise,RbiTempBean,Z)Z` → **`gd1.A1(...)`**、
 *   `tc1.C1(CardTipsRecord,String,Z,String)Z` → **`gd1.D1(...)`**（参数序列逐位一致；gd1 是
 *   本版的安全模式大工具类，`qu1.C0` 的调用点也在这个类里）。
 * - 底部推广卡：`PackageInstallerActivity.C0()V` → **`D0()V`**（体内首行日志
 *   "setSafeModeBottomSheetShow() first return"，方法名又漂了一次；别再按 C0/D0 的旧义死记）。
 * - 联网安全检测：manager `jd1` → **`wd1`**（字段 `a:boolean` + 静态工厂 `a(Z)Lyd1;`）；
 *   两管线 `md1`/`qd1` → **`zd1`(荣耀云/HnAppCheckJob)/`de1`(通用/HwAppCheckJob)**，
 *   入口仍 `b(Lfe1;Z)V`（回调 `fe1` = PackageInstallerActivity$b；投递口 `c(Lyd1;Lqe1;)V`）。
 *   Activity 的 job 持有字段仍是 **`H0`**（CHECK_BYPASS_JOB 准备段候选名已含 H0）。
 * - 指纹：`vt1.x0(Context, nv1)` → **`qu1.C0(Context, iw1)`**（大工具类整体改名；C0 体内仍是
 *   fusionAuth + 密码/指纹标题资源 + TAG `PwdControlUtil`；调用点 gd1:1544）。同类的
 *   `D0(Context,iw1,String)` 是带标题重载（无安装链路调用者），不挂；`x0(...)` 在本版已变成
 *   无关的 ExpandableTextView 工具方法，**不能按方法名 x0 找**。
 *
 * jadx 行号锚（2026-12-04，sources/defpackage/）：`b91.java:25`（ad 判定日志）、
 * `fd1.java:368`（AB 判定）、`gd1.java:151`（A1 体内日志）/`:450`（D1 体内日志）/
 * `:1544`（qu1.C0 调用点）、`zd1.java:271`（HnAppCheckJob.b）、`de1.java:163`（HwAppCheckJob.b）、
 * `wd1.java:15`（isHn 二选一 new zd1/de1）、`qu1.java:141`（C0 Context+iw1 → FusionAuth）。
 */
internal val INSTALLER_POINTS_14_0_41_301: List<HookPoint> = listOf(
    HookPoint(
        id = "ad-request:AdCondition.checkIsSupportAdRequest",
        kind = "CONST",
        feature = FeatureCatalog.KEY_INSTALLER_AD,
        className = "b91",
        methodName = "a",
        paramCount = 1,
        returnType = "boolean",
        value = InstallerConfigTable.AD_REQUEST_NOT_SUPPORTED,
        dexStrings = listOf("checkIsSupportAdRequest() personalizedRecommendationSwitchOpen = false"),
        dexParamTypes = listOf("java.lang.String"),
        description = "R4 广告请求条件恒 false（v81→b91.a；V3/V4 两条链路都不发请求）",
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
        className = "fd1",
        methodName = "x",
        paramCount = 1,
        returnType = "void",
        dexStrings = listOf("updateAbExpStrategy() network close"),
        dexParamTypes = listOf("boolean"),
        description = "R4 AB 实验请求不发（sc1→fd1.x，方法名未变）",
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
        className = "gd1",
        methodName = "A1",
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
        description = "R5 安全模式引导弹窗不展示（tc1.z1 → gd1.A1，参数序列一致）",
    ),
    HookPoint(
        id = "installer:SafeModeCard.isSupportSafeModeCardShow",
        kind = "CONST",
        feature = FeatureCatalog.KEY_INSTALLER_NO_SAFE_PROMPT,
        className = "gd1",
        methodName = "D1",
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
        description = "R5 安装页安全模式提示卡不展示（tc1.C1 → gd1.D1，参数序列一致）",
    ),
    HookPoint(
        id = "installer:SafeModeCard.setSafeModeBottomSheetShow",
        kind = "BLOCK",
        feature = FeatureCatalog.KEY_INSTALLER_NO_SAFE_PROMPT,
        className = "com.android.packageinstaller.PackageInstallerActivity",
        methodName = "D0",
        paramCount = 0,
        returnType = "void",
        dexStrings = listOf("setSafeModeBottomSheetShow() first return"),
        description = "R5 安全模式底部推广卡不展示（Activity.C0 → D0()V；空实现阻断）",
    ),
    HookPoint(
        id = "installer:SecurityCheck.bypass",
        kind = "CHECK_BYPASS_JOB",
        feature = FeatureCatalog.KEY_INSTALLER_SKIP_CHECK,
        className = "zd1",
        methodName = "b",
        paramCount = 2,
        returnType = "void",
        value = true, // isHn 兜底值（正常路径读 jd1.a）
        dexStrings = listOf("startCheck()"),
        dexParamTypes = listOf("fe1", "boolean"),
        description = "R6 联网安全检测短路·荣耀云管线（HnAppCheckJob → zd1.b；回调 wd1.a(true) 通过结果）",
    ),
    HookPoint(
        id = "installer:SecurityCheck.bypass.generic",
        kind = "CHECK_BYPASS_JOB",
        feature = FeatureCatalog.KEY_INSTALLER_SKIP_CHECK,
        className = "de1",
        methodName = "b",
        paramCount = 2,
        returnType = "void",
        value = false,
        dexStrings = listOf("startCheck()"),
        dexParamTypes = listOf("fe1", "boolean"),
        description = "R6 联网安全检测短路·通用管线（HwAppCheckJob → de1.b；回调 wd1.a(false) 通过结果）",
    ),
    HookPoint(
        id = "installer:FingerprintAuth.bypass",
        kind = "FINGERPRINT_BYPASS",
        feature = FeatureCatalog.KEY_INSTALLER_SKIP_CHECK,
        className = "qu1",
        methodName = "C0",
        paramCount = 2,
        returnType = "void",
        dexClassStrings = listOf("PwdControlUtil"),
        dexParamTypes = listOf("android.content.Context", "iw1"),
        description = "R6 安装指纹校验直接通过（qu1.C0 → 回调 b()+a(true)）",
    ),
)
