package top.honorhook

/**
 * 功能目录：目标应用 → 功能开关（key/标题/说明）的单一事实源。
 *
 * 纯 Kotlin 数据结构（无 Compose/miuix 依赖），宿主 UI（Tab2 功能页）与 hook 侧（注入目标进程）
 * 共用同一份 key 字面量，避免双端漂移。远端 prefs group 名也在此统一声明。
 *
 * 展示文本（目标名 / 功能名 / 说明）不落在这里，统一走 `R.string`（strings.xml 单一事实源，
 * 命名约定见该文件注释）；本类只持有资源 id，hook 侧只用 key、不读展示文本。
 */
object FeatureCatalog {

    /** 远端 prefs group 名（宿主经 XposedService 写，hook 侧经 getRemotePreferences 只读）。 */
    const val REMOTE_GROUP = "honorhook_config"

    // ---- 功能 key（与 collect* 分组一一对应）----
    const val KEY_THEME_VIP = "theme.vip"
    const val KEY_THEME_FREE = "theme.free"
    const val KEY_THEME_TRIAL = "theme.trial"
    const val KEY_THEME_AD_OFF = "theme.ad_off"

    const val KEY_INSTALLER_AD = "installer.ad"
    const val KEY_INSTALLER_NO_INTERCEPT = "installer.no_intercept"
    const val KEY_INSTALLER_NO_SAFE_PROMPT = "installer.no_safe_prompt"
    const val KEY_INSTALLER_SKIP_CHECK = "installer.skip_check"

    const val KEY_SETTINGS_DISABLE_BTN = "settings.disable_btn"
    const val KEY_SETTINGS_HIDE_ACCOUNT_DOT = "settings.hide_account_dot"

    const val KEY_EXAM8_SUPER_VIP = "exam8.super_vip"
    const val KEY_EXAM8_BURN = "exam8.burn_reading"

    const val KEY_LAUNCHER_HIDE_TITLE = "launcher.hide_card_title"
    const val KEY_LAUNCHER_KEEP_FOLDER_OPEN = "launcher.keep_folder_open"
    const val KEY_LAUNCHER_RECENTS_KEEP_ATMS = "launcher.recents_keep_current_atms"
    const val KEY_LAUNCHER_RECENTS_KEEP_MANAGER = "launcher.recents_keep_current_manager"

    const val KEY_SYSTEMUI_HIDE_SIM2 = "systemui.hide_sim2"
    const val KEY_SYSTEMUI_HIDE_5G = "systemui.hide_5g"
    const val KEY_SYSTEMUI_DUAL_SIGNAL = "systemui.dual_signal"
    const val KEY_SYSTEMUI_DUAL_SIGNAL_LABEL = "systemui.dual_signal_label"
    const val KEY_SYSTEMUI_ICON_WIFI = "systemui.icon_wifi"
    const val KEY_SYSTEMUI_ICON_STATUS = "systemui.icon_status"
    const val KEY_SYSTEMUI_HIDE_CHARGE_NOTIF = "systemui.hide_charge_notif"
    const val KEY_SYSTEMUI_HIDE_HOTSPOT_NOTIF = "systemui.hide_hotspot_notif"
    const val KEY_SYSTEMUI_HIDE_ADB_NOTIF = "systemui.hide_adb_notif"
    const val KEY_SYSTEMUI_HIDE_GEEK_NOTIF = "systemui.hide_geek_notif"
    const val KEY_SYSTEMUI_FLASHLIGHT_IGNORE_LOW_BATT = "systemui.flashlight_ignore_low_batt"

    const val KEY_MMS_AD_OFF = "mms.ad_off"

    const val KEY_JD_SPLASH = "jd.splash"
    const val KEY_MFA_SPLASH = "mfa.splash"
    const val KEY_BROWSER_SPLASH = "browser.splash"
    const val KEY_MIH_FACE_FREE = "mih.face_free"
    const val KEY_SYSMGR_ANTIVIRUS = "sysmgr.antivirus"

    const val KEY_XHS_SAVE_UNLOCK = "xhs.save_unlock"
    const val KEY_XHS_TAKEOVER_SAVE = "xhs.takeover_save"

    /** 小红书图片/视频下载后台静默（2026-11-03 用户需求）：开 = 不弹进度卡（视频 HD 卡/图片批量卡），完成提示卡保留。 */
    const val KEY_XHS_SILENT_DOWNLOAD = "xhs.silent_download"

    /**
     * 批量采集（2026-11-22 用户要求「功能开关，默认关闭」）：开 = 作者主页注入「采集」悬浮按钮并允许
     * 逐篇静默下载；关 = 完全不注入按钮、不跑驱动（零 hook 副作用，只有 X4 旁路登记照旧）。
     */
    const val KEY_XHS_BATCH = "xhs.batch"

    /** 荣耀图库 AI 能力执行器（2026-11-10）：AI 超清 / AI 扩图后台直调（visionkit 进程内调用）。 */
    const val KEY_PHOTOS_AI = "photos.ai_capability"

    /** 视频编辑器 VIP 导出解锁（2026-12-31，#37）：小影 QuVideo SDK 导出门控恒放行。 */
    const val KEY_VIDEOEDITOR_VIP_UNLOCK = "videoeditor.vip_export_unlock"

    const val KEY_WALLPAPER_TRANSCODE_QUALITY = "wallpaper.transcode_quality"
    const val KEY_WALLPAPER_TIMELINE_UNLIMITED = "wallpaper.timeline_unlimited"
    const val KEY_WALLPAPER_LOOP = "wallpaper.loop"

    const val KEY_IME_CODE_FREE = "ime.code_free"
    const val KEY_IME_SPLASH_AD_OFF = "ime.splash_ad_off"

    /** 皮肤商店推广条目过滤（2026-10-28）；付费门与套装安装挂载点同受此开关控制。 */
    const val KEY_IME_STORE_AD_OFF = "ime.store_ad_off"

    const val KEY_ADS_BLOCK = "ads.block"
    const val KEY_TRACK_BLOCK = "tracking.block"
    const val KEY_OTA_BLOCK = "ota.block"
    const val KEY_MARKET_PURIFY = "market.purify"
    // 合并开关（2026-12-16）：UI 只展示这些粗粒度开关；旧细分 key 保留在目录中并标 hidden，
    // hook 侧继续读旧 key（RemoteConfig 默认值与挂载点 feature 校验不能丢），切换时 FeatureStore 批量写成员。
    const val KEY_MARKET_PURIFY_ADS = "market.purify.ads"
    const val KEY_MARKET_PURIFY_FEEDS = "market.purify.feeds"
    const val KEY_MARKET_PURIFY_PUSH_WAKE = "market.purify.push_wake"
    const val KEY_MARKET_PURIFY_MINE = "market.purify.mine"
    const val KEY_MARKET_PURIFY_NOTIFY_MORE = "market.purify.notify_more"
    const val KEY_MARKET_PURIFY_PAGES = "market.purify.pages"
    const val KEY_MARKET_PURIFY_MISC = "market.purify.misc"
    // —— 应用市场净化·细分开关（2026-11-19 自 com.tamer.honormarket 1.4.11 整体移植，
    //    key 命名沿用 market.purify.* 前缀；默认值随 tamer TamerConfig.defaultValueOf：
    //    主开关 market.purify 沿用本仓既有卡，细分卡在其之下叠加）——
    const val KEY_MARKET_PURIFY_SPLASH = "market.purify.splash"
    const val KEY_MARKET_PURIFY_OP_DIALOG = "market.purify.op_dialog"
    const val KEY_MARKET_PURIFY_OP_FLOAT = "market.purify.op_float"
    const val KEY_MARKET_PURIFY_WIDGET_TIP = "market.purify.widget_tip"
    const val KEY_MARKET_PURIFY_PERS_AD = "market.purify.pers_ad"
    const val KEY_MARKET_PURIFY_TOOLPAGE_ENTRY = "market.purify.toolpage_entry"
    const val KEY_MARKET_PURIFY_PUSH = "market.purify.push"
    const val KEY_MARKET_PURIFY_WAKE = "market.purify.wake"
    const val KEY_MARKET_PURIFY_SILENT_UPD = "market.purify.silent_update"
    const val KEY_MARKET_PURIFY_UPDATE_NOTIFY = "market.purify.update_notify"
    const val KEY_MARKET_PURIFY_ALL_NOTIFY = "market.purify.all_notify"
    const val KEY_MARKET_PURIFY_TAB_GAME = "market.purify.tab_game"
    const val KEY_MARKET_PURIFY_TAB_QIANGXIAN = "market.purify.tab_qiangxian"
    const val KEY_MARKET_PURIFY_TAB_APPS = "market.purify.tab_apps"
    /** 合并开关（2026-12-14）：底栏「游戏 / 排行榜」一起隐藏；替代原 game/apps/qiangxian/category 四个开关。 */
    const val KEY_MARKET_PURIFY_TABS = "market.purify.tabs"
    const val KEY_MARKET_PURIFY_TAB_CATEGORY = "market.purify.tab_category"
    const val KEY_MARKET_PURIFY_TAB_MINE = "market.purify.tab_mine"
    const val KEY_MARKET_PURIFY_HOME_ROLLWORD = "market.purify.home_rollword"
    const val KEY_MARKET_PURIFY_MINE_SIGNIN = "market.purify.mine_signin"
    const val KEY_MARKET_PURIFY_MINE_SAFETY = "market.purify.mine_safety"
    const val KEY_MARKET_PURIFY_MINE_CLEAN = "market.purify.mine_clean"
    const val KEY_MARKET_PURIFY_MINE_SERVICES = "market.purify.mine_services"
    const val KEY_MARKET_PURIFY_MINE_SLIDE = "market.purify.mine_slide"
    const val KEY_MARKET_PURIFY_MINE_FEED = "market.purify.mine_feed"
    const val KEY_MARKET_PURIFY_SEARCH_FEED = "market.purify.search_feed"
    const val KEY_MARKET_PURIFY_UPDATE_FEED = "market.purify.update_feed"
    const val KEY_MARKET_PURIFY_DETAIL_REC = "market.purify.detail_rec"
    const val KEY_MARKET_PURIFY_SEARCH_AD_BOOTH = "market.purify.search_ad_booth"
    const val KEY_MARKET_PURIFY_SEARCH_MUST = "market.purify.search_must"
    const val KEY_MARKET_PURIFY_QUICK_GAME = "market.purify.quick_game"
    const val KEY_MARKET_PURIFY_RANK_PAGE = "market.purify.rank_page"
    const val KEY_MARKET_PURIFY_CHILDREN = "market.purify.children"
    const val KEY_MARKET_PURIFY_CLEAN = "market.purify.clean_boost"
    const val KEY_MARKET_PURIFY_SAFETY = "market.purify.safety_check"
    const val KEY_MARKET_PURIFY_APP_MANAGE = "market.purify.app_manage"
    const val KEY_MARKET_PURIFY_MSG_CENTER = "market.purify.msg_center"
    const val KEY_MARKET_PURIFY_HEALTH_GATE = "market.purify.health_gate"
    const val KEY_SYSTEMUI_FP_VIBRATE = "systemui.fp_vibrate"
    const val KEY_SEARCH_PURIFY = "search.purify"

    // ---- 新增极客中心功能开关 ----
    // 温度/电量的自动关闭源头在 GameKit（现网实证：GeekSafeProtect），不在极客中心
    const val KEY_GAMEKIT_DISABLE_TEMP_AUTO_CLOSE = "gamekit.disable_temp_auto_close"
    const val KEY_GAMEKIT_DISABLE_LOW_BATT_AUTO_CLOSE = "gamekit.disable_low_batt_auto_close"
    const val KEY_GAMEKIT_RESTART_PERSISTENT = "gamekit.restart_persistent"

    data class Feature(
        val key: String,
        val titleRes: Int,
        val descRes: Int,
        /** 默认开关态（全新安装落盘值）；全插件产品规则 = 默认开（2026-10-15 用户拍板，取代 2026-10-14 全关规则），显式传 false 才默认关。 */
        val defaultEnabled: Boolean = true,
        /** 互斥功能 key：本开关被打开时该 key 强制落盘 false（UI 与 store 单点实现，见 FeatureStore.setEnabled）。 */
        val excludesWith: String? = null,
        /** 只从功能开关列表隐藏（已并入合并开关的细分 key）；仍保留在目录里供默认值、存储、挂载点校验使用。 */
        val hidden: Boolean = false,
        /**
         * 合并开关的成员 key：非空时该 Feature 只作为 UI 聚合入口，状态 = 所有成员都为开，
         * 切换时由 FeatureStore 在同一事务里批量写全部成员（hook 侧仍读成员 key）。
         */
        val memberKeys: List<String> = emptyList(),
        /**
         * 旧版别名 key（如 TABS 取代的 tab_game/tab_category 等）：切换本开关时同步写这些 key，
         * 用于旧版 hook 兜底读 OR 与升级迁移；它们不是 UI 聚合成员，不参与「全开」判定。
         */
        val legacyKeys: List<String> = emptyList(),
    )

    /**
     * [iconKey] 虚拟目标（非真实 app）的内置图标提示，UI 侧据此画 vector 而非 PackageManager 图标。
     * 真实 app 目标留 null。当前取值："shield"。
     */
    data class Target(
        val packageName: String,
        val nameRes: Int,
        val features: List<Feature>,
        val iconKey: String? = null,
        /** 宿主挂载基线 versionName（反编译实证版本）；null = 不按宿主版本卡（SDK 通杀类/虚拟目标）。
         *  单一事实源：各 hook 的 MountEngine.begin 版本自检读这里（原各文件私有 HOST_VERSION_BASELINE 已上提）；
         *  新增目标必须在此登记，查落空 = 该目标版本自检静默关闭（baselineVersionOf 返回 null）。 */
        val baselineVersion: String? = null,
        /** 基线之外额外适配的精确套版本（如 installer 旧版 14.0.22.326、新版 14.0.38.301，与 InstallerHook.installerTables 联动，勿单侧改）。 */
        val extraVersions: Set<String> = emptySet(),
        /**
         * [extraVersions] 里**不需要独立精确套**的版本：混淆结构未变，直接沿用基线表。
         *
         * 例如 launcher `18.0.0.259`：升级后 5/5 挂载点全活、无类改名 ⇒ 不该为它复制一张同内容表。
         * 加这个字段是为了让 VersionSupportTest 能断言「catalog 声明的每个额外版本，要么有精确套，
         * 要么显式登记为沿用基线」——否则「UI 说支持、hook 却只有默认套盲挂」这种漂移无法在 CI 发现。
         */
        val versionsSharingBaseline: Set<String> = emptySet(),
        /**
         * 宿主版本**未适配**（既不是基线也不在 extraVersions）时的挂载策略。
         *
         * - [MountPolicy.BlindLatest]（默认）：按默认套盲挂最新一张表，靠 `installed N/M` 事后判读；
         * - [MountPolicy.Skip]：不盲挂版本表，回落到源码式基线点（点更少但语义确定）。
         *
         * 以前这个选择是**隐式**的——由「表列表末尾有没有空集默认套」决定，读代码才能看出来。
         * 现在显式声明，并由 VersionSupportTest 断言「策略与实际表结构一致」（有默认套 ⇔ BlindLatest）。
         */
        val mountPolicy: MountPolicy = MountPolicy.BlindLatest,
        /** 仅从「功能」一级列表隐藏（功能入口归并到别的卡）；scope 页与版本查表仍走这里。
         *  用于多宿主合一的功能：宿主 Target 留壳（baseline/包名），UI 不单独出卡。 */
        val hidden: Boolean = false,
    ) {
        /** 全部受支持宿主版本（派生不落盘，UI「版本未适配」tag 用）。
         *  已按数字段升序排序（"14.0.37.301" > "9.9.9.9"），末位恒为最新——UI meta 行取 last 即最新，
         *  不依赖 targets 里的声明序；"-release" 等非数字尾缀截断后按 0 计。
         *  比较器唯一实现在共享层 [VersionName.compare]（hook 侧选表共用，消双处漂移）。 */
        val supportedVersions: List<String>
            get() = (setOfNotNull(baselineVersion) + extraVersions).sortedWith { a, b ->
                VersionName.compare(a, b)
            }

        /** UI 展示用：过滤掉并入合并开关的 hidden 细分项，所有 N/M 计数与列表都走这里。 */
        val visibleFeatures: List<Feature>
            get() = features.filter { !it.hidden }
    }

    val targets: List<Target> = listOf(
        Target(
            "com.hihonor.android.thememanager", R.string.target_name_thememanager,
            listOf(
                Feature(KEY_THEME_VIP, R.string.feature_theme_vip_title, R.string.feature_theme_vip_desc),
                Feature(KEY_THEME_FREE, R.string.feature_theme_free_title, R.string.feature_theme_free_desc),
                Feature(KEY_THEME_TRIAL, R.string.feature_theme_trial_title, R.string.feature_theme_trial_desc),
                Feature(KEY_THEME_AD_OFF, R.string.feature_theme_ad_off_title, R.string.feature_theme_ad_off_desc),
            ),
            baselineVersion = "20.1.63.305",   // aapt2 实证（原 ThemeStoreHook 私有常量上提）
            extraVersions = setOf("20.1.65.302", "20.1.67.302", "20.1.67.303", "20.1.69.311", "20.1.71.301", "20.1.72.301", "20.1.74.301"),   // 65.302 = 10-23（3 混淆类改名）；67.302 = 11-02（f71→wb1）；67.303 = 11-07 实装（4 混淆类改名，ThemeStoreMap_20_1_67_303）；69.311 = 11-24 OTA 实装（4 混淆类改名，ThemeStoreMap_20_1_69_311；盲挂判据 installed 51/54）；71.301 = 12-04 实装（4 混淆类改名，ThemeStoreMap_20_1_71_301；盲挂判据 installed 52/55）；72.301 = 12-09 实装（4 混淆类改名 zh5→ii5 / k73→a83 / ma1→ta1 / y16→k26，旧名被无关类复用，ThemeStoreMap_20_1_72_301；63.305 表 55 点替换后 MT MCP 逐点核 55/55 ALIVE，见 docs/reverse/theme-store.md 2026-12-09 节）；74.301 = 2026-12-28 实装：四类再改名 ii5→mj5 / a83→f93 / ta1→db1 / k26→j36（dex_names/串锚/outline 三重实证，ThemeStoreMap_20_1_74_301；shouldBlockDetailAd 假阴性已澄清——outline 漏列+smali 截断，dex_names 直查两处都在；#36）
        ),
        Target(
            "com.android.packageinstaller", R.string.target_name_installer,
            listOf(
                Feature(KEY_INSTALLER_AD, R.string.feature_installer_ad_title, R.string.feature_installer_ad_desc),
                Feature(KEY_INSTALLER_NO_INTERCEPT, R.string.feature_installer_no_intercept_title, R.string.feature_installer_no_intercept_desc),
                Feature(KEY_INSTALLER_NO_SAFE_PROMPT, R.string.feature_installer_no_safe_prompt_title, R.string.feature_installer_no_safe_prompt_desc),
                Feature(KEY_INSTALLER_SKIP_CHECK, R.string.feature_installer_skip_check_title, R.string.feature_installer_skip_check_desc),
            ),
            baselineVersion = "14.0.37.301",  // aapt2 实证（原 InstallerHook 私有常量上提）
            extraVersions = setOf("14.0.22.326", "14.0.38.301", "14.0.39.301", "14.0.41.301"),   // 39.301 = 2026-11-26 OTA 实装（逐点散漂 + HnAppCheckJob 再重构，InstallerMap_14_0_39_301；适配前判据 installed 9/11，DexKit 兜底救 6 点）；41.301 = 12-04 实装（R8 再散漂：ad/AB/安全模式三类改名 + HnAppCheckJob 再改名 + 指纹点搬家，InstallerMap_14_0_41_301 全 11 点直连；适配前判据 installed 9/11）
            // installer 没有空集默认套：未适配版本回落到 buildSourcePending() 的基线点，不盲挂旧表
            mountPolicy = MountPolicy.Skip,
        ),
        Target(
            "com.android.settings", R.string.target_name_settings,
            listOf(
                Feature(KEY_SETTINGS_DISABLE_BTN, R.string.feature_settings_disable_btn_title, R.string.feature_settings_disable_btn_desc),
                Feature(KEY_SETTINGS_HIDE_ACCOUNT_DOT, R.string.feature_settings_hide_account_dot_title, R.string.feature_settings_hide_account_dot_desc),
            ),
            baselineVersion = "14.0.0.210",   // pm 实证（原 SettingsHook 私有常量上提）
        ),
        Target(
            "com.exam8.chengrenGK", R.string.target_name_exam8,
            listOf(
                Feature(KEY_EXAM8_SUPER_VIP, R.string.feature_exam8_super_vip_title, R.string.feature_exam8_super_vip_desc),
                Feature(KEY_EXAM8_BURN, R.string.feature_exam8_burn_reading_title, R.string.feature_exam8_burn_reading_desc),
            ),
            baselineVersion = "5.9.0.0-release",  // dumpsys 实证（原 Exam8Hook 私有常量上提）
        ),
        Target(
            "com.hihonor.android.launcher", R.string.target_name_launcher,
            listOf(
                Feature(KEY_LAUNCHER_HIDE_TITLE, R.string.feature_launcher_hide_card_title_title, R.string.feature_launcher_hide_card_title_desc),
                Feature(KEY_LAUNCHER_KEEP_FOLDER_OPEN, R.string.feature_launcher_keep_folder_open_title, R.string.feature_launcher_keep_folder_open_desc),
                Feature(
                    KEY_LAUNCHER_RECENTS_KEEP_ATMS, R.string.feature_launcher_recents_keep_atms_title,
                    R.string.feature_launcher_recents_keep_atms_desc, defaultEnabled = false,
                    excludesWith = KEY_LAUNCHER_RECENTS_KEEP_MANAGER,
                ),
                Feature(
                    KEY_LAUNCHER_RECENTS_KEEP_MANAGER, R.string.feature_launcher_recents_keep_manager_title,
                    R.string.feature_launcher_recents_keep_manager_desc, defaultEnabled = false,
                    excludesWith = KEY_LAUNCHER_RECENTS_KEEP_ATMS,
                ),
                // 壁纸三开关（2026-10-18 拆分）：宿主是 wallpapereditor/paradise 两个隐藏 Target，
                // 功能入口归到「系统桌面」卡——用户视角这是桌面能力，不是两个独立 app。
                Feature(KEY_WALLPAPER_TRANSCODE_QUALITY, R.string.feature_wallpaper_transcode_quality_title, R.string.feature_wallpaper_transcode_quality_desc),
                Feature(KEY_WALLPAPER_TIMELINE_UNLIMITED, R.string.feature_wallpaper_timeline_unlimited_title, R.string.feature_wallpaper_timeline_unlimited_desc),
                Feature(KEY_WALLPAPER_LOOP, R.string.feature_wallpaper_loop_title, R.string.feature_wallpaper_loop_desc),
            ),
            baselineVersion = "18.0.0.234",  // dumpsys package 实证（原 LauncherHook 私有常量上提）
            extraVersions = setOf("18.0.0.259", "18.0.0.331", "18.0.0.363", "18.0.0.364"),  // 259 = 2026-10-20 设备升级版（5/5 挂载点全活，10-20/10-27 两轮真机判据）；331 = 2026-11-11 实装：N2 收口换 SystemUiProxy.removeHnAllTask（LauncherMap_18_0_0_234 同表更新），其余 4 点零漂移（adapt_mt ALIVE 4/5→换点后 5/5）；363 = 2026-12-09 实装：MT MCP adapt_mt ALIVE 5/5（零漂移，纯登记）；364 = 2026-12-16 实装：真机 LSPosed 日志 LauncherHook installed 5/5（宿主 18.0.0.364 基线与 18.0.0.234 不一致仍挂满，零漂移，纯登记）
            versionsSharingBaseline = setOf("18.0.0.259", "18.0.0.331", "18.0.0.363", "18.0.0.364"),  // 同一默认套：331 起 N2 收口点已随版更新（SystemUiProxy.removeHnAllTask），仍共用一张表
        ),
        Target(
            "com.android.systemui", R.string.target_name_systemui,
            listOf(
                Feature(KEY_SYSTEMUI_HIDE_SIM2, R.string.feature_systemui_hide_sim2_title, R.string.feature_systemui_hide_sim2_desc, defaultEnabled = false),
                Feature(KEY_SYSTEMUI_HIDE_5G, R.string.feature_systemui_hide_5g_title, R.string.feature_systemui_hide_5g_desc, defaultEnabled = false),
                Feature(KEY_SYSTEMUI_DUAL_SIGNAL, R.string.feature_systemui_dual_signal_title, R.string.feature_systemui_dual_signal_desc),
                Feature(KEY_SYSTEMUI_DUAL_SIGNAL_LABEL, R.string.feature_systemui_dual_signal_label_title, R.string.feature_systemui_dual_signal_label_desc),
                Feature(KEY_SYSTEMUI_ICON_WIFI, R.string.feature_systemui_icon_wifi_title, R.string.feature_systemui_icon_wifi_desc),
                Feature(KEY_SYSTEMUI_ICON_STATUS, R.string.feature_systemui_icon_status_title, R.string.feature_systemui_icon_status_desc),
                Feature(KEY_SYSTEMUI_HIDE_CHARGE_NOTIF, R.string.feature_systemui_hide_charge_notif_title, R.string.feature_systemui_hide_charge_notif_desc),
                Feature(KEY_SYSTEMUI_HIDE_HOTSPOT_NOTIF, R.string.feature_systemui_hide_hotspot_notif_title, R.string.feature_systemui_hide_hotspot_notif_desc),
                Feature(KEY_SYSTEMUI_HIDE_ADB_NOTIF, R.string.feature_systemui_hide_adb_notif_title, R.string.feature_systemui_hide_adb_notif_desc),
                Feature(KEY_SYSTEMUI_HIDE_GEEK_NOTIF, R.string.feature_systemui_hide_geek_notif_title, R.string.feature_systemui_hide_geek_notif_desc),
                Feature(KEY_SYSTEMUI_FLASHLIGHT_IGNORE_LOW_BATT, R.string.feature_systemui_flashlight_ignore_low_batt_title, R.string.feature_systemui_flashlight_ignore_low_batt_desc),
                // 指纹解锁震动（tamer 1.4.11 移植，2026-11-19）
                Feature(KEY_SYSTEMUI_FP_VIBRATE, R.string.feature_systemui_fp_vibrate_title, R.string.feature_systemui_fp_vibrate_desc),
            ),
            baselineVersion = "17.0.0.1",    // dumpsys 实证 2026-10-10（原 SystemUiHook 私有常量上提）
        ),
        Target(
            "com.hihonor.ouc", R.string.target_name_ouc,
            listOf(
                Feature(KEY_OTA_BLOCK, R.string.feature_ota_block_title, R.string.feature_ota_block_desc),
            ),
            baselineVersion = "18.0.3.230",  // 2026-10-13 荣耀 OTA（真机日志 dumpsys 实证）；挂载点 11/11 全活（manifest 稳定组件名）
            extraVersions = setOf("18.0.4.115", "18.0.4.126"),  // 115 = 2026-11-11 实装：11/11 ALIVE；126 = 2026-12-09 实装：MT MCP adapt_mt ALIVE 11/11（零漂移，纯登记）
        ),
        // 升级引导（2026-10-25 归并）：与 ouc 同键（KEY_OTA_BLOCK）——UI 侧两个开关控同一状态本就冗余，
        // 入口并入「系统更新」卡；Target 留壳供 scope 页与 baselineVersionOf 查表（壁纸壳同款）。
        Target(
            "com.hihonor.android.upgradeguide", R.string.target_name_upgradeguide,
            listOf(),
            baselineVersion = "16.0.0.005",  // aapt2 实证（HnUpgradeGuide.apk 拉自真机 2026-10-12）
            hidden = true,
        ),
        Target(
            "com.hihonor.mms", R.string.target_name_mms,
            listOf(
                Feature(KEY_MMS_AD_OFF, R.string.feature_mms_ad_off_title, R.string.feature_mms_ad_off_desc),
            ),
            baselineVersion = "19.0.9.306",  // dumpsys 实证 2026-10-19（设备 AAK-AN00；原 MmsHook 私有常量上提）；304→306 挂载点零漂移，adapt 双侧核对（宿主+插件 10.0.41.308）
            extraVersions = setOf("19.0.10.310", "19.0.10.320", "19.0.12.320"),  // 310 = 2026-11-07 实装：宿主侧 2 点 ALIVE；320 = 2026-12-09 实装：宿主侧 2/2 ALIVE（4 个 com.ted.sms.* 点 base.apk 无类属既有设计，随插件加载）；12.320 = 2026-12-28 实装：MT MCP 复核 2/2 ALIVE（插件 4 点 base.apk 无类同既有设计），零漂移纯登记（#36）
        ),
        Target(
            "com.sohu.inputmethod.sogou.honor", R.string.target_name_ime,
            listOf(
                Feature(KEY_IME_CODE_FREE, R.string.feature_ime_code_free_title, R.string.feature_ime_code_free_desc),
                Feature(KEY_IME_SPLASH_AD_OFF, R.string.feature_ime_splash_ad_off_title, R.string.feature_ime_splash_ad_off_desc),
                Feature(KEY_IME_STORE_AD_OFF, R.string.feature_ime_store_ad_off_title, R.string.feature_ime_store_ad_off_desc),
            ),
            baselineVersion = "10.32.44.202608251503",  // pm dump 实证 versionName（设备 AAK-AN00 2026-10-12；原 ImeHook 私有常量上提）
            extraVersions = setOf("10.32.44.202610291747"),  // 2026-12-04 实装：适配前判据 installed 8/12（X5→U5、zf→wf、u10.b→h20.b、A4 删点、postSuccess pv→bw）
        ),
        Target(
            "com.hihonor.android.totemweather", R.string.target_name_purify,
            listOf(
                Feature(KEY_ADS_BLOCK, R.string.feature_ads_block_title, R.string.feature_ads_block_desc),
                Feature(KEY_TRACK_BLOCK, R.string.feature_tracking_block_title, R.string.feature_tracking_block_desc),
            ),
            baselineVersion = "18.1.6.312",  // dumpsys 实证 2026-10-19（设备 AAK-AN00）；Tracking Ex 点在本版 SDK 无实现类属预期（a.d() return null），判据仍看 installed N/M
            extraVersions = setOf("18.1.7.314", "18.1.7.321", "18.1.7.324", "18.1.8.318", "18.1.9.307"),  // 314：2026-11-07 实装：5/6 ALIVE，Ex.Builder 已删（HonorTrackingHook 运行时探测回落 getInstanceEx，设计内）；321：2026-11-17 实装，真机判据 Ads installed 2/2 + Tracking 3/3 全绿（选点零漂移，纯版本登记）；324：2026-11-27 OTA 实装，2026-11-30 复判 Ads 2/2 + Tracking 3/3 全绿（零漂移，纯登记）；318 = 2026-12-16 实装：真机 LSPosed 日志 Ads 2/2 + Tracking 3/3（零漂移，纯登记；这俩 hook 不传 expectedHostVersion，无版本 WARN）；9.307 = 2026-12-28 实装：MT MCP 复核 5/6 ALIVE（Ex.Builder 既有 miss，ads/tracking 通用点全活），零漂移纯登记（#36）
            iconKey = "shield",
        ),
        Target(
            "com.jingdong.app.mall", R.string.target_name_jd,
            listOf(
                Feature(KEY_JD_SPLASH, R.string.feature_jd_splash_title, R.string.feature_jd_splash_desc),
            ),
            baselineVersion = "16.1.0",  // dumpsys 实证 2026-10-12（dex 级锚点核对见 docs/reverse/jd.md §二·2）
            extraVersions = setOf("16.1.50", "16.2.0", "16.2.27", "16.2.50", "16.2.85", "16.3.0"),  // 16.1.50 = 2026-10-23 升级版；单点开屏跳过跨版本成立，installed 1/1×6 进程（2026-10-27 真机判据）；16.2.0 = 2026-11-25 复核，未登记时已 installed 1/1×6 进程（零漂移，纯登记）；16.2.27 = 2026-12-09 MT MCP ALIVE：JDHomeManager#a(BaseActivity,int)void 逐点命中（证据 tools/mt-adapt-com.jingdong.app.mall.txt）；16.2.50 = 2026-12-16 实装：真机 LSPosed 日志 JdHook installed 1/1×多进程（宿主 16.2.50 基线与 16.1.0 不一致仍命中，零漂移，纯登记）；16.2.85 = 2026-12-21 实装：MT MCP outline 零漂移（JDHomeManager 类在，a(Lcom/jingdong/common/BaseActivity;I)V 签名原样，instructionCount 6 一致），纯登记（#34）；16.3.0 = 2026-12-31 实装：MT MCP 三锚全中（a(BaseActivity,I)V 签名原样 + addSplashFragment 串锚 + SplashFragment 类）零漂移，纯登记（#38）；方法体 6→14 条系新增 anyfix patch 分发 + FireEye 检查，消费链 l.b→n.b 改名但仍在同一方法内，短路语义不变（n.b smali 实证含完整 SplashFragment 挂载链）
        ),
        Target(
            "com.aimazhishi.mfa.authenticator", R.string.target_name_mfa,
            listOf(
                Feature(KEY_MFA_SPLASH, R.string.feature_mfa_splash_title, R.string.feature_mfa_splash_desc),
            ),
            baselineVersion = "1.0.5",  // dumpsys 实证 2026-10-12（docs/reverse/mfa-authenticator.md）
        ),
        Target(
            "com.honor.browser", R.string.target_name_browser,
            listOf(
                Feature(KEY_BROWSER_SPLASH, R.string.feature_browser_splash_title, R.string.feature_browser_splash_desc),
            ),
            baselineVersion = "3.9.1.303",   // MT MCP 实证 2026-12-14（system 版重装，43 dex / 327MB）；3.10.1.303 基线 kx20 → 3.9.1.303 为 ny6，接口签名未变（docs/reverse/browser.md §六）
        ),
        Target(
            "com.hihonor.appmarket", R.string.target_name_appmarket,
            listOf(
                Feature(KEY_MARKET_PURIFY, R.string.feature_market_purify_title, R.string.feature_market_purify_desc),
                // 合并开关（2026-12-16）：UI 只展示这 9 个粗粒度开关（主开关 + 7 个合并 + tabs）。
                // 被合并的细分 key 在下方 hidden，仍是 hook 读取、RemoteConfig 默认值与挂载点
                // feature 校验的事实源；FeatureStore 切换合并开关时按 memberKeys 批量写成员，
                // 所以旧偏好（成员 key 的 prefs 值）原样生效，不需要迁移。
                Feature(KEY_MARKET_PURIFY_ADS, R.string.feature_market_purify_ads_title, R.string.feature_market_purify_ads_desc,
                    memberKeys = listOf(
                        KEY_MARKET_PURIFY_SPLASH, KEY_MARKET_PURIFY_OP_DIALOG, KEY_MARKET_PURIFY_OP_FLOAT,
                        KEY_MARKET_PURIFY_WIDGET_TIP, KEY_MARKET_PURIFY_PERS_AD, KEY_MARKET_PURIFY_TOOLPAGE_ENTRY,
                        KEY_MARKET_PURIFY_SEARCH_AD_BOOTH, KEY_MARKET_PURIFY_SEARCH_MUST,
                    )),
                Feature(KEY_MARKET_PURIFY_FEEDS, R.string.feature_market_purify_feeds_title, R.string.feature_market_purify_feeds_desc,
                    memberKeys = listOf(
                        KEY_MARKET_PURIFY_MINE_FEED, KEY_MARKET_PURIFY_SEARCH_FEED,
                        KEY_MARKET_PURIFY_UPDATE_FEED, KEY_MARKET_PURIFY_DETAIL_REC,
                    )),
                Feature(KEY_MARKET_PURIFY_TABS, R.string.feature_market_purify_tabs_title, R.string.feature_market_purify_tabs_desc,
                    legacyKeys = listOf(
                        KEY_MARKET_PURIFY_TAB_GAME, KEY_MARKET_PURIFY_TAB_CATEGORY,
                        KEY_MARKET_PURIFY_TAB_APPS, KEY_MARKET_PURIFY_TAB_QIANGXIAN,
                    )),
                Feature(KEY_MARKET_PURIFY_PUSH_WAKE, R.string.feature_market_purify_push_wake_title, R.string.feature_market_purify_push_wake_desc,
                    memberKeys = listOf(KEY_MARKET_PURIFY_PUSH, KEY_MARKET_PURIFY_WAKE)),
                Feature(KEY_MARKET_PURIFY_MINE, R.string.feature_market_purify_mine_title, R.string.feature_market_purify_mine_desc,
                    defaultEnabled = false,
                    memberKeys = listOf(
                        KEY_MARKET_PURIFY_MINE_SIGNIN, KEY_MARKET_PURIFY_MINE_SAFETY, KEY_MARKET_PURIFY_MINE_CLEAN,
                        KEY_MARKET_PURIFY_MINE_SERVICES, KEY_MARKET_PURIFY_MINE_SLIDE, KEY_MARKET_PURIFY_TAB_MINE,
                    )),
                Feature(KEY_MARKET_PURIFY_NOTIFY_MORE, R.string.feature_market_purify_notify_more_title, R.string.feature_market_purify_notify_more_desc,
                    defaultEnabled = false,
                    memberKeys = listOf(
                        KEY_MARKET_PURIFY_SILENT_UPD, KEY_MARKET_PURIFY_UPDATE_NOTIFY, KEY_MARKET_PURIFY_ALL_NOTIFY,
                    )),
                Feature(KEY_MARKET_PURIFY_PAGES, R.string.feature_market_purify_pages_title, R.string.feature_market_purify_pages_desc,
                    defaultEnabled = false,
                    memberKeys = listOf(
                        KEY_MARKET_PURIFY_QUICK_GAME, KEY_MARKET_PURIFY_RANK_PAGE, KEY_MARKET_PURIFY_CHILDREN,
                        KEY_MARKET_PURIFY_CLEAN, KEY_MARKET_PURIFY_SAFETY, KEY_MARKET_PURIFY_APP_MANAGE,
                        KEY_MARKET_PURIFY_MSG_CENTER,
                    )),
                Feature(KEY_MARKET_PURIFY_MISC, R.string.feature_market_purify_misc_title, R.string.feature_market_purify_misc_desc,
                    defaultEnabled = false,
                    memberKeys = listOf(KEY_MARKET_PURIFY_HOME_ROLLWORD, KEY_MARKET_PURIFY_HEALTH_GATE)),
                // —— 以下细项已并入上面的合并开关，UI 隐藏；保留定义供 hook 读取与旧偏好兼容 ——
                Feature(KEY_MARKET_PURIFY_SPLASH, R.string.feature_market_purify_splash_title, R.string.feature_market_purify_splash_desc, hidden = true),
                Feature(KEY_MARKET_PURIFY_OP_DIALOG, R.string.feature_market_purify_op_dialog_title, R.string.feature_market_purify_op_dialog_desc, hidden = true),
                Feature(KEY_MARKET_PURIFY_OP_FLOAT, R.string.feature_market_purify_op_float_title, R.string.feature_market_purify_op_float_desc, hidden = true),
                Feature(KEY_MARKET_PURIFY_WIDGET_TIP, R.string.feature_market_purify_widget_tip_title, R.string.feature_market_purify_widget_tip_desc, hidden = true),
                Feature(KEY_MARKET_PURIFY_PERS_AD, R.string.feature_market_purify_pers_ad_title, R.string.feature_market_purify_pers_ad_desc, hidden = true),
                Feature(KEY_MARKET_PURIFY_TOOLPAGE_ENTRY, R.string.feature_market_purify_toolpage_entry_title, R.string.feature_market_purify_toolpage_entry_desc, hidden = true),
                Feature(KEY_MARKET_PURIFY_PUSH, R.string.feature_market_purify_push_title, R.string.feature_market_purify_push_desc, hidden = true),
                Feature(KEY_MARKET_PURIFY_WAKE, R.string.feature_market_purify_wake_title, R.string.feature_market_purify_wake_desc, hidden = true),
                Feature(KEY_MARKET_PURIFY_SILENT_UPD, R.string.feature_market_purify_silent_upd_title, R.string.feature_market_purify_silent_upd_desc, defaultEnabled = false, hidden = true),
                Feature(KEY_MARKET_PURIFY_UPDATE_NOTIFY, R.string.feature_market_purify_update_notify_title, R.string.feature_market_purify_update_notify_desc, defaultEnabled = false, hidden = true),
                Feature(KEY_MARKET_PURIFY_ALL_NOTIFY, R.string.feature_market_purify_all_notify_title, R.string.feature_market_purify_all_notify_desc, defaultEnabled = false, hidden = true),
                Feature(KEY_MARKET_PURIFY_TAB_MINE, R.string.feature_market_purify_tab_mine_title, R.string.feature_market_purify_tab_mine_desc, defaultEnabled = false, hidden = true),
                // 旧版底栏四键：UI 已并入 KEY_MARKET_PURIFY_TABS，但旧版本 hook 仍按这些 key 读取；
                // 必须登记为 hidden 默认关，FeatureStore 切换 TABS 时才会同步写它们（legacyKeys）。
                Feature(KEY_MARKET_PURIFY_TAB_GAME, R.string.feature_market_purify_tab_game_title, R.string.feature_market_purify_tab_game_desc, defaultEnabled = false, hidden = true),
                Feature(KEY_MARKET_PURIFY_TAB_QIANGXIAN, R.string.feature_market_purify_tab_qiangxian_title, R.string.feature_market_purify_tab_qiangxian_desc, defaultEnabled = false, hidden = true),
                Feature(KEY_MARKET_PURIFY_TAB_APPS, R.string.feature_market_purify_tab_apps_title, R.string.feature_market_purify_tab_apps_desc, defaultEnabled = false, hidden = true),
                Feature(KEY_MARKET_PURIFY_TAB_CATEGORY, R.string.feature_market_purify_tab_category_title, R.string.feature_market_purify_tab_category_desc, defaultEnabled = false, hidden = true),
                Feature(KEY_MARKET_PURIFY_HOME_ROLLWORD, R.string.feature_market_purify_home_rollword_title, R.string.feature_market_purify_home_rollword_desc, defaultEnabled = false, hidden = true),
                Feature(KEY_MARKET_PURIFY_MINE_SIGNIN, R.string.feature_market_purify_mine_signin_title, R.string.feature_market_purify_mine_signin_desc, defaultEnabled = false, hidden = true),
                Feature(KEY_MARKET_PURIFY_MINE_SAFETY, R.string.feature_market_purify_mine_safety_title, R.string.feature_market_purify_mine_safety_desc, defaultEnabled = false, hidden = true),
                Feature(KEY_MARKET_PURIFY_MINE_CLEAN, R.string.feature_market_purify_mine_clean_title, R.string.feature_market_purify_mine_clean_desc, defaultEnabled = false, hidden = true),
                Feature(KEY_MARKET_PURIFY_MINE_SERVICES, R.string.feature_market_purify_mine_services_title, R.string.feature_market_purify_mine_services_desc, defaultEnabled = false, hidden = true),
                Feature(KEY_MARKET_PURIFY_MINE_SLIDE, R.string.feature_market_purify_mine_slide_title, R.string.feature_market_purify_mine_slide_desc, defaultEnabled = false, hidden = true),
                Feature(KEY_MARKET_PURIFY_MINE_FEED, R.string.feature_market_purify_mine_feed_title, R.string.feature_market_purify_mine_feed_desc, hidden = true),
                Feature(KEY_MARKET_PURIFY_SEARCH_FEED, R.string.feature_market_purify_search_feed_title, R.string.feature_market_purify_search_feed_desc, hidden = true),
                Feature(KEY_MARKET_PURIFY_UPDATE_FEED, R.string.feature_market_purify_update_feed_title, R.string.feature_market_purify_update_feed_desc, hidden = true),
                Feature(KEY_MARKET_PURIFY_DETAIL_REC, R.string.feature_market_purify_detail_rec_title, R.string.feature_market_purify_detail_rec_desc, hidden = true),
                Feature(KEY_MARKET_PURIFY_SEARCH_AD_BOOTH, R.string.feature_market_purify_search_ad_booth_title, R.string.feature_market_purify_search_ad_booth_desc, hidden = true),
                Feature(KEY_MARKET_PURIFY_SEARCH_MUST, R.string.feature_market_purify_search_must_title, R.string.feature_market_purify_search_must_desc, hidden = true),
                Feature(KEY_MARKET_PURIFY_QUICK_GAME, R.string.feature_market_purify_quick_game_title, R.string.feature_market_purify_quick_game_desc, defaultEnabled = false, hidden = true),
                Feature(KEY_MARKET_PURIFY_RANK_PAGE, R.string.feature_market_purify_rank_page_title, R.string.feature_market_purify_rank_page_desc, defaultEnabled = false, hidden = true),
                Feature(KEY_MARKET_PURIFY_CHILDREN, R.string.feature_market_purify_children_title, R.string.feature_market_purify_children_desc, defaultEnabled = false, hidden = true),
                Feature(KEY_MARKET_PURIFY_CLEAN, R.string.feature_market_purify_clean_title, R.string.feature_market_purify_clean_desc, defaultEnabled = false, hidden = true),
                Feature(KEY_MARKET_PURIFY_SAFETY, R.string.feature_market_purify_safety_title, R.string.feature_market_purify_safety_desc, defaultEnabled = false, hidden = true),
                Feature(KEY_MARKET_PURIFY_APP_MANAGE, R.string.feature_market_purify_app_manage_title, R.string.feature_market_purify_app_manage_desc, defaultEnabled = false, hidden = true),
                Feature(KEY_MARKET_PURIFY_MSG_CENTER, R.string.feature_market_purify_msg_center_title, R.string.feature_market_purify_msg_center_desc, defaultEnabled = false, hidden = true),
                Feature(KEY_MARKET_PURIFY_HEALTH_GATE, R.string.feature_market_purify_health_gate_title, R.string.feature_market_purify_health_gate_desc, defaultEnabled = false, hidden = true),
            ),
            baselineVersion = "16.1.9.302",  // aapt2 实证（2026-10-25 真机拉取，docs/reverse/appmarket.md）
            // 16.1.12.303 = 2026-11-27 OTA 实装；适配前运行期掉 13 点（modlog 2026-11-29，Tamer 家族
            // 10 点原位改坐标 + MARKET_POINTS 3 点 versionTables 精确套，tools/adapt-apks-20261106/out-1203/）。
            extraVersions = setOf("16.1.10.302", "16.1.11.302", "16.1.12.303", "16.1.13.301"),  // 2026-11-07 实装：7/7 ALIVE（tools/adapt_mt.py，MT MCP 逐点）；10.302 沿用基线套、11.302/12.303/13.301 混淆名漂移走 versionTables 精确套（13.301 = 2026-12-14 MT MCP outline：show/showDialog/i）
            versionsSharingBaseline = setOf("16.1.10.302"),
        ),
        Target(
            "com.hihonor.search", R.string.target_name_search,
            listOf(
                Feature(KEY_SEARCH_PURIFY, R.string.feature_search_purify_title, R.string.feature_search_purify_desc),
            ),
            baselineVersion = "10.0.38.300",  // aapt2 实证（2026-11-18 真机 OTA 后拉取，cp5→qp5，docs/reverse/search.md §38.300）
        ),
        Target(
            "com.hihonor.systemmanager", R.string.target_name_sysmgr,
            listOf(
                Feature(KEY_SYSMGR_ANTIVIRUS, R.string.feature_sysmgr_antivirus_title, R.string.feature_sysmgr_antivirus_desc),
            ),
            baselineVersion = "17.0.0.414",  // jadx 反编译产物实证（sysmgrsvc-jadx，2026-10-13）
            extraVersions = setOf("17.0.0.455", "17.0.0.457", "17.0.0.473", "17.0.0.583", "17.0.0.584", "17.0.0.620"),  // 455 = 10-20 真机 3/3；457 = 10-27 OTA 后 3/3；473 = 11-07 实装 3/3；583 = 11-11 实装 3/3；584 = 11-12 实装 3/3；620 = 12-09 实装 MT MCP ALIVE 3/3（均无独立版本表，同套挂载点）
        ),
        Target(
            "com.xingin.xhs", R.string.target_name_xhs,
            listOf(
                Feature(KEY_XHS_SAVE_UNLOCK, R.string.feature_xhs_save_unlock_title, R.string.feature_xhs_save_unlock_desc),
                Feature(KEY_XHS_TAKEOVER_SAVE, R.string.feature_xhs_takeover_save_title, R.string.feature_xhs_takeover_save_desc),
                Feature(KEY_XHS_SILENT_DOWNLOAD, R.string.feature_xhs_silent_download_title, R.string.feature_xhs_silent_download_desc),
                Feature(
                    KEY_XHS_BATCH, R.string.feature_xhs_batch_title, R.string.feature_xhs_batch_desc,
                    defaultEnabled = false,   // 2026-11-22 用户拍板：批量采集是新功能，默认关
                ),
            ),
            baselineVersion = "9.50.0",  // dumpsys 实证 2026-10-19（设备已升）；X1/X4 零漂移，X2b/X3/X5 重选点（docs/reverse/xhs.md §八）
            extraVersions = setOf("9.49.1", "9.51.0", "9.52.1", "9.53.3", "9.54.0", "9.58.1"),  // 9.51 = 10-23；9.52.1 = 11-02（XhsPoints 9.52 套）；9.53.3 = 11-07 实装（6 点在位，videoClick/h0/e0 仍无家）；9.54.0 = 11-12 适配；9.58.1 = 12-14 适配（saveClick/x2b/noteSaveEntry/downloaderEntry/videoStore 5 点新坐标，aigcEditLaunch 锚消失置 null）
        ),
        Target(
            "com.hihonor.photos", R.string.target_name_photos,
            listOf(
                Feature(KEY_PHOTOS_AI, R.string.feature_photos_ai_title, R.string.feature_photos_ai_desc),
            ),
            baselineVersion = "153.0.0.582",  // dumpsys 实证 2026-11-10；无挂载点（能力注入型），版本只作记录
            extraVersions = setOf("153.0.0.646", "153.0.0.722"),  // 2026-12-09 MT MCP ALIVE：无挂载点，核的是 visionkit 反射面 27/27 全中（ImageEnhancer/ImageExtender/VisionImage/Builder/Result 全链）；证据 tools/mt-adapt-com.hihonor.photos.txt；153.0.0.722 = 2026-12-21 实装：MT MCP 复核反射面 27/27 全中零漂移（同类目 12.09 口径逐点），纯登记（#34）
        ),
        Target(
            "com.hihonor.videoeditor", R.string.target_name_videoeditor,
            listOf(
                Feature(KEY_VIDEOEDITOR_VIP_UNLOCK, R.string.feature_videoeditor_vip_title, R.string.feature_videoeditor_vip_desc),
            ),
            baselineVersion = "153.0.0.253",  // MT MCP 实证 2026-12-31（installed-app 查询；#37）；类未混淆直连挂载，无精确版本表
            iconKey = "shield",
        ),
        // 壁纸两宿主：功能入口已归并到「系统桌面」卡（见 launcher Target），此处留壳供
        // scope 页与 baselineVersionOf 查表——hidden 且 features 为空，UI 不出卡。
        Target(
            "com.hihonor.wallpapereditor", R.string.target_name_wallpapereditor,
            listOf(),
            baselineVersion = "153.0.0.423",  // dumpsys 实证 2026-10-16（docs/reverse/wallpaper-editor.md §一）
            extraVersions = setOf("153.0.0.502", "153.0.0.567", "153.0.0.637"),  // 502 = 2026-11-06 设备升级版 3/3 ALIVE；567 = 2026-11-11 实装 3/3 ALIVE（tools/adapt_mt.py，MT MCP 精准校验）；637 = 2026-12-09 实装：3 点全活零坐标变更（W16 VideoTranscoder#startTranscode、W18 setLeft/RightCropPosition(J)，MT MCP outline 复核，见 docs/reverse/wallpaper-editor.md §十二）
            hidden = true,
        ),
        Target(
            "com.hihonor.livewallpaper.paradise", R.string.target_name_livewallpaper,
            listOf(),
            baselineVersion = "11.0.0.252",  // dumpsys 实证 2026-10-16（docs/reverse/wallpaper-editor.md §一）
            extraVersions = setOf("11.0.0.262", "11.0.0.300", "11.0.0.330"),  // 262 = 2026-11-06 设备升级版 3/3 ALIVE；300 = 2026-11-11 实装：VisionControllerImpl l3.l→z3.o（运行期按 VisionController 类型名反射定位，代码零改动；adapt 静态表已同步）；330 = 2026-12-09 实装：受体 z3.o→k6.o（DexKit 串锚原样存活，运行期反射定位，代码零改动），见 docs/reverse/livewallpaper-paradise.md §2026-12-09
            hidden = true,
        ),
        // ---- 新增游戏套件目标（极客模式自动关闭的源头）----
        Target(
            "com.hihonor.game.kitserver", R.string.target_name_gamekit,
            listOf(
                Feature(KEY_GAMEKIT_DISABLE_TEMP_AUTO_CLOSE, R.string.feature_gamekit_disable_temp_auto_close_title, R.string.feature_gamekit_disable_temp_auto_close_desc),
                Feature(KEY_GAMEKIT_DISABLE_LOW_BATT_AUTO_CLOSE, R.string.feature_gamekit_disable_low_batt_auto_close_title, R.string.feature_gamekit_disable_low_batt_auto_close_desc),
                Feature(KEY_GAMEKIT_RESTART_PERSISTENT, R.string.feature_gamekit_restart_persistent_title, R.string.feature_gamekit_restart_persistent_desc),
            ),
            baselineVersion = "12.0.0.023",  // system-files/gamekit-jadx 反编译实证（/system/app/GameKit/GameKit.apk，dumpsys 12.0.0.023）
            extraVersions = setOf("12.0.0.028"),  // 2026-12-09 MT MCP ALIVE：b0#g(String) / Y0#onReceive(Context,Intent) / Y0.a 字段 / c0#c(Context) 三点全中（证据 tools/mt-adapt-com.hihonor.game.kitserver.txt）
        ),
        // GameService 实际跑在 com.hihonor.iaware 进程里（2026-11-30 dumpsys 实证）——scope 侧别名宿主，
        // 功能仍归上面的「游戏套件」卡，这里留壳（hidden + 空 features），只在 scope 页与版本查表里出现。
        Target(
            "com.hihonor.iaware", R.string.target_name_iaware,
            listOf(),
            hidden = true,
        ),
    )

    /** 查表：功能 key → 所属目标包名（开关「同步生效」自动重启用；未登记返回 null）。 */
    fun ownerPackageOf(key: String): String? = targets.firstOrNull { t -> t.features.any { it.key == key } }?.packageName

    /** 查表：宿主挂载基线版本（未登记返回 null = 该目标版本自检静默关闭）。 */
    fun baselineVersionOf(packageName: String): String? = targets.firstOrNull { it.packageName == packageName }?.baselineVersion

    /** 查表：基线之外额外适配的精确套版本（未登记返回空集）。 */
    fun extraVersionsOf(packageName: String): Set<String> = targets.firstOrNull { it.packageName == packageName }?.extraVersions ?: emptySet()

    /** 查表：宿主版本未适配时的挂载策略（未登记 = 盲挂最新表，保守默认）。 */
    fun mountPolicyOf(packageName: String): MountPolicy =
        targets.firstOrNull { it.packageName == packageName }?.mountPolicy ?: MountPolicy.BlindLatest

    /**
     * 宿主版本未适配（含读不到版本）时的挂载策略。
     *
     * 这枚举存在的唯一理由是**把隐式约定变成可读、可测的声明**：theme 靠表列表末尾的空集默认套盲挂，
     * installer 没有默认套、因此回落到源码式基线点。两种都合理，但以前只能从表结构反推。
     */
    enum class MountPolicy {
        /** 盲挂：挑一张表按「最新支持的版本」挂，运气交给 `installed N/M` 与行为验证。 */
        BlindLatest,

        /** 跳过版本表：不挂精确套，走调用方自己的基线路径（点更少、语义确定）。 */
        Skip,
    }
}
