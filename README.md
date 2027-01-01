# 小米 17 Pro（pandora，SM8850）

ArkUI / LineageOS 23.2（Android 16）的设备适配，只包含系统侧：`system`、`system_ext`、`product`。内核、vendor、odm 和 dlkm 分区保持原厂。

## 当前状态

| 方式 | 状态 |
|---|---|
| 通用镜像 + 本仓库的部件，经动态系统（DSU）启动 | 已在实机上测试 |
| 同一个通用镜像作为主系统刷入 | 已在实机上刷入并正常启动（2026-12-30，底层固件 OS4.0.8.0.XBLCNXM） |
| 完整的 `lineage_pandora` 刷机包 | **没有在实机上刷入过** |

在 DSU 测试系统中确认可用：通话（双向语音）、移动数据、屏下指纹、人脸识别、可插拔 eUICC 卡的 eSIM 管理、主屏 120 Hz、背屏页面。

## 编译带有本机部件的通用镜像

在源码根目录执行：

```bash
ln -s ../device/xiaomi/pandora/extra vendor/extra
export PANDORA_TEST_IMAGE=true
source build/envsetup.sh
lunch lineage_gsi_arkui_arm64-bp4a-userdebug
m systemimage
```

需要谷歌服务时，改用 `lineage_gsi_arkui_gms_arm64`，并自行准备 `vendor/gapps`。这类镜像打开了 `ro.debuggable`，只供测试和自用。

## 作为主系统刷入

`tools/installer` 是刷入脚本，配合自己编译的 `images/system.img` 和关闭哈希树校验的 `images/vbmeta.img` 使用。脚本只写 `vbmeta`、`system`，并清空 `metadata`、`userdata`；空间不足时才移除不再使用的 `product` 和 `system_ext`。Linux 脚本已在实机上使用，**Windows 脚本还没有实测**。

- **会清空手机。** 刷入前先备份，并准备好官方线刷包。
- 刷入前要在原厂系统的设置里恢复一次出厂设置。直接用 fastboot 清数据时，防盗保护仍然有效，新系统会拒绝设置锁屏密码和安装应用。

## 目录

| 路径 | 内容 |
|---|---|
| `apps/RearDisplay` | 背屏应用：表盘、卡片、通话、相机、控制 |
| `overlays` | 各系统应用在这台设备上的配置 |
| `configs` | 两块屏幕的亮度与布局、背屏触摸方向、测试版启动规则 |
| `sepolicy` | 系统侧规则；不修改 vendor 的规则 |
| `extra` | 把本仓库的部件加入通用镜像的接入点 |
| `telephony.mk`、`esim.mk` | 通话组件与 eSIM 管理 |
| `system_extras.mk` | 完整版和通用镜像共用的部分 |

## 需要另外准备的文件

厂商的专有文件不在本仓库中：

- `vendor/xiaomi/pandora-telephony`：通话组件。同步 `TheMuppets/proprietary_vendor_xiaomi_sm8450-common` 和 `LineageOS/android_hardware_xiaomi` 后，在源码根目录运行 `device/xiaomi/pandora/tools/make-pandora-telephony.py` 生成。
- `vendor/xiaomi/pandora-audio`：`libaudiohalvendorextn.so` 和 `qti-audio-types-aidl-V1-ndk.so`，从自己手机的 `system_ext/lib64` 提取，并各写一个同名的 `cc_prebuilt_library_shared` 模块。缺少它们时通话没有声音。

## 依赖的其他改动

- `android_frameworks_opt_telephony`：识别可插拔 eUICC
- `android_frameworks_av`：高通音频参数转换
- `android_frameworks_base`、`android_packages_apps_Settings`：指纹、人脸、背屏和连续圆角
- `packages/apps/OpenEUICC`：eSIM 管理
- `android_frameworks_native`：两块屏幕同时亮起时主屏不等待背屏（[#2](https://github.com/ArkUI-Project/android_frameworks_native/pull/2)）

## 注意

通话组件是 4 KiB 对齐的预编译文件，因此关闭了 16 KiB 对齐检查。`service_contexts` 中不要重复声明高通规则里已有的服务：标签不一致会使 `servicemanager` 无法启动，手机会退回 fastboot。

## 开发约定

遵循组织的 [开发约定](https://github.com/ArkUI-Project/arkui-tools/blob/main/AGENTS.md)：只适用于这台设备的代码和配置都放在本仓库，公共仓库只提供中性的接口。提交标题使用 `type(模块): 英文祈使句`。

## 许可证

除另有注明的文件外，本仓库采用 [Apache License 2.0](LICENSE)。`configs/displayconfig/display_id_*.xml` 和 `overlays/FrameworksResPandora/res/xml/power_profile.xml` 中的亮度与功耗数值取自本机的原厂固件。厂商的专有程序和库不在本仓库中。
