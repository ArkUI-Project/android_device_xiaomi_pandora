@echo off
chcp 65001 >nul
setlocal EnableExtensions EnableDelayedExpansion
cd /d "%~dp0"
set "F=tools\windows\fastboot.exe"
echo ArkUI 1.0 - Xiaomi 17 Pro (pandora) - 2026-12-30
echo 检查文件...
for /f "tokens=1,2" %%h in (SHA256SUMS) do (
  set "p=%%i"
  set "p=!p:/=\!"
  if /i "!p:~0,6!"=="images" (
    set "ok="
    for /f "skip=1 delims=" %%x in ('certutil -hashfile "!p!" SHA256') do if not defined ok (
      set "s=%%x"
      set "s=!s: =!"
      set "ok=1"
      if /i not "!s!"=="%%h" ( echo 文件不完整: !p! & goto stop )
    )
    if not defined ok ( echo 读不到文件: !p! & goto stop )
  )
)
set /a n=0
for /f "tokens=2" %%d in ('%F% devices') do if "%%d"=="fastboot" set /a n+=1
if not "%n%"=="1" ( echo 需要正好一台处于 fastboot 模式的手机，现在是 %n% 台。没有识别到时请先装好 fastboot 驱动。 & goto stop )
call :var product
if not "%V%"=="pandora" ( echo 这台手机不是小米 17 Pro & goto stop )
call :var unlocked
if not "%V%"=="yes" ( echo 手机还没有解锁 BL & goto stop )
call :var current-slot
set "S=%V%"
if not "%S%"=="a" if not "%S%"=="b" ( echo 读不到当前槽位 & goto stop )
echo 手机: pandora, 槽位 %S%
echo.
echo 继续后，手机里的应用、照片和文件会全部清空。
set "A="
set /p "A=确认已经备份，请输入 YES: "
if not "%A%"=="YES" ( echo 没有确认，手机没有改动 & goto stop )
echo 1/5 关闭系统分区校验
%F% flash vbmeta_%S% images\vbmeta.img || goto stop
echo 2/5 进入 fastbootd
%F% reboot fastboot || goto stop
call :mode yes || ( echo 没有进入 fastbootd，请检查驱动 & goto stop )
echo 3/5 写入系统，约 2 分钟
for %%p in (mi_ext odm product system system_dlkm system_ext vendor vendor_dlkm mi_product) do %F% delete-logical-partition %%p_%S%-cow >nul 2>&1
%F% flash system_%S% images\system.img
if errorlevel 1 (
  echo 空间不足，移除不再使用的 product 和 system_ext 后重试
  %F% delete-logical-partition product_%S%
  %F% delete-logical-partition system_ext_%S%
  %F% flash system_%S% images\system.img || goto stop
)
echo 4/5 清空数据
%F% reboot bootloader || goto stop
call :mode no || ( echo 没有回到 fastboot & goto stop )
%F% erase metadata || goto stop
%F% erase userdata || goto stop
echo 5/5 重新开机
%F% reboot
echo.
echo 完成。第一次开机约需 1-3 分钟。
pause
exit /b 0
:var
set "V="
for /f "tokens=2" %%v in ('%F% getvar %1 2^>^&1 ^| findstr /b /c:"%1:"') do set "V=%%v"
exit /b 0
:mode
for /l %%i in (1,1,90) do (
  set "V="
  for /f "tokens=2" %%v in ('%F% devices ^| findstr /e "fastboot"') do call :var is-userspace
  if "!V!"=="%1" exit /b 0
  timeout /t 1 /nobreak >nul
)
exit /b 1
:stop
echo.
echo 已停止。手机没有响应时，长按电源键可以重新开机。
pause
exit /b 1
