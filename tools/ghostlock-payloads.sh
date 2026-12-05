#!/bin/bash
# 从源码现编 GhostLock 的三个漏洞载荷，输出到 build/generated（不入库、不进 git）。
#
# 「源码里不要塞二进制」：仓库只保存 app/third_party/ 下的 C 源码，载荷在每次构建前
# 由本脚本编译，Gradle 通过 app/app/build.gradle.kts 的 assets.srcDir 把它挂进 APK。
#
# 编译配置照上游：
# - 98260  → app/third_party/cve-2026-98260/build.sh（上游原脚本，static + non-PIE + strip）
# - 99491  → CVE-2026-99491-AokiShinshi/Makefile 的 exp 目标（exp.c + ko_patch.c + ksu_boot.c）
# - 98499  → CVE-2026-98499/Makefile 的 poc 目标（poc.c）
#
# 有 NDK（ANDROID_NDK_HOME）就用 NDK clang，98260 保持 static（载荷 /proc/self/exe 自 re-exec 要求）；
# 没有 NDK（本机 Termux）就用本机 clang 编动态 PIE 版——本机没有 libc.a，编不出 static。
set -euo pipefail
root="$(cd "$(dirname "$0")/.." && pwd)"
tp="$root/app/third_party"
out="$root/app/app/build/generated/ghostlockAssets"
mkdir -p "$out/cve98260" "$out/cve99491-aoki" "$out/cve98499"

api="${ANDROID_API:-24}"
common=(-std=gnu11 -O2 -g -pthread -fPIE -pie -D_GNU_SOURCE
        -Wall -Wextra -Wno-unused-parameter -Wno-sign-compare -Wno-unused-function)

if [ -n "${ANDROID_NDK_HOME:-}" ]; then
  case "$(uname -s)" in Darwin) host=darwin-x86_64 ;; *) host=linux-x86_64 ;; esac
  tc="$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/$host/bin"
  cc="$tc/aarch64-linux-android$api-clang"
  [ -x "$cc" ] || { echo "找不到 NDK clang: $cc" >&2; exit 1; }
  echo "[payloads] NDK: $cc"
  # 98260：上游要求 static + non-PIE（/proc/self/exe 自 re-exec + Android 16 TLS 对齐）
  tls_obj="$out/.tls64.o"
  "$cc" -O2 -c "$tp/cve-2026-98260/tls64.c" -o "$tls_obj"
  "$cc" -std=gnu11 -O2 -g -static -D_GNU_SOURCE \
    -Wall -Wextra -Wno-unused-parameter -Wno-sign-compare -Wno-unused-function \
    "$tp/cve-2026-98260/cve-2026-98260-uid0.c" "$tls_obj" \
    -o "$out/cve98260/cve-2026-98260-zerocred"
  rm -f "$tls_obj"
  [ -x "$tc/llvm-strip" ] && "$tc/llvm-strip" --strip-all "$out/cve98260/cve-2026-98260-zerocred"
  "$cc" "${common[@]}" "$tp/CVE-2026-99491-AokiShinshi/src/exp.c" \
    "$tp/CVE-2026-99491-AokiShinshi/src/ko_patch.c" \
    "$tp/CVE-2026-99491-AokiShinshi/src/ksu_boot.c" \
    -o "$out/cve99491-aoki/cve-2026-99491-exp"
  "$cc" "${common[@]}" -DLINKED_UHID_ADD_WORKER=0xffffffc080ecd6f4ULL \
    "$tp/CVE-2026-98499/src/poc.c" -o "$out/cve98499/cve-2026-98499-poc"
else
  cc="${NDK_CC:-clang}"
  command -v "$cc" >/dev/null 2>&1 || { echo "没有 NDK，也没有 $cc" >&2; exit 1; }
  echo "[payloads] 无 NDK：$cc 动态 PIE（本机无 libc.a，编不出 static）"
  "$cc" --target=aarch64-linux-android"$api" "${common[@]}" \
    "$tp/cve-2026-98260/cve-2026-98260-uid0.c" "$tp/cve-2026-98260/tls64.c" \
    -o "$out/cve98260/cve-2026-98260-zerocred"
  "$cc" --target=aarch64-linux-android"$api" "${common[@]}" \
    "$tp/CVE-2026-99491-AokiShinshi/src/exp.c" \
    "$tp/CVE-2026-99491-AokiShinshi/src/ko_patch.c" \
    "$tp/CVE-2026-99491-AokiShinshi/src/ksu_boot.c" \
    -o "$out/cve99491-aoki/cve-2026-99491-exp"
  "$cc" --target=aarch64-linux-android"$api" "${common[@]}" \
    -DLINKED_UHID_ADD_WORKER=0xffffffc080ecd6f4ULL \
    "$tp/CVE-2026-98499/src/poc.c" -o "$out/cve98499/cve-2026-98499-poc"
fi

# profile / syms 是文本数据表（内核符号与偏移，不是可编译产物），随源码仓保存，
# 上面只生成 ELF，这里把两份数据表也放进生成目录，保持 APK 内 cve99491-aoki/ 完整。
cp "$tp/CVE-2026-99491-AokiShinshi/assets/profile" "$out/cve99491-aoki/profile"
cp "$tp/CVE-2026-99491-AokiShinshi/assets/syms.txt" "$out/cve99491-aoki/syms.txt"

ls -l "$out"/*/* | sed 's#'"$root"'/##'
