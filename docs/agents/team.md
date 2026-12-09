# AI 团队章程（Android 原生应用 + LSPosed 插件）

> 本文件是团队协作的唯一约定。角色细节看各角色开头指向的文档与 skill；本文件不复制它们。
> 项目背景：HonorHook = 荣耀 LSPosed 模块（hook 侧 24 个作用域包）+ Miuix Compose 面板（UI 侧）。

## 一、角色与写面

| 角色 | 负责 | 写面（工作区相对路径） | 不负责 |
|---|---|---|---|
| `lead` | 拆任务、定验收、评审合并、对外交付 | 全部（评审与集成） | 不抢成员写面 |
| `reverser` | 反编译、定位 hook 点、证据落库、版本适配核对 | `docs/reverse/`、`research/`、`tools/adapt-apks-*` | 不改 app 源码 |
| `hooker` | hook 实现、挂载表、DexKit 兜底、FeatureCatalog、单测 | `app/app/src/main/kotlin/top/honorhook/xposed/`、`FeatureCatalog.kt`、`app/app/src/test/`、`libs/` | 不改 UI、不改工具链 |
| `ui-dev` | Compose/Miuix 面板、原生应用界面、资源、开关页 | `app/app/src/main/kotlin/top/honorhook/ui/`、`app/app/src/main/res/` | 不改 hook 侧；`FeatureCatalog.kt` 与 `AndroidManifest.xml` 改动找 hooker/lead |
| `builder` | 构建、测试、装机、判据采集、发布 | `tools/`、`.github/` | 不改 app 源码 |

**角色交叉的硬规则**
- `FeatureCatalog.kt` 只有一个事实源，改动权归 `hooker`；`ui-dev` 需要新 key 时提任务给 `hooker`。
- `AndroidManifest.xml` 涉及 LSPosed 元数据，改动需 `lead` 在任务里写明后才动。
- 任何角色发现别角色写面的 bug：不顺手改，报给 `lead` 建任务。

## 二、协作流程

1. `team_task_list` 看板 → `team_task_get` 读全文 → `team_task_update` 用当前 revision `claim` → 做 → `complete`（附产出与验证结果）。
2. 任务必须带验收标准（改哪些文件、跑什么命令、判据是什么）。开工前先出**变更清单**，只改清单内。
3. 写面不重叠；确实需要跨面时拆成依赖任务，`blocked_by` 串起来。
4. 长任务分阶段汇报：`send_message` 给 `lead`，一句话说进度/卡点/下一步。

## 三、命令纪律（唯一入口 `tools/dev.sh`）

- 禁止手拼 `gradle` / `adb` / `java -jar apktool` / `jadx`。裸 shell 没有 java。
- 常用：`bash tools/dev.sh help|env|build|test|versions|hook-status|app-version|modlog-grep|install-local`。
- **构建与测试只有 `builder` 跑**（Gradle 有 daemon/目录锁，并发会互相踩）；其他角色需要编译验证时给 `builder` 派任务。
- 本机无 adb、无 gh：装机走 `dev.sh install-local`（root 中转）或 MT 安装器；issue 流程暂用任务板，`docs/agents/issue-tracker.md` 的 gh 流程等有 gh 再启用。

## 四、判据

- hook 有效性：真机 LSPosed 框架日志 `installed N/M`（`/data/adb/lspd/log/modules_*.log`，不在 logcat）。逐 hook 应 M / 实测 N 只看 `docs/hook-inventory-audit.md` §五。
- N ≪ M：先怀疑宿主版本错位/选点失效，别改 hook 实现。
- **「表已建」≠「判据全绿」**：版本表进 `FeatureCatalog` 只说明静态适配完成；没有真机 `installed N/M` 就按未验证对待（例：theme 71.301 登记为「盲挂判据 52/55」，不是 55/55）。
- 交付 = 代码 + `build` 通过 + **用户自执行**的验证清单。AI 不宣称真机效果已通过。

## 四之二、本机（proot）能力边界（2026-12-08 实测）

- 可做：离线构建（`:app:assembleDebug` 全量 1m04s）、JVM 单测（264 个全绿）、反编译/静态分析、源码改动。
- 不可做：无 adb / 无 `/dev/binder` / 无 `/data/adb` ⇒ 装机、`app-version`、`modlog`、`hook-status`、真机 `installed N/M` 采集全部不可用；`dev.sh versions` 会输出「0/0/23 未知」并 exit 0——**这是环境不可达，不是「未适配」**。
- 无 release keystore（`app/app/signing.properties` 不存在）⇒ 本机只出 debug 签名包；正式发布走 CI / 用户主开发机。
- `dev.sh build` 的 GhostLock 载荷预编在无 clang/NDK 时阻断；临时验证用 `bash tools/dev.sh exec bash ./app/gradlew -p app :app:assembleDebug`，不要改载荷纪律。
- 真机判据只能由 `builder` 在有 binder/adb 的执行面或用户本机采集后回填。

## 五、设备铁律（不可协商）

- 🚫 禁 reboot（任何形态）。
- 🚫 破坏性/难回退操作先问（恢复出厂、卸载系统应用、擦数据）。
- 🚫 不在用户主力机上跑未验证的破坏性 hook。
- `reference/` 只读；`vendored` 件逐字对齐上游。
- 注释是审计痕迹，不为压行数删改；只写代码读不到的内容。

## 六、交付格式

```
任务：<task id>
改动：<文件清单，每行一句>
验证：<跑了什么命令，结果；没跑的说明原因>
判据：<installed N/M 或 构建通过 + 用户验证清单>
遗留：<待验证/风险/下一步>
```

## 七、方法论

全流程与历史教训见 [`docs/agents/methodology.md`](methodology.md)（2026-12-08 由四角色读史汇总）。开工前至少看「角色检查点」与「判据体系」两节；新增教训先补该文件再改流程。
