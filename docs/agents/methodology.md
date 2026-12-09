# 研发方法论（历史实践沉淀）

> 由 4 个角色各自读史（逆向档案 / 复盘 / 评审意见 / 计划 / skill）后汇总，2026-12-08。
> 只写「读文档得不到的流程与教训」，细节一律指回原文；新增教训先补这里再改角色流程。

## 一、通用六阶段

1. **任务来源**：OTA 适配（`dev.sh versions` 非 0）· 用户反馈 · TODO · 评审意见 · 新目标。先确认「要改的是行为还是挂载」。
2. **逆向/调研**（reverser）：明文优先 → 文案/资源名反查引用类 → 数消费点 → 才上 DexKit；产出落 `docs/reverse/<app>.md`，证据 = file:line + 消费点数 + 可达性 + 版本。
3. **变更清单**（全员）：动手前写清改哪些文件、跑什么命令、判据是什么；只改清单内，不顺手修 bug/重构/删死代码。
4. **实现**（hooker / ui-dev）：按写面分工；hook 侧遵守四点同步与失败分级，UI 侧遵守单通道与不假反馈。
5. **构建**（builder）：`bash tools/dev.sh build|test`；验证环境/改动后用 `--rerun-tasks`；只有 builder 跑构建（Gradle 锁）。
6. **验证**（builder + 用户）：判据只有 `installed N/M`（lspd 框架日志）与用户肉眼/sink 层证据；AI 交付 = 代码 + 构建通过 + 用户自执行清单。
7. **复盘**：改完 hook 回填 `docs/hook-inventory-audit.md` §五 快照；新踩坑写进本文件「教训」并挂原文链接。

## 二、角色检查点

| 角色 | 开工前必须确认 | 收尾前必须确认 |
|---|---|---|
| reverser | 目标版本/实机 dex 与 jadx 是否同版；消费点数是否 ≥1 | 每条结论带 file:line；死点四类已排；无锚点已标 NOT_RESOLVED |
| hooker | 选点属「决策/数据源/收口」而非 UI 表现；四点同步齐 | 单测契约通过；M 口径未被重试轮污染；未把「表已建」当全绿 |
| ui-dev | 开关走 FeatureStore 双写，不新增通道；空态/失败态有文案 | 不假反馈；MountReportStore 无值显示「未上报」；构建通过 + 用户验证清单 |
| builder | `dev.sh env` 通过；真机通道（adb/binder）在位 | 判据来自 lspd 日志、非 logcat；装后 enable-module；构建/测试非 FROM-CACHE |

## 三、判据体系（唯一事实）

- **`installed N/M`**：来自 LSPosed 框架日志 `/data/adb/lspd/log/modules_*.log`，**不在 logcat**。M = 首轮 pending 表点数，重试轮不得覆盖；逐 hook 应 M / 实测 N 只看 §五。
- **表已建 ≠ 判据全绿**：版本表进 `FeatureCatalog` 只是静态适配（如 theme 71.301「盲挂 52/55」）。没有真机 N/M 按未验证对待。
- **验证层必须声明**：「日志层删 2 项」≠「页签 5→3（用户确认）」；UI 类 hook 只认用户肉眼或 sink 层证据。
- **删/改挂载点必须真机 A/B**；静态推理不能当删除依据。
- 本机 proot 无 adb/binder 时，`versions` 的 exit 0 与「未适配 0」是环境假绿，判据只能由有设备一侧采集。

## 四、历史教训（症状 → 根因 → 做法）

1. **日志绿但用户没变** → 日志只证代码执行，UI 可能走另一条装配链 → 只认用户肉眼/sink 证据，报告时声明验证层。（retro §一）
2. **探针挤牙膏，六轮装包** → 设备往返极贵（构建+弹窗+冷启动+读日志），逐假设验证 → 一轮上全部候选探针（栈探针一次打穿）。（retro §二）
3. **cleanup 删过头，功能静默丢** → 区间删除拿「下一个标志物」当终点 → 用成对锚点，删后 grep 关键 id 复核再构建。（retro §三）
4. **判据长期缺 N 点** → 挂载声明 `returnType` 与宿主真实签名不符（returnType 是解析硬条件，错即判「类/方法不存在」） → 以实机 dex 实测签名改声明；修后 tamer 9/9·8/8·9/9。（§五 2026-11-22）
5. **盲挂/升级后 N 骤降** → 宿主 R8 改名、精确套未建；`ActivityThread.currentPackageManager` 本 ROM 不存在致版本读不到 → 建 `Map_<版本>` 精确表 + 公开 API 双取法 + 延后探测。（§一、§四·6）
6. **DexKit 静默失败** → 弱锚点（仅参数个数）等于没有，宽松轨多候选乱采纳 → 无内容锚诚实 NOT_RESOLVED，不猜类名；宽松轨唯一胜出才采纳。（hook-craft §四）
7. **静态工具假阴性/归属错乱** → 全局 `$PKG` 覆盖、搜索 limit、outline 漏字段 → 按文件自身 packageName 重建归属、自动翻页 + smali 兜底、关键点读 smali 复核。（findings-2026-11-07 §二/§七）
8. **测试/构建假绿** → Gradle FROM-CACHE（12s 全绿其实没跑）、无设备时 `versions` exit 0、覆盖装后 LSPosed 停用模块 → 加 `--rerun-tasks`、装后 `enable-module` + 强停、无设备数据不当判据。（builder digest / AGENTS.md）
9. **安装通道误读** → `INSTALL_FAILED_ABORTED: User rejected permissions` 本机语义 = 弹窗没被点到（锁屏/超时） → 说明前置条件（解锁、盯屏）后由用户发起，不自动重试。（retro §四）
10. **被指控先否认** → 用户因果观察通常正确，错在归因对象 → 先做对照实验（不启动宿主，值变不变？）再说话。（retro §五）

## 五、纪律红线

- 变更清单外不动；注释是审计痕迹，不为压行数删改（可压空间实测 2~4%）；`vendored` 件逐字对齐上游。
- `reference/` 只读；不新增功能开关字符串（`FeatureCatalog` 唯一事实源）。
- 设备：禁 reboot；破坏性/难回退操作先问；不在主力机跑未验证的破坏性 hook。
- 发布只走 `release` skill（master 唯一写手）；本地无 keystore 只出 debug 包，正式包走 CI。
