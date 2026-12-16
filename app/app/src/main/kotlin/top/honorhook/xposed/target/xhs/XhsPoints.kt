package top.honorhook.xposed.target.xhs

import top.honorhook.xposed.core.HostVersion

/**
 * xhs 版本坐标唯一事实源（2026-10-20 用户拍板「旧宿主保持旧 hook、坐标抽层」）。
 *
 * 只收**随宿主 R8 漂移的混淆坐标**；未混淆点（xec.w、okhttp3、com.xingin.entities.*、
 * com.xingin.capa.*）跨版本同名，留在各 hook 文件不进表。
 *
 * 版本适配流程（masterplan §五·A）：新宿主 = 反编译核对漂移点 → [overrides] 加一行
 * （或在 [baseline] 换新基线 + 旧版本降为 override 套）。点在某版本不存在/未定位 = 值 null，
 * 挂载处跳过该点（逻辑层回落既有兜底轨），`installed N/M` 的 N 随之变化可判。
 *
 * 差异账本：逐版本坐标迁移与证据（file:line / dexdump / smali 实证）见 docs/reverse/xhs.md
 * §八「新挂载点对照」（9.49.1→9.50.0）与 §「9.51.0 适配」坐标迁移表——本表只存结论坐标，
 * 不复制论证（2026-10-26 下沉后口径；9.49.1 的三个 null 点 = 该版未定位，旧宿主走 videoClick
 * 轨 + X4 拦截 + 落盘闸 = 9.49 期行为）。
 */
object XhsPoints {

    /** 基线套（= FeatureCatalog xhs baselineVersion 的坐标）。 */
    private val baseline = mapOf(
        "saveClick" to "ji9.b",
        "videoClick" to "a59.q",
        "x2b" to "nd8.j",
        "noteSaveEntry" to "ab9.r1",
        "aigcEditLaunch" to "mg4.b",
        "downloaderEntry" to "b75.h",
        // 9.50 时是「未混淆跨版本同名」留在 hook 文件；9.51 实证 xec.w 整类消失 ⇒ 升格进表走版本分发
        "albumCopy.h0" to "xec.w",
        "albumCopy.e0" to "xec.w",
        // 9.51 新形态落盘闸：VideoStorageManager#a（视频拷贝进 MediaStore，串锚 "saveVideo start copy file."）。
        // 基线 null = 9.49/9.50 无此点（走 h0/e0 闸）；类本体未混淆跨版本同名概率高，仍进表留分发口
        "albumCopy.videoStore" to null,
    )

    /** 版本覆盖套：版本名 → 点 id → 坐标（null = 该版本无此点）。 */
    private val overrides: Map<String, Map<String, String?>> = mapOf(
        "9.49.1" to mapOf(
            "saveClick" to "mh9.b",
            "videoClick" to "d49.q",
            "x2b" to "qc8.j",
            "noteSaveEntry" to null,
            "aigcEditLaunch" to null,
            "downloaderEntry" to null,
        ),
        // 9.51.0（2026-10-23 真机升级，MT MCP 逐点核对；逐点证据、yi9.f 误判澄清与 xec.w 消失定位
        // 全案见 docs/reverse/xhs.md §「9.51.0 适配」坐标迁移表，2026-10-26 下沉后只留结论）：
        // - saveClick：ji9.b → yi9.b（真机 DexKit 漂移命中实证后落表，运行时兜底轨可退役一程）
        // - videoClick：**9.51 起不挂载（无需，非跳过）**——点击拦截价值已被 noteSaveEntry（pb9.o1）
        //   上移覆盖，效果等价；未来 noteSaveEntry 失效且需前置拦截时再重启此点
        // - x2b：nd8.j → ce8.j；noteSaveEntry：ab9.r1 → pb9.o1；aigcEditLaunch：mg4.b → rg4.b
        //   （mg4.b 成 0 方法空壳）——串锚/签名细节见 doc 迁移表
        // - downloaderEntry：b75.h → g75.h。⚠️ 坑（留在源码）：9.51 的 b75.h 是同名 SuspendLambda
        //   （R8 跨版本名字复用），按类名存在性查会误判存活；真身认串锚 addDownloadTask 唯一宿主，
        //   e 仍 13 参但改 static（首参 receiver，合成尾 I/Object 计数不变）
        // - albumCopy.h0/e0：xec.w 整类消失、新家未定位（形状不同，错挂会拦全 App 媒体落盘）→
        //   null 诚实跳过（downloaderEntry 接管时宿主零下载零落盘，闸只是第二层防线）
        "9.51.0" to mapOf(
            "saveClick" to "yi9.b",
            "videoClick" to null,
            "x2b" to "ce8.j",
            "noteSaveEntry" to "pb9.o1",
            "aigcEditLaunch" to "rg4.b",
            "downloaderEntry" to "g75.h",
            "albumCopy.h0" to null,
            "albumCopy.e0" to null,
            "albumCopy.videoStore" to "dz8.t",
        ),
        // 9.52.1（2026-11-02 真机升级判据 installed X2 2/3、X5 3/7；MT MCP 串锚/outline 逐点实证）：
        // - saveClick：ji9.b/yi9.b 在本版均被 R8 重用为普通数据类（outline 实证）——同名复用坑再现，
        //   真身认串锚 "onDownloadClick, noteId=" → xq9.b
        // - videoClick：维持 9.51 起不挂载（noteSaveEntry 上移已覆盖）
        // - x2b：串锚 disableAiWaterMark → bm8.j，b(Context,Z)Bitmap 签名不变
        // - noteSaveEntry：串锚 "save video failed:" → nj9.o1，b 9 参 (Z,Activity,z0,NoteFeed,I,Z,ViewGroup,Function1,Function0)V 不变
        // - aigcEditLaunch：串锚 tag_video_edit_download_loading → cq4.b（capa.video_edit 系，与 9.51 rg4.b 同族；
        //   ze3.b 为 global_edit 副本不取），invoke(Object)→Object 不变
        // - downloaderEntry：串锚 addDownloadTask → pg5.h，static e 13 参（首参 receiver）形状不变
        // - albumCopy.h0/e0：仍无家 → null；videoStore：串锚 "saveVideo start copy file." → d79.s，
        //   static a(self,String,String,Uri,Z) 5 参 void 形状不变
        "9.52.1" to mapOf(
            "saveClick" to "xq9.b",
            "videoClick" to null,
            "x2b" to "bm8.j",
            "noteSaveEntry" to "nj9.o1",
            "aigcEditLaunch" to "cq4.b",
            "downloaderEntry" to "pg5.h",
            "albumCopy.h0" to null,
            "albumCopy.e0" to null,
            "albumCopy.videoStore" to "d79.s",
        ),
        // 9.53.3（2026-11-07 设备实装；MT MCP 串锚 + outline 逐点实证，签名与参数数全部未变）：
        // 全部 6 个在位点都换了包（R8 重排，iO 前缀整体 +1~+4 位）：xp9→gr9、bm8→jm8、nj9→vj9、
        // cq4→gq4、pg5→tg5、d79→l79。坑同 9.52.1：同名类被 R8 重用，一律以串锚唯一宿主为准。
        // - saveClick：串锚 "onDownloadClick, noteId=" → gr9.b，invoke(Object)→Object 不变
        // - x2b：串锚 disableAiWaterMark + andr_image_save_white_bg_optimized → jm8.j，b(Context,Z)Bitmap 不变
        // - noteSaveEntry：串锚 "save video failed:" 落在内部类 vj9.q1$a，真身是外层 vj9.q1#b，
        //   9 参 (Z,Activity,z0,NoteFeed,I,Z,ViewGroup,Function1,Function0)V 不变；
        //   ⚠ 2026-11-10 实证 NoteFeed.u0() 本版改返 GroupShare，noteId getter = J0()
        //   （NoteFeed.java:1143，classes5.dex）——noteId 直取一律走 XhsSavePivot.noteIdOf（24hex 门扫描），勿按名找
        // - aigcEditLaunch：串锚 tag_video_edit_download_loading → gq4.b（cf3.b 是 global_edit 副本不取）
        // - downloaderEntry：串锚 addDownloadTask → tg5.h，static e 13 参形状不变
        // - albumCopy.videoStore：串锚 "saveVideo start copy file." → l79.s，static a 5 参 void 不变
        // - videoClick / albumCopy.h0 / albumCopy.e0：仍无家 → null（原因同 9.51/9.52，勿回落基线）
        "9.53.3" to mapOf(
            "saveClick" to "gr9.b",
            "videoClick" to null,
            "x2b" to "jm8.j",
            "noteSaveEntry" to "vj9.q1",
            "aigcEditLaunch" to "gq4.b",
            "downloaderEntry" to "tg5.h",
            "albumCopy.h0" to null,
            "albumCopy.e0" to null,
            "albumCopy.videoStore" to "l79.s",
        ),
        // 9.54.0（2026-11-11 真机升级判据 X2 1/3、X5 3/7；MT MCP 串锚/outline 逐点实证，工作区 mhp4i3ay）：
        // - saveClick：串锚 "onDownloadClick, noteId=" 唯一宿主 → ss9.b，invoke(Object)→Object 不变
        // - x2b：串锚 disableAiWaterMark + andr_image_save_white_bg_optimized → on8.j，
        //   b(Context,Z)Bitmap 仍在（同类新增 a(Bitmap×4,Z,Z) 是合成方法，勿挂错）
        // - noteSaveEntry：串锚 "save video failed:" 落内部类 gl9.q1$a，真身外层 gl9.q1#b，
        //   9 参 (Z,Activity,z0,NoteFeed,I,Z,ViewGroup,Function1,Function0)V 不变
        // - aigcEditLaunch：串锚 tag_video_edit_download_loading → xq4.b（capa.video_edit 系；
        //   tf3.b 为 global_edit 副本不取，同 9.53 cf3.b 口径），invoke(Object)→Object 不变
        // - downloaderEntry：串锚 addDownloadTask → mh5.h，static e 13 参形状不变
        // - albumCopy.videoStore：串锚 "saveVideo start copy file." → u89.s，
        //   static a(self,String,String,Uri,Z) 5 参 void 不变
        // - videoClick / albumCopy.h0 / albumCopy.e0：仍无家 → null（原因同 9.51~9.53，勿回落基线）
        "9.54.0" to mapOf(
            "saveClick" to "ss9.b",
            "videoClick" to null,
            "x2b" to "on8.j",
            "noteSaveEntry" to "gl9.q1",
            "aigcEditLaunch" to "xq4.b",
            "downloaderEntry" to "mh5.h",
            "albumCopy.h0" to null,
            "albumCopy.e0" to null,
            "albumCopy.videoStore" to "u89.s",
        ),
        // 9.58.1（2026-12-14，宿主重装版；MT MCP 串锚 + outline 逐点实证，workpsace 1spvtuqv）：
        // - saveClick：串锚 "onDownloadClick, noteId=" 唯一宿主 → pt9.b，invoke(Object)→Object 不变
        // - x2b：串锚 disableAiWaterMark + andr_image_save_white_bg_optimized → bo8.j，
        //   b(Context,Z)Bitmap 仍在（同类 a(Bitmap×4,ZZ) 是白底合成，勿挂错；同 9.54 口径）
        // - noteSaveEntry：串锚 "save video failed:" 落内部类 dm9.s1$a，真身外层 dm9.s1#b，
        //   9 参 (Z,Activity,r7b/f1,NoteFeed,I,Z,ViewGroup,Function1,Function0)V 不变
        // - aigcEditLaunch：串锚 tag_video_edit_download_loading 全 dex 未见（download_loading /
        //   video_edit_download_loading 同样 0 命中）⇒ 该版 AIGC 编辑下载 loading 通路已下线/改名，
        //   诚实置 null（勿回落基线 mg4.b，同名类在 9.5x 已被 R8 重用过）
        // - downloaderEntry：串锚 addDownloadTask → cj5.h，static e 13 参形状不变
        // - albumCopy.videoStore：串锚 "saveVideo start copy file." → n99.s，
        //   static a(self,String,String,Uri,Z) 5 参 void 不变
        // - videoClick / albumCopy.h0 / albumCopy.e0：仍无家 → null（原因同 9.51~9.54，勿回落基线）
        "9.58.1" to mapOf(
            "saveClick" to "pt9.b",
            "videoClick" to null,
            "x2b" to "bo8.j",
            "noteSaveEntry" to "dm9.s1",
            "aigcEditLaunch" to null,
            "downloaderEntry" to "cj5.h",
            "albumCopy.h0" to null,
            "albumCopy.e0" to null,
            "albumCopy.videoStore" to "n99.s",
        ),
    )

    /**
     * 查点坐标，三态：
     * ① 命中覆盖套且值为 null → null（该版本无此点，挂载处跳过该点）；
     * ② 命中覆盖套且有值 → 覆盖值；
     * ③ 版本无覆盖项 / 版本为 null → 基线值（基线也查不到 = 未知 key → null）。
     * 挂载处契约：`XhsPoints.cls(v, key)?.let { …SimpleTask… } ?: 跳过（不进 pending）`。
     */
    fun cls(hostVersion: String?, key: String): String? {
        val map = hostVersion?.let { overrides[it] } ?: return baseline[key]
        if (!map.containsKey(key)) return baseline[key]
        // 覆盖表里的显式 null = 「该版本无此点」（文件头 KDoc 语义），必须与「该版本无覆盖项」区分：
        // 原实现 `over ?: baseline[key]` 把两者混同 ⇒ 9.49.1 的三个 null 点会错误回落基线坐标。
        return map[key]
    }
}
