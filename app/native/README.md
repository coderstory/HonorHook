# app/native — GhostLock 原生载荷源码（迁移自上游 dada-cve-AN00）

2026-11-29 用户指令「源码复制过来 / 我让你迁移代码」：把上游 `dada-cve-AN00`
的 C/C++ 载荷工程整棵搬进本仓，供后续适配新内核时重新编译。

## 内容
- `core/`：上游 `app/src/core`（991K）逐字复制，未改动。
  - `core/main.cpp`：载荷入口（`--run` / `--check` / `--check-slide` / `--verify-fields` 等）。
  - `core/kernel/target.h`：内核偏移/符号选择（`TARGET_CONFIG`，运行时按 `uname -r` 选）。
  - `core/profile/`、`core/route/`、`core/memory/`、`core/race/`、`core/tests/`：上游原样。
- `Makefile` / `CMakeLists.txt`：上游 `app/src/` 的两份构建入口，逐字复制。
  `CMakeLists.txt` 只给 CLion 做语法/补全用；真正出产物的是 `Makefile`。

## payloads/（CVE-2026-98260 载荷源码）
- `payloads/98260/cve-2026-98260.c` + `tls64.c`：上游 `kernel/` 逐字复制（raw 版）。
  `tls64.c` 是给 Android 16+ ARM64 Bionic 补的 64 字节对齐 `.tdata`：static 程序的
  `PT_TLS p_align < 64` 会在 `main()` 之前 abort。
- `payloads/98260/upstream-build.sh`、`upstream-build-clean.sh`：上游两份构建脚本，逐字保留作参照。
- `payloads/build-98260.sh`：本仓统一入口，`bash app/native/payloads/build-98260.sh [raw]`
  或 `bash tools/dev.sh native-payload`。有 `ANDROID_NDK_HOME` ⇒ 按上游编 **static 非 PIE**；
  没有 ⇒ 回退 Termux clang **动态版**（只能对比/排错，**不要替换 APK 资产**）。
- `payloads/98260/cve-2026-98260-clean.src.c`：上游 `work/final-clean/` 版，**不可编译**
  —— 去 fake-cred 分支时留下孤立的 `} else if`（编译报 `expected identifier`）。本仓不修，
  也不猜上游当时怎么编出发布包的。
- 99491 的 `cve-2026-99491-exp`、98499 的 `cve-2026-98499-poc`：**上游仓里没有 C 源码**
  （`git ls-files` 只有编好的 ELF 和 profile/syms），只迁移了二进制；要重建得先拿到这两份源码。

## 漏洞载荷：仓库只存源码，构建时现编（2026-11-29）
用户口径原话：「源码里不要塞二进制」「必须从源码编译」。所以：

- 源码在 `app/third_party/`：`cve-2026-98260/{build.sh,cve-2026-98260-uid0.c,tls64.c}`、
  `CVE-2026-99491-AokiShinshi/{src,assets}`（exp/ko_patch/ksu_boot + profile/syms 文本表）、
  `CVE-2026-98499/src/poc.c`。
- 构建入口 `tools/ghostlock-payloads.sh`（`bash tools/dev.sh payloads`）：有 `ANDROID_NDK_HOME`
  走 NDK（98260 = static + non-PIE + strip，照上游 build.sh）；本机 Termux 没有 `libc.a`
  ⇒ 用本机 clang 编动态 PIE 版。产物落 `app/app/build/generated/ghostlockAssets/`（不入库）。
- `app/app/build.gradle.kts` 用 `sourceSets["main"].assets.srcDir(build/generated/ghostlockAssets)`
  把它挂成额外 assets 源 ⇒ APK 里的 `assets/cve98260|cve98499|cve99491-aoki/` 全部来自现编。
- `tools/dev.sh build` 会先跑载荷编译再打包；CI（`.github/workflows/ci.yml` 的
  「Build exploit payloads from source」步骤）用 runner 自带 NDK 编，找不到 NDK 直接失败，
  避免载荷静默为空。

## 编译（不在本机做）
上游用 NDK clang 直接编 arm64 静态可执行文件：

```bash
NDK_ROOT=$ANDROID_NDK_HOME make -C app/native all        # 产物 app/native/build/.../ghostlock
NDK_ROOT=$ANDROID_NDK_HOME make -C app/native TARGET_CONFIG=kernel/target.h all
```

**本机（arm64 Termux）编不了**：NDK 只发 `toolchains/llvm/prebuilt/linux-x86_64`（或
`darwin-x86_64`）的工具链二进制，arm64 宿主跑不起来；本仓 `tools/android-sdk/` 里也没有
NDK。要在 PC/CI 上编（x86_64 Linux / macOS），编完把产物按下面的映射放进 assets。

## 产物 → assets 映射（当前 APK 里用的是上游已编好的二进制）
| 产物 | 本仓资产 |
|---|---|
| `ghostlock`（98260 链，`-DZEROCRED` 构建变体） | `app/app/src/main/assets/ghostlock/cve98260/cve-2026-98260-zerocred` |
| 99491 载荷 `cve-2026-99491-exp` | `app/app/src/main/assets/ghostlock/cve99491-aoki/cve-2026-99491-exp` |
| 99491 profile（`core/profile/` 生成的扁平表） | `app/app/src/main/assets/ghostlock/cve99491-aoki/profile` |
| ko 符号表 `syms.txt` | `app/app/src/main/assets/ghostlock/cve99491-aoki/syms.txt` |
| 98499 slide leak `cve-2026-98499-poc` | `app/app/src/main/assets/ghostlock/cve98499/cve-2026-98499-poc` |

## 适配新内核的做法
1. 在 PC 上按目标内核准备好 `core/kernel/target.h`（或上游的 `kernel/6.6.xxx-aak.conf` 变体）与 ko 符号表；
2. `make` 出新的载荷 / profile / syms；
3. 覆盖上表里的 5 个资产文件，重新 `tools/dev.sh build`；
4. Kotlin 侧不用改（两条链的内核数据都只在资产里，见
   `app/app/src/main/kotlin/top/honorhook/tools/ghostlock/shizuku/GhostlockUserService.kt` 类头注释）。
