#!/bin/bash
#
# SPDX-FileCopyrightText: 2026 ArkUI-Project
# SPDX-License-Identifier: Apache-2.0
#
# ArkUI 1.0 for Xiaomi 17 Pro (pandora). Clears all data on the phone.
cd "$(dirname "$0")" || exit 1
stop(){ echo; echo "已停止：$*"; echo "手机没有响应时，长按电源键可以重新开机。"; exit 1; }
F=${FASTBOOT:-}; [ -n "$F" ] || { [ "$(uname -s)-$(uname -m)" = Linux-x86_64 ] && F=tools/linux/fastboot && chmod +x $F 2>/dev/null; }
[ -n "$F" ] || F=$(command -v fastboot || ls "$HOME/Library/Android/sdk/platform-tools/fastboot" 2>/dev/null)
[ -n "$F" ] || stop "找不到 fastboot。Mac 请先安装 Android platform-tools"
v(){ $F getvar "$1" 2>&1 | sed -n "s/^$1: *//p" | tr -d '\r' | head -1; }
wait_for(){ local i; for i in $(seq ${2:-60}); do [ "$($F devices 2>/dev/null | grep -c "[[:space:]]fastboot")" = 1 ] && [ "$(v is-userspace)" = "$1" ] && return; sleep 1; done; return 1; }
echo "ArkUI 1.0 · 小米 17 Pro（pandora）· 2026-12-30"; echo "检查文件……"
if command -v sha256sum >/dev/null; then sha256sum -c --quiet SHA256SUMS || stop "文件不完整，请重新下载"; else shasum -a 256 -c SHA256SUMS >/dev/null || stop "文件不完整，请重新下载"; fi
n=$($F devices | grep -c "[[:space:]]fastboot"); [ "$n" = 1 ] || stop "需要正好一台处于 fastboot 模式的手机，现在是 $n 台"
[ "$(v product)" = pandora ] || stop "这台手机不是小米 17 Pro（pandora）"
[ "$(v unlocked)" = yes ] || stop "手机还没有解锁 BL"
S=$(v current-slot); case $S in a|b) ;; *) stop "读不到当前槽位" ;; esac
echo "手机：pandora，槽位 $S"; echo; echo "继续后，手机里的应用、照片和文件会全部清空。"
if [ "$1" != --yes ]; then read -r -p "确认已经备份，请输入 YES：" a; [ "$a" = YES ] || stop "没有确认，手机没有改动"; fi
echo "1/5 关闭系统分区校验"; $F flash vbmeta_$S images/vbmeta.img || stop "写入 vbmeta 失败"
echo "2/5 进入 fastbootd"; $F reboot fastboot || stop "重启失败"; wait_for yes 90 || stop "没有进入 fastbootd"
echo "3/5 写入系统，约 2 分钟"
for p in mi_ext odm product system system_dlkm system_ext vendor vendor_dlkm mi_product; do $F delete-logical-partition ${p}_$S-cow >/dev/null 2>&1; done
if ! $F flash system_$S images/system.img; then
  echo "空间不足，移除不再使用的 product 和 system_ext 后重试"; $F delete-logical-partition product_$S; $F delete-logical-partition system_ext_$S
  $F flash system_$S images/system.img || stop "写入系统失败，请不要清空数据，先重试"
fi
echo "4/5 清空数据"; $F reboot bootloader || stop "重启失败"; wait_for no 60 || stop "没有回到 fastboot"
$F erase metadata || stop "清空 metadata 失败"; $F erase userdata || stop "清空数据失败"
echo "5/5 重新开机"; $F reboot; echo; echo "完成。第一次开机约需 1–3 分钟。"
