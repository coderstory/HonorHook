#!/usr/bin/env bash
# HonorHook 开发/调试统一入口
# 目的：所有命令固化于此，禁止在会话里手工拼接 gradle/adb 命令。
# 用法：tools/dev.sh <子命令>
# 结构（2026-10-23 拆分）：本文件 = 入口 + 命令路由 + 跨平台通用逻辑；
#       平台工具链解析拆到 dev-env-{macos,linux,windows}.sh（按 uname 选一加载）。
# 适配层契约（每个 dev-env-*.sh 必须产出，公共段依赖）：
#   JAVA_HOME / ANDROID_SDK_LOCAL / ADB / JADX / AAPT2（可空，公共段兜底）
#   PLATFORM_JADX_JAVA_OPTS（jadx JVM 参数）、PLATFORM_JADX_ARGS（jadx CLI 参数）
#   PLATFORM_PATH_PREPEND（冒号分隔，追加到 PATH 前部）
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
ROOT="$(cd "$SCRIPT_DIR/.." && pwd)"

# ---- 平台判定与适配层加载 ----
case "$(uname -s)" in
  Darwin)               _PLATFORM=macos ;;
  MINGW*|MSYS*|CYGWIN*) _PLATFORM=windows ;;
  *)                    _PLATFORM=linux ;;   # Linux + Termux/DSH 同层，内部再按 $PREFIX 分支
esac
# shellcheck disable=SC1090
. "$SCRIPT_DIR/dev-env-$_PLATFORM.sh"

# ---- Android SDK：适配层给了 ANDROID_SDK_LOCAL，这里统一导出 ----
export ANDROID_HOME="$ANDROID_SDK_LOCAL"
export ANDROID_SDK_ROOT="$ANDROID_HOME"

# ---- 逆向工具链（decompile/jadx/aapt2 子命令用；找不到不报错，用时才 require）----
APKTOOL="$ROOT/tools/apktool.jar"
JADX="${JADX:-}"
# build-tools 里取版本最高的一份（36.0.0 < 36.1.0 < 37.0.0 字典序即版本序）
AAPT2="${AAPT2:-}"
for c in "$ANDROID_HOME"/build-tools/*/aapt2 "$ANDROID_HOME"/build-tools/*/aapt2.exe; do
  if [ -x "$c" ]; then AAPT2="$c"; fi
done
[ -n "$AAPT2" ] || AAPT2="$(command -v aapt2 || true)"   # Termux/DSH: aapt 包
# ---- PATH 暴露（让按 PATH 探测的工具/脚本认得出本项目的工具链）----
# 顺序：项目垫片 > jadx bundle > SDK build-tools（取最高版本，aapt2/apksigner/zipalign/dexdump）> JDK > platform-tools > 平台附加
PATH="$ROOT/tools/bin:$PATH"
[ -x "$ROOT/tools/jadx/bin/jadx" ] && PATH="$ROOT/tools/jadx/bin:$PATH"
BT=""
for d in "$ANDROID_HOME"/build-tools/*/; do [ -d "$d" ] && BT="${d%/}"; done
[ -n "$BT" ] && PATH="$BT:$PATH"
[ -x "$JAVA_HOME/bin/java" ] && PATH="$JAVA_HOME/bin:$PATH"
[ -d "$ROOT/tools/platform-tools" ] && PATH="$ROOT/tools/platform-tools:$PATH"
[ -n "$PLATFORM_PATH_PREPEND" ] && PATH="$PLATFORM_PATH_PREPEND:$PATH"
export PATH

# ---- Gradle/AAP 缓存收敛进 tools/（2026-10-23：别写进 $HOME 之外乱撒）----
export GRADLE_USER_HOME="$ROOT/tools/gradle-home"
export ANDROID_USER_HOME="$ROOT/tools/android-user"
mkdir -p "$GRADLE_USER_HOME" "$ANDROID_USER_HOME"

GRADLEW="$ROOT/app/gradlew"
APK_DEBUG="$ROOT/app/app/build/outputs/apk/debug/app-debug.apk"
APK_RELEASE="$ROOT/app/app/build/outputs/apk/release/app-release.apk"
LOG_TAG="HonorHook"
LOG_OUT="$ROOT/.buildtmp"

die()  { echo "ERROR: $*" >&2; exit 1; }
info() { echo "==> $*"; }
# warn 走 stderr 不退出：诊断类子命令「查无结果」属正常分支，不能像 die 一样杀脚本
warn() { echo "WARN: $*" >&2; }
# 落盘文件名统一：类型_YYYYMMDD-HHMMSS，便于按时间与类型辨识归档
stamp() { date +%Y%m%d-%H%M%S; }

require() { [ -x "$1" ] || [ -f "$1" ] || die "缺少文件: $1（工具链未就位？）"; }

# ---- 设备执行后端（2026-11-07 on-device 会话沉淀）----
# 同一批子命令要吃两种形态：
#   host      —— dev-env 解析出真实 adb 可执行文件
#   on-device —— 本机就是目标机（DSH/Termux），没有 adb 二进制，但有 su
# 判据只认「ADB 是真实可执行文件」：dev-env-linux 在无 adb 机器上回落字面量 "adb"，
# 那是占位不是工具——直接 require 会在不相干的地方炸。
have_adb() { [ -n "${ADB:-}" ] && [ -x "${ADB:-}" ]; }

# 设备侧普通命令（host: adb shell / on-device: 本地 bash）
dev_sh() {
  if have_adb; then "$ADB" shell "$1"; else bash -c "$1"; fi
}

# 设备侧 root 命令（host: adb shell su 0 / on-device: 本地 su -c）
# 注意：lspctl 只认 ADB root shell（本机 su 直跑报 "developer commands are only allowed
# from an ADB root shell"）⇒ enable-cli / enable-module 无法在 on-device 形态工作，属已知边界。
dev_root() {
  if have_adb; then "$ADB" shell "su 0 sh -c \"$1\""; else su -c "$1"; fi
}

# ---- 屏幕是否「亮着且已解锁」（荣耀包安装器的硬前置）----
# 2026-11-25 实证：锁屏/息屏时 `cmd package install` 起的 PackageInstallerActivity 一启动就被判
# `[PackageInstallerActivity_]ADB block reject because activity go paused.`，框架随即把会话销毁成
# `Failure [INSTALL_FAILED_ABORTED: User rejected permissions]`——看着像权限问题，其实只是屏幕没解锁。
# 参数 = 最长等待秒数（省略 = 只查一次）；输出 YES / NO。
install_unlocked() {
  local wait_s="${1:-0}"
  dev_root "i=0; while :; do l=\$(dumpsys window | grep -m1 -o \"mDreamingLockscreen=[a-z]*\"); w=\$(dumpsys power | grep -m1 -o \"mWakefulness=[A-Za-z]*\"); if [ \"\$l\" = \"mDreamingLockscreen=false\" ] && [ \"\$w\" = \"mWakefulness=Awake\" ]; then echo YES; exit 0; fi; [ \$i -ge ${wait_s} ] && { echo NO; exit 1; }; input keyevent KEYCODE_WAKEUP >/dev/null 2>&1; sleep 2; i=\$((i+1)); done" 2>/dev/null | tr -d '\r' | tail -1
}

# ---- 安装确认弹窗代点（install / install-root 共用；T-1，2026-10-14）----
# 场景：荣耀 ROM 对 `adb install` 与 root `pm install` 都弹确认（纯净模式 / USB 安装管控），
# 两段式（先「继续 / 仍要安装」，再「继续安装 / 确定」）；实测按钮文本出现过：
# 继续 / 继续安装 / 仍要安装 / 确定 / 安装 / 允许。
# 纪律：坐标禁写死（真机实测出现过 901,2519 与 919,2575 两种）⇒ 一律从 uiautomator dump 的 bounds 现算中心点。
# 解析用解释器：HONORHOOK_PYTHON 覆盖 > 工程 venv > PATH 探测链（d5：原裸 python3 在无 python3 PATH 的机器上挂）
pick_python() {
  local c
  if [ -n "${HONORHOOK_PYTHON:-}" ] && [ -x "${HONORHOOK_PYTHON}" ]; then printf '%s\n' "$HONORHOOK_PYTHON"; return 0; fi
  # 候选必须真实跑通才算数：Windows 商店的 python3 stub 可执行但只会打印「Python was not found」
  for c in "$ROOT/.venv/bin/python" "$ROOT/.venv/Scripts/python.exe" \
           "$(command -v python3 || true)" "$(command -v python || true)" "$(command -v py || true)"; do
    if [ -n "$c" ] && [ -x "$c" ] && "$c" -c 'pass' >/dev/null 2>&1; then
      printf '%s\n' "$c"; return 0
    fi
  done
  return 1
}

# 单轮：dump UI 层级 → 按文本匹配弹窗按钮 → 打印中心点 "x y"（未匹配打印空行）。
# uiautomator dump 走文件再 cat（/dev/tty 直排在安装弹窗上常返回空，2026-10-12 实证）。
# 恒返回 0：未匹配与设备侧报错都属正常分支，不能借 set -e 把调用方带走。
find_install_confirm_xy() {
  local parser="$1" xy=""
  "$ADB" shell uiautomator dump /sdcard/hh_dlg.xml >/dev/null 2>&1 || true
  xy="$("$ADB" shell cat /sdcard/hh_dlg.xml 2>/dev/null | tr -d '\r' | "$parser" -c '
# 2026-10-14 修正（旧版恒不匹配 = 静默 no-op，install/install-root 都没真点过）：
# 原来写 r"…\\[(\\d+)…" —— raw 串里 \\[ 是「字面反斜杠 + 字符类」，永远匹配不上 dump 的
# bounds="[x,y][x,y]"；且要求 text→clickable→bounds 三段相邻。改为逐 <node> 标签取属性，顺序无关。
import sys, re
xml = sys.stdin.read()
for tag in re.findall("<node[^>]*>", xml):
    if "clickable=\"true\"" not in tag:
        continue
    mt = re.search("text=\"([^\"]*)\"", tag)
    if not mt or mt.group(1) not in ("继续", "继续安装", "仍要安装", "确定", "安装", "允许"):
        continue
    mb = re.search("bounds=\"\\[(\\d+),(\\d+)\\]\\[(\\d+),(\\d+)\\]\"", tag)
    if not mb:
        continue
    x1, y1, x2, y2 = (int(v) for v in mb.groups())
    print((x1 + x2) // 2, (y1 + y2) // 2)
    break' 2>/dev/null || true)"
  printf '%s\n' "$xy"
}

# 轮询点安装确认弹窗：每轮间隔 1s，最多 <轮数> 轮（超时上限——弹窗没出现不死等）；
# 两段式弹窗要连点，故命中后不提前收工。返回 0 = 点中过；1 = 全程未匹配（ROM 未弹窗，属正常分支）。
# 非零返回是常规分支：调用方必须用 `|| true` / `|| warn` 接住，别让 set -e 带走脚本。
tap_install_confirm() {
  local parser="$1" rounds="${2:-18}" i=0 xy="" taps=0
  while [ "$i" -lt "$rounds" ]; do
    i=$((i + 1))
    sleep 1
    xy="$(find_install_confirm_xy "$parser")"
    if [ -n "$xy" ]; then
      info "点安装确认: ${xy}（第 ${i} 轮）"
      # shellcheck disable=SC2086  # xy 形如 "x y" = 两个参数，故意不加引号
      "$ADB" shell input tap $xy >/dev/null 2>&1 || true
      taps=$((taps + 1))
    fi
  done
  if [ "$taps" -eq 0 ]; then
    warn "${rounds} 轮内未匹配到安装确认弹窗按钮（ROM 未弹窗 / 已被确认 / 按钮文本变更）"
    return 1
  fi
  return 0
}

# ---- on-device 工具链自愈（2026-11-07）----
# 重建「必须可执行、且只存在于 $PREFIX」的两件：JDK 21 与 aapt2。
# 为什么不能放进 tools/（本项目其余工具都在那）：/storage 挂 noexec **且禁止建软链**——
#   ln -s 直接 Permission denied，二进制复制进去 chmod 755 也照样 Permission denied（aapt2 实测）；
#   AGP 又必须 exec 这个二进制（它不读 PATH，只认 android.aapt2FromMavenOverride）。
# 为什么用 deb 解包而不是 pkg/apt install：源里 deb 是 com.termux 前缀，dpkg 前端必然失败
#   （报 "expected programs not found in PATH"，误导性）。搬迁可行的前提见各二进制 RUNPATH。
# 判据是「真跑起来」而不是「文件在不在」：java -version / jlink --version / aapt2 version 三者都要出结果。
# 实录与依赖细节：tools/ONDEVICE_TOOLCHAIN.md §2026-11-07 两节。
bootstrap_env() {
  local mode="${1:-}"
  case "$mode" in --check|--force|"") ;; *) die "env-bootstrap 参数只认 --check / --force" ;; esac
  [ -n "${PREFIX:-}" ] || die "env-bootstrap 仅用于 on-device Termux/DSH（\$PREFIX 未设置）；桌面机请用系统包管理器"
  case "$PREFIX" in */com.termux|*/com.dsharnessmobile.shell|*/com.termux/*|*/com.dsharnessmobile.shell/*) ;; *) die "env-bootstrap 仅用于 Termux 系前缀，当前 ${PREFIX}" ;; esac

  local jdk="$PREFIX/lib/jvm/java-21-openjdk"
  local work="$PREFIX/tmp/honorhook-bootstrap"
  local override="$GRADLE_USER_HOME/gradle.properties"
  local want_aapt2="$PREFIX/bin/aapt2"
  local rc=0
  mkdir -p "$work"

  # apt-cache 在本机不可用（缺 com.termux 的 apt.conf.d），apt-get download 仍可用
  _deb() {   # $1 包名 → 确保 $work/<pkg>_*.deb 存在（已下过就复用）
    ls "$work"/"$1"_*.deb >/dev/null 2>&1 && return 0
    ( cd "$work" && apt-get download "$1" ) >/dev/null 2>&1 || return 1
    ls "$work"/"$1"_*.deb >/dev/null 2>&1
  }
  _x() {     # $1 包名 → 解包到 $work/x/<pkg>，回显包内 usr/ 根（写死的 com.termux 前缀就在这里剥掉）
    local d="$work/x/$1" u="$work/x/$1/data/data/com.termux/files/usr" f
    if [ ! -d "$u" ]; then
      f=$(ls "$work"/"$1"_*.deb 2>/dev/null | head -1)
      [ -n "$f" ] || return 1
      mkdir -p "$d"
      dpkg-deb -x "$f" "$d" >/dev/null 2>&1 || return 1
    fi
    [ -d "$u" ] || return 1
    printf '%s\n' "$u"
  }

  # ---- 1. JDK 21 ----
  [ "$mode" = --force ] && rm -rf "$jdk"
  if [ -x "$jdk/bin/jlink" ] && "$jdk/bin/java" -version >/dev/null 2>&1; then
    info "JDK OK: $("$jdk/bin/java" -version 2>&1 | grep -v '^Picked up' | head -1)"
  elif [ "$mode" = --check ]; then
    warn "JDK 缺失/不可用: $jdk"; rc=1
  else
    info "重建 JDK 21（deb 解包搬迁，下载约 106MB）"
    _deb openjdk-21 || die "下载 openjdk-21 失败（检查网络 / 镜像）"
    local u p du
    u=$(_x openjdk-21) || die "解包 openjdk-21 失败"
    mkdir -p "$PREFIX/lib/jvm"
    rm -rf "$jdk"
    cp -a "$u/lib/jvm/java-21-openjdk" "$PREFIX/lib/jvm/" || die "复制 JDK 目录失败"
    # libjvm.so 的运行时依赖：缺 libandroid-shmem.so 时 java 直接 "dl failure ... libjvm.so"
    for p in libandroid-shmem libandroid-sysv-semaphore libandroid-spawn; do
      if _deb "$p"; then
        du=$(_x "$p") && find "$du/lib" -name '*.so*' -exec cp -f {} "$PREFIX/lib/" \;
      else
        warn "下载 $p 失败（JDK 可能起不来）"
      fi
    done
    if [ -x "$jdk/bin/jlink" ] && "$jdk/bin/java" -version >/dev/null 2>&1; then
      info "JDK OK: $("$jdk/bin/java" -version 2>&1 | grep -v '^Picked up' | head -1)"
    else
      die "JDK 重建后仍不可用（对照 tools/ONDEVICE_TOOLCHAIN.md §JDK 重建实录）"
    fi
  fi

  # ---- 2. aapt2 ----
  [ "$mode" = --force ] && rm -f "$want_aapt2"
  if [ -x "$want_aapt2" ] && "$want_aapt2" version >/dev/null 2>&1; then
    info "aapt2 OK: $("$want_aapt2" version 2>&1 | head -1)"
  elif [ "$mode" = --check ]; then
    warn "aapt2 缺失/不可执行: $want_aapt2（build-tools 里那份是 x86-64，用不了）"; rc=1
  else
    info "重建 aapt2（Termux aapt2 包 + fmt/libpng/libprotobuf/abseil-cpp）"
    local p u f b n=0
    for p in aapt2 fmt libpng libprotobuf abseil-cpp; do
      _deb "$p" || die "下载 $p 失败（检查网络 / 镜像）"
    done
    u=$(_x aapt2) || die "解包 aapt2 失败"
    install -m 755 "$u/bin/aapt2" "$want_aapt2" || die "安装 aapt2 到 $want_aapt2 失败"
    # 依赖 .so 只补 $PREFIX/lib 里没有的（别覆盖既有 libc++/libz 等同名库）
    for p in fmt libpng libprotobuf abseil-cpp; do
      u=$(_x "$p") || continue
      for f in "$u"/lib/lib*.so "$u"/lib/lib*.so.*; do
        [ -e "$f" ] || continue
        b=$(basename "$f")
        if [ ! -e "$PREFIX/lib/$b" ]; then
          cp -f "$f" "$PREFIX/lib/$b" && n=$((n + 1))
        fi
      done
    done
    info "补齐 aapt2 依赖 .so: ${n} 个"
    if [ -x "$want_aapt2" ] && "$want_aapt2" version >/dev/null 2>&1; then
      info "aapt2 OK: $("$want_aapt2" version 2>&1 | head -1)"
    else
      die "aapt2 重建后仍不可用：用 readelf -d $want_aapt2 | grep NEEDED 逐个查缺哪些 .so（别信 ldd）"
    fi
  fi

  # ---- 3. AGP 只认 android.aapt2FromMavenOverride（不读 PATH）⇒ 装好还得让它知道 ----
  # 该文件在 tools/gradle-home/（gitignored）：属本机状态，不入库
  if grep -q '^android\.aapt2FromMavenOverride=' "$override" 2>/dev/null; then
    local cur
    cur=$(grep '^android\.aapt2FromMavenOverride=' "$override" | tail -1 | cut -d= -f2-)
    if [ "$cur" != "$want_aapt2" ]; then
      sed -i.hh "s|^android\.aapt2FromMavenOverride=.*|android.aapt2FromMavenOverride=$want_aapt2|" "$override" \
        && rm -f "$override.hh"
      info "gradle.properties: aapt2 覆盖路径 → $want_aapt2"
    fi
  elif [ "$mode" != --check ]; then
    mkdir -p "$(dirname "$override")"
    {
      printf '\n# on-device：AGP 自带 aapt2 是 glibc/x86-64，bionic 上跑不了 → 指向 $PREFIX 里的 Termux aapt2\n'
      printf '# 维护入口：bash tools/dev.sh env-bootstrap（2026-11-07）\n'
      printf 'android.aapt2FromMavenOverride=%s\n' "$want_aapt2"
    } >>"$override"
    info "gradle.properties: 写入 aapt2 覆盖路径 → $want_aapt2"
  fi

  # ---- 4. python3：只体检不重建 ----
  # 它是 DSH/Termux 前缀自带件，sys.prefix 编译期写死 com.termux 路径，deb 搬迁会半残（拿不到 stdlib）
  if command -v python3 >/dev/null 2>&1; then
    info "python3 OK: $(python3 -V 2>&1) @ $(command -v python3)"
  else
    warn "python3 缺失：属 DSH/Termux 前缀自带件，deb 搬迁修不了（sys.prefix 写死）→ 需重装 DSH/Termux"
    rc=1
  fi

  if [ "$mode" = --check ]; then
    [ "$rc" -eq 0 ] && info "体检通过：JDK 21 / aapt2 / python3 齐备" || warn "体检发现问题（见上）"
  else
    info "完成；接着跑 bash tools/dev.sh env 看解析结果（或直接 bash tools/dev.sh build）"
  fi
  return "$rc"
}

case "${1:-help}" in

  help|"")
    cat <<'EOF'
HonorHook 开发工具

环境要求：JDK 21 / adb / python3 由 tools/ 或本机安装提供，缺失时脚本自行兜底；
平台工具链解析见 dev-env-{macos,linux,windows}.sh（按 uname 自动加载）

子命令：
  build            编译 debug APK
  build-release    编译 release APK（混淆+收缩）
  native [目标...] 编译 GhostLock 原生管线（app/native；默认 all，产物 app/build/native/ghostlock）
  payloads         从 app/third_party 源码现编三个漏洞载荷（98260/99491/98499 → build/generated）
  install          安装 debug APK 到已连接设备（-r 覆盖；自动点 ROM 安装确认弹窗）
  install-release  安装 release APK
  install-apk <apk...>    安装任意 APK 文件（-r 覆盖保数据，自动点 ROM 安装弹窗）
  install-local [apk]     本机静默覆盖安装（on-device：中转 /data/local/tmp；缺省装 debug APK）
  stop-app <pkg...>       强杀进程（on-device 走 su kill -9；host 走 su 0 kill -9）
  hook-status [前缀]      各 hook 最近一次 installed N/M 汇总（可选按 hook 名前缀过滤）
  app-version <pkg...>    已安装应用 versionName 一览
  lsposed-state [pkg]     LSPosed 里本模块的启用态 + 作用域清单
  versions [过滤词...]    宿主版本适配体检（实装 vs FeatureCatalog；OTA 后先跑这条）
  enable-module    重装后重新启用 LSPosed 模块（lspctl CLI 通道，含作用域进程强停）
  deploy-release   一键全流程：build-release + install-release + enable-module
  connect <ip[:port]> 无线 adb 连接（省端口默认 5555）
  devices          列出已连接设备与授权状态
  launch           冷启动模块 App（主 Activity）
  log              实时日志：宿主阻断 + HonorHook tag
  log-hook         实时日志：仅 HonorHook tag（hook 侧 installed N/M 判据）
  log-tag          一次性 dump：TAG=HonorHook 的全部缓冲
  log-grep         全量缓冲按内容匹配 HonorHook / lspd / LSPosed（无视 tag）
  grep-log <正则>   按正则过滤当前 logcat 缓冲
  grep-logd <正则>  按正则过滤全 buffer（-b all）
  modlog [tag] [行数]   LSPosed 框架日志中匹配 tag 的最后 N 行（默认 HonorHook / 60）
  modlog-grep <pattern> [行数]   模式查最新 lspd 模块日志（当天日志可能在旧日期文件里——ls -t 取正在写的）
  anchor-adapt <pkg别名>   通用版本适配自动化：锚点搜索+签名核对 → 坐标草稿（tools/anchor_adapt.py；别名 xhs/appmarket/installer/sysmgr/theme）
  xhs-adapt [apk路径]      小红书适配别名 = anchor-adapt xhs
  xhs-judge               小红书保存链路判据三件套（模块日志 + MediaStore 近5min + 落盘目录）
  lspd-log         LSPosed 框架日志目录与最近内容（模块未被加载时先看这里）
  crash            抓取崩溃堆栈（一次性 dump，不阻塞）
  logcrash         读崩溃缓冲区（-b crash）头部
  diag-start       清 logcat 后启动目标并抓首轮诊断
  diag-module      模块自检三步：包安装 / 宿主进程存活 / LSPosed 模块记录
  diag-capture     收集 [diag] 取证日志并按 tag 分组
  wait-hook        清空日志后轮询等待 installed 判据（最长 3 分钟）
  hook-test        清日志 → 强停并拉起主题商店 → 抓挂载判据
  relaunch <pkg>   强停指定包并冷启动，随后抓 installed 判据（验证指定宿主的挂载）
  meminfo <pkg>... 宿主进程内存取数原语：Native Heap / TOTAL PSS / 线程数（注入前后对照流程见 docs/perf-baseline.md）
  logcat           原始全量 logcat dump（最近缓冲）
  clear-log        清空设备 logcat 缓冲
  log-file         拉取 hook 侧判据日志文件 honorhook.log
  scopes           打印模块声明的作用域清单
  targets          打印代码里注册的目标包名
  shot             截屏到 .buildtmp/shot_*.png
  ui               UI 层级 dump（含文本/描述节点），定位界面元素用
  viewdump         当前前台 Activity / 焦点窗口
  tap <x> <y>      点击屏幕坐标
  swipe <x1> <y1> <x2> <y2> [ms]   滑动
  text <文本>      输入文本
  key <keycode>    发送按键（4=返回 3=Home）
  launch-theme     冷启动主题商店（宿主，触发 hook）并 dump 栈顶
  top              当前前台/栈顶 Activity + 本模块包存活状态
  size             debug/release APK 体积与最大成分
  dexstat          release classes.dex 按顶层包统计类数
  test             运行 JVM 单元测试（表驱动决策回归）
  test-one <全名...>       定向 JVM 单测（--tests 逐个透传；on-device /storage noexec，须走 bash 起 gradlew）
  verify           一键：编译 → 安装 → 启动 → 抓判据日志
  clean            清理 Gradle 构建产物
  env              打印工具链解析结果（java/adb/apktool/jadx/aapt2/python 都在哪，先跑这个）
  env-bootstrap [--check|--force]  重建 on-device 前缀里的 JDK21 + aapt2（环境重置后跑；--check 只体检）
  decompile <apk> [名称]   apktool 反编译 → system-files/<名称>-apktool（smali + 明文 manifest + res）
  jadx <apk> [名称]        jadx 反编译（--show-bad-code）→ system-files/<名称>-jadx
  aapt2 <参数...>          aapt2 透传（自动选 build-tools 里最高版本）
  apkinfo <apk>            aapt2 dump badging 摘要（包名/版本/权限）
  pull-apk <包名>          从设备拉取指定包的 APK（含 split）到 system-files/<包名>/
  pull-apk-local <包名>    本机直取 APK（su cp 经 /data/local/tmp 中转；无 adb 连接时用）
  wp-probe          拉取当前桌面壁纸视频 → 本地 ffprobe 量化（码率/fps/时长；W16 画质验证闭环）
  mt-mcp <list|call|raw>   MT 管理器 MCP 直连（tools/mt_mcp.py；call <tool> [json-args]）
  exec <命令...>           带本项目工具链环境（PATH/JAVA_HOME/ANDROID_HOME）执行任意命令
EOF
    ;;

  build)
    # 不 require jlink：debug 编译不需要，缺 jlink 的 JDK 也应能编 debug（release 才要）
    [ -x "$JAVA_HOME/bin/java" ] || die "JDK 不可用（${JAVA_HOME}）：先跑 bash tools/dev.sh env-bootstrap"
    require "$GRADLEW"
    info "先编漏洞载荷（app/third_party → build/generated）"
    bash "$ROOT/tools/ghostlock-payloads.sh"
    info "编译 debug APK（JAVA_HOME=${JAVA_HOME}）"
    (cd "$ROOT/app" && bash "$GRADLEW" :app:assembleDebug --console=plain)
    ls -lh "$APK_DEBUG"
    ;;

  native)
    # GhostLock 原生载荷（app/native/core，上游 dada-cve-AN00 逐字迁移）。踩坑见 app/native/README.md。
    # 两条本机铁律：① /storage 是 noexec ⇒ 链接/运行都要落到可执行目录；
    # ② LD_PRELOAD 的 termux-exec 会把 make 的 /bin/sh 改写成本机不存在的路径 ⇒ 显式 SHELL=/system/bin/sh；
    # ③ Termux 只有 libc++_shared.so，Makefile 默认的 -static-libstdc++ 会找不到 libc++_shared ⇒ 宿主是 Termux 时改 -L$PREFIX/lib。
    shift
    [ -f "$ROOT/app/native/Makefile" ] || die "缺 app/native/Makefile（上游源码未迁移？）"
    CXX_BIN="${NDK_CXX:-clang++}"
    command -v "$CXX_BIN" >/dev/null 2>&1 || die "找不到 $CXX_BIN：Termux 用 clang（pkg install clang），PC 用 NDK 的 aarch64-linux-android<API>-clang++"
    LDFLAGS_NATIVE="-fPIE -pie -pthread -flto"
    if [ -f "${PREFIX:-/nonexistent}/lib/libc++_shared.so" ]; then
      LDFLAGS_NATIVE="$LDFLAGS_NATIVE -L$PREFIX/lib"
    else
      LDFLAGS_NATIVE="$LDFLAGS_NATIVE -static-libstdc++"
    fi
    info "编译原生载荷（$CXX_BIN / API ${API:-24} / ${TARGET_CONFIG:-kernel/target.h}）"
    make -C "$ROOT/app/native" SHELL=/system/bin/sh \
      NDK_CC="${NDK_CC:-clang}" NDK_CXX="$CXX_BIN" \
      API="${API:-24}" TARGET_CONFIG="${TARGET_CONFIG:-kernel/target.h}" \
      LDFLAGS="$LDFLAGS_NATIVE" "${@:-all}"
    ls -lh "$ROOT/app/build/native/ghostlock"
    info "产物在 /storage（noexec）；要真跑先 cp 到 \$HOME 再 chmod 700"
    ;;

  payloads)
    # 「必须从源码编译」：仓库只存 app/third_party/ 的 C 源码，载荷在构建前现编。
    bash "$ROOT/tools/ghostlock-payloads.sh"
    ;;

  lspd-log)
    require "$ADB"
    info "LSPosed 框架自身日志目录（模块未被加载时看这里找原因）"
    "$ADB" shell su -c "ls -la /data/adb/lspd/log/ 2>/dev/null | head -10" 2>&1 | tr -d '\r'
    info "最近日志内容（含 HonorHook / error / module 关键字优先）"
    "$ADB" shell su -c "tail -n 200 /data/adb/lspd/log/*.log 2>/dev/null" 2>&1 | tr -d '\r' \
      | grep -iE "honorhook|error|fail|module|scope|init" | tail -30 || true
    ;;

  log-grep)
    require "$ADB"
    info "全量缓冲中按内容匹配 HonorHook / lspd / LSPosed（无视 tag）"
    "$ADB" logcat -d -v brief 2>/dev/null | tr -d '\r' \
      | grep -iE "honorhook|lspd|lsposed" | grep -viE "com\.hihonor" | tail -40 || true
    ;;

  log-tag)
    require "$ADB"
    info "一次性 dump：TAG=HonorHook 的全部缓冲"
    "$ADB" logcat -d -v brief "$LOG_TAG:*" '*:S' 2>/dev/null | tr -d '\r' | tail -80
    info "—— 缓冲内 HonorHook 行数：$("$ADB" logcat -d 2>/dev/null | grep -c "HonorHook" || echo 0)"
    ;;

  diag-module)
    require "$ADB"
    info "① 包是否安装"
    "$ADB" shell dumpsys package io.github.coderstory.honorhook 2>/dev/null | tr -d '\r' | grep -m2 -E "versionName|firstInstallTime" || echo "  未安装"
    info "② 主题商店进程是否存活"
    "$ADB" shell pidof com.hihonor.android.thememanager 2>/dev/null | tr -d '\r' || echo "  未运行（需打开主题商店触发挂载）"
    info "③ LSPosed 框架内的模块记录"
    "$ADB" shell su -c "ls /data/adb/lspd/config 2>/dev/null; echo '--- modules ---'; ls /data/adb/lspd/modules 2>/dev/null" 2>&1 | tr -d '\r' | head -12
    info "④ 全量日志中含 xposed/lsposed/HonorHook 的行（不按 tag 过滤，按内容匹配）"
    "$ADB" logcat -d -v brief 2>/dev/null | tr -d '\r' \
      | grep -iE "honorhook|lsposed|lspd|xposed" | grep -viE "com\.hihonor|HwTheme|honor\.android" | tail -25 || true
    ;;

  wait-hook)
    require "$ADB"
    info "清空日志后等待模块挂载判据（最长 3 分钟，每 5s 轮询一次）"
    "$ADB" logcat -c
    i=0
    while [ $i -lt 36 ]; do
      out="$("$ADB" shell su -c "grep -h 'HonorHook' /data/adb/lspd/log/modules_*.log 2>/dev/null" 2>&1 | tr -d '\r' || true)"
      if printf '%s' "$out" | grep -q "installed"; then
        info "捕获到挂载日志："
        printf '%s\n' "$out" | tail -40
        exit 0
      fi
      i=$((i + 1))
      sleep 5
    done
    info "3 分钟内未捕获 installed 判据 —— 可能模块未激活 / 作用域未勾选 / 主题商店进程未重启"
    info "当前 HonorHook 相关日志："
    "$ADB" logcat -d -v brief "$LOG_TAG:*" '*:S' 2>/dev/null | tr -d '\r' | tail -20
    ;;

  diag-capture)
    require "$ADB"
    mkdir -p "$LOG_OUT"
    out="$LOG_OUT/diag_$(stamp).log"
    info "收集 [diag] 取证日志 → $out"
    "$ADB" shell su -c "grep -h '\[diag\]' /data/adb/lspd/log/modules_*.log 2>/dev/null" 2>&1 | tr -d '\r' > "$out"
    info "共 $(wc -l < "$out") 行"
    info "按 tag 分组："
    grep -oE "\[diag\]\[[a-z-]+\]" "$out" | sort | uniq -c | sort -rn | head || true
    ;;

  dexstat)
    require "$APK_RELEASE"
    mkdir -p "$LOG_OUT/dex"
    unzip -o -q "$APK_RELEASE" classes.dex -d "$LOG_OUT/dex"
    DEXDUMP=""
    # 与 aapt2 同式：遍历 glob 取版本最高一份（ls | head -1 会取到最低版本，d9）
    for c in "$ANDROID_HOME"/build-tools/*/dexdump "$ANDROID_HOME"/build-tools/*/dexdump.exe; do
      if [ -x "$c" ]; then DEXDUMP="$c"; fi
    done
    [ -n "$DEXDUMP" ] || die "未找到 dexdump（build-tools 未安装？）"
    info "release classes.dex 内各类按顶层包统计："
    "$DEXDUMP" "$LOG_OUT/dex/classes.dex" 2>/dev/null \
      | grep -oE "'L[^']+'" | tr -d "'L" \
      | awk -F/ '{print $1}' | sort | uniq -c | sort -rn | head -15
    info "类总数：$("$DEXDUMP" "$LOG_OUT/dex/classes.dex" 2>/dev/null | grep -c "Class descriptor" || true)"
    ;;

  hook-test)
    require "$ADB"
    info "① 清空日志"
    "$ADB" logcat -c
    info "② 强制重启主题商店进程（触发 hook 挂载）"
    "$ADB" shell am force-stop com.hihonor.android.thememanager 2>/dev/null || true
    "$ADB" shell monkey -p com.hihonor.android.thememanager -c android.intent.category.LAUNCHER 1 \
      >/dev/null 2>&1 || true
    sleep 8
    info "③ 模块挂载判据（在 LSPosed 框架日志里，不在 logcat）"
    "$ADB" shell su -c "grep -h 'HonorHook' /data/adb/lspd/log/modules_*.log 2>/dev/null | tail -25" 2>&1 | tr -d '\r'
    ;;

  relaunch)
    require "$ADB"
    [ -n "$2" ] || die "用法：tools/dev.sh relaunch <包名>"
    pkg="$2"
    info "① 强停 ${pkg} 并冷启动（触发 hook 挂载）"
    "$ADB" shell am force-stop "$pkg" 2>/dev/null || true
    "$ADB" shell monkey -p "$pkg" -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1 || true
    sleep 8
    info "② 挂载判据（LSPosed 框架日志，过滤 ${pkg}）："
    "$ADB" shell su -c "grep -h 'HonorHook' /data/adb/lspd/log/modules_*.log 2>/dev/null | grep \"$pkg\" | tail -30" 2>&1 | tr -d '\r'
    ;;

  size)
    for apk in "$APK_DEBUG" "$APK_RELEASE"; do
      [ -f "$apk" ] || continue
      info "$(basename "$apk")：$(ls -lh "$apk" | awk '{print $5}')"
      unzip -l "$apk" 2>/dev/null | awk 'NR>3 && $1!="" {print $1, $4}' | sort -rn | head -8
      echo "  —— 合计（未压缩）: $(unzip -l "$apk" 2>/dev/null | awk '{s+=$1} END {printf "%.0f KB", s/1024}')"
    done
    ;;

  meminfo)
    # T6（P1-3 #11）挂载开销度量原语：只取数不下结论；注入前后对照流程见 docs/perf-baseline.md。
    # 线程数走 su——adb 无 root 读不了其他进程的 /proc/<pid>/task（SELinux 限制）。
    require "$ADB"
    [ -n "$2" ] || die "用法：tools/dev.sh meminfo <包名> [包名...]（进程须在运行，先 relaunch 拉起）"
    shift
    mkdir -p "$LOG_OUT"
    for pkg in "$@"; do
      pid="$("$ADB" shell pidof "$pkg" 2>/dev/null | tr -d '\r' | awk '{print $1}' || true)"
      if [ -z "$pid" ]; then
        warn "${pkg}：进程未运行（先 tools/dev.sh relaunch ${pkg} 冷启动）"
        continue
      fi
      out="$LOG_OUT/meminfo_${pkg}_$(stamp).txt"
      "$ADB" shell dumpsys meminfo "$pkg" 2>/dev/null | tr -d '\r' > "$out"
      info "${pkg} (pid ${pid}) —— 全量 dump 已落 ${out}"
      grep -E "Native Heap|TOTAL PSS" "$out" | head -4 || warn "未取到关键行，看全量 dump"
      threads="$("$ADB" shell su -c "ls /proc/${pid}/task | wc -l" 2>/dev/null | tr -d '\r' || true)"
      echo "线程数: ${threads:-未知}"
    done
    ;;

  build-release)
    [ -x "$JAVA_HOME/bin/jlink" ] || die "JDK 21（含 jlink）不可用（${JAVA_HOME}）：先跑 bash tools/dev.sh env-bootstrap"
    require "$GRADLEW"; require "$JAVA_HOME/bin/jlink"
    (cd "$ROOT/app" && bash "$GRADLEW" :app:assembleRelease --console=plain)
    ls -lh "$APK_RELEASE"
    ;;

  test)
    [ -x "$JAVA_HOME/bin/java" ] || die "JDK 不可用（${JAVA_HOME}）：先跑 bash tools/dev.sh env-bootstrap"
    require "$GRADLEW"
    info "运行 JVM 单元测试（:app:testDebugUnitTest）"
    (cd "$ROOT/app" && bash "$GRADLEW" :app:testDebugUnitTest --console=plain)
    ;;

  test-one)
    # 定向单测：与 test 同一环境守卫；on-device /storage noexec ⇒ 不能直接执行 gradlew
    # （exec ./app/gradlew 实测 exit 126），必须 bash 起脚本，模式经 --tests 数组透传
    [ -x "$JAVA_HOME/bin/java" ] || die "JDK 不可用（${JAVA_HOME}）：先跑 bash tools/dev.sh env-bootstrap"
    require "$GRADLEW"
    [ $# -ge 2 ] || die "用法: tools/dev.sh test-one <测试全名...>（如 top.honorhook.xposed.data.DecisionTablesTest）"
    shift
    targs=()
    for t in "$@"; do targs+=(--tests "$t"); done
    info "定向 JVM 单测（:app:testDebugUnitTest ${targs[*]}）"
    (cd "$ROOT/app" && bash "$GRADLEW" :app:testDebugUnitTest "${targs[@]}" --console=plain)
    ;;

  install)
    require "$ADB"; require "$APK_DEBUG"
    info "先卸载旧包（用户约定：每次安装前必须卸载，避免覆盖安装残留）"
    "$ADB" uninstall io.github.coderstory.honorhook 2>&1 | tr -d '\r' || true
    # ROM 安装确认弹窗代点（T-1）：弹窗期间 `adb install` 是阻塞的 ⇒ 后台轮询点弹窗、
    # 前台管道原样保留（输出与阻塞语义跟改造前一致）。缺 python3 时降级为纯 install（不 die）。
    PARSER="$(pick_python || true)"
    TAPPER=""
    if [ -n "$PARSER" ]; then
      tap_install_confirm "$PARSER" 60 &
      TAPPER=$!
    else
      warn "缺少 python3 → 跳过安装弹窗自动点击（ROM 弹窗需手动确认）"
    fi
    rc=0
    "$ADB" install "$APK_DEBUG" | tr -d '\r' || rc=$?
    if [ -n "$TAPPER" ]; then
      kill "$TAPPER" 2>/dev/null || true
      wait "$TAPPER" 2>/dev/null || true
    fi
    [ "$rc" -eq 0 ] || exit "$rc"
    info "校验已安装包版本："
    "$ADB" shell dumpsys package io.github.coderstory.honorhook 2>/dev/null | tr -d '\r' | grep -m1 versionName || true
    ;;

  install-apk)
    # 装任意 APK 文件（第三方 app 更新/新装）：-r 覆盖保数据——模块本体的「先卸载」约定不适用。
    # 复用 ROM 安装确认弹窗代点（tap_install_confirm）。用法: install-apk <apk...>
    require "$ADB"
    [ -n "${2:-}" ] || die "用法: tools/dev.sh install-apk <apk 路径...>"
    shift
    for apk_path in "$@"; do
      [ -f "$apk_path" ] || { warn "文件不存在，跳过: $apk_path"; continue; }
      info "安装: $(basename "$apk_path")"
      PARSER="$(pick_python || true)"
      TAPPER=""
      if [ -n "$PARSER" ]; then
        tap_install_confirm "$PARSER" 60 &
        TAPPER=$!
      fi
      rc=0
      "$ADB" install -r "$apk_path" | tr -d '\r' || rc=$?
      if [ -n "$TAPPER" ]; then
        kill "$TAPPER" 2>/dev/null || true
        wait "$TAPPER" 2>/dev/null || true
      fi
      if [ "$rc" -eq 0 ]; then
        info "OK: $(basename "$apk_path")"
      else
        warn "失败(rc=$rc): $(basename "$apk_path")"
      fi
    done
    ;;

  install-release)
    require "$ADB"; require "$APK_RELEASE"
    info "先卸载旧包（用户约定：每次安装前必须卸载）"
    "$ADB" uninstall io.github.coderstory.honorhook 2>&1 | tr -d '\r' || true
    # -g：设备侧确认弹窗会以 INSTALL_FAILED_ABORTED 打断纯 adb install（2026-10-11 实证）
    "$ADB" install -g "$APK_RELEASE" | tr -d '\r'
    info "校验已安装包版本："
    "$ADB" shell dumpsys package io.github.coderstory.honorhook 2>/dev/null | tr -d '\r' | grep -m1 versionName || true
    ;;

  enable-module)
    # 重装后重新启用模块 + 强停作用域进程（hook 必须强停重启才生效）。
    # 走 LSPosed 官方 CLI lspctl（/data/adb/modules/zygisk_lsposed/lspctl，2.2+ 自带），
    # 不再模拟点击——旧实现截屏取色+点通知，扰动通知栏/热点开关且依赖 Pillow，脆弱。
    LSPCTL="/data/adb/modules/zygisk_lsposed/lspctl"
    require "$ADB"
    "$ADB" shell "su 0 $LSPCTL module enable --user=0 io.github.coderstory.honorhook" 2>&1 | tr -d '\r'
    "$ADB" shell "su 0 $LSPCTL module show io.github.coderstory.honorhook" 2>&1 | tr -d '\r' | grep -E 'User'
    # 包名清单直接读 scope.list（单一事实源，跳过空行/注释行）——漏强停的宿主会出现
    # "部署报成功但该目标 hook 没生效"的假成功。
    # scope set 全量替换：卸载重装会抹掉作用域绑定（2026-10-13 实证，静态 scope 不会自动恢复），
    # 每次启用按 scope.list 重铺 = 幂等自愈。先按「本机已安装」过滤——lspctl scope set 遇到
    # 未安装包会整体报错（scope.list 里的包不必都装在当前设备）。
    SCOPE_PKGS="$(tr -d '\r' < "$ROOT/app/app/src/main/resources/META-INF/xposed/scope.list" | grep -vE '^[[:space:]]*(#|$)' || true)"
    [ -n "$SCOPE_PKGS" ] || die "scope.list 读取为空（$ROOT/app/app/src/main/resources/META-INF/xposed/scope.list）"
    INSTALLED="$("$ADB" shell pm list packages --user 0 2>/dev/null | tr -d '\r' | sed 's/^package://' | sort)"
    VALID="$(comm -12 <(printf '%s\n' "$INSTALLED") <(printf '%s\n' $SCOPE_PKGS | sort))"
    [ -n "$VALID" ] || die "scope.list 与已安装包无交集"
    "$ADB" shell "su 0 $LSPCTL scope set --user=0 io.github.coderstory.honorhook $(printf '%s ' $VALID)" 2>&1 | tr -d '\r' | tail -1
    for pkg in $VALID; do
      "$ADB" shell "am force-stop $pkg" >/dev/null 2>&1
    done
    info "作用域进程已强停（scope.list 全部 $(printf '%s\n' $SCOPE_PKGS | wc -l | tr -d ' ') 个包）"
    ;;

  deploy-release)
    # 全流程一键：编译 → 卸载重装 → lspctl 重新启用 → 清作用域进程
    "$0" build-release
    "$0" install-release
    sleep 4   # 等包管理器落盘（lspctl 直启用，无需等 LSPosed 通知）
    "$0" enable-module
    ;;

  # 无线 adb：dev.sh connect <ip[:port]>（省端口默认 5555）。连上后其余子命令照常（多设备时 adb 需 -s，见 devices 输出）
  connect)
    require "$ADB"
    [ -n "$2" ] || die "用法：tools/dev.sh connect <ip[:port]>"
    target="$2"
    case "$target" in *:*) ;; *) target="${target}:5555" ;; esac
    "$ADB" start-server >/dev/null 2>&1 || true
    info "连接 ${target}"
    "$ADB" connect "$target" | tr -d '\r'
    "$ADB" devices -l | tr -d '\r'
    ;;

  devices)
    require "$ADB"
    "$ADB" start-server >/dev/null 2>&1 || true
    "$ADB" devices -l | tr -d '\r'
    ;;

  # root 直装（su 0 pm install -r）+ 自动点 ROM 安装确认弹窗（荣耀安装器两段式：继续安装 → 确认）。
  # ROM 对 adb/su 安装都弹确认（纯净模式/USB 安装管控），本命令轮询 UI 找确认按钮代点，最多 ~20s。
  install-root)
    require "$ADB"
    APK="app/app/build/outputs/apk/release/app-release.apk"
    [ -f "$APK" ] || die "release APK 不存在，先 build-release"
    PARSER="$(pick_python)" || die "缺少 python3（install-root 安装弹窗解析需要）"
    "$ADB" push "$APK" /data/local/tmp/honorhook-install.apk >/dev/null 2>&1 || die "push 失败"
    "$ADB" shell "nohup su 0 sh -c 'pm install -r /data/local/tmp/honorhook-install.apk' >/dev/null 2>&1 &"
    # 点弹窗逻辑见公共函数（T-1，与 install 共用）；轮询上限 18s 与改造前一致，未匹配属正常分支
    tap_install_confirm "$PARSER" 18 || true
    "$ADB" shell dumpsys package io.github.coderstory.honorhook 2>/dev/null | tr -d '\r' | grep -m1 lastUpdateTime || echo "  未安装"
    "$ADB" shell rm -f /data/local/tmp/honorhook-install.apk >/dev/null 2>&1
    ;;

  install-local)
    # on-device 静默覆盖安装（2026-11-07 实证）：/storage 上的 APK root 也打不开（uid 0 无 sdcardfs
    # 通路），必须先中转 /data/local/tmp 再 `cmd package install`。host 形态等价 adb install -r。
    # 不点安装弹窗、不依赖 MT；装完 LSPosed 侧启用态不掉（install -r 语义）。
    apk="${2:-$ROOT/app/app/build/outputs/apk/debug/app-debug.apk}"
    [ -f "$apk" ] || die "APK 不存在: $apk（先 build / build-release）"
    if have_adb; then
      "$ADB" install -r "$apk" | tr -d '\r'
      exit 0
    fi
    info "on-device 静默安装: $(basename "$apk") ($(du -h "$apk" | cut -f1))"
    dev_root "cp '$apk' /data/local/tmp/honorhook-install.apk && chmod 644 /data/local/tmp/honorhook-install.apk" \
      || die "中转 /data/local/tmp 失败（su 不可用？）"
    # 前置判据 `mDreamingLockscreen` 在本 ROM 有假阳性（2026-11-25 实测：它报 false 时安装照样被判
    # `User rejected permissions`），所以只当软提示、不拦安装；真正的兜底是下面 ABORTED 分支的
    # 「等解锁 + 自动重试一次」。
    if [ "$(install_unlocked)" != "YES" ]; then
      info "屏幕锁定 → 先唤醒，等你解锁（最长 60s；荣耀安装器对锁屏/息屏的安装会话直接判 User rejected permissions）"
      install_unlocked 60 >/dev/null || warn "60s 内没等到解锁；先试装，失败会自动等你解锁再重试一次"
    else
      dev_root "input keyevent KEYCODE_WAKEUP >/dev/null 2>&1" || true
    fi
    OUT="$(dev_root "cmd package install -r -d /data/local/tmp/honorhook-install.apk" 2>&1 | tr -d '\r' || true)"
    printf '%s\n' "$OUT"
    case "$OUT" in
      *INSTALL_FAILED_ABORTED*)
        # 2026-11-25 实测：预检查与安装之间有竞态——屏幕正回锁、或有浮窗抢焦点，安装页都会一启动就
        # paused（PackageInstaller 日志 `ADB block reject because activity go paused.`）。与其让用户
        # 对着 User rejected permissions 发呆，这里再等一次解锁并自动重试一轮。
        warn "安装会话被荣耀安装器中止（屏幕锁着或被窗口抢焦点）；解锁后自动重试一次"
        if [ "$(install_unlocked 120)" = "YES" ]; then
          sleep 1
          OUT="$(dev_root "cmd package install -r -d /data/local/tmp/honorhook-install.apk" 2>&1 | tr -d '\r' || true)"
          printf '%s\n' "$OUT"
          case "$OUT" in
            *Success*) info "已安装；LSPosed 启用态不必重设（install -r 语义），宿主进程要重启才注入新代码" ;;
            *) die "重试仍失败：$OUT" ;;
          esac
        else
          die "屏幕仍锁定：解锁屏幕后再跑 tools/dev.sh install-local"
        fi ;;
      *Success*)
        info "已安装；LSPosed 启用态不必重设（install -r 语义），宿主进程要重启才注入新代码" ;;
    esac
    ;;

  stop-app)
    # 强杀宿主进程：改完 hook 要新进程才注入。**用 kill -9 而非 am force-stop**——本机壳侧
    # 策略拒 am force-stop（真实屏管控），root kill 不受影响；host 形态走 adb shell su 0。
    [ -n "${2:-}" ] || die "用法: tools/dev.sh stop-app <包名...>"
    shift
    for p in "$@"; do
      [[ "$p" =~ ^[A-Za-z0-9_.]+$ ]] || die "包名非法: $p"
      pids=$(dev_root "pidof $p" 2>/dev/null | tr -d '\r' || true)
      if [ -z "$pids" ]; then
        info "$p 未在运行"
        continue
      fi
      for pid in $pids; do dev_root "kill -9 $pid" >/dev/null 2>&1 || true; done
      info "$p (pid $(echo $pids | tr '\n' ' ')) 已 kill -9"
    done
    ;;

  hook-status)
    # 各 hook 最近一次 installed N/M 汇总（原先每次手写 python 解析日志，2026-11-07 并入本脚本）。
    # 可选参数：hook 名前缀过滤（如 XhsHook / MmsHook）。
    PAT="${2:-}"
    F="$(dev_root "ls -t /data/adb/lspd/log/modules_*.log 2>/dev/null" | tr -d '\r' | head -1 || true)"
    [ -n "$F" ] || die "取不到 lspd 模块日志（设备未连 / su 不可用）"
    info "日志: $F"
    # 同一 hook[pkg] 只留最后一次：tac 后 awk 去重再翻回来（日志按时间追加）
    dev_root "grep -h 'installed [0-9]' '$F' 2>/dev/null" | tr -d '\r' \
      | sed -E 's/^.*\] ([^]]+\]: installed [0-9]+\/[0-9]+).*$/\1/' \
      | if [ -n "$PAT" ]; then grep -F "$PAT"; else cat; fi \
      | tac | awk -F': installed ' '!seen[$1]++' | tac
    ;;

  app-version)
    # 已安装应用的 versionName（dumpsys 在 uid 10607 下无 DUMP 权限，统一走 dev_root）
    [ -n "${2:-}" ] || die "用法: tools/dev.sh app-version <包名...>"
    shift
    for p in "$@"; do
      [[ "$p" =~ ^[A-Za-z0-9_.]+$ ]] || die "包名非法: $p"
      # 不用 grep -m1：它命中即退出，上游 su 收到 SIGPIPE → pipefail 下整条赋值失败（set -e 直退）
      v="$(dev_root "dumpsys package $p 2>/dev/null" | tr -d '\r' | grep 'versionName=' | head -1 | sed 's/.*versionName=//' || true)"
      if [ -n "$v" ]; then printf '%-45s %s\n' "$p" "$v"; else printf '%-45s %s\n' "$p" "(未安装)"; fi
    done
    ;;

  lsposed-state)
    # LSPosed 里本模块的启用态 + 作用域清单。本机没有 sqlite3 可执行文件，先把 db 拷出来再用
    # python3 的 sqlite3 模块读（WAL 要一起拷，否则读到旧快照）。
    PKG="${2:-io.github.coderstory.honorhook}"
    [[ "$PKG" =~ ^[A-Za-z0-9_.]+$ ]] || die "包名非法: $PKG"
    D=/data/local/tmp/honorhook-lspd.db
    dev_root "cp /data/adb/lspd/config/modules_config.db $D; \
      cp /data/adb/lspd/config/modules_config.db-wal $D-wal 2>/dev/null; \
      cp /data/adb/lspd/config/modules_config.db-shm $D-shm 2>/dev/null; \
      chmod 644 $D $D-wal $D-shm 2>/dev/null; true" >/dev/null 2>&1
    [ -f "$D" ] || die "拷不出 modules_config.db（su 不可用？）"
    PY="$(pick_python || true)"
    [ -n "$PY" ] || die "缺 python3（读模块配置库用）"
    "$PY" - "$D" "$PKG" <<'PYX'
import sqlite3, sys
db, pkg = sys.argv[1], sys.argv[2]
c = sqlite3.connect(db)
rows = list(c.execute("select user_id, enabled from modules_state where module_pkg_name=?", (pkg,)))
print(f"module: {pkg}")
if not rows:
    print("  未注册（LSPosed 模块列表里没有它）")
else:
    for uid, en in rows:
        print(f"  user {uid}: {'enabled' if en else 'DISABLED'}")
    apps = [r[0] for r in c.execute(
        "select app_pkg_name from scope where module_pkg_name=? order by app_pkg_name", (pkg,))]
    print(f"  scope {len(apps)} 个: {', '.join(apps)}")
PYX
    ;;

  versions)
    # 宿主版本适配体检：实装 versionName vs FeatureCatalog 支持版本（OTA 后第一件事跑这条）。
    PY="$(pick_python || true)"
    [ -n "$PY" ] || die "缺 python3"
    shift
    "$PY" "$ROOT/tools/version_check.py" "$@"
    ;;

  # 重启作用域进程：root kill（TERM，干净，无 crash 记录不计 LSPosed 安全模式频次）——
  # 与模块 App「强制重启作用域应用」同机制。用法：restart-scope [pkg...]（缺省 = scope.list 全部）。
  # 进程被 kill 后由系统自动拉起（persistent）。禁用 am crash（用户 2026-10-12 永久禁令）。
  restart-scope)
    # 参数缺省 = scope.list 全部（dispatch 无 shift，故取 ${*:2} 而非 ${*}）
    if [ $# -gt 1 ]; then
      pkgs="${*:2}"
    else
      pkgs="$(tr -d '\r' < "$ROOT/app/app/src/main/resources/META-INF/xposed/scope.list" | tr '\n' ' ')"
    fi
    for p in $pkgs; do
      # pidof 无匹配时设备侧 exit 1 → 管道非零：|| true 防 pipefail 杀脚本
      pids=$(dev_root "pidof $p" 2>/dev/null | tr -d '\r' | tr ' ' '\n' || true)
      if [ -n "$pids" ]; then
        # pidof 可能返回多个 pid（多进程宿主）——全部杀，只杀首个杀不干净
        for pid in $pids; do
          dev_root "kill $pid" >/dev/null 2>&1 || true
        done
        info "$p (pid $(echo "$pids" | tr '\n' ' ')) 已 TERM，等系统拉起"
      else
        info "$p 未在运行"
      fi
    done
    ;;

  # 判据金标准：直接 grep LSPosed 框架日志文件（modlog 的 60 行窗口会漏早期判据行，2026-10-12 教训）
  modlog-f)
    TAG="${2:-HonorHook}"   # $1 = 子命令名（dispatch 无 shift），tag 落在 $2
    # tag 进 su -c 双引号内层 grep：先校验字符集，杜绝引号/分号注入碎 shell（d3）
    [[ "$TAG" =~ ^[A-Za-z0-9_.:-]+$ ]] || die "tag 仅限字母/数字/._:-（防注入碎 shell）"
    # on-device 形态（本机即目标机、无 adb 二进制）：同一路径直接本地 su grep，逻辑等价
    if have_adb; then
      "$ADB" shell "su 0 grep -h $TAG /data/adb/lspd/log/modules_*.log 2>/dev/null | tail -30" 2>&1 | tr -d '\r'
    else
      dev_root "grep -h $TAG /data/adb/lspd/log/modules_*.log 2>/dev/null | tail -30" 2>&1 | tr -d '\r'
    fi
    ;;

  # LSPosed 官方 CLI 启用/查询模块（enable-module = 本命令 + 作用域进程强停）。
  # 依赖设备端 /data/adb/modules/zygisk_lsposed/lspctl（LSPosed 2.2+ 自带）。scope 是 static（随 APK
  # scope.list 自动生效），无需手动同步；重装（install -r）不清启用态，只有卸载重装才需要本命令。
  enable-cli)
    LSPCTL="/data/adb/modules/zygisk_lsposed/lspctl"
    require "$ADB"
    "$ADB" shell "su 0 $LSPCTL module enable --user=0 io.github.coderstory.honorhook" 2>&1 | tr -d '\r'
    "$ADB" shell "su 0 $LSPCTL module show io.github.coderstory.honorhook" 2>&1 | tr -d '\r' | grep -E 'User'
    ;;

  # LSPosed CLI 查询：模块启用态与作用域（只读）
  modctl)
    LSPCTL="/data/adb/modules/zygisk_lsposed/lspctl"
    require "$ADB"
    "$ADB" shell "su 0 $LSPCTL module show io.github.coderstory.honorhook" 2>&1 | tr -d '\r'
    "$ADB" shell "su 0 $LSPCTL scope list io.github.coderstory.honorhook" 2>&1 | tr -d '\r' | head -20
    ;;

  launch)
    require "$ADB"
    # 组件名从设备解析，不硬编码：applicationId（io.github.coderstory.honorhook）与 namespace
    # （top.honorhook）不同，Activity 实际落在 namespace 包下，写死 "$pkg/.ui.MainActivity"
    # 会 Error type 3「Activity class ... does not exist」（2026-10-14 审计 P3 修复）。
    app_pkg=io.github.coderstory.honorhook
    app_cmp=$("$ADB" shell cmd package resolve-activity --brief "$app_pkg" 2>/dev/null | tr -d '\r' | tail -1)
    case "$app_cmp" in
      */*) ;;
      *) die "解析 ${app_pkg} 的 LAUNCHER Activity 失败（返回：${app_cmp}）——确认设备已装本模块" ;;
    esac
    info "冷启动 ${app_pkg}（LAUNCHER intent，不用 monkey 避免干扰；组件 ${app_cmp}）"
    "$ADB" shell am force-stop "$app_pkg" 2>/dev/null || true
    "$ADB" shell am start -a android.intent.action.MAIN \
      -c android.intent.category.LAUNCHER -n "$app_cmp" 2>&1 | tr -d '\r'
    sleep 3
    "$0" top
    ;;

  top)
    require "$ADB"
    info "当前前台/栈顶 Activity："
    "$ADB" shell dumpsys activity activities 2>/dev/null | tr -d '\r' \
      | grep -m8 -E "mResumedActivity|topResumedActivity|^ *Hist " || echo "（未取到栈顶，可能 Activity 未存活）"
    info "包存活状态："
    "$ADB" shell dumpsys activity processes 2>/dev/null | tr -d '\r' \
      | grep -A2 -m1 "io.github.coderstory.honorhook" || true
    ;;

  log)
    require "$ADB"
    info "实时日志（Ctrl+C 退出）"
    "$ADB" logcat -v brief 'AndroidRuntime:E' "$LOG_TAG:*" '*:S' | tr -d '\r'
    ;;

  log-hook)
    require "$ADB"
    "$ADB" logcat -v brief "$LOG_TAG:*" '*:S' | tr -d '\r'
    ;;

  logcrash)
    require "$ADB"
    info "崩溃缓冲区（-b crash）：先看异常原因头部"
    "$ADB" logcat -d -b crash -v threadtime 2>/dev/null | tr -d '\r' | head -45
    ;;

  crash|diag-start)
    require "$ADB"
    info "① 清空设备日志缓冲"
    "$ADB" logcat -c
    info "② 冷启动 io.github.coderstory.honorhook"
    "$ADB" shell am force-stop io.github.coderstory.honorhook 2>/dev/null || true
    "$ADB" shell monkey -p io.github.coderstory.honorhook -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1 || \
      "$ADB" shell am start -n io.github.coderstory.honorhook/.ui.MainActivity >/dev/null 2>&1 || true
    sleep 5
    info "③ 进程存活检查"
    pid="$("$ADB" shell pidof io.github.coderstory.honorhook 2>/dev/null | tr -d '\r' || true)"
    [ -n "$pid" ] && echo "进程存活 pid=$pid" || echo "进程不存在（已崩溃或退后台）"
    info "④ 本次启动日志（崩溃/异常优先）"
    "$ADB" logcat -d -v threadtime 2>/dev/null | tr -d '\r' \
      | grep -E "FATAL|AndroidRuntime|io\.github\.coderstory\.honorhook|Exception|Error caused|am_proc_died|ActivityManager: (Force|Process)" \
      | tail -50 || true
    ;;

  logcat)
    require "$ADB"
    mkdir -p "$LOG_OUT"
    local_out="$LOG_OUT/logcat_$(stamp).txt"
    "$ADB" logcat -d -v threadtime 2>/dev/null | tr -d '\r' > "$local_out"
    info "已落盘: $local_out"
    tail -20 "$local_out"
    ;;

  clear-log)
    require "$ADB"
    "$ADB" logcat -c
    info "设备日志缓冲已清空"
    ;;

  shot)
    require "$ADB"
    mkdir -p "$LOG_OUT"
    out="$LOG_OUT/shot_$(stamp).png"
    "$ADB" exec-out screencap -p > "$out"
    info "截图已落盘: $out"
    ;;

  ui)
    require "$ADB"
    mkdir -p "$LOG_OUT"
    out="$LOG_OUT/ui_$(stamp).xml"
    # MSYS_NO_PATHCONV：Git Bash 会把 /sdcard/... 误转为 Windows 路径
    MSYS_NO_PATHCONV=1 "$ADB" shell rm -f /sdcard/ui_dump.xml >/dev/null 2>&1 || true
    MSYS_NO_PATHCONV=1 "$ADB" shell uiautomator dump /sdcard/ui_dump.xml 2>&1 | tr -d '\r' || true
    pull_dst="$out"   # Git Bash 需转 Windows 路径；macOS 直接用原路径
    if command -v cygpath >/dev/null 2>&1; then pull_dst="$(cygpath -w "$out")"; fi
    MSYS_NO_PATHCONV=1 "$ADB" pull /sdcard/ui_dump.xml "$pull_dst" 2>&1 | tr -d '\r' | tail -1 || true
    if [ ! -s "$out" ]; then
      info "UI dump 失败（文件为空）——检查屏幕是否亮屏/解锁"
      exit 1
    fi
    info "UI 层级已落盘: $out"
    # 打印含文本/描述的非空节点（text/desc/resource-id/bounds），便于定位 UI 元素
    tr '>' '>\n' < "$out" | grep -E "text=\"[^\"]+\"|content-desc=\"[^\"]+\"" | sed 's/^ *//' | head -120
    ;;

  viewdump)
    require "$ADB"
    info "当前焦点窗口 / 前台 Activity"
    "$ADB" shell dumpsys window 2>/dev/null | tr -d '\r' \
      | grep -m4 -E "mCurrentFocus|mFocusedApp" || true
    info "屏幕/锁屏状态"
    "$ADB" shell dumpsys power 2>/dev/null | tr -d '\r' | grep -m2 -E "mWakefulness|Display Power" || true
    "$ADB" shell dumpsys window 2>/dev/null | tr -d '\r' | grep -m1 -E "mDreamingLockscreen|isStatusBarKeyguard" || true
    ;;

  launch-theme)
    require "$ADB"
    info "冷启动主题商店（宿主，触发 hook）"
    "$ADB" shell am force-stop com.hihonor.android.thememanager 2>/dev/null || true
    "$ADB" shell monkey -p com.hihonor.android.thememanager -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1 || true
    sleep 5
    "$0" viewdump
    ;;

  tap)
    require "$ADB"
    [ $# -ge 3 ] || die "用法: dev.sh tap <x> <y>"
    "$ADB" shell input tap "$2" "$3"
    info "已点击 ($2,$3)"
    ;;

  swipe)
    require "$ADB"
    [ $# -ge 5 ] || die "用法: dev.sh swipe <x1> <y1> <x2> <y2> [duration_ms]"
    "$ADB" shell input swipe "$2" "$3" "$4" "$5" "${6:-300}"
    info "已滑动 ($2,$3)->($4,$5)"
    ;;

  text)
    require "$ADB"
    [ $# -ge 2 ] || die "用法: dev.sh text <要输入的文本>"
    # adb input text 不支持空格（需 %s）与非 ASCII（中文进不去）——提示后仍原样执行（d6）
    if [[ "$2" == *" "* ]] || printf '%s' "$2" | LC_ALL=C grep -q '[^ -~]'; then
      info "input text 不支持空格/中文，空格用 %s"
    fi
    "$ADB" shell input text "$2"
    info "已输入: $2"
    ;;

  key)
    require "$ADB"
    [ $# -ge 2 ] || die "用法: dev.sh key <keycode，如 4=返回 3=Home>"
    "$ADB" shell input keyevent "$2"
    info "已发送 keyevent $2"
    ;;

  modlog)
    require "$ADB"
    pat="${2:-HonorHook}"
    # pat 进 su -c 单引号内层 grep：先校验字符集，杜绝引号注入碎 shell（d3）
    [[ "$pat" =~ ^[A-Za-z0-9_.:-]+$ ]] || die "tag 仅限字母/数字/._:-（防注入碎 shell）"
    lines="${3:-60}"
    info "LSPosed 框架日志（模块 log 输出落点）中匹配 $pat 的最后 $lines 行"
    "$ADB" shell su -c "grep -h '$pat' /data/adb/lspd/log/modules_*.log 2>/dev/null" 2>&1 | tr -d '\r' | tail -"$lines" || true
    ;;

  modlog-grep)
    # 模式查最新 lspd 模块日志：日志按 lspd 启动时刻轮转命名，当天日志可能追加在旧日期文件里
    # ——按当天日期 glob 假阴性，ls -t 取正在写的文件（2026-10-19 真机实证）。
    PAT="${2:-}"
    [ -n "$PAT" ] || die "用法: tools/dev.sh modlog-grep <pattern> [行数]"
    # 防注入（沿用 modlog-f 思路，放宽中文/竖线）：分号/反引号/\$(/引号黑名单，含即拒
    case "$PAT" in
      *';'*|*'`'*|*'$('*|*'"'*|*"'"*) die "pattern 禁含 ; 反引号 \$( 引号（防注入；中文与 | 允许）" ;;
    esac
    N="${3:-40}"
    [[ "$N" =~ ^[0-9]+$ ]] || die "行数须为正整数: $N"
    # dev_root 双形态：host（adb shell su 0）/ on-device（本地 su -c）
    F="$(dev_root "ls -t /data/adb/lspd/log/modules_*.log 2>/dev/null" | tr -d '\r' | head -1 || true)"
    [ -n "$F" ] || die "未取到 lspd 模块日志文件（设备未连 / su 不可用）"
    info "最新日志文件: $F"
    dev_root "grep -h -- '$PAT' '$F' 2>/dev/null" 2>&1 | tr -d '\r' | tail -"$N" || true
    ;;

  xhs-adapt)
    # 历史别名（2026-11-11 泛化前入口）：小红书 = anchor-adapt xhs
    exec "$0" anchor-adapt xhs "${2:-}"
    ;;

  anchor-adapt)
    # 通用版本适配自动化（2026-11-11）：串锚唯一宿主 + outline 核签名 → 坐标草稿。
    # 只有结论落表要人审——锚命中 ≠ 点正确（x2b 同锚异方法反例，见 tools/anchor_adapt.py 头注）
    PY="$(pick_python)" || die "未找到可用 python3（见 pick_python）"
    TARGET="${2:?用法: dev.sh anchor-adapt <pkg别名> [apk路径]}"
    cd "$SCRIPT_DIR" && exec "$PY" anchor_adapt.py "$TARGET" "${3:-}"
    ;;

  xhs-judge)
    # 小红书保存链路判据三件套一次性收集（2026-10-19 真机排查沉淀）；任一段失败不中断
    # 双形态：日志走 dev_root，媒体/目录走 dev_sh（root 读不到 /sdcard，2026-11-07 实证）
    F="$(dev_root "ls -t /data/adb/lspd/log/modules_*.log 2>/dev/null" | tr -d '\r' | head -1 || true)"
    echo "== 模块判据（XhsHook 最近 80 行）=="
    if [ -n "$F" ]; then
      dev_root "grep -h XhsHook '$F' 2>/dev/null" 2>&1 | tr -d '\r' | tail -80 || true
    else
      warn "未取到 lspd 模块日志（设备未连 / su 不可用）"
    fi
    echo "== MediaStore 近 5 分钟新增（images + video）=="
    # \$(( \$(date +%s) )) 故意留给设备端展开：本机与设备时钟可能不同步（adb shell 内层 $() 须转义）
    dev_sh "content query --uri content://media/external/images/media --projection _display_name:_data:date_added --where \"date_added > \$(( \$(date +%s) - 300 ))\" 2>/dev/null" 2>&1 | tr -d '\r' | tail -15 || true
    dev_sh "content query --uri content://media/external/video/media --projection _display_name:_data:date_added --where \"date_added > \$(( \$(date +%s) - 300 ))\" 2>/dev/null" 2>&1 | tr -d '\r' | tail -15 || true
    echo "== 落盘目录清单（小红书 Pictures/Movies + DCIM 近 10min）=="
    dev_sh "ls -t /sdcard/Pictures/小红书/ /sdcard/Movies/小红书/ 2>/dev/null | head -12" 2>&1 | tr -d '\r' || true
    dev_sh "find /sdcard/DCIM -name '*xhs*' -mmin -10 2>/dev/null" 2>&1 | tr -d '\r' || true
    info "判据键：HD询问/接管/回落/HD直下完成/已删低画质"
    ;;

  grep-log)
    require "$ADB"
    [ $# -ge 2 ] || die "用法: dev.sh grep-log <正则>（在当前 logcat 缓冲里按 tag/内容匹配）"
    "$ADB" logcat -d -v brief 2>/dev/null | tr -d '\r' | grep -E "$2" | tail -40 || true
    ;;

  grep-logd)
    require "$ADB"
    [ $# -ge 2 ] || die "用法: dev.sh grep-logd <正则>（全 buffer dump 后匹配，含 -b all 缓冲）"
    "$ADB" logcat -d -b all -v brief 2>/dev/null | tr -d '\r' | grep -E "$2" | tail -60 || true
    ;;

  log-file)
    require "$ADB"
    mkdir -p "$LOG_OUT"
    out="$LOG_OUT/honorhook_$(stamp).log"
    "$ADB" shell su -c "cat /data/user/0/io.github.coderstory.honorhook/files/honorhook.log" 2>/dev/null | tr -d '\r' > "$out" || true
    if [ -s "$out" ]; then info "已落盘: $out"; cat "$out"; else
      info "未在应用私有目录取到（日志文件由 XposedService.openRemoteFile 提供，走 App 内日志页查看）"
    fi
    ;;

  scopes)
    cat "$ROOT/app/app/src/main/resources/META-INF/xposed/scope.list"
    ;;

  targets)
    grep -rn "register(" "$ROOT/app/app/src/main/kotlin/top/honorhook/xposed/target/TargetRegistry.kt" \
      | grep -v "fun register" || true
    ;;

  verify)
    require "$ADB"
    "$0" build
    "$0" install
    "$0" enable-module
    "$0" launch
    sleep 3
    info "启动后判据日志（LSPosed 模块日志，非 logcat）："
    "$ADB" shell "cat /data/adb/lspd/log/modules_*.log 2>/dev/null | grep -E 'installed [0-9]+/[0-9]+' | tail -20" 2>/dev/null || \
      warn "未找到 LSPosed 模块日志，确认模块已启用且目标进程已启动"
    ;;

  clean)
    (cd "$ROOT/app" && bash "$GRADLEW" :app:clean --console=plain)
    ;;

  env)
    info "工具链解析结果（别在会话里问路径，跑这个）"
    printf '  %-12s %s\n' JAVA_HOME "$JAVA_HOME"
    printf '  %-12s %s\n' java "$JAVA_HOME/bin/java"
    printf '  %-12s %s\n' ADB "$ADB"
    printf '  %-12s %s\n' ANDROID_HOME "$ANDROID_HOME"
    printf '  %-12s %s\n' aapt2 "${AAPT2:-MISSING}"
    printf '  %-12s %s\n' apktool "$APKTOOL"
    printf '  %-12s %s\n' jadx "${JADX:-MISSING}"
    printf '  %-12s %s\n' python3 "$(command -v python3 || echo MISSING)"
    printf '  %-12s %s\n' gradlew "$GRADLEW"
    info "按 PATH 解析到的（本项目垫片 + SDK build-tools 已注入）"
    for t in apktool jadx aapt2 apksigner zipalign dexdump java adb; do
      printf '  %-12s %s\n' "$t" "$(command -v "$t" 2>/dev/null || echo MISSING)"
    done
    ;;

  env-bootstrap|bootstrap)
    # 环境重置后一条命令复原 JDK/aapt2（为什么必须留在 $PREFIX 而不能进 tools/：见函数头注释）
    bootstrap_env "${2:-}"
    ;;

  decompile)
    # 反编译产物落 system-files/<名称>-apktool（smali + 明文 AndroidManifest + res）
    require "$APKTOOL"; require "$JAVA_HOME/bin/java"
    [ -n "${2:-}" ] || die "用法: tools/dev.sh decompile <apk> [名称]（默认取 apk 文件名）"
    apk="$2"; name="${3:-$(basename "$apk" .apk)}"
    out="$ROOT/system-files/$name-apktool"
    info "apktool 反编译 → $out"
    "$JAVA_HOME/bin/java" -jar "$APKTOOL" d -f "$apk" -o "$out"
    info "完成（smali/ 在 $out/smali，META-INF 在 $out/unknown/META-INF）"
    ;;

  jadx)
    [ -n "$JADX" ] || die "未找到 jadx（tools/jadx/bin/jadx）"
    [ -n "${2:-}" ] || die "用法: tools/dev.sh jadx <apk> [名称]"
    apk="$2"; name="${3:-$(basename "$apk" .apk)}"
    out="$ROOT/system-files/$name-jadx"
    info "jadx（--show-bad-code）→ $out"
    # JADX_ARGS = 透传给 jadx CLI 的参数（如 "-j 4 -r --no-res"）。
    # 注意：shim 把 JAVA_OPTS/JADX_OPTS 都喂给 JVM（bin/jadx 注释自证），CLI 参数只能走这里。
    # shellcheck disable=SC2086
    # 内存/线程策略由平台适配层给（PLATFORM_JADX_*）：on-device 锁 2G 单线程（曾 97% 被 LMK 杀），
    # 桌面机不限；--no-debug-info 全平台减内存。显式 JAVA_OPTS/JADX_ARGS 仍可覆盖。
    # on-device /storage noexec ⇒ 启动器必须经 bash 调（tools/ONDEVICE_TOOLCHAIN.md §坑 87；
    # 桌面机启动器同为 bash 脚本，bash 调用跨平台等价）。
    JAVA_OPTS="${JAVA_OPTS:-${PLATFORM_JADX_JAVA_OPTS:-}}" bash "$JADX" --show-bad-code --no-debug-info ${JADX_ARGS:-${PLATFORM_JADX_ARGS:-}} -d "$out" "$apk"
    ;;

  aapt2)
    [ -n "$AAPT2" ] || die "未找到 aapt2（tools/android-sdk/build-tools/*/aapt2）"
    if [ $# -gt 1 ]; then shift; fi
    "$AAPT2" "$@"
    ;;

  exec)
    # 带本项目工具链环境执行任意命令（PATH/JAVA_HOME/ANDROID_HOME 已注入）
    if [ $# -gt 1 ]; then shift; fi
    [ $# -gt 0 ] || die "用法: tools/dev.sh exec <命令...>（例如 exec python3 <脚本> --json）"
    exec "$@"
    ;;

  apkinfo)
    [ -n "$AAPT2" ] || die "未找到 aapt2（tools/android-sdk/build-tools/*/aapt2）"
    [ -n "${2:-}" ] || die "用法: tools/dev.sh apkinfo <apk>"
    "$AAPT2" dump badging "$2" | head -14
    ;;

  pull-apk)
    # 从设备拉取指定包名的 APK（多 split 时全部拉齐）到 system-files/<包名>/（先打 apkinfo 摘要）
    [ -n "${2:-}" ] || die "用法: tools/dev.sh pull-apk <包名>"
    "$ADB" shell pm path "$2" 2>/dev/null | tr -d '\r' | sed 's/^package://' | grep -v '^$' > .buildtmp/pull-apk-paths.txt \
      || die "设备未连接或包不存在: $2"
    [ -s .buildtmp/pull-apk-paths.txt ] || die "设备上未找到包: $2"
    outdir="$ROOT/system-files/$2"
    mkdir -p "$outdir"
    while IFS= read -r apk_path; do
      name="$(basename "$apk_path")"
      echo "pull: $apk_path"
      "$ADB" pull "$apk_path" "$outdir/$name" 2>&1 | tail -1
    done < .buildtmp/pull-apk-paths.txt
    rm -f .buildtmp/pull-apk-paths.txt
    echo "— apkinfo 摘要（base）:"
    [ -f "$outdir/base.apk" ] && "$AAPT2" dump badging "$outdir/base.apk" 2>/dev/null | head -6 || true
    echo "输出目录: $outdir"
    ;;

  pull-apk-local)
    # 本机直取 APK（on-device 无 adb 连接时）：su 读 pm path → cp 到 /data/local/tmp 放权 → 移入
    # system-files/<包名>/。与 pull-apk 同落点，区别只在传输通道（dev_root vs adb pull）。
    [ -n "${2:-}" ] || die "用法: tools/dev.sh pull-apk-local <包名>"
    [[ "$2" =~ ^[A-Za-z0-9_.]+$ ]] || die "包名非法: $2"
    dev_root "pm path $2 2>/dev/null" | tr -d '\r' | sed 's/^package://' | grep -v '^$' > .buildtmp/pull-apk-paths.txt
    [ -s .buildtmp/pull-apk-paths.txt ] || die "设备上未找到包: $2"
    outdir="$ROOT/system-files/$2"
    mkdir -p "$outdir"
    while IFS= read -r apk_path; do
      name="$(basename "$apk_path")"
      echo "copy: $apk_path"
      dev_root "cp $apk_path /data/local/tmp/$name && chmod 644 /data/local/tmp/$name" >/dev/null \
        || die "su 复制失败: $apk_path"
      cp "/data/local/tmp/$name" "$outdir/$name" || die "复制失败: /data/local/tmp/$name"
      dev_root "rm -f /data/local/tmp/$name" >/dev/null
    done < .buildtmp/pull-apk-paths.txt
    rm -f .buildtmp/pull-apk-paths.txt
    echo "输出目录: $outdir"
    ;;

  wp-probe)
    # 桌面壁纸实播文件（LivePaper 引擎读 /data/themes/0/wallpaper/live_photo/）拉到本地 ffprobe
    # 量化——W16 转码码率/fps 是否真吃到编码器，只认产物参数，不认 modlog 改参成功。
    # ffprobe 解析：PATH → brew Cellar（/opt/homebrew/bin 的 symlink 常过期指旧版本目录）。
    wp_dev=/data/themes/0/wallpaper/live_photo/unlock_video.mp4
    out="$ROOT/.buildtmp/wp-probe"
    mkdir -p "$out"
    "$ADB" shell su -c "cp ${wp_dev} /sdcard/hh_wp_probe.mp4 && chmod 644 /sdcard/hh_wp_probe.mp4" \
      || die "设备拷贝失败（su 不可用或文件未生成：先在编辑器把视频设为壁纸）"
    "$ADB" pull /sdcard/hh_wp_probe.mp4 "$out/unlock_video.mp4" >/dev/null 2>&1 || die "adb pull 失败"
    "$ADB" shell rm -f /sdcard/hh_wp_probe.mp4
    ffprobe_bin="$(command -v ffprobe || true)"
    if [ -z "$ffprobe_bin" ]; then
      ffprobe_bin="$(ls /opt/homebrew/Cellar/ffmpeg/*/bin/ffprobe 2>/dev/null | tail -1)"
    fi
    [ -n "$ffprobe_bin" ] || die "未找到 ffprobe（brew install ffmpeg）"
    size="$(stat -f%z "$out/unlock_video.mp4" 2>/dev/null || stat -c%s "$out/unlock_video.mp4")"
    echo "产物: $out/unlock_video.mp4 (${size} bytes)"
    "$ffprobe_bin" -v error -show_entries \
      format=duration,bit_rate:stream=codec_name,width,height,r_frame_rate,avg_frame_rate,nb_frames \
      -of default=noprint_wrappers=1 "$out/unlock_video.mp4"
    ;;

  mt-mcp)
    shift
    PY_BIN="$(pick_python)" || die "未找到 python（tools/dev.sh env 查看）"
    "$PY_BIN" "$SCRIPT_DIR/mt_mcp.py" "$@"
    ;;

  *)
    die "未知子命令: $1（用 tools/dev.sh help 查看）"
    ;;
esac
