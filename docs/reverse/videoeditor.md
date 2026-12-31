# 荣耀视频编辑器（com.hihonor.videoeditor）逆向记录

> 2026-12-31 首次分析（#37）。需求：编辑导出时 VIP 弹窗拦截（「您的视频使用了以下 VIP 素材，需开通
> VIP 会员后导出视频」，弹窗底部署名「本服务由杭州小影创新科技股份有限公司提供」）。
> 实装：`xposed/target/videoeditor/VideoEditorVipHook.kt`（导出门控放行）。

## 一、宿主结构

- **独立组件 APK**：`com.hihonor.videoeditor` 153.0.0.253（相册跳转的编辑器；相册本体 `com.hihonor.photos`
  只做入口）。MT MCP `installed-app` 查询实证。
- **编辑引擎 = 小影 QuVideo SDK**：`com.quvideo.sdk2b.*`（templatesdk 素材商店 / 网络接口 / VIP 账户）。
- 荣耀侧包装层 `com.hihonor.videoeditor.xyengine.XyStoreManager` / `base.enginemanager.MaterialStoreWrapper`。

## 二、导出拦截链（smali 逐层实证，153.0.0.253）

```
导出按钮 → EditorManager.clickAction(Action)
  ├─ VipStateManager.isALLPurchasedVipMaterial() == true
  │    → clickAction(SAVE_RIGHT)（正常导出）
  └─ == false
       → closeTopDialog + dismissSaveResWindow + o0.accept → showVipJumpDialog()（VIP 弹窗）
```

`VipStateManager.isALLPurchasedVipMaterial()Z` 判定体（方法体直译）：

```
mVipState == 1（VIP 会员）                      → true
mMaterialList 空（草稿无 VIP 素材）              → true
getNotPurchasedVipMaterialList(distinct).isEmpty → true（素材全在已购清单）
否则                                             → false（拦截）
```

- `mMaterialList` = 草稿 VIP 素材集（`updateVipMaterialList` 维护，`getDistinctVipMaterialList` 去重）
- `getNotPurchasedVipMaterialList`：`MaterialStoreWrapper.getPurchasedList(ctx)`（QuVideo SDK 已购 Map）
  对照，未购项 = 原列表 − 已购集
- 弹窗触发实际是异步：`showVipJumpDialog()` → `lambda$showVipJumpDialog$11` → 取素材列表后弹窗

## 三、VIP 状态来源（未动，备查）

- QuVideo SDK：`MaterialStoreApis.getUserInfo(ctx)BizUserVipInfo`（网络接口 bean，`isVip()/getVipStatus()/
  getExpireTime()/getCreditNum()`）；`isVipUser(VipQueryCallback)` 异步
- 编辑器侧：`VipStateManager.mVipState`（int，1=VIP）由 `changeVipState`/`onVipStateChangeListener` 维护
- 素材级：`VipMaterial`（`getPayType()/getVendor()` 等）

## 四、Hook 设计（VideoEditorVipHook）

- **点**：`com.hihonor.videoeditor.vip.VipStateManager#isALLPurchasedVipMaterial()Z` hookBefore 恒返 true
- **为什么是它**：判定层单点收口；4 个消费方全查证（xref）：`EditorManager.clickAction`（主编辑导出）、
  `AutoEditorManager.onActionSave`（快剪保存）、`LiveMusicUiController.isVipExportBlocked`（直播音乐导出）、
  `VipStateManager.getFlagShowVipSaveButton`（导出按钮 VIP 角标）——**全部是导出/保存门控**，放行即全通，
  无其他语义误伤
- **不选** `BizUserVipInfo.isVip()` 恒真：SDK 层影响素材商店 UI 请求 VIP 接口，与真实服务态背离，
  素材下载可能被服务端拒
- **锚点**：类未混淆（公开结构）+ 方法名语义名（非 R8 混淆）⇒ 直连反射轨按名匹配，无 DexHint；
  方法纯查询无副作用，短路恒返 true 无行为外溢
- 开关：`videoeditor.vip_export_unlock`（FeatureCatalog，默认开）；scope.list 已加 `com.hihonor.videoeditor`

## 五、已知边界（真机实测项）

本地渲染导出放行即全通；**若模板特效走云端合成**（SDK `startCloudCompose` 路径）服务端仍会校验权益，
端侧放行绕不过服务器——用一个 VIP 特效视频实测导出结果分辨（导出成功 = 本地渲染；失败/报错 =
云端合成被服务端拦）。

## 六、判据

装新构建后（LSPosed 日志，非 logcat）：
`bash tools/dev.sh hook-status videoeditor` → 应见 `VideoEditorVipHook installed 1/1`；
实测导出 VIP 特效视频不再弹「开通 VIP 会员」弹窗。
