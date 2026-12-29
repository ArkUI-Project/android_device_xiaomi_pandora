#
# SPDX-License-Identifier: Apache-2.0
#

DEVICE_PATH := device/xiaomi/pandora

TARGET_ARCH := arm64
TARGET_ARCH_VARIANT := armv8-a-branchprot
TARGET_CPU_ABI := arm64-v8a
TARGET_CPU_VARIANT := generic

TARGET_BOARD_PLATFORM := canoe
TARGET_BOOTLOADER_BOARD_NAME := canoe
TARGET_NO_BOOTLOADER := true
TARGET_NO_KERNEL := true
TARGET_NO_RECOVERY := true

TARGET_SCREEN_DENSITY := 520

# Partitions, from lpdump on the device
BOARD_SUPER_PARTITION_SIZE := 13421772800
BOARD_SUPER_PARTITION_GROUPS := qti_dynamic_partitions
BOARD_QTI_DYNAMIC_PARTITIONS_SIZE := 13411287040
BOARD_QTI_DYNAMIC_PARTITIONS_PARTITION_LIST := system system_ext product
BOARD_SYSTEMIMAGE_FILE_SYSTEM_TYPE := ext4
BOARD_SYSTEM_EXTIMAGE_FILE_SYSTEM_TYPE := ext4
BOARD_PRODUCTIMAGE_FILE_SYSTEM_TYPE := ext4
# vendor and odm are stock and not built here; the build system only needs to know that they exist.
BOARD_VENDORIMAGE_FILE_SYSTEM_TYPE := erofs
BOARD_ODMIMAGE_FILE_SYSTEM_TYPE := erofs
BOARD_SYSTEMIMAGE_PARTITION_RESERVED_SIZE := 104857600
BOARD_SYSTEM_EXTIMAGE_PARTITION_RESERVED_SIZE := 52428800
BOARD_PRODUCTIMAGE_PARTITION_RESERVED_SIZE := 104857600
TARGET_COPY_OUT_SYSTEM_EXT := system_ext
TARGET_COPY_OUT_PRODUCT := product
TARGET_COPY_OUT_VENDOR := vendor
TARGET_COPY_OUT_ODM := odm
BOARD_USES_METADATA_PARTITION := true
TARGET_USERIMAGES_USE_EXT4 := true
TARGET_USERIMAGES_USE_F2FS := true

# Generic ramdisk. The stock init_boot carries the first-stage init of Android 17; this one matches the system built here.
BOARD_BOOT_HEADER_VERSION := 4
BOARD_INIT_BOOT_HEADER_VERSION := 4
BOARD_MKBOOTIMG_INIT_ARGS := --header_version $(BOARD_INIT_BOOT_HEADER_VERSION)
BOARD_INIT_BOOT_IMAGE_PARTITION_SIZE := 8388608
BOARD_RAMDISK_USE_LZ4 := true

BOARD_AVB_ENABLE := true

# Keep the stock vendor/odm CIL. Place Lineage dynamic policy in system_ext.
TARGET_USES_PREBUILT_VENDOR_SEPOLICY := true

# Export Qualcomm system_ext and product policy for the vendor's public types.
include device/qcom/sepolicy/SEPolicy.mk

# Domains of our own on the system side
SYSTEM_EXT_PRIVATE_SEPOLICY_DIRS += device/xiaomi/pandora/sepolicy/system_ext/private
