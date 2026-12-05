# 垃圾清理 · 规则架构（三层：黑名单 / 专有 / 通用）

> 定位：回答「规则怎么组织、怎么长」。数字来自 2026-12-02 真机全量索引（677,987 文件 / 109.45GB，`/data` 去掉 `/data/app` 与 `/data/adb` 后的可裁定面）。
> 引擎与数据模型见 [junk-cleaner](2026-12-02-junk-cleaner.md)，覆盖度审计见 [coverage](2026-12-02-cleaner-coverage.md)。

## 一、三层与优先级

判定顺序是**短路**的，写死在引擎里：

```
路径 → ① 系统保护（代码 DENY/ALLOW） → ② 保留名单（数据 keep） → ③ 专有规则（绑应用） → ④ 通用规则（词表） → 未覆盖
```

| 层 | 位置 | 谁能改 | 语义 |
|---|---|---|---|
| ① 系统保护 | `ui/cleaner/CleanRules.kt` 的 `DENY` / `ALLOW` | 只能改代码 + 单测（`CleanerCoreTest` 钉住） | 删了会炸系统 / 掉数据。`ALLOW` 是 `DENY` 的例外（如 `/data/system/dropbox/**` 在 `/data/system/**` 里但可删） |
| ② 保留名单 | `assets/clean_rules.json` 顶层 `keep` | 加一行 JSON，热更新即可 | 应用自带、删了会坏的资源（jieba 词典、离线地图、`files/res`…）。**语义与①相同：命中即永不成项**，只是不涉及系统安全所以数据化 |
| ③ 专有规则 | `clean_rules.json` 的 `rules[]`，`id` 以 `pkg.` 开头，或 `pathGlobs` 里写死了某个包路径 | 加一行 JSON | 只有这个应用才有的布局（微信 `MicroMsg/<hash>/xlog`、MT `mcp/<随机ID>`、荣耀主题 `files/Download/Honor/Themes`） |
| ④ 通用规则 | 同上，`id` 以 `g.` / `sys.` 开头，靠 `dirNames` / `extensions` / `fileNamePatterns` | 加词表即可，不动代码 | SDK 拉出来的东西只认目录名/扩展名/文件名（`.apolloCache`、`tdata_v9`、`*.log.[0-9]*`），**装到任何应用身上都成立** |

规则间排序（`RuleMatcher.ordered`）：`packages` 非空优先 → `specificity` 降序 → `pathGlobs` 数量降序 → `id`。
同一条规则内部各维度 **AND**，多条规则之间 **第一条命中即胜出**。目录命中后其子树不再逐项列出（浅层优先）。

## 二、当前实测分布（109.45GB）

| 层 | 条数 | 命中体积 | 命中项 |
|---|---:|---:|---:|
| ① 系统保护 | 17 DENY + 13 ALLOW | **28.15 GB** | 330 |
| ② 保留名单 | 8 条 `keep` | 0.02 GB | 83 |
| ③ 专有规则 | 18 条 | **10.83 GB** | 2,665 |
| ④ 通用规则 | 43 条 | **66.31 GB** | 12,703 |
| 未覆盖 | — | 4.14 GB | 330,000 |

未覆盖的 4.14GB 全部是**开发目录与用户自有文件**（本机 `project/HonorHook` 的 `.git`、`tools/android-sdk`、反编译产物、`.gradle` 之类），不是漏扫：它们既不该删也够不上「保留名单」（保留名单只列 `Android/data/*/files/**` 下的应用资源）。要收口有两条路：加 `keep` 条目，或写 L3 专有规则显式列出（推荐后者：用户能看见并按需勾选）。

单条规则体积 Top：`g.xhs_saved` 36.46GB（`Pictures/小红书`，L3 用户内容）· `g.log_files` 11.51GB · `g.dev_build_cache` 9.52GB（gradle 缓存，L3）· `pkg.honor.thememanager.download` 4.59GB · `g.local_tmp` 1.92GB · `g.cache` 1.84GB · `pkg.mt.mcp` 1.80GB。

## 三、增长模型

**新增通用规则**（最常见，覆盖新 SDK）：往对应规则加一个 dirName / extension / fileNamePattern 即可，不用重扫（索引里已有 `name` / `ext` / `path`，24h 内复用）。

**新增专有规则**（只有某应用才有的布局）：写一条 `pkg.*`，`packages` 必填（这是「专有」的机器判据），`pathGlobs` 指到具体路径，`specificity` 给 60。

**新增保护**：系统安全边界只进代码 `DENY`，并在 `CleanerCoreTest` 补断言；应用级保留才进 `keep`。**不要把 `keep` 当保护区用**——它不防误删系统文件，只是声明「这条路径不算垃圾」。

**新增后必过**（`.scratch/inv/` 里有可复用的离线审计脚本）：
1. 用 `audit.py` / `layer.py` 跑全量文件表，看该规则命中体积与项数是否符合预期；
2. 看 `未覆盖` 是否下降、`误伤清单` 是否新增（`docs/plans/2026-12-02-cleaner-coverage.md` 的裁定表）；
3. `tools/dev.sh test`（规则解析、优先级、保护区短路都有断言）；
4. `tools/dev.sh build` + 装机，真机扫描确认 UI 里出现预期项。

## 四、验收清单（一条新规则算「合格」的标准）

- [ ] `id` 命名落在 `pkg.` / `g.` / `sys.` / `shell.` 之一，且能看出对象（`pkg.honor.thememanager.download` 好过 `g.theme`）
- [ ] 至少一个匹配维度（`hasMatcher`）+ 一句话 `description`（写实测体积，方便下次复核）
- [ ] `level` 正确：L1 可再生（缩略图/缓存/日志）、L2 可重建（下载包/中间文件）、L3 用户内容或不可再生（照片视频/项目产物）
- [ ] 命中体积有实测数字，写进 `description` 或本文件的分布表
- [ ] 不会把应用聊天记录/数据库/`shared_prefs` 吃进来（`/data/data/*/databases|shared_prefs` 已被①保护）

## 规则的形式谱（2026-12-03，资产 2026-12-08.2 / 106 条）

「规则」在实现里是四层，不是一层：

| 层 | 存放 | 条数 | 作用 | 能否只改数据 |
|---|---|---|---|---|
| 硬保护 DENY/ALLOW | `ui/cleaner/CleanRules.kt` | 20 / 61 | 安全契约：先判 ALLOW 例外、再判 DENY，命中即不进候选 | ❌ 只进代码，单测钉住 |
| 保留 keep | `assets/clean_rules.json` 顶层 | 15 | 「有意保留」：命中即从结果里剔除、不展示不删 | ✅ 改 JSON |
| 清理规则 rules | `assets/clean_rules.json` | 106 | 真正扩展名/路径/目录名判定 | ✅ 改 JSON（下次扫描生效） |
| 用户白名单 | `filesDir/toolbox/cleaner/user_keep.json` | 运行时 ≤500 | 用户自己「这个别动」，实时生效 | ✅ 应用内操作 |

规则条目的书写形式（按匹配维度组合，同一条内各维度 AND、条与条之间 OR）：

| 形式 | 条数 | 例子 |
|---|---|---|
| 纯路径 glob（`pathGlobs`） | 72 | `sys.dropbox`=`/data/system/dropbox/**`、`pkg.wechat.micromsg` |
| 纯目录名（任意深度，按整子树命中） | 16 | `g.cache`（cache/Cache/.cache…）、`g.sdk_pangle` |
| 目录名 + 作用域 glob | 4 | `g.cache`/`g.code_cache`/`g.crash_whole`/`g.app_log_dirs` |
| 文件名 glob（`fileNamePatterns`） | 4 | `g.junk_names`（`~$*`、`Thumbs.db`…）、`g.txn_files` |
| 扩展名（`extensions`，可限路径） | 3 + 3 | `g.log_files`、`g.tmp_files`、`g.apk_download_leftover` |
| 路径 + 隐藏名（`hiddenName`） | 2 | `g.sdcard_hidden`、`g.app_dot_files` |
| 路径 + 空文件（`emptyFile`） | 1 | `g.sdcard_zero_file` |
| 纯空目录（`isEmpty`） | 1 | `g.empty_dir` |
| 体积门槛（`minSizeBytes` 附加） | 3 | `g.big_file`（>200MB）、`g.archive` |

按作者意图分工：系统残留 `sys.*` / 应用私域通用目录名 `g.cache|code_cache|app_log_dirs` / 第三方 SDK 特征名 `g.sdk_*`（穿山甲、友盟、TBS、Glide、WebView、高德、Sandbox）/ 应用专属布局 `pkg.*`（25 条带 `packages`）/ 按状态（事务残留、半截下载、journal、隐藏文件）/ 用户内容（L3）。

**为什么有些规则写了却不生效**：一条规则必须同时满足「有匹配维度」「通过 `hasMatcher()`」「未被保护区短路」「排序赢过同路径的其它规则」。2026-12-03 的审计正是因为这个语义吃了两个亏：`dirNames`+`pathGlobs` 混写是 AND（把 10 个特征名锁死在 1 个 glob 里）；以及同扩展名规则被高 spec 邻居完全遮蔽（6 条死规则）。
