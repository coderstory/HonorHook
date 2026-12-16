# 2026-12-02 · 垃圾清理模块（/data 全量）设计与原型

> **状态**：设计定稿（grill 10 轮，u00001–u00112）+ 原型待选（`prototype/cleaner-ui.html` 三套变体）。
> **未落码**：本文只定架构、规则、删除协议与 UI 规格；实现按 `to-tickets` 拆票后进行。
> **口径**：所有「实测」标记项尚未在真机跑过，属待裁定（§12），不得当结论引用。

## 0. 一句话

一个只有 root 才能用的 **/data 全量磁盘占用分析 + 清理** 页面：黑名单式扫描（保护区之外的都进候选）、按目录折叠、默认全选、一键删除；规则由 JSON 声明、可按应用定制、可在真机数据上干跑校准。

## 1. 目标 / 非目标

**目标**
- 覆盖 `/data` 全量（含 `/data/data/*/cache`、`code_cache`、`/data/local/tmp`、`/data/misc`、`/data/tombstones`、`/data/media/0/Android/data/*/cache` 等），不只 `/sdcard`。
- 扫描可中断、可看进度；结果可折叠浏览、默认全选、一次执行。
- 规则与保护区都是可审计的表；新增/调整规则不改 Kotlin 代码。
- 删除全程显式路径、删前复核、删后可验；绝不出现通配删除。

**非目标（v1 明确不做）**
- 不做回收站、不做撤销、不做定时/自动清理。
- 不做「一键加速/内存释放」这类非磁盘语义的按钮。
- 不做 `/sdcard` 的相册整理（那是现有「文件整理」页 `FileOrganizer` 的职责，两者不合并）。
- 不做云端规则下发（规则随 APK 资产走；`version` 字段为将来预留）。
- 不做断点续扫（进程被杀后从头扫，结果快照仍可展示上一次的完整结果）。

## 2. 用户模型

目标用户是**专业用户**：知道 `/data/data` 是什么，能自己判断「这个目录删了会不会出事」，不需要产品替他挡每一刀。
因此产品语义是 **「引擎保证不碰系统，剩下的你自己选」**，而不是「引擎替你判断什么是垃圾」：

- 保护区由引擎硬过滤，永不进结果（§6）。
- 保护区之外的条目**默认全选**，包括 L1/L2/L3；L3 只是默认折叠、需要一次解锁动作（§9.3）。
- 不弹「建议清理 1.2GB」之类的伪智能文案。

## 3. 决策台账（定稿）

| # | 问题 | 定稿 | 理由（一句话） |
|---|---|---|---|
| Q1 | 引擎形态 | 黑名单模式：只排除明确不能删的；两阶段扫描（轻扫建池 → 4 线程扫）；进度上页面 | 用户指定；慢不要紧，要完整 |
| Q2 | root 通道 | 批量单发 `su -c`，一批拼多条命令，超时放宽 | 复用 `RootShell`，不留常驻会话（iaware 会杀） |
| Q3 | 任务粒度 | 双层：语义单元（应用 / 系统目录）+ 单元内子目录块 | 只按目录块则 UI 无法按应用聚合；只按应用则微信一个包压死一个线程 |
| Q4 | 垃圾判定 | 设计期不下结论，规则用 JSON 承载 + 干跑统计，真机数据迭代 | 垃圾边界不可先验裁定 |
| Q5 | 规则形态 | `assets/clean_rules.json` 声明式；多维度 matcher；按应用分包 | 改规则不重编译 |
| Q6 | 规则维度 | 路径 glob / 目录名 / 文件名 / 扩展名 / mtime / 大小 / 空；同规则 AND、规则间 OR | 用户指定「多种形式」 |
| Q7 | 删除形态 | 扫描后输出结果 → 按目录折叠 → 默认全选 → 执行按钮（引擎执行） | 用户指定 |
| Q8 | 规则与删除的关系 | 规则只决定「命中什么、建议级别」，删除由结果页勾选驱动 | 避免规则自带动作导致「开规则=删数据」 |
| Q9 | 默认全选范围 | 保护区已过滤；列表内全选；L3 单独一段，需解锁显示、**不参与默认全选** | 用户指定 (c) |
| Q10 | 结果生命周期 | 落盘快照，24h 过期；删除后扣减，不整轮重扫 | 全量扫一轮太贵 |

**被否掉的方案（留档，勿重提）**：回收站 / 撤销（Q7 用户「都不要」）；运行审计导出件；断点续扫；独立删除模式（直接删 / 确认删 / 只报告三选一）。

## 4. 引擎架构

### 4.1 管线

```
[0] 前置      RootShell.probe() → 无 root 进 Unavailable 态，不降级扫 /sdcard
[1] 轻扫      su -c 批量 ls：/data 一级目录、/data/data/* 包名、/data/media/0/Android/data/*、/data/app 包名
              ↓ 产出 SemanticUnit 列表（不做递归、不算体积）
[2] 建池      Unit → 块：单元根 + 单元内直接子目录，按预估条目切块（每块 ≤ 200 目录）
              ↓ TaskPool（可增长：扫到深层再追加块）
[3] 扫描      4 个 worker 领块 → su -c 批量 stat/du（一条命令回多行，标记行分帧）
              ↓ 产出 CleanItem（路径、字节、mtime、文件数、命中规则）
[4] 归并      保护区过滤 → 规则匹配（§5）→ 按 Unit 聚合 → 生成 ScanSnapshot
[5] 展示      结果树（§9）；默认全选；L3 段锁定
[6] 执行      勾选项 → 展开为路径 → 预检 → 分批 su -c 删除 → 回读 → 扣减快照
```

关键不变量：

- **扫描只读**。第 3 阶段除了 `ls/stat/du` 之外不执行任何写命令。
- **删除只认具体路径**。命令里不允许 `find -delete`、`rm -rf /data/data/*/cache` 这类模式。
- **快照是唯一事实源**。结果页、执行页、删除后扣减全部基于 `ScanSnapshot`，不现场重扫。

### 4.2 root 通道

沿用 `ui/scope/RootShell.kt:19`（单发 `su -c`，`probe()` 缓存 su 路径，stdout/stderr 各起读线程）。
新增一个**批量执行器**（新类，不改 `RootShell` 既有语义）：

- 一次 `exec(script, timeoutSeconds = 120)` 里拼多条命令；
- 每条命令前后打 `__HH_BEGIN <seq>__` / `__HH_END <seq>__` 标记，按标记切分结果，避免多命令输出粘连；
- 4 个 worker 各自调 `exec`，即最多 4 个并发 `su` 进程（KernelSU 授权一次后无弹窗，待真机确认）；
- 超时/被杀 → 该块标记失败并重试 1 次；仍失败则把块内条目标 `UNSCANNED`，不阻塞其他块。

批大小的初始值：**每块 200 个目录 / 每命令 ≤ 64KB 输出**。理由：命令串过长会逼近 `exec` 参数上限，而输出过大时单次读缓冲会拖慢整体。真机按 §12 实测调整。

### 4.3 任务池与 4 线程

```kotlin
data class ScanUnit(
    val id: String,              // "app:com.tencent.mm" / "sys:/data/local/tmp"
    val kind: UnitKind,          // APP / SYSTEM_DIR
    val packageName: String?,
    val label: String,
    val rootPaths: List<String>,
    val estimatedDirs: Int,      // 轻扫估算，仅用于切块与进度分母
)

data class ScanBlock(
    val unitId: String,
    val paths: List<String>,     // 本块负责 stat 的目录（不递归整树，逐层展开）
    val seq: Int,
)
```

调度：`Semaphore(4)` + 一个 FIFO 任务队列；worker 取块 → 执行 → 解析 → 把新发现的子目录作为新块追加回队列（广度优先）。
这样「块」的数量随扫描推进增长，4 个线程始终有活干，且微信这种大包会被切成许多小块，不会独占一个线程。

进度：`doneUnits / totalUnits`（分母 = 轻扫得到的单元数）+ 当前单元名 + 已扫条目数；UI 每 200ms 最多刷新一次。
取消：`@Volatile cancelRequested`（照 `FileOrganizer.kt:306` 的写法），置位后 worker 在块边界退出，**已完成的块保留**，快照标 `cancelled=true` 并允许展示部分结果。

### 4.4 数据模型

```kotlin
enum class Level { L1, L2, L3 }        // L1 可再生 / L2 需判断 / L3 锁定（解锁后可删）

data class CleanItem(
    val path: String,
    val unitId: String,
    val ruleId: String,        // 命中的规则；未命中 = UNKNOWN（默认不勾、可展开）
    val level: Level,
    val bytes: Long,
    val mtimeMs: Long,
    val fileCount: Int,
    val isDir: Boolean,
)

data class ScanSnapshot(
    val version: Int,          // 快照 schema 版本
    val startedAt: Long,
    val finishedAt: Long?,
    val cancelled: Boolean,
    val units: List<ScanUnit>,
    val items: List<CleanItem>,
    val totalBytes: Long,
    val ruleSetVersion: Int,
)
```

持久化：`filesDir/toolbox/cleaner/snapshot.json`（单文件，覆盖写）+ `runs/<ts>.json`（每次删除的摘要：条数、释放量、失败列表；**仅供页面展示「本次释放」与失败重试，不提供导出**）。

### 4.5 纯函数边界（可单测）

仓库现有 `FileOrganizer` 依赖 `Context/MediaStore`，零 JVM 单测；新引擎不重蹈覆辙。可测层：

| 纯函数 | 做什么 |
|---|---|
| `RuleMatcher.match(item, rules, protection)` | 给定路径/属性，返回命中规则与级别 |
| `ScanPlanner.plan(units)` | 单元 → 初始块，切块均衡 |
| `ScanPlanner.appendChildren(block, listing)` | 子目录 → 新块 |
| `DeletePlanner.expand(selected, snapshot)` | 勾选项 → 待删路径集合（content 展开为子项） |
| `DeletePlanner.guard(path, item, protection)` | 删除前复核（前缀、符号链接、mtime） |
| `ShellQuote.quote(path)` | 路径 → 单引号安全字面量 |
| `SnapshotCodec.encode/decode` | JSON 序列化（不依赖 Android） |

Android 依赖只出现在三处薄壳：`RootShellBatch`（执行）、`SnapshotStore`（读写 filesDir）、`CleanerScreen`（Compose）。

### 4.6 失败与降级

| 情况 | 行为 |
|---|---|
| 无 root / su 未授权 | 页面 `Unavailable` 态，说明原因 + 「重试探测」；不降级 |
| 单个块超时/失败 | 重试 1 次；仍失败 → 该块条目标 `UNSCANNED`，结果页单独一段「未扫到」，不参与全选 |
| 部分目录 `Permission denied` | 计入 `UNSCANNED`，不静默吞掉 |
| 快照版本不匹配 | 丢弃并提示重新扫描 |
| 删除时路径已不存在 | 记 `MISS`，从快照扣减，不算失败 |
| 删除时路径变成符号链接 / mtime 变化 | 跳过并记 `SKIPPED_CHANGED`，在结果摘要里列出 |

## 5. 规则系统

### 5.1 schema（`app/app/src/main/assets/clean_rules.json`）

```json
{
  "version": 1,
  "packages": {
    "generic": [
      {
        "id": "g.cache",
        "title": "应用缓存",
        "level": "L1",
        "action": "DELETE_ITEM",
        "match": {
          "pathGlobs": ["/data/data/*/cache", "/data/data/*/cache/**"],
          "dirNames": ["cache", "code_cache"]
        },
        "note": "cache/code_cache 由系统随时可重建"
      }
    ],
    "com.tencent.mm": [
      {
        "id": "mm.image2",
        "title": "微信图片缓存（超 30 天）",
        "level": "L2",
        "action": "DELETE_ITEM",
        "match": {
          "pathGlobs": ["/data/data/com.tencent.mm/files/**/image2/**"],
          "minAgeDays": 30
        },
        "overrides": ["g.files"]
      }
    ]
  }
}
```

字段语义：

| 字段 | 说明 |
|---|---|
| `level` | `L1` 默认可再生 / `L2` 需判断（仍在默认全选里，只是打标）/ `L3` 锁定段 |
| `action` | `DELETE_ITEM`（删路径本身）/ `DELETE_CONTENT`（删内容、留目录，用于 cache 类）/ `REPORT`（只统计） |
| `match.pathGlobs` | 绝对路径 glob；`*` 不跨 `/`，`**` 跨层级 |
| `match.dirNames` | 命中条目的父目录名或自身目录名（用于「所有叫 cache 的目录」） |
| `match.fileNamePatterns` | 文件名 glob（`*.log`、`*.tmp`） |
| `match.extensions` | 扩展名集合（大小写不敏感） |
| `match.minAgeDays` | `mtime` 早于 N 天 |
| `match.minSizeBytes` | 条目体积下限（过滤 0 字节噪声） |
| `match.isEmpty` | 空目录 / 0 字节文件 |
| `match.excludeGlobs` | 本规则内的排除（例如 cache 下不删 `.nomedia`） |
| `overrides` | 应用包规则可禁用指定 generic 规则 id |

### 5.2 匹配语义与优先级

1. **保护区先行**：命中保护区且未命中 allow 例外 → 直接丢弃，不参与任何规则（§6）。
2. 同一规则内所有非空字段 AND；`pathGlobs` 数组内 OR。
3. 规则之间 OR，但**只取一条**：排序键 `(scopeRank, specificity, ruleId)`，第一条命中即胜出。
   - `scopeRank`：应用包规则（2）> generic（1）。
   - `specificity`：非空 matcher 字段数 + 最长字面量路径匹配的前缀长度（越大越具体）。
   - 结果里同时保留「被覆盖的规则 id」用于干跑视图，但不参与 UI 展示。
4. 未命中任何规则 → `ruleId = UNKNOWN`、`level = L2`、**默认不勾**（可展开看体积）。这是唯一不默认全选的普通段。

### 5.3 规则包

- `generic`：跨应用通用规则（cache/code_cache、日志、tombstone、空目录、下载残留……）。
- 每应用包：键为包名；可新增规则、可 `overrides` 掉 generic 规则、可改阈值。
- 应用包**不能**新增「保护区之外的删除许可」——保护区判定永远先于规则，且应用包不能改保护区。
- 规则 id 命名：`<scope>.<slug>`（`g.cache` / `mm.image2`），全局唯一；单测断言唯一性。

### 5.4 干跑（规则校准面）

结果页右上角「规则命中」入口，打开只读视图：

```
规则 id | 级别 | 命中条目数 | 命中体积 | 示例路径（前 3 条）
```

用途是拿真机数据反推阈值：哪条规则命中 0 条（可能写错路径）、哪条命中 4 万条（阈值太松）、哪些路径落到 `UNKNOWN`（缺规则）。干跑不产生删除。

## 6. 保护区（黑名单）

### 6.1 原则

- 保护区是**硬过滤**：命中即不进结果、不进快照、不参与全选。
- 保护区表必须独立、可审、默认保守；改它需要单独评审（本文件 §6.2 是唯一事实源）。
- 保护判定在**扫描归并时**和**删除前**各做一次（防快照被篡改/规则版本漂移）。

### 6.2 初始清单（deny）

| 路径模式 | 理由 |
|---|---|
| `/data/system/**` | 系统配置、包管理状态；误删可致无法开机 |
| `/data/adb/**` | KernelSU / Magisk / LSPosed 配置与模块 |
| `/data/misc/**` | keystore、wifi、vpn、蓝牙等系统状态 |
| `/data/property/**` | 持久属性 |
| `/data/vendor/**` | 厂商分区数据 |
| `/data/dalvik-cache/**` | 由系统管理，手工删可能触发全量重新编译 |
| `/data/app/**` | 已安装 APK 与 oat，删了等于卸载/损坏 |
| `/data/data/*/databases/**` | 应用数据库 |
| `/data/data/*/shared_prefs/**` | 应用偏好 |
| `/data/data/*/app_*/**` | native 库/资源目录（`app_flutter`、`app_webview` 等） |
| `/data/data/*/files/**` | 应用业务数据（默认保护；应用包规则可显式开子路径，见 §5.3） |
| `/data/data/*/no_backup/**` | 同上 |
| `/data/media/0/Android/data/*/files/**` | 应用外部业务数据 |
| `/data/media/0/Android/obb/**` | 游戏扩展包 |
| `/data/media/0/Android/media/**` | 应用媒体数据 |
| `/data/user/**` | 多用户视图，等价路径统一归一到 `/data/data`（见下） |

**路径归一**：`/data/user/0/...`、`/data/user_de/0/...` 扫描时统一映射到 `/data/data/...` / `/data/user_de/...`，避免同一文件两条记录；`/data/user_de` 整体保护（设备加密存储）。

### 6.3 例外（allow，优先于 deny）

| 路径模式 | 理由 |
|---|---|
| `/data/system/dropbox/**` | 崩溃/ANR 转储，删除安全 |
| `/data/system/usagestats/**` | 使用统计（可选，默认**不**放行，留待真机裁定） |
| `/data/system/package_cache/**` | 包解析缓存 |

allow 只放行明确列出的子树，不允许 `**` 通配到父级。

### 6.4 L3 锁定段

`Level.L3` 是「规则判定为高风险、但用户坚持要删」的兜底：默认折叠，点「显示 L3 锁定项（N 项 · X GB）」并二次确认后出现，**不参与默认全选**。
初始 L3 规则（待真机裁定）：应用 `files/` 下的下载内容、`/data/media/0/Download` 下的旧包、`/data/local/tmp` 中超 30 天的非空目录。

## 7. 删除协议

### 7.1 展开

- `DELETE_CONTENT` → 展开为扫描时枚举到的**直接子项**（不递归再展开，子项在快照里已是叶子/子树根，按其自身记录删除）。
- `DELETE_ITEM` → 路径本身。
- 展开结果去重（同一路径被多条勾选项覆盖时只删一次）。

### 7.2 预检（Kotlin 侧，纯函数）

对每个待删路径：

1. 必须以 `/data/` 开头，且规范化后无 `..`；
2. 不在保护区（按 §6 重新判定，不信任快照里的旧判定）；
3. 与快照记录做一致性检查：`mtime` 相等、`isDir` 相等（防止扫描后目录被替换）；
4. 不跟随符号链接：删除命令里用 `-L` 判定，命中符号链接则 `SKIPPED_LINK`。

### 7.3 执行

分批 50 条，拼一条脚本：

```sh
for p in '/data/data/com.tencent.mm/cache/aaa' '/data/data/com.tencent.mm/cache/bbb'; do
  if [ -L "$p" ]; then echo "LINK $p"; continue; fi
  if [ ! -e "$p" ]; then echo "MISS $p"; continue; fi
  rm -rf -- "$p" && echo "OK $p" || echo "FAIL $p"
done
```

路径经 `ShellQuote.quote()` 生成单引号字面量（`'` → `'\''`），脚本里只出现字面量，不出现模式。
`rm -rf` 对目录即「删内容+目录」，与 `DELETE_CONTENT` 的差别由展开层保证：`DELETE_CONTENT` 只把子项交给这里，父目录不在列表里。
执行完 `echo "END"`，Kotlin 按行前缀解析；缺行视为 `UNKNOWN_RESULT` 并在摘要里报警（不重试，避免二次删除）。

单条命令超时 120s；超时后该批中未回显的条目记 `TIMEOUT`，不自动重试。

### 7.4 回读与扣减

- 每条 `OK` 后不再单独 `stat`（`rm` 的退出码即证据），但整批结束后用一次 `ls -d` 抽查 5% 路径（上限 20 条）确认不存在；
- 快照里删除成功项移除、`totalBytes -= bytes`；失败项保留并标 `FAILED`，供重试；
- 写入 `runs/<ts>.json`（条数、释放量、失败列表），页面完成后展示「释放 X · 失败 N」。

## 8. 结果快照

- 位置：`filesDir/toolbox/cleaner/snapshot.json`（单文件覆盖写，先写 `.tmp` 再 rename，防半截）。
- 过期：`finishedAt` 超过 24h → 页面显示「上次扫描于 X 前」并把「重新扫描」作为主按钮；快照仍可浏览，但**执行前强制重扫**（因为 24h 前的 mtime/大小已不可信）。
- 取消：`cancelled=true` 的部分快照可浏览、可删除，但页面顶部标「未完成扫描」。
- 删除后不重扫，只扣减；用户可手动「重新扫描」。

## 9. UI 规格

### 9.1 入口

工具箱新增磁贴「垃圾清理」，与「文件整理」并列（`ToolboxScreen.kt` 的 `HubTiles` 新增一行/一格）。
图标沿用 `AppIcons.CleaningServices`；副标题「/data 全量 · root」。

### 9.2 状态机

```
Unavailable ──重试──> Probing
Idle ──开始扫描──> Scanning ──完成──> Result
Scanning ──取消──> Result(partial)
Result ──执行──> Deleting ──完成──> Done
Result ──重新扫描──> Scanning
```

- 任一时刻只有一种主状态；`Scanning` 时结果区显示上一次快照（若有），并置灰。
- 返回键：`Scanning`/`Deleting` 时先弹「中断扫描？」；`Result` 时直接返回工具箱。

### 9.3 页面结构（单页，自上而下）

```
┌ 顶栏（返回 + 标题「垃圾清理」+ 右上「规则命中」） ┐
├ 总览卡 ────────────────────────────────────────┤
│  可释放总量（大字） / 已选 N 项 · X GB          │
│  上次扫描：12 分钟前 · 4 线程 · 已扫 41,203 项   │
├ 扫描进度条（仅 Scanning）──────────────────────┤
│  [██████░░░░] 微信 · /data/data/com.tencent.mm  │
├ 分组切换：[按目录] [按应用]        [全选/取消]  │
├ 结果树（按目录折叠，默认展开一级）──────────────┤
│  ▾ /data/data                        12.4 GB   │
│    ▾ com.tencent.mm  [L1]  2.4 GB  ▸ 展开      │
│      ☑ cache                       1.9 GB      │
│      ☑ code_cache                  0.4 GB      │
│    ▸ com.ss.android.ugc.aweme      1.1 GB      │
│  ▸ /data/local/tmp                  320 MB     │
│  ▸ /data/tombstones                  12 MB     │
│  ▸ /data/system/dropbox              48 MB     │
├ L3 锁定段（折叠）──────────────────────────────┤
│  🔒 显示 L3 锁定项（6 项 · 2.1 GB）             │
├ 底部操作条（sticky）───────────────────────────┤
│  已选 128 项 · 可释放 6.8 GB    [ 执行清理 ]    │
└────────────────────────────────────────────────┘
```

- 树行：checkbox / 名称 / 级别 chip / 大小 / 子项数；点行展开，长按或「⋯」看规则名与完整路径。
- 目录折叠单位：`/data` 一级 → 应用包（或系统目录）→ 规则组 → 具体路径，四层；默认展开到第二层。
- 默认全选只作用于 `L1/L2` 且 `ruleId != UNKNOWN` 的条目；`UNKNOWN` 与 `L3` 不勾。
- 执行确认弹窗：`将删除 N 项，约 X GB。此操作不可恢复。` + 列出前 5 条路径 + 取消/确认。

### 9.4 组件与文案

- 组件全部用现有 Miuix 封装：`ui/component/Card.kt`、`Button/TextButton/Icon/Switch/WindowDialog`，与 `FileOrganizerScreen` 保持同一视觉语言。
- 空态：`Idle` 时结果区显示三行说明（扫描范围 / 保护区 / 4 线程），不放插画。
- 错误态：`Unavailable` 显示 `RootShell.Failure` 对应文案（`NO_SU` / `NOT_GRANTED` / `TIMEOUT`），加「重试」。
- 数字格式：`1.9 GB` / `320 MB`（1024 进制，一位小数；< 1 MB 显示 KB）。
- 不使用红色大面积警示；L3 段用红色描边和锁图标足够。

### 9.5 无障碍与性能

- 树用 `LazyColumn`，单页最多渲染 ~200 行（按单元聚合），不逐文件渲染。
- 展开状态用 `rememberSaveable`，进程重建不丢。
- 扫描进度更新做 200ms 节流，避免每块都重组。

## 10. 落点（变更清单，实现阶段用）

| # | 文件 | 改动 |
|---|---|---|
| 1 | `app/app/src/main/assets/clean_rules.json`（新） | 规则包（generic + 首批 per-app） |
| 2 | `ui/cleaner/CleanModels.kt`（新） | `Level/CleanItem/ScanUnit/ScanBlock/ScanSnapshot` |
| 3 | `ui/cleaner/RuleMatcher.kt`（新） | 纯函数匹配 + 保护区判定 + 优先级 |
| 4 | `ui/cleaner/ScanPlanner.kt`（新） | 单元→块、子目录追加、进度分母 |
| 5 | `ui/cleaner/DeletePlanner.kt`（新） | 展开、预检、命令生成、结果解析 |
| 6 | `ui/cleaner/ShellQuote.kt`（新） | 路径单引号转义 |
| 7 | `ui/cleaner/SnapshotCodec.kt`（新） | 快照 JSON 编解码 |
| 8 | `ui/cleaner/RootShellBatch.kt`（新） | 分帧批量执行（包 `RootShell.exec`） |
| 9 | `ui/cleaner/CleanerEngine.kt`（新） | 编排：轻扫 → 池 → 4 worker → 归并 |
| 10 | `ui/cleaner/CleanerStore.kt`（新） | 快照/运行摘要落盘 |
| 11 | `ui/screen/CleanerScreen.kt`（新） | 页面（状态机 + 树 + 底部条） |
| 12 | `ui/screen/ToolboxScreen.kt` | `HubView` 加 `CLEANER`、磁贴、`when` 分支 |
| 13 | `app/app/src/test/kotlin/top/honorhook/ui/cleaner/*Test.kt`（新） | 纯函数单测 |
| 14 | `docs/README.md` | 索引加本文件 |

**不改**：`FileOrganizer.kt` / `FileOrganizerScreen.kt` / `ToolQueue.kt` / `RootShell.kt`（新增批执行器包在外面，不动既有语义） / `FeatureCatalog.kt`（本功能不是 hook 开关，不需远端下发）。

## 11. 测试策略

| 测试 | 覆盖 |
|---|---|
| `RuleMatcherTest` | 多维 AND、glob `*` 与 `**`、优先级（应用包 > generic、具体 > 宽泛）、UNKNOWN |
| `ProtectionTest` | deny 命中、allow 例外、路径归一（`/data/user/0` → `/data/data`） |
| `ScanPlannerTest` | 切块均衡（大包产出的块数 ≫ 小包）、追加子目录不改已完成块 |
| `DeletePlannerTest` | content 展开只含子项、去重、保护区二次判定、mtime 变化跳过 |
| `ShellQuoteTest` | 单引号、空格、中文、`$`、换行、`'` 转义 |
| `SnapshotCodecTest` | 往返一致、版本不匹配拒绝、损坏 JSON 回退 |
| `CleanerEngineTest` | 用假执行器（注入 `(script) -> output`）跑完整管线：扫描→快照→勾选→删除→扣减 |

不测：Compose UI（仓库无 Robolectric），页面级靠真机手测。

## 12. 待真机裁定（不准写成结论）

1. ~~`/data` 下实际体积分布~~ → **已实测（§12.1）**。
2. 单批 200 目录 / 4 线程的耗时与甜点；`find` 扫全 `/data` 的条目总量（进度分母）。
3. ~~4 个并发 `su -c` 是否重复授权/限流~~ → **已实测：不触发（§12.1）**。
4. `/data/media/0`（FUSE）下 `rm` 是否需补 `MEDIA_SCANNER_SCAN_FILE` 广播才能让相册/应用侧一致。
5. SELinux 对 `rm -rf` 具体路径的拦截面（尤其 `/data/data/*/cache`）。
6. `du` 与 `stat` 在超深目录下的输出量。实测 `du -x -sk /data/data` 返回 `0`（toybox 0.8.13 `-x` 语义与本意不符）→ **禁用 `-x`**，改为显式挂载点白名单。
7. L3 初始规则清单（先用干跑数据看命中）。
8. 扫描期间目标应用正在写文件：`mtime` 一致性检查的失败率有多高（决定是否放宽到「±5s」）。

### 12.1 首次真机扫描（2026-12-02，AAK-AN00 / Android 17 / KernelSU）

**环境**：`su` 可用（`uid=0 context=u:r:ksu:s0`），`getenforce` = Enforcing，`toybox 0.8.13-android`（`du/stat/find/sort/rm` 齐全）。
`__HH_BEGIN_n__` / `__HH_END_n__` 分帧、`rm -f -- 显式路径`、`stat -c "%Y %s %F"` 均实测可用。
4 个并发 `su -c` 实测不会排队/重复授权（4×`su -c 'sleep 1'` 总耗时 1.05s）。

**分布（`du -sk`，单位 GB = 1024³）**

| 路径 | 实测 | 构成 |
|---|---|---|
| `/data/media` | 72.5 | Pictures 31.4 · project 16.2 · Android 15.1 · Movies 7.1 · Honor 0.6 · DCIM 0.3 · Download 0.07 |
| `/data/app` | 27.7 | 已装 APK + oat（保护区，不参与清理） |
| `/data/data` | 17.9 | **98% 是 `com.dsharnessmobile.shell`**（`files/home` 12.9 · `files/usr` 3.2 · `files/linux-environment` 1.7）；其余仅 GMS |
| `/data/local` | 14.0 | 99.9% 在 `tmp`；**单文件 `sogou-debug.log` = 12.26 GB（2026-10-28，35 天前）** |
| `/data/system` | 0.76 | dropbox 仅 9.1 MB |
| `/data/log` | 0.36 | 日志 |
| `/data/dalvik-cache` | 0.37 | 系统管理 |
| `/data/misc` | 0.025 | — |
| `/data/tombstones` | 0.005 | — |
| `/data/anr` | 0.001 | — |

外部数据 `/data/media/0/Android/data` 合计 15.1 GB，Top：theme manager 4.84 · wallpapers 2.39 · MT 管理器 1.90 · QQ 0.95 · 小红书 0.84 · Telegram 0.74 · 搜狗输入法 0.44 · 企业微信 0.42 · 夸克 0.37 · 微信 0.36。
**这些体积几乎全在 `files/`，`cache/` 只有 KB 级**（theme manager cache 319 KB、MT cache 8 KB、微信 cache 21 MB）。

### 12.2 实测对设计的修订（已并入 §3/§5）

1. **「cache 规则」单独跑几乎没有收益**：本机 `/data/data/*/cache` 只有 2 个（且属于本环境自身），外部 `cache/` 全是 KB 级。首跑价值来自**大文件 + 年龄**规则：`sogou-debug.log` 一个文件就 12.26 GB。
2. **`files/` 才是体积大头**（theme 4.8 GB、壁纸 2.4 GB、MT 1.9 GB）：默认保护不变，但它们必须作为 L3 / 应用包规则在 UI 里**可见**，否则用户看到「可释放 0.3 GB」会认为引擎没工作。→ §9 首屏的「未识别 / L3」体积是主角，不是脚注。
3. **`/data/local/tmp` 必须是一级语义单元**（本机最大可清理项 14 GB），默认展开、按体积排序。
4. **扩展名维度权重上调**：`*.log` / `*.apk` / `*.zip` / `*.tmp` + `minSizeBytes` 的组合，比按目录名匹配更抗机型差异。
5. **`du -x` 不可用**（toybox `-x` 在 `/data/data` 上返回 0）→ 扫描器不要用 `-x`，跨挂载点靠路径白名单控制。
6. **隐藏目录里的可再生缓存**：`/data/media/0/.photoShare` = 1.35 GB（Honor 相册缩略图库，可再生），`.transforms` 66 MB。这类目录比 `cache/` 更值得收。
7. **二次干跑（全盘 `find -type f -size +50M`，805,709 个条目、约 60s）**：>50 MB 文件 271 个 / 45.1 GB，其中 `/data/app` 119 个（保护区）、`/data/media` 131 个（用户媒体）、`/data/local/tmp` 9 个；扩展名 Top：`apk` 81、`mp4` 48、`hnt` 37、`vdex` 28、`jar` 28。**去掉保护区与用户媒体后，真正可清理的大文件只有个位数**——印证「黑名单 + 保护区先行」的方向，也说明引擎的输出必须诚实标注 UNKNOWN，而不是硬凑一个「可清理」数字。

**v1 资产建议的规则种子**（干跑校准后再定阈值）：

| ruleId | 维度 | 级别 | 说明 |
|---|---|---|---|
| `g.cache` / `g.code_cache` | dirNames | L1 | 保留，但预期收益低 |
| `g.big_log` | extensions=log + minSizeBytes=100MB + minAgeDays=7 | L2 | 命中 `sogou-debug.log`（12.26 GB） |
| `g.big_file` | minSizeBytes=1GB + minAgeDays=30 | L3 | 任意超大陈旧文件，需解锁 |
| `g.tmp_old` | pathGlobs=`/data/local/tmp/**` + minAgeDays=30 | L2 | tmp 一级单元内生效 |
| `g.apk_leftover` | extensions=apk + pathGlobs=`/data/local/tmp/**` | L2 | 本机 20+ 个历史 APK，合计约 0.5 GB |
| `g.gallery_thumb` | pathGlobs=`/data/media/0/.photoShare/**`、`/data/media/0/DCIM/.thumbnails/**` | L1 | 相册缩略图库，可再生；本机 1.35 GB |
| `sys.tombstone` / `sys.dropbox` / `sys.anr` / `sys.log` | pathGlobs | L1 | 系统转储与日志，收益小但安全 |
| `g.empty_dir` | isEmpty | L1 | 需排除保护区 |

## 13. 原型

`prototype/cleaner-ui.html`：单文件、手机尺寸、三套变体（`?variant=A|B|C`、底部悬浮条切换，`←/→` 循环）：

- **A 清单树**：单页四层折叠树 + 底部 sticky 操作条（本文 §9.3 的形态）。
- **B 应用卡片流**：按应用分卡，卡内嵌体积分段条与规则标签；适合「先看谁占得多」。
- **C 透视表格**：等宽字体 + 体积直方条 + 单行明细，专业工具观感，信息密度最高。

数据已换成 **§12.1 的真实分布**（12.26 GB log、theme manager 4.8 GB files、`/data/local/tmp` 14 GB 等），并带扫描中/结果/删除中/完成/无 root 五个状态；选型后再落 Compose。

## 14. 实现记录（2026-12-02）

**状态**：变体 A 已落 Kotlin；`tools/dev.sh test` 全绿（`CleanerCoreTest` 13 项）、`tools/dev.sh build` 产出 `app/app/build/outputs/apk/debug/app-debug.apk`。真机 UI 未实机点验（AI 交付边界：代码 + 构建 + 用户自执行验证清单）。

**落点**（与 §10 清单一致，另补一个文件）：

| 文件 | 作用 |
|---|---|
| `app/app/src/main/assets/clean_rules.json` | v1 规则资产（14 条，`2026-12-02.1`） |
| `ui/cleaner/CleanModels.kt` | `Level` / `UnitKind` / `ScanUnit` / `CleanItem` / `ScanBlock` / `ScanSnapshot` / `ScanProgress` / `DeleteOutcome` |
| `ui/cleaner/CleanRules.kt` | 资产解析、`Glob`、保护区 `isProtected`（ALLOW 先于 DENY） |
| `ui/cleaner/RuleMatcher.kt` | 规则排序（包专属 > specificity > pathGlobs 数 > id）与逐条匹配 |
| `ui/cleaner/ScanPlanner.kt` | 根路径 → 调度块；`depthOf` |
| `ui/cleaner/DeletePlanner.kt` | 去嵌套、每批 50 |
| `ui/cleaner/ShellQuote.kt` | 单引号转义 |
| `ui/cleaner/SnapshotCodec.kt` | 快照 JSON 编解码（含 `failedRoots`） |
| `ui/cleaner/CleanerEngine.kt` | 发现单元 → 并发扫描（Semaphore 4）→ 匹配 → 快照；分批 `rm -rf` + 回读 |
| `ui/cleaner/CleanerStore.kt` | 24h 快照落盘（最多 5 份） |
| `ui/screen/CleanerScreen.kt` | 变体 A 整页（状态机 / 单元折叠 / L3 锁段 / 底部操作条 / 确认弹窗 / 规则集弹窗） |
| `ui/screen/ToolboxScreen.kt` | 新增 `HubView.CLEAN` + 磁贴「垃圾清理」+ 跳过顶栏分支 |
| `app/app/src/test/kotlin/top/honorhook/ui/cleaner/CleanerCoreTest.kt` | 纯函数契约 13 项 |
| `docs/README.md` | 本计划索引行 |

**实现期的两点偏离（真机数据推翻，已回写 §12 思路）**：

1. **调度块默认一根一块**（`ScanPlanner.MAX_PATHS_PER_BLOCK = 1`）。原计划的「200 目录/批」前提不成立：真机 `/data/data` 仅 2 个应用目录、`Android/data` 105 个、固定目录 9 个，根总数约 116；一根一块才能让 120s 超时按目录计，避免一个 12 GB 单元拖垮整批。实测单根耗时：`/data/local/tmp` 1.7s、theme manager 0.6s、`/data/data/com.dsharnessmobile.shell` 14s（最大项）。
2. **只有尺寸/年龄维度的规则必须带一个路径类维度**：`RuleMatcher.ordered()` 用 `hasMatcher()` 过滤「无匹配维度」的规则，`g.big_file` 因此需要 `fileNamePatterns: ["*"]`（目录仍被排除）。已在资产里修正，并由 `CleanerCoreTest` 钉住。
3. **跳过项透明化**：su 超时/失败/无 root 的根路径记入 `ScanSnapshot.failedRoots`，结果页明示「N 个目录未扫到」，不把「没扫到」伪装成「没有垃圾」（专业用户口径，见 §2）。

**round-trip 修复**：`CleanRules.isProtected` 初版写成 `ALLOW.any || DENY.any`，把 `/data/system/dropbox/**`（唯一允许清理的系统目录）也判成保护区；改为 `ALLOW.none && DENY.any`，单测覆盖。

**用户自执行验证清单**：

1. `bash tools/dev.sh build` 已产出 debug APK；按本仓安装路径装到真机（`am start` VIEW intent 交 MT 管理器，或 `install-local`）。
2. 工具箱 → 新磁贴「垃圾清理」→ 允许 root（su 弹窗）；无 root 时应看到「需要 root」说明页而不是空列表。
3. 点「开始扫描」：进度按块递增（约 116 块）；完成后核对——`/data/local/tmp` 应有 `sogou-debug.log`（12.26 GB，L2）、隐藏缓存段应有 `.photoShare`（L1）。
4. **先只删一个低风险项试水**（例如 `/data/local/tmp` 里的旧 APK），确认删后列表扣减、无残留；再考虑批量。
5. 扫描结果页若出现「未扫到」红字，说明对应目录 su 超时或权限不足——把路径记下来反馈，不要当作「已清理干净」。
6. 24h 内重进页面应直接展示快照（不重扫）；超过 24h 或点「重新扫描」才重扫。

## §15 首次规则集（2026-12-03，按「宁可错杀，不能漏」重标）

用户口径（m00577）：「首次规则，宁可错杀，不能漏了，不然后续很难加回去」。因此 v1 规则把
「可再生 / 诊断类」全部默认勾选（L1+L2），只把**用户内容**（下载、影片、压缩包、超大旧文件）
留在 L3 锁后面。安全边界不变：`CleanRules.DENY` 保护区仍在匹配前短路，规则写错也碰不到
`/data/app`、`/data/system`、`/data/data/*/databases|shared_prefs`。

### 15.1 实测校准（`su` 全盘，排除 /data/app 与 /data/adb）

| 类别 | 数量 | 体积 | 说明 |
|---|---:|---:|---|
| cache 类目录（整目录） | 338 | 3.97 GB | .photoShare 1.32GB、主题 `.cache` 0.59+0.57GB、云音乐 Cache 0.27GB、小红书 cache 0.20GB、MT mcp 缓存 0.16+0.11+0.11GB |
| `.log` 文件 | 1,981 | 11.72 GB | 30 天以上 1,639 个 / 11.44GB（主要是 sogou-debug.log 12.26GB） |
| 残留 `.apk` | 65 | 1.72 GB | `/data/app` 已排除 |
| 压缩包 `.zip` 等 | 325 | 0.67 GB | 放进 L3 |
| `.tmp/.temp/.bak` | 137 | 0.03 GB | 体积小但数量多 |
| 空目录 | 19,153 | — | 嵌套去重后按最外层删 |

### 15.2 规则表（`assets/clean_rules.json` v2026-12-03.1，22 条）

L1（默认勾选，删除可再生）：`g.cache`（15 个目录名，wholeDir）/ `g.code_cache` / `g.thumb_whole`
（含 `.photoShare`、`.transforms`）/ `g.cache_files`（`/data/**/cache/**` 深层兜底）/
`g.thumb_files` / `sys.dropbox|anr|tombstone|log` / `g.empty_dir`（空目录，>1 天）。
L2（默认勾选，诊断与残留）：`g.crash_whole` / `g.local_tmp` / `g.big_log`（>50MB 且 >2 天）/
`g.log_old`（>7 天）/ `g.apk_leftover`（>2 天）/ `g.tmp_junk`（>3 天）。
L3（需解锁，用户内容）：`g.big_file`（>200MB 且 >7 天）/ `g.archive`（>50MB 且 >30 天）/
`g.download_archive`（Download/Movies >50MB 且 >7 天）。
应用专属（specificity 60，优先于 generic）：`pkg.tencent.mm.cache` / `pkg.xingin.xhs.cache` /
`pkg.tencent.mobileqq.thumb`。

### 15.3 引擎为「不漏」补的三个采集通道

1. **wholeDir 目录发现**（`J` 行）：`find <root> -type d \( -name cache -o … \)` 不限深度，
   `du -sk` 取体积后整目录删除——覆盖 `files/Download/Honor/Themes/.cache` 这类深度 6 的缓存
   （旧实现只看 maxdepth 1，漏掉主题 1.1GB）。名字来自规则表 `wholeDir: true` 的 `dirNames`，
   引擎不硬编码。
2. **空目录**（`E` 行）：`find -type d -empty -printf 'E\t%T@\t%p'`，交给 `isEmpty` 规则；
   L1 空目录清完约 1.9 万个，`DeletePlanner.normalize` 把嵌套空目录折成最外层。
3. **扫描深度上调**：`MEDIA_USER 3→4`、其余 `2→3`，否则 `/data/data/<pkg>/files/<x>/a.log`
   （深度 3）永远扫不到——这正是「后续很难加回去」的那类漏。

## §16 全 /data 画像（2026-12-02，逐目录遍历）

口径：用户 m00903/m00904/m00908 要求「自己一点一点扫描整个 data，生成最终画像」。用引擎同款
`U/D/J/E/F` 行协议（`.scratch/agg4/scan_one.sh` + `.scratch/agg4_run.sh`）分四层遍历 215 个根：
`/data/data/*` depth3、`Android/data/*` depth4、`/data/media/0/*` depth4、其余 `/data` 顶层 depth3；
输出在 `.scratch/agg4/out/`（不入库）。保护区按 `CleanRules.DENY` 排除（`/data/app`、`/data/adb`、
`/data/misc`、`/data/system` 等只做体积统计，不生成清理项）。

### 16.1 /data 顶层分布（GB=1024³，含多单元汇总）

| 路径 | 体积 | 判定 |
|---|---:|---|
| /data/media/0/Pictures | 30.06 | 用户内容；其中 小红书 30.33GB（截图/保存图） |
| /data/data/com.dsharnessmobile.shell | 17.02 | 用户数据（DSH 环境），仅 cache 约 1.0GB 可清 |
| /data/media/0/project | 15.28 | 用户数据（本项目仓库 + openjdk.deb） |
| /data/media/0/Android | 14.59 | 外部应用数据，逐包判定 |
| /data/local | 13.39 | /data/local/tmp 14.0GB（sogou-debug.log 12.26GB）→ 可清 |
| /data/media/0/Movies | 6.82 | 用户内容；小红书视频 4.9GB（L3） |
| Android/data/com.hihonor.android.thememanager | 4.61 | files/Download 4.72GB 已下载主题（L3） |
| Android/data/com.hihonor.wallpapereditor | 2.28 | ThemeHistory 1.26GB + themes 1.02GB（L2/L3） |
| Android/data/bin.mt.plus | 1.81 | files/mcp 1.9GB 改包会话（L2） |
| /data/media/0/.photoShare | 1.32 | 相册缩略图（L1） |
| Android/data/com.xingin.xhs | 0.93 | files/rescache 518MB 等（L1） |
| Android/data/com.tencent.mobileqq | 0.91 | Tencent 690MB + thumbnails（L1/L2） |
| /data/system | 0.73 | 保护区（blobstore 615MB） |
| Android/data/org.telegram.plus | 0.70 | files/Telegram 736MB（L2） |
| /data/media/0/Honor | 0.59 | Themes 585MB（主题资源，L3） |
| /data/themes | 0.34 | user 345MB / temp 2.2MB（L3） |
| /data/log | 0.34 | jank 114MB / dropbox / hiview / iaware（L1） |
| /data/anr | 0.001 | ANR 堆栈（L1 `sys.anr`） |
| /data/tombstones | 0.005 | native 崩溃转储 60 个文件（L1 `sys.tombstone`） |
| /data/swapback | 0.25 | eswapfile 262MB（系统 swap 备份） |
| /data/res | 0.14 | SPM 132MB（主题资源包） |
| Android/data/com.sohu.inputmethod.sogou.honor | 0.42 | 搜狗输入法 files/log（L2） |
| Android/data/com.tencent.wework | 0.40 | filecache 114MB / 日志 221MB（L2） |
| /data/media/0/DCIM | 0.27 | Camera 270MB 用户照片（不动） |
| /data/media/0/Documents | 0.17 | dshdata 168MB（DSH 数据，不动） |

### 16.2 目录级结论（AI 逐目录判定）

- **可清（可再生/日志/会话残留）**：`/data/local/tmp`（12.26GB sogou-debug.log 单文件）、`.photoShare`、
  `Pictures/.Gallery2`（相册回收站 256MB）、主题 `.cache`（622+599MB）、各包 `cache`（71 个共 426MB）、
  企业微信 `src_clog/TmLogs/src_log`（221MB）、夸克 `ulog`（57MB）、MT `files/mcp`（1.9GB）、
  Telegram `files/Telegram`（736MB）、小红书 `files/rescache`（518MB）、壁纸编辑器 `ThemeHistory`（1.26GB）、
  `/data/log/{jank,dropbox,hiview,iaware}`、`/data/anr`、`/data/tombstones`。
- **用户内容（L3 锁）**：`Pictures/小红书` 30.33GB（12,204 个文件，png/jpg 为主）、`Movies/小红书` 4.9GB、
  `Pictures/B图` 767MB、`Pictures/Screenshots` 151MB、`DCIM/Camera` 270MB、thememanager `files/Download` 4.72GB、
  wallpapereditor `files/themes` 1.02GB、`/data/themes/user` 345MB、`/data/media/0/Honor/Themes` 585MB、
  `project/HonorHook` 15.6GB（开发仓库，规则不匹配）。
- **不可动**：`/data/app`（26.4GB）、`/data/dalvik-cache`、`/data/system`（blobstore 615MB）、`/data/adb`、
  `/data/misc`、`/data/property`、`/data/vendor`、`/data/data/*/{databases,shared_prefs,app_*,no_backup}`、
  `/data/media/0/Android/{obb,media}`、`/data/swapback`（系统 swap 备份，删了重启后 swap 无回退）、
  `/data/dshdata`、`/data/res`、`/data/system_ce`。
- **扩展名侧画像**：png 19.91GB / log 11.70GB / jpg 9.43GB / mp4 7.99GB / 无扩展名 1.91GB / apk 1.76GB。
  log 与 png 两个大头正好对应「可清日志」和「用户内容」两极，中间没有第三种大类别 → 规则不需要按扩展名
  再做细分（`.log/.tmp/.bak/.apk/.zip` 已够）。

### 16.3 规则映射（v2026-12-04.1，41 条）

在 §15 的 22 条基础上按画像补 19 条（前缀 `pkg.` = 应用专属，`g.` = 通用）：

| 规则 | 级别 | 覆盖 | 依据 |
|---|---|---|---|
| `pkg.xhs.rescache` | L1 | xhs files/rescache 等 5 目录 | 518MB 可重下发 |
| `g.app_log_dirs` | L2 | wholeDir：src_clog/TmLogs/src_log/logcache/ulog/xlog/hotfix_log | 企业微信 221MB、夸克 57MB |
| `pkg.mt.mcp` | L2 | bin.mt.plus/files/mcp/** | 1.9GB 改包会话（original.apk+edit_sessions+cache） |
| `pkg.telegram.files` | L2 | org.telegram.plus/files/Telegram/** | 736MB 云端可重下 |
| `pkg.honor.wallpaper_history` | L2 | ThemeHistory + 图标/云主题缓存 | 1.26GB 可重生成 |
| `pkg.honor.thememanager.download` | L3 | thememanager/files/Download/** | 4.72GB 已购主题，删了回落默认 |
| `pkg.honor.wallpaper_themes` | L3 | wallpapereditor/files/themes/** | 1.02GB 已下主题 |
| `g.gallery_recycle` | L3 | Pictures/.Gallery2/** | 256MB 相册回收站 |
| `g.xhs_saved` | L3 | Pictures/小红书、Movies/小红书、Pictures/B图 | 35GB 用户保存内容 |
| `g.honor_theme_store` | L3 | /data/themes/** | 345MB 主题资源 |
| `g.sdk_apollo` | L1 | wholeDir `.apolloCache` | 阿里 Apollo 动态化框架预置缓存（夸克为主）；设备实测 306.8MB |
| `g.sdk_sogou` | L2 | wholeDir `GInputGraph`/`sogou` | 搜狗输入图 + 词库/输入法 SDK 目录；实测 98.9 + 335.3MB |
| `g.tbs_logs` | L2 | `Android/data/*/files/tdata_v9/**` | TBS 内核日志/崩溃；实测 26.6MB ×2 包 |
| `g.tlog_logs` | L2 | `Android/data/*/files/tlog_v9/**` | 阿里 tlog 滑动日志（闲鱼等）0.3MB |
| `g.nebula_download` | L3 | `Android/data/*/files/nebulaDownload/**` | 银行 Nebula 离线资源；实测 106MB ×9 目录 |
| `pkg.taobao.amap` | L3 | 淘宝 files/{amap,babel_amapcn}/** | 内置高德地图 DB+3D 图标 11.4MB |
| `g.sdk_ad_cache` | L2 | wholeDir `vas_ad`/`sdm_adx_rp_files`/`lmb_adx_rp_files`/`sdm_internal_video_resource` | 华为+联盟广告 SDK 素材；实测 77.8MB |
| `g.sdk_web_preload` | L2 | wholeDir `web_preload_image`/`preload`/`preload-fmp4` | WebView 预加载；实测 219.8MB |
| `g.wx_miniapp` | L2 | `Android/data/com.tencent.mm/files/wxminiapp/**` | 微信小程序运行缓存；实测 200.6MB |
| `g.app_log_dirs`（扩容） | L2 | wholeDir 追加 `logs`/`log`/`Log`/`AMLog` | 实测 logs 153.9MB ×18、log 44.1MB ×21、Log 14.4MB ×31、AMLog 37.8MB |

匹配复核（Python 复刻 RuleMatcher 跑 agg4 输出）：Pictures L3 29.8GB / 12,204 项、Movies L3 6.8GB、
wallpapereditor L3 0.9GB + L2 0.1GB、MT L2 0.4GB（F 行深度内）、Telegram L2 0.7GB、`/data/themes` L3 0.3GB。

### 16.4 已知盲区（下一阶段代码要解决的，不在本轮改）

1. **引擎 discovery 仍只枚举 116 根**（`/data/data` 2 个包 + `Android/data` 105 个 + 10 个固定目录），
   `/data/media/0/Pictures|Movies|Honor|DCIM|Documents`、`/data/themes`、`/data/res`、`/data/swapback`
   这些顶层目录根本进不了扫描池 → 上表里 L3 的 35GB 用户内容规则**当前不会被触发**。
2. **深度盲区**：thememanager `files/Download/Honor/Themes/<file>` 在第 5 层，F 行只到 depth 4 →
   4.72GB 未命中；解法 = 对 `pathGlobs` 声明了 `**` 的规则单独加深或走 J 行整目录。
3. `/data/system/blobstore` 615MB、`/data/system/package_cache` 35MB 属保护区，按纪律不碰。

### 16.5 单包画像：淘宝为什么只有 8KB（用户提问复盘）

装上 v2026-12-04.1 前的规则扫淘宝只出 8KB，被质疑「不合理」。核查结论：**不是漏扫，是漏规则 + 本机没有内部数据**。

- 淘宝本机外部数据 `du -sk` = **38.4MB**，构成：`files/tdata_v9` 21.4MB（14 个 TBS 内核日志/崩溃 `.data.1/.data.2`）、
  `files/amap` 5.7MB + `files/babel_amapcn` 5.7MB（内置高德离线地图 DB 与 3D 图标）、`files/taolivefavor` 0.1MB；
  `cache/` 是空目录（8KB）→ 旧规则只命中它。
- **`/data/data/com.taobao.taobao` 在本机不存在**：`/data/data` 只有 `com.dsharnessmobile.shell` 与
  `com.google.android.gms` 两个目录，`/data/user` 只有 user 0 —— 淘宝的 webview/图片/热修包缓存在本机没有落盘
  （重装或恢复后未以该 uid 产生数据）。所以「一大堆缓存」不在本机，扫不出来是事实正确。
- 同类漏规则（已补）：夸克 `.apolloCache` 323.1MB、搜狗 `GInputGraph` 98.7MB、光大 `nebulaDownload` 88MB、
  浦发 15.9MB、菜鸟 `tdata_v9` 5.2MB、闲鱼 `tlog_v9` 0.2MB。

### 16.6 规则通用化：按 SDK 特征目录名收敛（用户 m01048 指示）

用户口径：这些数据多是「App 绑定的第三方 SDK 拉出来的」，应按 SDK 特征目录名抽通用规则，而不是逐包写
`pkg.*`。落法：

- **wholeDir 规则只认目录名，不认包名**——引擎把规则表里所有 `wholeDir: true` 的 `dirNames` 汇总成
  `find -type d -name` 名字集合（J 行，任意深度），谁装了同一个 SDK 就自动覆盖谁。
- 应用专属规则只保留「路径本身是 App 私有语义」的少数几条（淘宝高德、微信小程序），其余全部收敛：
  Apollo（`.apolloCache`）、TBS（`tdata_v9`）、阿里 tlog（`tlog_v9`）、广告 SDK（`vas_ad`/`sdm_adx_rp_files`/
  `lmb_adx_rp_files`/`sdm_internal_video_resource`）、H5 预加载（`web_preload_image`/`preload`/`preload-fmp4`）、
  日志族（`logs`/`log`/`Log`/`AMLog`/`xlog`/`src_clog`/`TmLogs`/`src_log`/`ulog`/`logcache`）。
- 设备实测（`find -type d -name` + `du -sk`，/data/media/0/Android/data 等非保护区）：

| 目录名 | 实测 | 目录数 | 归属规则 |
|---|---:|---:|---|
| `sogou` | 335.3MB | 1 | `g.sdk_sogou` |
| `.apolloCache` | 306.8MB | 1 | `g.sdk_apollo`（L1） |
| `wxminiapp` | 200.6MB | 1 | `g.wx_miniapp` |
| `logs` | 153.9MB | 18 | `g.app_log_dirs` |
| `web_preload_image` | 128.5MB | 1 | `g.sdk_web_preload` |
| `nebulaDownload` | 106.0MB | 9 | `g.nebula_download`（L3） |
| `GInputGraph` | 98.9MB | 1 | `g.sdk_sogou` |
| `xlog` | 65.1MB | 7 | `g.app_log_dirs` |
| `preload` / `preload-fmp4` | 62.2 / 29.1MB | 4 / 1 | `g.sdk_web_preload` |
| `log` / `Log` | 44.1 / 14.4MB | 21 / 31 | `g.app_log_dirs` |
| `AMLog` | 37.8MB | 1 | `g.app_log_dirs` |
| `sdm_adx_rp_files` / `sdm_internal_video_resource` / `lmb_adx_rp_files` / `vas_ad` | 36.0 / 22.5 / 14.1 / 5.2MB | 2/2/1/1 | `g.sdk_ad_cache` |
| `tdata_v9` / `tlog_v9` | 26.6 / 0.3MB | 2 / 3 | `g.tbs_logs` / `g.tlog_logs` |

通用规则池合计约 **1.69GB**，其中日志族（logs/log/Log/xlog/AMLog）212MB、SDK 素材（Apollo/广告/H5 预加载/
搜狗）1.09GB。规则总数 **41 条**。

## §17 结果列表去噪（2026-12-02，用户 m01084）

用户反馈：「大量应用扫描出 8k，肯定不对的，然后居然还有 0kb 的，肯定不对。就算真的没有，为啥还显示？」

根因不是扫描错，而是**展示粒度错**：

1. `g.cache` 这类整目录规则命中的 `cache/` 很多是空目录，`du` 只报 4~8KB（目录 inode 本身）；旧 UI 把每个应用都渲染成一张卡片 → 列表被几百个「8KB」应用淹没。
2. 空目录规则 `g.empty_dir` 产出 `bytes = 0` 的条目，旧 UI 逐条渲染成「0 B」行 → 看着像 bug。
3. 这些项确实可删（空目录/空缓存），但**体积上没有决策价值**，不该和 GB 级项平级展示。

改法（`ui/screen/CleanerScreen.kt`）：

- `UnitView` 拆成 `items`（bytes > 0）与 `zeroPaths`（bytes == 0）；0 字节项不单独成行，按单元聚合成一行「空项 / 空目录 ×N（0 字节）」，整行可勾选/半选。
- 单元按体积分档：`MIN_UNIT_BYTES = 1MB`；≥1MB 的进主列表（主列表内按 kind + 体积降序），<1MB 的进「零碎项 · N 个单元（<1MB）」折叠段，默认收起、默认不勾选。
- `selectDefaults()` 只默认勾选 ≥1MB 单元的 L1/L2 条目——等价于「默认全选有意义的垃圾」；零碎项要清必须手动展开勾选。缓存快照恢复路径也走同一函数（`selectDefaults(cached)`）。
- 底部条仍按实际勾选统计：零碎项没勾就不计入「已选 N 项 · 可释放 X」，不会出现「17 项 / 15.5GB」里混进几 KB 的错觉。

验证：`tools/dev.sh build` 通过，28MB debug APK 已装；`tools/dev.sh test` 全绿（UI 层改动，纯函数契约不变）。

## §18 保护区逐目录实测（2026-12-02，用户 m01139「你压根就没去分析到底是什么」）

此前 `CleanRules.DENY` 是**按顶层目录一刀切**拍出来的策略，没有逐目录核对内容。本轮用 root 对每个「保护区」做了体积/构成/时间戳实测（脚本 `.scratch/protected*.sh`，输出 `.scratch/protected*.txt`），结论如下。

### 18.1 实测清单

| 区域 | 体积 | 里面到底是什么 | 裁定 |
|---|---:|---|---|
| `/data/app` | 26.4GB（117 个包目录） | apk 13.31GB/170 文件（base+split）· so 7.48GB/4552 · vdex 4.83GB/127 · odex 0.56GB · art 0.15GB · prof 98 个。374 个已装包里多数是系统分区预装，不占 /data/app | **应用本体，不可删**；想省空间应卸载应用，不是删这里 |
| `/data/dalvik-cache` | 366MB（338 个 vdex/dex，最大 56MB 百度输入法） | ART 编译缓存 | **可再生缓存**：删后系统自动重编译（代价＝首次启动慢），列为 L3 |
| `/data/system/blobstore` | 615MB（88 个 blob，索引 165 条引用**全部是 `com.ss.android.ugc.aweme`（抖音）**） | 系统备份/恢复的 blob 存储（`blobs_index.xml` v6，label=nexus） | **可再生备份数据**：删后抖音的系统备份链失效，列为 L3 |
| `/data/system/package_cache` | 35MB | PackageManager 图标/资源缓存 | 可再生，L2 |
| `/data/system/{iaware,hiview,behaviorrecord,battery-history,graphicsstats,procstats}` + `batterystats*.bin` | 约 55MB | 统计/诊断文件；hiview 自 2026-10-11 未更新，batterystats-checkin.bin 21.8MB | 跨天可丢，L2 |
| `/data/vendor/log` | 6.7MB | 厂商分区滚动日志 | 可删，L2 |
| `/data/vendor/{modem_config 27.4MB,sec_storage_data 11.9MB,camera 3.8MB,nicmd 4.5MB}` | 56MB | 基带/安全存储/相机校准 | 真保护 |
| `/data/res` | 148MB（SPM 134.9MB + VGSRM 13.5MB） | 荣耀系统资源包 | 真保护（删了系统 UI 崩） |
| `/data/swapback` | 262MB | `eswapfile` 256MB 交换文件（`/proc/swaps` 里 zram 16GB 在用 7.87GB） | 运行态内存文件，真保护 |
| `/data/system_ce/0` | 114MB（dubai 92.7MB、activity_snapshots 11MB、appsearch 4.2MB、usagestats 2.6MB） | 系统组件的 CE 存储与系统应用数据 | 真保护（dubai 是系统级应用数据，不是缓存） |
| `/data/misc` | 24.7MB（surfaceflinger 5.8 · hipush 5.3 · keystore 3.3 · apexdata 2.5 · shared_relro 2.4…） | 运行时状态 + keystore | 真保护（体积太小，不值得为 24MB 冒险） |
| `/data/data/com.dsharnessmobile.shell` | 17.8GB | **用户自己的 Termux 开发环境**：files/home 17GB（ndk 2.6GB、tools 1.5GB、tmp 0.9GB、clang21 0.5GB、fw 0.35GB、cargo-target 0.32GB、svc.dump 0.25GB、gradle-dist 0.17GB、gradle zip 148MB、rust deb 125MB、debs 156MB…）+ usr 3.18GB（lib 1.4GB、tmp 829MB、var/cache 449MB）+ home/.cache 225MB | **用户数据/工具链，不是垃圾**；只有 var/cache、usr/tmp、下载件属可清，列 L3 让用户自己判断 |
| `/data/media/0/Android/obb`、`media` | 14KB / 160KB | 空 | 无内容 |

### 18.2 规则与保护面变更（资产 v2026-12-04.2，41 → 48 条）

- `DENY` 增：`/data/res/**`、`/data/swapback/**`、`/data/system_ce/**`、`/data/system_de/**`（实测后才补上，此前漏挡）；移除 `/data/dalvik-cache/**`（转入 ALLOW）。
- `ALLOW` 增 12 条：`/data/dalvik-cache/**`、`/data/system/blobstore/**`、`/data/system/package_cache/**`、`/data/system/{iaware,hiview,behaviorrecord,battery-history,graphicsstats,procstats}/**`、`/data/system/batterystats.bin`、`/data/system/batterystats-checkin.bin`、`/data/vendor/log/**`。
- 新规则 7 条：`sys.dalvik_cache`(L3)、`sys.blobstore`(L3)、`sys.pkg_cache`(L2)、`sys.telemetry`(L2)、`sys.vendor_log`(L2)、`shell.dev_cache`(L3, >7d)、`shell.dev_archive`(L3, >7d)。
- `CleanerEngine.FIXED_KINDS` 增 10 个扫描单元（dalvik-cache / blobstore / package_cache / 6 个统计目录 / vendor log），否则规则有了也扫不到。
- 单测新增 `保护面按实测裁定 可再生缓存与统计文件可删`，钉住 6 个可删例外 + 6 个真保护路径。

**新增可回收量（此前被「保护区」挡掉）：约 1.06GB** = dalvik 366MB + blobstore 601MB + package_cache 35MB + telemetry ≈55MB + vendor log 6.6MB。

## §19 结果列表按目录折叠（2026-12-02，用户 m01408）

问题：`Pictures/小红书` 一个目录命中 12,274 个文件，旧 UI 在单元展开后逐文件渲染，列表失去可用性。

改法（`ui/screen/CleanerScreen.kt`，纯 UI 层，不动快照/删除协议）：
- 新增 `MAX_ITEMS_PER_DIR = 10`；展开单元时按「文件所在目录」分组，组内文件数 **> 10 时只渲染一行目录**（显示 `目录名/`、`N 个文件`、规则与级别、合计体积），否则逐文件列出（按体积降序）。
- 分组的勾选状态由**底层路径集合**推导：勾目录行 = 勾该组全部路径，半选态照旧；删除仍逐文件执行（不引入 `rm -rf 目录`，避免误删同目录下未命中的文件）。
- 实测效果：小红书 12,274 文件 → 6 个父目录 → 约 10 行（根 11,103 文件 1 行、`moranmoai00` 1,019 文件 1 行、Movies 125 文件 1 行、`B图` 21 文件 1 行，其余小目录逐条）。

原则：**展示粒度可以折叠，删除粒度不能变粗**——折叠只影响列表行数，落盘执行仍是显式路径清单。

## §20 同名目录可辨识（2026-12-02，用户 m01441「MT 管理器列举了好多一模一样的 cache 目录」）

不是重复项：MT 管理器按「改造工作区」建模，每个工作区一个 `files/mcp/<随机ID>/`，各自带 `cache/`（实测 10 个 ≥12MB 的 cache，156MB/111MB/111MB/58MB… 各不同）。旧 UI 对目录项只显示 basename，遂成一列 `cache`。

改法（`ui/screen/CleanerScreen.kt`）：
- 目录项（`isDir`）与文件项分开聚合；
- 目录项按「祖父目录 + basename」分组：同一形态的多套目录折叠成一行 `…/mcp/*/cache ×10`（勾选=整组路径）；
- 单套目录显示**末两段** `ptk02dsb/cache`，不再只有 `cache`；
- 文件聚合行同样用末两段路径标题，避免两个 `cache/` 父目录行看起来一样。

删除粒度仍然逐目录/逐文件显式执行，折叠不影响落盘。

## §21 符号链接一律不处理（2026-12-02，用户 m01456）

两处都改了：

1. **索引侧**（`ui/cleaner/CleanerIndex.kt`）：`find -printf '%y'` 的类型字段只接受 `d`（目录）与 `f`（普通文件），`l`（软链）及 `s`/`b`/`c`/`p` 全部 `continue`，不进 `entries`。收益是**不跟随**：`find` 本就不 follow，但旧代码把软链当 0 字节文件记进索引，可能被扩展名/文件名规则命中；现在连行都不存在。
2. **删除侧**（`ui/cleaner/CleanerEngine.kt`）：每批命令改成逐路径守卫——

```sh
if [ -L <p> ]; then printf 'SKIP\t%s\n' <p>; else rm -rf -- <p> 2>/dev/null; fi
if [ -L <p> ]; then :; elif [ -e <p> ]; then printf 'FAIL\t%s\n' <p>; fi
```

软链打 `SKIP` 不回 `FAIL`（否则 `[ -e ]` 会因目标存在而误报失败）；`DeleteOutcome` 增 `skipped`，UI done 页显示「跳过 N 个符号链接」。

实测：`find /data -xdev -type l` 全机只有 10 个软链，全在保护/不相关区（`/data/adb/ksu/bin/{su,ksud,lspctl,resetprop,znctl}`、`/data/misc/keychain/ct/v3/current`、`/data/themes/{skin,0}`）；用 `/data/local/tmp/hh-symtest/link → target/` 复现守卫，输出 `SKIP` 且目标文件完好。

注意：命中一个**真实目录**时对其 `rm -rf` 是安全的——`rm` 对目录内的软链只删除链接本身，不跟随。

## §22 /sdcard 专项：空目录、0 字节文件、非系统隐藏项（2026-12-02，用户 m01488）

要求：sdcard（`/data/media/0`）额外扫「空目录」「0KB 文件」「`.` 开头且不是系统创建的目录/文件」。

### 已具备 / 新增

| 项 | 规则 | 级别 | 实现 |
|---|---|---|---|
| 空目录 | `g.empty_dir` | L1 | 已有：`isEmpty` + `minAgeDays=1`，全盘生效（含 sdcard 的 18,645 个） |
| 0 字节文件 | **`g.sdcard_zero_file`（新）** | L2 | 新维度 `emptyFile`（`isEmpty` 只匹配空目录，文件侧原先是空的）；`/data/media/0/**` + 7 天 |
| `.` 开头条目 | **`g.sdcard_hidden`（新）** | L3 | 新维度 `hiddenName`（名字以 `.` 开头，目录/文件都算）；`/data/media/0/**` + 7 天 |

### 引擎改动（三处，均带单测）

1. `CleanRules.Rule` 增 `emptyFile` / `hiddenName`，JSON 同名键；`hasMatcher()` 计入。
2. `RuleMatcher.fits`：`emptyFile` = `!isDir && bytes==0`；`hiddenName` = `name.startsWith(".")`。
3. `CleanerIndex.queryDirs/queryFiles`：SQL 粗筛加 `size=0`（emptyFile）与 `name GLOB '.*'`（hiddenName），并放宽「规则必须带 ext/name/path」的早退条件。
4. `keep` 增 3 条：`/data/media/0/**/.nomedia`（有语义的空标记）、`/data/media/0/**/.trashed-*`（系统回收站）、`/data/media/0/project/**`（开发仓库）。

### 为什么隐藏项是 L3

L3 = 「显示在锁定段、不进默认勾选」。`.` 开头的条目里既有 app 残留（`.tgpacloud`、`.android_data_hn_sec.bin`、`.tt*.log`），也有用户自己的东西（`.git`、`.my_notes`）。系统已知的 `.thumbnails` / `.photoShare` / `.transforms` / `.Gallery2` 由各自 L1/L3 规则**先命中**（specificity 42 > 5），不会落进这条。要把它变成默认勾选只改 JSON 的 `level` 一行。

### 实测（真机）

- 空目录 **18,645** 个（`g.empty_dir` 已覆盖，UI 中以「空项 ×N」聚合行显示）。
- 0 字节文件：全 sdcard **12,807**，其中 `.nomedia` 11,935 → 排除后 **872**；再排除 project 722 → **149**；>7 天的 **91**（体积恒为 0，收益是「少一堆垃圾条目」不是省空间）。
- `.` 开头：顶层 6 个（`.photoShare` 1.38G、`.transforms` 67M、`.ui.xml`、`.fileMOShare`、`.picker_transcoded`、`.android_data_hn_sec.bin`）；深层 >7 天的隐藏**文件** 2,451 个（多为 `Android/data/*/files/` 下 SDK 标记）。
- 全机软链仅 10 个（见 §21），不进索引。

## §23 `/data/data` 其实没被扫到：mount namespace + toybox find（2026-12-02，用户 m01540「/data/data 这个目录没扫描？？」）

### 根因（两条叠加，都是实测出来的）

1. **mount namespace 不同**：app 进程（以及 Termux 里的 `su`）看到的 `/data/data` 是 **tmpfs，只有 2 个目录**（`com.dsharnessmobile.shell`、`com.google.android.gms`）；init 进程看到的才是真目录 **374 个包**。实测：

```sh
su -c 'ls /data/data | wc -l'                        # 2
su -c 'nsenter -t 1 -m -- ls /data/data | wc -l'     # 374
```

所以 `find /data -xdev` 从 app 侧跑，天然扫不到别的应用的数据目录。
2. **toybox 的 find 不支持 `%y`**：`/system/bin/find -printf '%y'` 直接 `bad -printf %y`（exit 非 0），而 init ns 里只能执行 `/system/bin/find`。旧 `FIND_CMD` 用了 `%y` + 单条命令 ⇒ 整条 find 失败、索引为空。

### 改法

`ui/cleaner/CleanerIndex.kt`：

- 扫描命令改为 **init ns + 单遍双分支**（toybox 没有 `%y`，用 `-type f` / `-type d` 两个 `-printf` 分支）：

```sh
nsenter -t 1 -m -- /system/bin/find /data -xdev \
  \( -path /data/user -o -path /data/user_de \) -prune -o \
  \( -type f -printf 'F\t%s\t%T@\t%p\n' -o -type d -printf 'D\t%T@\t%p\n' \) 2>/dev/null
```

`/data/user*` 在 init ns 与 `/data/data` 是同一批 inode，prune 掉避免重复计数；只保留 `/data/data` 口径（规则/单元都按它写）。

- 目录行现在**每个目录都写**（含空目录，mtime 用目录自身），文件体积最后统一 `UPDATE`——顺带修掉旧实现「空目录没有行 ⇒ `g.empty_dir` 永远不命中」的 bug。
- 删除同步走 `nsenter -t 1 -m -- sh -c '<脚本>'`，否则本进程 ns 里 `/data/data/<pkg>` 根本不存在，`rm` 会整批失败。
- `DB_NAME` 改名 `cleaner_index2.db`，旧索引自动作废重建。

### 实测代价与覆盖

- 单遍扫描 **1,405,938 行**（文件 1,159,302 / 目录 246,617），耗时 **1m32s**（root shell 实测；app 内还要走 SQLite 写入，预计 2~4 分钟）。
- 其中 `/data/data` **480,662 个文件 / 114,077 个目录**，`/data/media` 661,776 个文件。
- 索引因此从 ~678k 行涨到 ~1.4M 行；查询侧不变（规则走 SQL 粗筛）。

## §24 `/data/adb` 放开日志与临时文件（2026-12-03，用户 m01611）

`/data/adb` 原来是整块 DENY（「LSPosed/KernelSU 模块本体」），现在按实测拆开——只放开可再生部分，保护面留单测。

实测（root，2026-12-03）：`/data/adb` 合计 ≈ 556MB

| 子项 | 体积 | 裁定 |
|---|---|---|
| `/data/adb/modules` | 217MB | **保护**（模块本体） |
| `/data/adb/custom_font_lib` | 182MB | **保护**（字体库，删了字体丢） |
| `/data/adb/ksu/log` | 74MB | 可清（logcat.log 38MB + logcat.old 33MB + dmesg*） |
| `/data/adb/AD_Killer_By_NFQUEUE/log` | 5.4MB | 可清（dns_query.log 滚动 3 个） |
| `/data/adb/lspd/log` + `log.old` | 7.5MB | 可清（verbose/modules/kmsg） |
| `/data/adb/ksu`（其余） | 4MB | **保护**（`bin/`、`module_configs`） |
| `/data/adb/lspd`（其余） | 2.3MB | **保护**（`config/` 模块配置库） |

`CleanRules.ALLOW` 新增 8 条白名单（只覆盖日志/临时目录，其余仍在 `DENY /data/adb/**` 下）：

```
/data/adb/*/log/**  /data/adb/*/log.old/**  /data/adb/*/logs/**  /data/adb/modules/*/log/**
/data/adb/tmp/**    /data/adb/*/tmp/**      /data/adb/*/temp/**  /data/adb/*/cache/**
```

规则（资产 v2026-12-05.4 / 78 条）：

- `sys.adb_logs` L1（spec 50）：上面 4 条日志 glob，命中的是完整日志文件，删掉后框架自己重建/滚动。
- `sys.adb_tmp` L2（spec 46）：`tmp/temp/cache` 目录；本机当前实测 0 命中，属于给其他设备/模块留的能力。

校验（单测 `CleanerAdbProtectionTest`）：`/data/adb/ksu/log/*`、`lspd/log.old/*`、`AD_Killer/log/*`、`modules/*/log/*`、`ksu/tmp/*` 不保护；`modules/*/module.prop`、`ksu/bin/ksud`、`lspd/config/*`、`custom_font_lib/*` 仍保护。全量应扫：日志 21 项 / 87.1MB。

注意 `/data/adb/**` 下软链（`ksu/bin/su` 等 5 个）按 §21 本来就不进索引。

## §25 危险面收紧：用户内容/工作产物不进默认勾选（2026-12-03，用户 m01635「不要过度扫描到了危险文件，我能识别出来并告诉你」）

口径：**默认勾选（L1/L2）只放「删除后机器/应用能自己重建」的东西**；凡是含着用户创作、用户下载、用户学习数据的，一律降到 L3 锁定段（要显式解锁 + 二次确认），保护区不动。用户后续指出具体危险路径时，直接加 `keep` 或改规则，不需要重编译代码。

| 规则 | 之前 | 现在 | 理由（实测） |
|---|---|---|---|
| `g.cache.dirNames` | 含 `edit_sessions` | 移除 | MT 的 `edit_sessions` 是改包工作区，删了用户改到一半的 smali/资源就没了 |
| `pkg.mt.mcp` | `files/mcp/**` 全部（1.8GB） | 只 `mcp/*/cache/**` + `mcp/*/edit_sessions/*/cache/**` | 工作区本体 `original.apk`(175MB)/`entries/`/`edit_sessions/<id>` 是用户产物 |
| `pkg.telegram.files` | L2（736MB） | **L3** | `files/Telegram` 是已下载的聊天媒体/文件 = 用户内容 |
| `g.sdk_sogou` | wholeDir `GInputGraph` + `sogou` | 只 `sogou`（343MB 表情/字体/皮肤，可重下） | `GInputGraph` 101MB 是输入学习数据，删了丢词频习惯 |
| `pkg.sogou.learning`（新） | — | **L3** | 同上，单独 L3 |
| `g.sdk_sandbox` | L2（61MB） | **L3** | 支付宝/券商 `Sandbox` 可能含会话/安全数据 |

资产 **v2026-12-05.5 / 79 条**。体积影响：默认勾选减少约 **2.1GB**（Telegram 0.72 + MT 工作区 1.19 + Sandbox 0.06 + GInputGraph 0.10），这部分不是消失，而是移到「🔒 L3 锁定项」里由用户决定。

单测 `CleanerDangerousSurfaceTest` 钉住三条：
1. 通用缓存表不得含 `edit_sessions`/`files`/`entries`/`original`/`workspace`/`project` 这类名字（防止以后顺手加回去）；
2. MT 工作区文件（`original.apk`、`entries/*.apk`、`edit_sessions/*/*.smali`）不命中任何清理规则，而 `mcp/*/cache/**` 仍命中 `pkg.mt.mcp`；
3. `pkg.telegram.files`/`g.sdk_sandbox`/`pkg.sogou.learning` 必须是 L3。

诚实说明剩余风险：`g.app_log_dirs` 的 `log/logs/Log` 是通用目录名，理论上存在同名非日志目录；`g.empty_dir`（L1）会删任意空目录（无数据损失，但个别应用若依赖空目录占位需自建）。用户指出后按 `keep` 处理。

## §26 不看创建/修改时间（2026-12-03，用户 m01663「我不是说了不看文件的创建和修改时间呢」）

**判定维度从此只剩**：路径（Glob）、目录名、文件名（Glob）、扩展名、体积下限、是否空目录/空文件、是否 `.` 开头、包名。**mtime 完全不参与判定**——它会被搬运、恢复、同步、解压统一改写，用它做「旧才删」既不可靠又容易误伤（也可能反过来说「新就不删」而漏掉）。

改动：

1. `CleanRules.Rule` 删除 `minAgeDays` 字段与解析；兜底规则同步去掉。
2. `RuleMatcher.fits` 删除时间判定（`nowMillis` 保留在签名里但不再参与，`@Suppress("UNUSED_PARAMETER")`）。
3. `CleanerIndex.queryFiles` 删除 SQL 侧 `mtime` 过滤。
4. 资产 **v2026-12-05.6 / 79 条**：18 条规则去掉 `minAgeDays`（`g.log_files`、`g.tmp_files`、`g.big_log`、`g.log_old`、`g.apk_leftover`、`g.crash_dump`、`g.sdcard_zero_file`、`g.sdcard_hidden`、`g.empty_dir`、`g.big_file`、`g.download_archive`、`shell.dev_cache` 等）。

**因为没有时间兜底，顺手收窄了 3 条原本按扩展名全盘扫的规则**（否则会误伤用户工作产物）：

| 规则 | 之前 | 现在 |
|---|---|---|
| `g.apk_leftover` | 扩展名 `apk`，全盘 | 仅 `/data/local/tmp/**`（残留安装包） |
| `g.tmp_files` | 扩展名 `tmp/bak/old/download…`，全盘 | 仅 `/data/local/tmp/**`、`/data/data/**`、`/data/media/0/Android/data/**` |
| `g.tmp_junk` | 同上（tmp/temp/bak/trace） | 同上 |

验证：`grep -rn "minAgeDays" app/app/src` 无残留；`CleanerCoreTest` 里依赖「新文件不命中/新空目录不命中」的两条断言改为「不看时间后同样命中」；`CleanerDangerousSurfaceTest` 复核 MT 工作区 `original.apk`/`entries/*.apk` 不再被 `g.apk_leftover` 命中（`mcp/*/cache/**` 仍命中 `pkg.mt.mcp`）。`/data/media/0/Documents/backup.bak` 也不再命中。测试全绿、构建装机通过。

## §27 全局视角：可写块设备 + 系统残留覆盖（2026-12-03，用户 m01708 的 root 全局口径）

用户给的判据：**「垃圾」= 没有活引用、删了不影响系统正确性的持久文件**；真正可写且会攒东西的只有 `/data`（以及 `/cache`、`/metadata`、`/persist` 等少数块设备），`/proc /sys /dev /apex 挂载 /mnt/runtime /storage` 是虚拟或绑定挂载，本身不产生持久占用。

### 本机实测（2026-12-03，root，init ns）

| 区域 | 设备 | 体积 | 裁定 |
|---|---|---|---|
| `/data` | 480GB FUSE 卷 | 182.99GB used | 主战场 |
| `/cache` | `/dev/block/sda14` 24MB | 48KB（含 `recovery/`、`backup/`、`fotapkg/`） | 可清（OTA/恢复残留） |
| `/metadata` | `/dev/block/sda13` 62MB | **45MB used**（`du` 只看到 1MB） | 存元数据加密密钥 ⇒ 禁区 |
| `/mnt/vendor/persist` | `/dev/block/sda2` 97MB | 12.9MB | 校准/IMEI ⇒ 禁区 |
| `/persist` | 本机不存在（软链/无独立分区） | — | 仍按禁区写保护 |
| `/data/ota_package`、`/data/ota` | — | 4KB / 4KB | 升级残留，L2 |
| `/data/apex/{sessions,decompressed,ota_reserved}` | — | 各 4KB | 升级残留，L2 |
| `/data/resource-cache` | — | 116KB | RRO idmap，L2 |
| `/data/misc/{profiles,apexdata,perfetto-traces,perfetto-configs}` | — | 23KB / 47KB / 11KB / 4KB | profile/ART 编译/追踪，L2+L1 |
| `/data/preloads/file_cache` | 不存在（只有 `/data/preloads` 4KB） | — | 规则先备好 |
| `/data/user_de` | — | **29.6MB 真实 DE 数据**（此前被误 prune 掉） | 恢复扫描 |
| `/data/media/0/Android/obb` | — | 3 个目录，各 4KB | — |

已删但被进程占着（`lsof` 等价：`/proc/*/fd` 里 `(deleted)`）**117 个 fd**——只有重启才真正释放，本模块不做，也不该为它做。

### 引擎改动

1. **扫描根 = `/data` + `/cache`**：`find /data /cache -xdev …`；只 `-prune` `/data/user`（它是指向 `/data/data` 的软链，会重复计数），**`/data/user_de` 不再 prune**（它是独立的 DE 数据，之前漏扫）。
2. **记录改成 NUL 分隔**：`-printf 'F\t%s\t%T@\t%p\0'`（toybox 支持 `\0`）。按行读会把「文件名里含换行」的路径劈成两条，产生错误的删除路径；`runFind` 改为按 NUL 切记录，路径里的 tab/换行都安全（字段用「第 3 个 tab 之后的整段」取）。
3. **保护区**新增 `/metadata/**`、`/persist/**`、`/mnt/vendor/persist/**`（显式禁区，即使将来扩展扫描根也不会被规则碰到）。
4. **ALLOW 放开**可再生系统残留：`/data/ota_package`、`/data/ota`、`/data/apex/{sessions,decompressed,ota_reserved}`、`/data/resource-cache`、`/data/misc/{profiles,apexdata,perfetto-traces,perfetto-configs}`、`/data/system/usagestats`（`/data/system/**` 仍整体保护）。
5. **新增 8 条规则**（资产 v2026-12-06.1 / 87 条）：`sys.ota_leftover` L2、`sys.apex_residue` L2、`sys.resource_cache` L2、`sys.art_profiles` L2、`sys.perfetto` L1、`sys.preload` L2、`sys.bugreport` L1（`bugreport-*.zip`）、`sys.usagestats` L2。
6. 单测 `CleanerGlobalScopeTest`：8 条规则存在 + 各自命中 + 密钥/校准区永远保护 + `/cache/recovery`、`/data/misc/perfetto-traces`、`/data/system/usagestats` 不保护。

### 还没做（下一步）

- **孤儿 `Android/data|obb` 动态识别**：需要扫描时取「已安装包集合」（`pm list packages`）对比目录名。本机实测 105 个外部数据目录 vs 374 个装机包，**真正孤儿只有 1 个**（`com.snssdk.api.embed`，15KB），`obb` 3 个目录都还有主。计划按 **L3** 落（卸载数据可能含用户文件，不能默认删）。
- `/data/misc_ce|misc_de` 内按用户拆分的缓存：目前整块在 `/data/misc/**` 保护区，先不动。

## §28 应用域覆盖（2026-12-03，用户 m01751 口径）

「应用域」是 `/data` 里真正的主体：系统自己攒的只是一小层，每个进程替用户攒的才是大头。本轮按用户给的地图补齐。

### 28.1 扫描根与去重

- 根：`/data` + `/cache` + `/mnt/expand`（多用户卷；本机不存在，命令已挂上，其他设备生效）。
- **只 prune `/data/user/0`**：它是 `/data/data` 的软链（重复计会翻倍）；`/data/user_de/**` 不再 prune（真实 DE 数据，GMS 29.6MB）；`/data/user/10|999|11|99` 等真实多用户目录保留（本机只有 user 0）。
- `/data/media/0` 与 `/storage/emulated/0` 是同一份 FUSE 数据：只扫前者，不重复计。
- 记录 NUL 分隔（`-printf ...\0`）：文件名含换行时按行读会劈成两条、生成错误删除路径。

### 28.2 语义单元归并

`unitOf` 统一归到包：`/data/media/<id>/Android/{data,obb,media}/<pkg>/`、`/data/user/<id>/<pkg>/`、`/data/user_de/<id>/<pkg>/`、`/data/data/<pkg>/` → 包名；共享存储 → `media:<user>/<seg>`；`/cache/**` → `sys:cache/*`；`/mnt/expand` → `sys:expand`。

### 28.3 孤儿目录（卸载残骸）

`pm list packages`（su，24h 缓存）→ 与 `Android/{data,obb,media}` 下目录名比对，未装机者产出 `orphan.app_data` **L3** 项，不参与默认勾选。本机实测：105 个外部数据目录 vs 374 装机包，唯一孤儿 `com.snssdk.api.embed`（15KB）；obb 3 个都还有主。

### 28.4 规则变更（v2026-12-06.2 / 93 条）

| 规则 | 级别 | 覆盖 |
|---|---|---|
| `pkg.wechat.micromsg` | L1 | `MicroMsg/xlog`、`MicroMsg/wxacache`、`cache/wxacache`、`cache/videocache` |
| `pkg.wechat.wxafiles` | L2 | `MicroMsg/wxafiles`、`MicroMsg/wxanewfiles`（小程序运行期文件） |
| `pkg.wechat.appbrand_pkg` | L3 | `MicroMsg/*/appbrand/pkg/**`、`appbrand/**/LocalCache/**`（保留 active 版本由微信自己重下） |
| `pkg.edge.temp_download` | L2 | `files/Download/.com.microsoft.Edge.*` |
| `g.storage_root_junk` | L2 | 共享存储顶层 `.LOGSAVE*/rk_logs/.OTA/LOST.DIR/offlinefiles/.thumbdata*` |
| `g.app_dot_files` | L3 | `Android/data/*/files/**` 与 `/data/data/*/files/**` 下 `.` 开头的文件（hiddenName） |

并入既有规则：`g.crash_whole` 加 `bugly/umeng/xcrash/tombstone/tombstones`；`g.app_log_dirs` 加 `app_xylog_v2/crashsdk`；`keep` 加 `.android_secure/**`、`.nomedia`。

### 28.5 实测收益

- **`/data/data` 私有域 `cache` + `code_cache`：746 个目录 / 1,612MB**（抖音 424MB、主题 382MB、微信 344MB、QQ 160MB、美团 54MB、微信 `code_cache` 35MB…）。此前**整层扫不到**，现在 `g.cache`/`g.code_cache` L1 默认勾选。
- 私有域 `files/` 日志目录（L1/L2）：微信 `xlog` 78MB、小红书 `app_xylog_v2/logs` 67MB、拼多多 `xlog` 37MB、高德 `logs` 26MB、喜马拉雅 `logs` 23MB。
- 私有/外部 `files/` 下点文件：**8,839 个**（L3，人工确认）。
- 微信外部域：`wxanewfiles` 130MB、`xlog` 40.6MB、`wxafiles` 12.6MB、`cache/wxacache` 3.7MB。
- 崩溃 SDK 目录：`xcrash` 2 处各 1.5MB（网易邮箱、荣耀音乐）；`bugly/umeng` 本机 0。
- Edge 隐藏临时下载：`files/Download/.com.microsoft.Edge.*` 单个数十 MB。
- 共享存储顶层点文件（`.LOGSAVE`/`rk_logs`/`.OTA`/`LOST.DIR`）：本机不存在，规则备用。
- `wxpkg` 本机 0 个（微信数据在外部域），规则已备 L3。

### 28.6 测试与验证

- 新增 `CleanerAppDomainTest`（微信三级、Edge/顶层残留、崩溃 SDK 并入、keep、id 唯一）。
- `CleanerCoreTest.unitOf` 补多用户 / user_de / obb / `/cache` 断言。
- `:app:testDebugUnitTest --tests 'top.honorhook.ui.cleaner.*' --rerun-tasks` 全绿；`tools/dev.sh build` 成功；装机 Success。

### 28.7 未做 / 风险

- `/mnt/expand` 本机不存在，未在真机验证；其他设备首次扫描会多一根。
- `g.cache` 现在覆盖私有域 `cache`，默认勾选约 1.6GB——这是本次最大默认清理项，删掉可再生；如用户报告误删，按包加 `keep` 或降到 L3。
- 小程序包「保留 active 版本」未做精确识别（避免误删正在用的版本），整体放 L3。

## §29 SDK 特征名覆盖（2026-12-03，用户 m01850）

SDK 没有全局目录：全部寄生在宿主 App 的私有/外部沙盒里，同一家 SDK 在不同 App 里子目录名还可能不同。所以这一层**只认特征名/路径，不绑包名**——一条规则对全部宿主生效。

### 29.1 本机实测（单遍 `find` + `du -sm`，init ns）

| 特征 | 实测路径 | 体积 |
|---|---|---|
| 穿山甲/字节 | `/data/data/<pkg>/files/pangle_p` | quark 82MB、网络云盘 82MB、酷安 82MB、菜鸟 82MB、主题管理 76MB、喜马拉雅 17MB、百度网盘 12MB |
| 穿山甲 bykv | `<pkg>/app_tt_pangle_bykv_file`（内含 `pangle_com.byted.pangle`） | quark/网络云盘/菜鸟/主题管理各 52MB、喜马拉雅 50MB |
| Glide | `cache/image_manager_disk_cache` | 小红书 187MB、主题管理 103MB |
| TBS 内核 | `app_tbs_64`（腾讯混元）、`app_tbs`（UGREEN） | 131MB / 23MB |
| 闪屏/启动图 | `files/splashAds`（小红书）、`cache/skyline_cache/skyline_splash_cache`（微信） | 28MB / 14MB |
| 内置 WebView | `app_webview_tv.danmaku.bili_web`（B站）、`app_webview_mywebview_0`（支付宝） | 16MB / 15MB |
| 主题缓存 | 主题管理 `files/Download/Honor/Themes/.cache`、`/data/media/0/Honor/Themes/.cache` | 609MB / 585MB（已由 `g.cache` 覆盖） |

广告/统计 SDK 的散落目录本机 `pangle_p` 采用率极高（5 个宿主各 76~82MB），是这层最大的可清项。

### 29.2 规则（v2026-12-06.4 / 100 条）

| 规则 | 级别 | 特征 |
|---|---|---|
| `g.sdk_pangle` | L1 | `pangle_p`、`app_tt_pangle_bykv_file`、`pangle_com.byted.pangle`、`tt_ad`、`tt_tmpl_pkg`、`TTCache`、`splash_ad_cache/splash_image/splash_video_cache`、`reward_video_cache_*`、`app_tt*` |
| `g.sdk_umeng` | L1 | `umeng`、`growingio`、`hiido_statis`、`umeng_cache`、`files/umeng*` |
| `g.sdk_ad_cache` | L1 | `GDTDOWNLOAD`、`UnityAdsCache`、`tad_cache`、`qad_cache`、`app_sslcache`、`video_front_ad_caches`、`default_ad_caches`、`image_manager_disk_cache`、`imageloader`、`http_cache`、`glide`、`splashAds`、`skyline_splash_cache` |
| `g.tbs_temp` | L1 | `TbsReaderTemp`（文档预览解压临时文件） |
| `g.webview_disk_cache` | L1 | `app_webview*/Cache`、`app_webview*/HTTP Cache` |
| `g.aweme_cache` | L1 | `aweme_cache` |
| `g.hidden_ad_cache` | L2 | `.weibo_ad_universal_cache`、`.weiboadcache`、`.weibo_refreshad_cache`、`.splash`、`.paho_debug` |
| `g.tbs_kernel` | L3 | `app_tbs`/`app_tbs_64`/`app_tbs_4`（可重建但代价数百 MB） |

并入既有：`g.crash_whole` += `app_bugly`、`app_crashrecord`。

### 29.3 不误伤

- `databases/`、`shared_prefs/`、`lib/**.so`、`app_dex/`、`no_backup/` 仍在 `DENY`（`pm clear` 等价物一律不做）。
- `app_webview` 只清 `Cache`/`HTTP Cache`，Cookies/Local Storage 不动（单测断言所有 glob 必须含 `Cache`）。
- `.nomedia`、`.android_secure` 在 `keep`。
- 聊天附件（微信 Image/Video/Voice、Telegram `files/Telegram`）保持 L3，由用户选。

### 29.4 时间维度

用户 m01663 明确不看创建/修改时间；本机 `/data` 是 relatime，atime 不可靠 → 引擎不按时间过滤。判断留给「规则名 + 分级 + 体积展示」，用户自己决定。

### 29.5 验证

`CleanerSdkRulesTest`（5 条：广告 SDK 特征、X5 只清临时、WebView 不碰 Cookies、崩溃 SDK 并入、SDK 规则不绑包名）通过；cleaner 全量测试绿；`tools/dev.sh build` 成功。装机仍受息屏阻塞（`INSTALL_FAILED_ABORTED` + `mWakefulness=Dozing`）。

## §30 已安装/已下载 APK 副本（2026-12-03，用户 m01902）

「已经安装过的 apk 也属于垃圾」：系统本体 `/data/app/**` 是保护区（删了等于卸载），真正能清的是**装完之后留下的副本**。

### 30.1 实测

全机 `.apk` 共 **1,089** 个；排除 `/data/app`（应用本体，保护区）后 **919 个 / 8.7GB**，按位置：

| 位置 | 数量 | 体积 | 规则 | 级别 |
|---|---|---|---|---|
| `/data/local/tmp/**` | 33 | **809MB** | `g.apk_download_leftover` | L2（默认勾选） |
| `/data/media/*/Download/**` | 7 | 66MB | 同上 | L2 |
| `/data/media/*/Documents/**`（DSH 更新包） | 1 | 166MB | 同上 | L2 |
| `/data/data/<pkg>/files/**` | 420 | **3.57GB** | `g.apk_app_private` | L3 |
| `/data/media/*/Android/data/<pkg>/files/**` | 17 | 533MB | 同上 | L3 |

典型大件：B站 `files/apks/com.miHoYo.Planet.bilibili.apk` 581MB + 另一个 186MB、番茄/喜马拉雅插件包 268MB/207MB、微信 `tinker/patch-*/dex/tinker_classN.apk` 192MB、MT `mcp/*/original.apk` 175MB、企业微信 `files/share/*/网易邮箱大师.apk` 134MB。

### 30.2 分级理由

- **L2（公共下载目录）**：`Download/Documents/local/tmp` 里的安装包，装过的版本装完即可删；`/data/app` 本体不动。
- **L3（应用私有 files）**：这层混着插件包、热修补丁、游戏安装包、对方发来的安装包（企业微信 share），删错会让 App 功能失效或丢别人传来的文件，所以只做「可见 + 人工确认」。
- MT 工作区 `original.apk` 原先被安全测试断言「不命中任何规则」，现在命中 `g.apk_app_private`——测试改为**必须 L3**（不进默认勾选），语义仍是「工作区不能被默认清理」。

### 30.3 规则与测试

资产 **v2026-12-06.5 / 102 条**，新增 `g.apk_download_leftover`（L2，extension=apk）、`g.apk_app_private`（L3，extension=apk）。新增 `CleanerApkRulesTest` 3 条；`CleanerCoreTest` 的 MT 工作区断言收紧为「命中则必须 L3」。cleaner 全量测试绿，`tools/dev.sh build` 成功。

## §31 按状态扫：不是目录，是状态（2026-12-03，用户 m01942）

前面三轮按归属方扫（系统 → App → SDK → APK）。这一轮补的是「照路径清单永远扫不到」的一类：判据换成**状态**——有没有活引用、有没有主人、事务提交没提交、空间回收没回收。

### 31.1 未提交的安装会话（`/data/app/vmdl*.tmp`）

PackageInstaller 的会话暂存目录，安装失败/放弃后留下完整 base.apk。`/data/app/**` 本来是保护区，这里是**唯一 ALLOW 例外**（`CleanRules.ALLOW` 增 `/data/app/vmdl*` 与 `/data/app/vmdl*/**`），规则 `g.txn_residue` L2。实测本机只有 1 个 `vmdl1246915519.tmp`（3.4KB 空壳），没有残留大包；案例里见过 92MB×4 次重试。

### 31.2 半截写入（`g.txn_files` L2）

`*.tmp` / `*.part` / `*.crdownload` / `*.partial` / `*~`——下载器、编辑器、预分配占位文件。事务未提交即无主。实测本机无残留大件（`/data/local/tmp` 已由 `g.local_tmp` 覆盖）。

### 31.3 SQLite：只收崩溃残留的 journal

- `-journal` = 回滚日志，崩溃残留可删 → `g.sqlite_journal_residue` **L3**（不进默认勾选，防误删活事务）。
- `-wal` / `-shm` **不收**：它们是活库的写前日志，`rm` 会直接损坏数据库（实测企业微信 `CorpGroup2.db-wal` 42MB、多个 `Messages1/*.db-wal` 20MB，且都在 `/data/data/*/app_data` 保护区内）。
- freelist 空洞（DELETE 后文件不收缩）只能用 `PRAGMA wal_checkpoint(TRUNCATE)` + `VACUUM` 按库操作，不能 `rm`——本模块**不做**，写在这里是因为「清完几十 GB 不动」经常就是它。

### 31.4 容器里的容器：WebView 内部与小程序

- WebView 实际把缓存放在 `app_webview/<profile>/` 下（`Default`、`Profile 1…`），旧 glob 少了中间层，已补两组（含 `/**/`）。只清纯缓存子目录：`Cache`、`HTTP Cache`、`Cache_Data`、`Code Cache`、`GPUCache`、`Service Worker/ScriptCache`；**Cookies、Local Storage、IndexedDB、Databases、Service Worker 注册数据不动**（`/data/data/*/app_*` 保护区只开这几个缓存例外的 ALLOW）。
- 实测 332 个此类目录，除 HTTP Cache 外总量只有约 4MB——这台机器上不值钱，但规则必须对。相册回收站 `Pictures/.Gallery2/recycle` 250MB 已由 `g.gallery_recycle` L3 覆盖。
- 小程序容器：`g.miniapp_cache` **L2**（wholeDir `miniapp_cache` / `miniapp_pkg_cache`）；小程序本地用户数据（LocalCache 等）不碰。

### 31.5 软删除层回收站（`g.recycle_bin` L3）

文件管理器 `.recycle`、App 自己回收站 `.trash`/`recyclebin`。按定义是垃圾，但被 UI 包了一层、可能还能还原 → 锁 L3。

### 31.6 删了但空间没回来（已删未释放）

- 实测 `/proc/*/fd` 里 `(deleted)`：**114 个 fd / 176,369,367 B（168.2MB）**。最大几项：`/data/app/<uuid>==deleted==/…/base.apk` 27.4MB、B站 `BrowserMetrics-*.pma` 4.2MB、小红书 Chromium 临时文件 44KB、`.transforms` leveldb 日志。
- 这些只能靠**重启持有进程**释放，本模块只展示、不删、不 kill：快照新增 `heldDeletedBytes`/`heldDeletedCount`，结果页显示「另有 X 被已删除文件占用（N 个 fd，重启后才真正释放）」。
- 清理收尾补 `sync; fstrim -v /data`（best-effort）：f2fs 延迟回收，不 trim 的话 `df` 数字可能不动。

### 31.7 孤儿与多用户（实测本机都是干净的）

- `find /data -xdev \( -nouser -o -nogroup \)` = **0**；`pm list packages -u` 的已卸载留数据包：差集后仅 `com.snssdk.api.embed`（15KB，`orphan.app_data` L3 已覆盖）。
- 多用户：`/data/user` 只有 `0`；`misc_ce/misc_de/system_ce/vendor_de` 都只有 `0`；`Android/obb` 3 个目录都有主。分身后的 `_clone/_dual/_split` 残留本机没有。

### 31.8 有意不做

| 项 | 原因 |
|---|---|
| SQLite `VACUUM` | 要按库操作且目标多在 `databases/` 保护区内；盲 `rm` 会坏库 |
| 清理前 `am force-stop` | 会打断用户正在用的 App；删缓存目录本身不会让运行中的 App 出错（文件由它重建） |
| `: > /proc/<pid>/fd/<n>` 释放已删 fd | 能立刻回收，但会改变运行中进程的状态，交给用户重启 |
| 其他宿主小程序 `LocalCache` | 混着小程序登录态/离线内容，只清 `miniapp_cache` |

### 31.9 规则与测试

资产 **v2026-12-07.1 / 107 条**（新增 `g.txn_residue`、`g.txn_files`、`g.sqlite_journal_residue`、`g.miniapp_cache`、`g.recycle_bin`，扩 `g.webview_disk_cache`）。新增 `CleanerStateRulesTest` 6 条：vmdl 穿过保护区、半截下载命中而正常文件不命中、journal 收 / wal·shm 不收、WebView 只清缓存子目录（Cookies/IndexedDB 仍保护）、小程序/回收站分级、held-deleted 快照往返。cleaner 全量测试绿。

## §32 用户白名单（2026-12-03，用户 m02043）

需求：把扫描出来的条目加入白名单，或从白名单删除，**立即生效**。

### 32.1 语义

- 条目可以是**文件、目录或 Glob**；目录条目 = 整棵子树（`/data/.../cache` 覆盖其下所有文件）。
- 白名单只影响「展示与删除候选」，**不改变硬保护区**：`CleanRules.isProtected` 仍然优先，把 `/data/system/packages.xml` 加进白名单不会让它变成可删项（单测钉住）。
- 与规则资产里的 `keep` 分开：`keep` 是安全默认（产品决定），用户白名单是用户决定，两者合流生效。

### 32.2 存储

`filesDir/toolbox/cleaner/user_keep.json`（JSON 数组，最多 500 条，tmp+rename 原子写；文件损坏读回落空）。
和 `clean_rules.json`（资产）、`scan-*.json`（24h 快照）分离 ⇒ 升级资产、快照过期都不影响白名单。

### 32.3 实时生效路径

1. 展示层：`CleanerScreen` 用 `visSnapshot = snapshot.copy(items = items.filterNot { UserKeep.isKept(...) })`，列表、L1/L2 计数、L3 汇总、底部「已选 X」同源。加入后该项**立即从列表消失**并从选中集移除；移除后**立即回到列表**——全程不重扫。
2. 引擎层：`CleanerEngine.scan` 把 `rules.keep + UserKeep.load(context)` 一起下推扫描器，下次扫描直接不产生这些候选。
3. 遍历层（2026-12-10）：**字面量白名单目录下推成 `find -path … -prune`**，整棵子树不进 find——既不浪费遍历，也不会把白名单里的字节算进上层候选目录（`**`/`*` 这类 Glob 条目不下推，由逐条判定负责）。另外：候选目录 / 卸载残骸目录里只要**含有**白名单条目（目录子树或 Glob 静态前缀），该目录整项不成项——删除是 `rm -rf 父目录`，否则会把白名单内容一起带走；代价是父目录里没被白名单覆盖的部分也列不出来。

### 32.4 UI

- 每条可操作行末尾有「白名单」小字：单元标题（加整单元根路径）、目录组（加组内各目录）、大文件目录组、单文件行（加该文件）。
- 顶栏「白名单 (N)」→ 管理弹窗，逐条显示条目，右侧「移除」。
- 顶部状态无白名单时按钮只显示「白名单」，避免 0 项噪音。

### 32.5 测试

新增 `CleanerUserKeepTest` 6 条：加入归一化/去重/保序、目录覆盖子树 vs 文件精确匹配、Glob 条目、移除立即失效、落盘读回与损坏容错、白名单不改变保护区。cleaner 全量测试绿。

## §33 B站私有域 1.8GB 缓存（2026-12-03，用户 m02085）

用户反馈「哔哩哔哩应用数据有 1.8GB，都是缓存/小程序之类可以安全删除」。复查发现之前只看了 `Android/data/tv.danmaku.bili`（56MB），**真正的体积在 `/data/data/tv.danmaku.bili`：实测 2,324,366 KB ≈ 2.22GB**（`/data/app` 本体另有 350MB，保护区）。

### 33.1 构成

| 目录 | 体积 | 内容 | 处理 |
|---|---|---|---|
| `files/apks` | **733MB** | 插件/小游戏安装包（`com.miHoYo.Planet.bilibili.apk` 581MB + 186MB） | `pkg.bilibili.plugin_apks` **L2** |
| `app_mod_resource/cache` | **744MB** | 模块化资源缓存（从服务端按需下载） | 已被通用 `g.cache` **L1** 覆盖 |
| `cache` | **480MB** | 图片管道/播放器缓存 | 已被 `g.cache` **L1** 覆盖 |
| `app_tribe` | 135MB | 部落/社区图片与配置缓存 | `pkg.bilibili.tribe` **L2** |
| `app_blog_v3` | 65MB | 动态页配置包（5 个日期版本同时存在） | `pkg.bilibili.blog_cache` **L2** |
| `app_webview_*` | 16MB | WebView 缓存 | 通用 WebView 规则 |
| `databases` / `shared_prefs` / `no_backup` / `app_blkv` / `app_foundation` / `files` 其余 | ≈90MB | 登录态、观看记录、KV 存储、`mini-runtime` 运行时 | **保留** |

可清理合计 ≈ **2.09GB**（L1 1.22GB 默认勾选 + L2 0.87GB 默认勾选）。

### 33.2 之前为什么看不到

`CleanRules.DENY` 有 `/data/data/*/app_*/**`（app_data / app_textures 这类库目录的风险一刀切），而 `app_mod_resource`、`app_blog_v3`、`app_tribe` 都叫 `app_*` ⇒ 整块被保护区短路，规则再写也命中不了。

### 33.3 改法

- `CleanRules.ALLOW` 增窄例外（只到缓存子目录，其他 `app_*` 继续保护）：
  `/data/data/*/app_mod_resource/cache`（含 `/**`）、`/data/data/*/app_blog_v3/**`、`/data/data/*/app_tribe/**`。
- 资产 **v2026-12-08.1 / 110 条**新增 3 条带 `packages: ["tv.danmaku.bili"]` 的规则（L2，spec 61~62）：`pkg.bilibili.plugin_apks`、`pkg.bilibili.blog_cache`、`pkg.bilibili.tribe`。包专属规则优先于通用 `g.apk_app_private`（L3），所以插件包从「需解锁」变成默认可清。
- 新增 `CleanerBilibiliRulesTest` 4 条：三条规则级别/包名、插件包命中专属规则而非通用 APK 规则、缓存子目录放行、`databases/shared_prefs/no_backup/app_data/app_textures` 仍保护。cleaner 全量测试绿。

## §34 首扫慢 / 进度文案 / 扫描完清单空白（2026-12-03，用户 m02115）

用户反馈三件事：**当前版本很慢**、进度显示「正在扫描 n/0 块」、**扫描完成后清单是空的**。逐一查证：

### 34.1 清单空白的真正原因（已修）

`CleanerIndex.snapshot` 里给目录项批量取体积时用了一条 `... WHERE path IN (?,?,…)`：

```
val dirBytes = ... SELECT path,size FROM entries WHERE is_dir=1 AND path IN (...)
```

SQLite 默认 `SQLITE_MAX_VARIABLE_NUMBER = 999`，而实测资产里 `wholeDir` 目录名（cache/logs/thumbnails/pangle_p…）在真机命中 **2,606 个目录** ⇒ 这条 SQL 抛 `SQLiteException: too many SQL variables`，整轮 snapshot 失败，UI 侧只留下「扫描结束但没有清单」。

修法：
- 按 `DIR_QUERY_CHUNK = 500` 分块查询（新增回归单测钉住上限 < 999）。
- `ensureScan` 失败改为**整轮回滚**（旧实现在 catch 里 `setTransactionSuccessful`，会把半个索引提交成"成功"）。
- `files == 0` 直接抛 `IllegalStateException("扫描没拿到任何文件：请确认 KernelSU 已允许本应用")`，不再写一份「空但新鲜」的索引（旧行为会让空清单在 24h 内一直被当作有效结果）。
- 索引损坏（进程被杀/半截写）时 `CleanerIndex.reset()` 丢弃重建，引擎对 `SQLiteException` 自动重扫一次。
- 进入页面时**空快照不当作缓存结果**（旧版写下的空清单不再一进来就展示）。

### 34.2 慢在哪（已修 / 已量化）

| 项 | 旧 | 新 |
|---|---|---|
| 140 万行逐个 `execSQL`（每条重编译语句） | 分钟级 | 编译语句复用 + `journal_mode=MEMORY` + `synchronous=OFF`，秒级 |
| 已删 fd 统计（每个 fd 一次 `readlink` + 一次 `stat`） | 系统 fd 上万 ⇒ 上万次 fork | `find /proc/*/fd -lname '*(deleted)*'` 一次筛出候选，真机实测 **2.8s**（94 个 fd / 140MB） |
| `find /data /cache` 本体 | 1m32s（不可压缩） | 不变，靠进度条按文件数展示 |

### 34.3 进度文案（已修）

- 标题不再写死的「正在扫描 n/0 块」，直接用引擎阶段消息：「正在建立全盘索引（一次 find /data，约 1~3 分钟）」→「已索引 1,234,567 个文件 · 86,912 MB」→「索引就绪（已索引 N 个文件），正在按规则匹配…」→「N 项候选」。
- 副标题：索引阶段提示「首次扫描需要 1~3 分钟，之后只按规则查询索引（秒级）」。

首次全盘约 2 分钟（1m32s find + 秒级写入 + 建索引），之后 24h 内再进页面/重扫是秒级——只重查规则，不重扫磁盘（用户 m01284 的口径）。

## §35 扫描引擎独立审计（2026-12-03，用户 m02207）

用户要求「独立审计一下扫描引擎的代码，并修复下问题」。逐文件读了 `CleanerIndex` / `RuleMatcher` / `CleanRules`（含 `Glob`、`isProtected`）/ `DeletePlanner` / `SnapshotCodec` / `CleanerStore` / `CleanerEngine` / `CleanerScreen`，按「会不会删错、会不会漏删、会不会假成功」三条判据收出 14 个问题，全部已修并加了回归钉子。

### 35.1 会删错的（安全面）

| # | 问题 | 后果 | 修法 |
|---|---|---|---|
| 1 | `snapshot` 的目录候选**只信 SQL 粗筛**，没走 `RuleMatcher.match` | 保护区目录（如 `/data/data/<pkg>/app_data/cache` 命中 `g.cache` 的 `dirNames`）能直接成项；`globToSqlite` 把 `**`→`*` 而 SQLite 的 `*` 跨 `/`，比 Kotlin `Glob` 更松 ⇒ 误配深层路径 | 目录也用 `FsEntry(path,isDir=true,bytes=size,mtime)` 过 `RuleMatcher.match`，并要求规则 id 一致 |
| 2 | `CleanRules.isProtected` 用 `Glob` 判 `/data/system/**`，其 `**` 需要斜杠 | 保护区**根目录本身**（`/data/system`、`/data/app`）不被判定为保护 | 同一路径补判 `path + "/"`；单测钉住根目录与例外（dropbox/blobstore） |
| 3 | `CleanerEngine.delete` 直接按快照 `rm -rf`，执行前不再核保护区/白名单 | 陈旧（24h）或旧版工具写下的快照可能把保护区路径送进删除 | 删除前逐项复核 `CleanRules.isProtected` 与 `UserKeep`，命中的记入 `skipped` 不删 |
| 4 | 扫描不排除**本应用目录本身**（`SELF_PREFIX` 只跳过其子路径） | `/data/data/io.github.coderstory.honorhook` 目录行 size=0，可能被 `g.empty_dir` 当成可删项 | 排除条件加 `path == SELF_DIR` |

### 35.2 会漏删的（覆盖/归属面）

| # | 问题 | 后果 | 修法 |
|---|---|---|---|
| 5 | `packagesClause` 只拼 `/data/data/<pkg>/*` 与 `/data/media/0/Android/data/<pkg>/*` | 包专规则覆盖不到私有域根目录本身、`user_de`、多用户 `user/<id>`、`obb`/`media` 外部域 | 每个包扩到 12 条前缀 glob（SQL 只是粗筛，Kotlin 再精确判） |
| 6 | `unitOf` 的正则都以 `/` 结尾 | `/data/data/<pkg>`、`/data/media/0/Android/data/<pkg>` 这类**目录本身**被归成 `sys:data` / `sys:media` | 正则尾改 `(?:/|$)` |
| 7 | `buildUnits` 给应用单元写死根 `/data/media/0/Android/data/<id>` | 只命中 `/data/data/<pkg>` 的项，单元根是错的，「整单元加白名单」会加错路径 | 从实际项反推候选根（data / user_de / obb / media）；UI 整单元白名单改为加全部 roots |
| 8 | 目录规则用 `/x/**` 表达「x 这一层 + 子树」时，`/**` 让 Glob 要求 x 后面还有内容 | `x` 目录本身永远不成项，整目录命中得靠子文件（MT 工作区 cache、相册回收站这类整目录会漏） | `RuleMatcher` 对目录条目补判去掉 `/**` 的模式；`queryDirs` 的 SQL 同步接受两种模式 |
| 9 | `ensureScan` 的 `files == 0` 守卫在 `cancelRequested` 判断之前 | 用户中途取消会被报成「扫描没拿到任何文件」 | 改 `files == 0 && !cancelRequested` |

### 35.3 会假成功 / 卡死的（可靠性面）

| # | 问题 | 后果 | 修法 |
|---|---|---|---|
| 10 | `runFind` 用 `redirectErrorStream(false)` 但从不读 `errorStream` | find 的 stderr 写满 64KB 管道会把子进程卡死，整轮扫描看似「卡在最后几秒」 | 独立守护线程持续排空 stderr |
| 11 | `ensureScan`/`snapshot`/`scannedAt`/`clear` 打开 DB 后从不 `close()` | 392MB 索引库连接泄漏，反复扫描会累积 | 全部 try/finally 关闭 |
| 12 | `DeletePlanner.normalize` 用 `kept.any{}` 做嵌套判断 | 1.2 万项时 O(n²)，删除计划生成明显变慢 | 按路径长度升序 + 已保留目录 `HashSet` 查祖先，单测要求 1 万项 <200ms |
| 13 | `SnapshotCodec.decode` 不校验 `format` | 旧结构快照会被当新结构读，字段缺失时静默成默认值 | `format != FORMAT_VERSION` 直接返回 null（宁重扫不误读） |
| 14 | `installedPackages` 的 `pm list packages` 无超时 | 个别设备 pm 卡住会拖死整轮扫描 | `waitFor(15s)` 超时 `destroyForcibly`，孤儿判定退化为本轮不判 |
| 15 | done 页的结算文案把两个 `if-else` 直接串进字符串拼接 | Kotlin 把后一个吞进 else 分支：失败数非零时「跳过 N 项」不显示 | 改 `buildString` 逐条 append |

### 35.4 明确不做的（写进契约，避免以后被当 bug）

- **`/data/user/**` 仍整体保护区**：多用户 CE 目录（10/999/11/99）里的数据属于其他用户档案，自动清理风险高于收益；`user_de` 可扫。
- `queryFiles` 仍有 `LIMIT 200000`：目前最宽规则实测远低于该值；超宽规则宁可截断也不把内存打爆。
- SQLite `VACUUM` / `force-stop` 宿主 / 截断 `: > /proc/*/fd` 释放已删文件：均不做（§31「有意不做」）。
- 孤儿 `obb`/`media` 目录在保护区里，孤儿识别只展示 `Android/data` 下的（展示出来也删不掉，不割裂 UI）。

### 35.5 验证

- 新增 `app/app/src/test/kotlin/top/honorhook/ui/cleaner/CleanerAuditTest.kt` 8 条：保护区根目录、保护区里的目录不被目录规则命中、包专规则（含目录本身）、单元归属（目录/多用户/media/cache/expand）、去嵌套、1 万项去嵌套耗时、快照格式版本。
- `:app:testDebugUnitTest --tests 'top.honorhook.ui.cleaner.*'` 全绿；`bash tools/dev.sh test` 全绿；`bash tools/dev.sh build` BUILD SUCCESSFUL（28MB）。
- 装机仍因息屏 `INSTALL_FAILED_ABORTED`（`mWakefulness=Dozing`），需用户解锁后再装。

## §36 规则资产与规则代码独立审计（2026-12-03，用户 m02324）

用户要求「独立审计一下，清理规则和相关代码」。这次审计的目标不是「多补几条规则」，而是找**规则写了却不生效 / 生效了却会误伤**的静默问题。方法：资产结构校验（字段名、id、级别、解析数量守恒）+ 规则语义组合校验（dirNames/pathGlobs 是 AND）+ 与保护区交叉判定 + 真机实测路径核对 + 全量文件清单回归。

结论：**资产 2026-12-08.1（110 条）→ 2026-12-08.2（106 条：L1 30 / L2 48 / L3 28）**，修掉 6 类问题，新增 7 条资产不变量回归。

### 36.1 私有域 `app_*` 一刀切，把 SDK 缓存规则全废了（最严重）

`CleanRules.DENY` 里 `/data/data/*/app_*/**` 是为 `app_data`/`app_textures` 这类真实数据加的，但它是通配：**穿山甲 `app_tt_pangle_bykv_file`、TLS 会话 `app_sslcache`、崩溃 SDK `app_bugly`/`app_crashrecord`、小红书日志 `app_xylog_v2`、TBS 内核 `app_tbs*` 全都叫 `app_*`**，于是 §29 写的 `g.sdk_pangle` 等规则在**体积最大的私有域一个都命中不了**，只在 `Android/data` 的外部副本上生效。

真机实测（`/data/data/*/<name>`，init ns）：

| 目录 | 实测体积 |
|---|---|
| `app_tt_pangle_bykv_file` | 52,677KB × 4 + 50,497KB + 小项 ≈ **268MB** |
| `app_xylog_v2`（小红书） | **68,637KB** |
| `app_tbs_64` / `app_tbs` | **133,171KB / 44,575KB**（L3，删了 WebView 重下内核） |
| `app_sslcache` | 总计 ≈ 1MB（18 个包） |
| `app_bugly` / `app_crashrecord` | 28KB / 36KB |

修法：`CleanRules.ALLOW` 增加 9 条**精确目录名**例外（`app_tt_pangle_bykv_file`、`app_sslcache`、`app_bugly`、`app_crashrecord`、`app_xylog_v2`、`app_ttlive_effect_model`、`app_tbs`、`app_tbs_64`、`app_tbs_4` 的 `/**`）。`app_data`/`app_textures`/`app_webview`（除缓存子目录）/`app_tbs_common_share` 等仍保护，单测钉住。

默认勾选（L1/L2）净增可清 ≈ **338MB**；L3 另增 173MB。

### 36.2 `dirNames` + `pathGlobs` 混写 = AND，特征名被锁死

`RuleMatcher.fits` 里各维度是 AND。`g.sdk_pangle` 同时写了 10 个 `dirNames`（`pangle_p`、`tt_ad`、`TTCache`…）和 3 个 `pathGlobs`（`/data/**/app_tt*/**` 等），实际语义变成「只有在 app_tt* 路径下、且目录名是这 10 个之一」——**10 个特征名里只有 1 个（`app_tt_pangle_bykv_file`）真能生效**，`pangle_p`、`tt_ad`、`TTCache` 全部被 glob 挡在门外。`g.sdk_umeng`、`g.tbs_temp` 同病。

修法：拆成「纯目录名规则 + 纯路径规则」两条；`g.tbs_temp` 直接去掉多余的 pathGlobs。新增 lint 测试：`dirNames + pathGlobs` 混写**只允许作用域**（`g.cache`/`g.code_cache`/`g.crash_whole`/`g.app_log_dirs` 的 §36.4 白名单），新增混写必须显式加白名单。

### 36.3 被同功能规则完全遮蔽的死规则（写了永远不会赢）

`RuleMatcher.ordered` 按 specificity 降序取第一条。去掉时间维度后，几条规则的命中集合被更靠前的同功能规则完全覆盖：

| 死规则 | 被谁完全覆盖 | 判据 |
|---|---|---|
| `g.log_old`（ext=log，spec20） | `g.log_files`（ext=log/alog/xlog/ulog，spec26，全局） | 扩展名子集 + specificity 更低 |
| `g.big_log`（ext=log + minSize，spec22） | `g.log_files`（spec26 先命中，minSize 永远轮不到） | 同上，且 `log_files` 无体积下限 |
| `g.tmp_junk`（3 条路径 + tmp/temp/bak/trace/stacktrace，spec18） | `g.tmp_files`（同 3 条路径 + 超集扩展名，spec24） | 路径与扩展名都是子集 |
| `g.apk_leftover`（`/data/local/tmp/**` + apk，spec20） | `g.apk_download_leftover`（路径含 `/data/local/tmp/**` + apk，spec36） | 路径子集 |
| `g.cache_files`（`/data/**/cache/**` 等，spec30） | `g.cache`（dirNames，spec45，目录命中即占整棵子树） | 索引路径下目录规则先占子树 |
| `g.thumb_files`（`/data/**/thumbnails/**` 等，spec30） | `g.thumb_whole`（dirNames，spec42） | 同上 |

修法：**删除这 6 条**，功能由同功能规则承接（日志删全部 `g.log_files`、临时文件 `g.tmp_files`、APK `g.apk_download_leftover`、整目录 `g.cache`/`g.thumb_whole`）。这也让 UI「规则命中」来源不再出现永远 0 命中的条目。

### 36.4 通用目录名规则会命中用户自己的同名目录

`/data/**/cache/**` 这类「目录内容」glob 会匹配 `/data/media/0/Documents/cache`（用户自建目录）——实测确认。同时 `g.cache` 等按目录名匹配的规则原本是全局的，用户 `Documents/logs`、`Pictures/cache` 也会被默认勾选。

修法：给四个「目录名很通用」的规则加统一作用域 `pathGlobs`：`/data/data/*/**`、`/data/user_de/*/**`、`/data/media/*/Android/**`、`/data/local/**`、`/data/media/*/Honor/**`（荣耀主题缓存实测 609MB+585MB 在这个域）、`/cache/**`、`/data/log/**`。`g.cache_files`/`g.thumb_files` 直接删除（见 36.3）。

边界（有意保留）：共享存储里**空目录**仍会被 `g.empty_dir` 命中（空目录没有内容可丢，且 D 型行可整目录删）；`g.log_files`/`g.crash_dump`/`g.junk_names` 这类扩展名/文件名规则仍是全局 L2，因为用户自己的 `*.log`/`*.bak` 在专业用户口径下可接受。

### 36.5 同一路径被两条规则重复定义

`themes_icons_cache/**` 同时出现在 L1 `pkg.honor.wallpaper_icon_cache`(spec60) 与 L2 `pkg.honor.wallpaper_history`(spec40)：L1 先命中，L2 那条是死配置。修法：删 L2 副本。

### 36.6 `wholeDir` 已无功能（配置误导）

SQLite 索引路径下 `dirNames` 本来就是任意深度命中、目录项按整棵子树计数，`wholeDir` 不再被 `CleanerIndex`/`RuleMatcher` 读取；只有旧 discover/parseBlock 代码还在用。目前有 20 条规则写着它，会让规则作者误以为「不写 wholeDir 就只匹配深度 1」。修法：`Rule.wholeDir` 加 KDoc 标注为旧引擎兼容字段、新增规则不写；资产暂不动（旧代码仍在编译）。

### 36.7 验证

- 新增 `app/app/src/test/kotlin/top/honorhook/ui/cleaner/CleanerRulesAuditTest.kt` 7 条：
  1. 每条规则只用已知字段（拼错 `pathGlobe` 之类的键会被挡住，否则该维度静默消失）
  2. id 唯一 + **解析后条数守恒**（`parse` 会丢弃无匹配维度/JSON 类型错的规则，这里挡静默丢失）
  3. 级别只允许 L1/L2/L3、全部 enabled、每条都有匹配维度
  4. 6 条被遮蔽规则确已删除
  5. 通用目录名规则不命中 `/data/media/0/Documents/cache`、`Documents/logs`、`Pictures/cache`、`Download/crash`，但应用域同名目录仍命中
  6. 私有域 SDK 缓存已放行且能被规则命中（含 pangle 外部/私有域、随机后缀目录、小红书 app_xylog_v2、TBS 保持 L3），其余 `app_*` 仍保护
  7. `dirNames+pathGlobs` 混写白名单只允许作用域四例
- `:app:testDebugUnitTest --tests 'top.honorhook.ui.cleaner.*'` 75 条全绿；全量 `bash tools/dev.sh test` 全绿；`bash tools/dev.sh build` BUILD SUCCESSFUL。

### 36.8 全量清单归因（审计脚本证据与局限）

用 `.scratch/inv/files.tsv.gz`（677,987 文件 / 107,495 目录）按引擎规则顺序做逐规则命中归因（脚本 `.scratch/inv/rules_audit2.py`，语义复刻 `Glob`/`isProtected`/`keep`/`RuleMatcher`，先目录后文件、目录命中即占子树）。对**修前资产**跑出的关键证据：

- 被保护区挡住的目录命中：`g.app_log_dirs` **81 个**、`g.sdk_web_preload` 31、`g.sdk_ad_cache` 27、`g.crash_whole` 14、`g.cache` 97、`g.thumb_whole` 3、`g.recycle_bin` 4 —— 与 §36.1 的私有域 `app_*` 结论同源（这些目录名在私有域被整块 DENY 挡住）。
- `g.cache_files` 有 59 个目录命中出现在保护区之外（用户目录），印证 §36.4 的误伤路径；`g.empty_dir` 有 2,043 个空目录被保护区挡住（保护优先，符合预期）。
- 归因工具局限（写下来避免以后误读）：输入是 `find -type f` 的清单，**空目录不在里面**，所以「只由空目录构成」的目录规则（`g.code_cache` 这类）命中数会偏低；目录项只统计个数不统计体积。

## 37. 去掉 app 内索引：改回一轮流式扫描（2026-12-03，用户口径纠正）

用户原话（m02505）：「我让你创建索引是你分析的时候使用，不是app里加索引，app里你还能增量更新，且比第一次全量快？」

**之前的错误**：把「离线分析用 SQLite 索引」误做成了 app 运行期架构（`CleanerIndex.kt`：一次 `find` 写 140 万行进库 + 392MB 数据库 + 24h 新鲜度）。这在 app 里没有任何收益：

- 增量是假的：规则一改全表重判，快照 24h 过期，照样要重扫；
- 首扫更慢：find 92s + 140 万行 INSERT 到 392MB 库，比直接判还多一遍写盘；
- 占用户空间 392MB，还要处理半成品事务/损坏重建（m02115「扫描完清单空」就是 `IN` 变量超限 + 事务半提交）；
- 手机存储寿命和耗电都吃亏。

**现在的实现**（`ui/cleaner/CleanerScanner.kt`，索引文件已删除）：

| 轮次 | 命令 | 作用 |
|---|---|---|
| 1 | `find /data /cache -xdev -type d -printf 'D\t%T@\t%p\0'` | 目录名规则（cache/thumbnails/xlog…）命中的目录记候选 |
| 2 | `find … -type f -printf 'F\t%s\t%T@\t%p\0'` | 候选目录累计体积/文件数；其余项按扩展名/文件名/路径规则判 |
| 3 | `find … -type d -empty -printf 'D\t%T@\t%p\0'` | 只判 `isEmpty`（要等子项都没了才知道空） |

- 体积不再用 `du`：文件 `%s` 精确值逐级累加到最近的命中目录，省掉旧引擎「每个目录一次 du」；
- 不落盘、不开库；快照仍写 `files/toolbox/cleaner/scan-*.json`（24h 缓存，纯展示用）；
- 预筛只做**必要条件**（目录名/扩展名/隐藏名/空/体积门槛/路径字面前缀），最终判定仍走 `RuleMatcher.fitsRule`，语义零漂移；`CleanerScannerMatchTest` 拿真实资产对两者做等价性对拍；
- **扫描挂在进程级 `CleanerRuntime`**：切走页面/回到工具箱不再取消（m02505 之前实测切后台导致整轮回滚），回来接着看进度与结果；进程被杀才需要重扫。

性能取舍：三轮遍历比一轮多花时间（目录轮 + 空目录轮各扫一遍目录树），但省掉了 140 万行写库与 392MB 磁盘 IO，整体更快且不占空间；首扫预计 1~2 分钟，之后每次扫描都是同样代价（没有"第二次秒开"的假承诺——那要靠索引，而索引不该在 app 里）。

## §38 首扫「卡死」修复：AC token 门 + 进度可观测（2026-12-03）

用户口径：`当前版本，索引了一半就会卡死`。取证结论：**没有死锁**，是「匹配太慢 + 进度看不出在动」叠加成的观感。同一个 find 子进程只占 1~3% CPU，而 app 进程 60~100%——瓶颈在 app 侧处理管道记录，反压把 find 拖慢。

### 38.1 匹配为什么慢

`matchRule` 对每个条目遍历 106 条规则；带 `pathGlobs` 的规则做 `tokens.any { path.contains(it) }`，全量 1,164 条 glob token × 68 万文件 ≈ 数亿次长字符串比较，通过预筛的还要再跑 `Glob.matches` 正则。

### 38.2 改法：Aho–Corasick token 门

- `CompiledRule.longestLiteral(glob)`：取每条 glob 最长的连续字面量片段（≥3 字符）。它是命中的**必要条件**——匹配路径必然包含它。
- `TokenGate`：把所有 token 建成 AC 自动机，ASCII 走 `IntArray(128)` 转移表、非 ASCII 走哈希；一次扫描路径得到「出现了哪些 token」。目录额外补一个 `/` 再扫，好让「斜杠结尾」的 token 命中目录本身。
- `Compiled`：持有 `hits: IntArray` + `stamp`，每条目 `stamp++`，不分配；规则用 `gateAllows()` 判定，命中不了整条跳过；任一条 glob 给不出 token（如 `~$*`）则该规则 `alwaysGate = true` 永不跳过。
- 语义不变：门只做必要条件，最终仍走同一个 `RuleMatcher.fitsRule`。
- 回归：`CleanerScannerMatchTest` 新增「每条 glob 生成的样本路径判定一致」——用资产里每条 glob 自己展开出一条路径，与 `RuleMatcher.match` 对拍，防「静默漏垃圾」。

### 38.3 真机 JVM 基准（本机 gradle 单测进程，与扫描同 CPU）

| 项 | 结果 |
|---|---|
| token 门单条目开销 | 1.36 µs |
| 完整 `matchRule` 单条目 | 14.9 µs（预热后；冷启动 26.7 µs） |
| 推算 140 万条目匹配 | ≈ 21 s |
| `find /data /cache` 本体 | ≈ 90 s |

即首扫总时长约 **2 分钟**，其中 find 才是大头；token 门把匹配从「分钟级」压到「秒级」。

### 38.4 进度可观测

- 第 1 轮（目录）与第 2 轮（文件）文案分开，均带**已耗时秒数**；文件轮额外带「已命中 N 项」。
- 每 5,000 条记录触发一次进度（页面侧 250ms 节流）。
- 仍在 `filesDir/scan-debug.log` 落 pass 边界与每 10 万文件一行，供排查。
- `CleanerRuntime` 进程级扫描：切走页面/回桌面不中断（早期页面级实现切后台会整轮回滚，看起来像「卡死」）。

## §39 扫描漏掉 `/data/data`：find 丢了 nsenter（2026-12-03）

用户现象：`扫描结果里没有 /data/data 的数据`，且「应用的名称都不显示了，显示成包名了」。

### 39.1 根因

`CleanerScanner` 头部注释写着「两条命令走 `su -c`，都用 `nsenter -t 1 -m` 进 init mount ns」，但实现里 pasa1/pass2 的 `command` 都丢了前缀：

```kotlin
// 修前
command = "$FIND /data /cache -xdev …"
// 修后
command = "nsenter -t 1 -m -- $FIND /data /cache -xdev …"
```

`su -c` 继承的是**调用方（app/Termux）的 mount namespace**：那里的 `/data/data` 是 tmpfs 桩，只有 `com.dsharnessmobile.shell`、`com.google.android.gms` 两项；init ns 才是真的 374 个包目录。所以：

- 全盘 116 万文件里 481,143（41%）在 `/data/data`，整层被漏
- 所有应用私有域规则（`g.cache`/`xlog`/`files/apks`/`code_cache`…）在结果里不可能出现
- `/data/data` 与 `/data` 同 `st_dev`（65101），补上 nsenter 后 `-xdev` 不会剪掉它

其余 root 路径本来就是对的：删除 `CleanerEngine.kt:89`、孤儿 `pm list packages`、`du -sk`、`heldDeleted` 都带 nsenter。

### 39.2 应用名变包名的原因

扫描器重写时 `ScanUnit.label` 直接写成包名（`unitFor` 的 `label = pkg`、`buildUnits` 的 `ScanUnit(id, …, id, id, roots)`）；旧引擎有 `CleanerEngine.appLabel()` 用 `PackageManager.getApplicationInfo().loadLabel()`。修法：扫描开始时建 pkg→label 缓存（查不到回落包名），`unitFor` 与 `buildUnits(items, ::resolveLabel)` 都用它。

### 39.3 验证方式（不做全量重扫）

```bash
su -c 'nsenter -t 1 -m -- /system/bin/find /data -maxdepth 3 -type f -printf "F\t%s\t%p\0" 2>/dev/null | tr "\0" "\n" | grep -c "/data/data/"'
```
返回 28（本机），说明 init ns 下的 find 已经能看到 `/data/data/*`；`su` 的 PATH 里 `nsenter` 解析到 `/system/bin/nsenter`，app 侧可直接用。

## 40. 「600 秒没完成」= 系统 freezer 冻结后台扫描（2026-12-03）

### 40.1 现场证据

- `files/scan-debug.log` 停在 `pass2 files=100000 items=1274 elapsed=11574ms`，08:55 装机后没有新快照 ⇒ 那轮扫描没跑完。
- `logcat`：`HnFreezerController: unfreeze forced pid=320 uid=10625 reason=SPEEDUP`
  + `HwActivityManagerServiceEx: unfreezeForSpeedUp pkg=io.github.coderstory.honorhook`
  （app 回到前台才被解冻），随后 `freeze pid=320 uid=10625 reason=PG`。
- 排除算法：`.scratch/data-data-sample.txt` 68,190 条真实私有域路径跑 `matchRule`，最慢 7.9ms；
  `find /data /cache` 实测 197,958 条/30s（≈6,600 条/s）⇒ 116 万文件约 3 分钟，正常。

结论：不是匹配慢，是面板切到后台后进程被系统 freezer 冻结，find 的 stdout 没人读，
扫描停摆；旧的「绝对 600s 超时」到点抛错。

### 40.2 修法

1. 新增 `app/app/src/main/kotlin/top/honorhook/ui/cleaner/CleanerScanService.kt`
   （`foregroundServiceType="dataSync"` + 常驻通知「正在扫描垃圾文件」），Manifest 声明
   `<service android:name="top.honorhook.ui.cleaner.CleanerScanService" android:exported="false"
   android:foregroundServiceType="dataSync" />`；`CleanerRuntime.start` 开服务，`finally` 关服务。
   目的只有一个：把进程钉在 foreground-service 状态，freezer 不碰它。
2. `CleanerScanner.runFind` 超时改成两条：
   - 看门狗：`IDLE_TIMEOUT_SECONDS = 45` 秒没有任何新输出 ⇒ 判卡死并 destroy find；
   - 绝对上限：`TOTAL_TIMEOUT_SECONDS = 1800` 秒（防「一直有输出但永不结束」）。
   原来只有「绝对 600s」且检查点在阻塞 `read()` 之外 —— find 真卡住时根本走不到检查。
3. `scan-debug.log` 采样从每 10 万文件改成每 2 万，便于看停摆点。

### 40.3 验证口径（待真机）

- 装包后进「垃圾清理」→ 扫描开始即出现通知「正在扫描垃圾文件」；
- 切到别的 App 等 1 分钟回来：进度数字应继续增长（不被冻结）；
- 扫完清单非空；若 45s 无输出则报「扫描卡住」，不再静默等 600 秒。

## 41. 微信被清成「界面无历史、导出还能读」+ 默认白名单 + 数据库保护（2026-12-13 真机事故）

**现象**（用户真机）：清理后微信打不开/自动退出，界面看不到任何历史聊天记录；只有刚收到新消息的会话
能在导出界面里选中，选中后可导出该会话全部历史。

**归因（2026-12-13 用真机扫描快照定案）**：事发前那次扫描（`scan-1797171843261.json`，12-13 22:24）
里，微信命中的 L3 项是**两个活库回滚日志**：
`MicroMsg/<hash>/FTS5IndexMicroMsg_encrypt.db-journal`（FTS 全文索引库）、
`MicroMsg/<hash>/MicroMsgPriority.db-journal`（消息优先级库）。
`g.big_file` 那次只命中 Telegram `cache4.db` 与 QQ 安装包，**没有命中微信主库**——与「导出仍能读出历史」一致
（正文没丢）。链条：`g.sqlite_journal_residue` 在清理前不强停微信，扫到的 `-journal` 正是活库正在写的那份
→ 删掉 → 微信重启时 SQLite 回滚不了 → 库停在半提交状态 ⇒ 启动闪退 / 会话列表异常（新消息能重建该会话，
老会话不出现）。**同类风险是全局的**：那次扫描共列出 217 个系统/应用库的 `-journal`。

**修法（三层，缺一不可）**：

1. **删掉 `g.sqlite_journal_residue` 规则**（资产 v2026-12-13.2）：`-journal` 不是「崩溃残留」，
   扫到它时多半正是活库的事务日志。
2. **微信默认白名单**（产品决定）：`clean_rules.json` 的 `keep` 加
   `/data/data/com.tencent.mm`、`/data/data/com.tencent.mm/**`、
   `/data/media/0/Android/data/com.tencent.mm`、`/data/media/0/Android/data/com.tencent.mm/**`。
   整包默认不成项（含外部域）；要清微信只能手动移除白名单。
3. **数据库家族直接进保护区**（安全边界，`CleanRules.DENY`）：`/data/**/*.db`、`*.db-wal`、`*.db-shm`、
   `*-journal`。目录级缓存规则不受影响（`cache` 目录照旧可整目录清），但任何库文件不论长在哪都不再成为删除项。

**已删除（2026-12-16 用户指令）**：原工具箱「微信修复」页（`ui/toolbox/WeChatRepair.kt` + `ui/screen/WeChatRepairScreen.kt`）
整模块移除——入口、路由、命令引擎与对应单测一并删除；微信目录仍保持默认白名单/保护区。

**未做**：数据级恢复。清理收尾执行过 `fstrim -v /data`，被删块已回收；本次按用户口径走「备份/导出」恢复。
**验证**：`CleanerStateRulesTest`（journal 不再成项 + 数据库家族受保护）、`CleanerCoreTest`（微信库/journal 保护
与白名单）全绿；真机判据待装包后补。

## 2026-12-14 口径调整（用户拍板）

- **微信整目录排除**：`/data/data/com.tencent.mm/**` 与 `/data/media/0/Android/data/com.tencent.mm/**`
  进 `CleanRules.DENY`；`clean_rules.json` 里 5 条微信规则（`pkg.tencent.mm.cache`、`g.wx_miniapp`、
  `pkg.wechat.micromsg/wxafiles/appbrand_pkg`）全部删除——规则表不再有任何微信条目，通用规则也命中不了。
- **ART 编译缓存不扫**：`/data/dalvik-cache/**` 从 `ALLOW` 移入 `DENY`，`sys.dalvik_cache` 规则与
  `CleanerEngine.FIXED_KINDS` 的 `/data/dalvik-cache` 扫描单元一并删除（重建代价＝全机首次启动变慢）。
- 预筛 `CleanerScanner.matchRule` 现在先走 `CleanRules.isProtected`（与 `RuleMatcher.match` 同口径），
  避免「预筛给规则、精确判给 null」的对拍不一致。
