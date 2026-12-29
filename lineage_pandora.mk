#
# SPDX-License-Identifier: Apache-2.0
#

# The SoC has no 32-bit userspace and the stock vendor is 64-bit only.
$(call inherit-product, $(SRC_TARGET_DIR)/product/core_64_bit_only.mk)
# Keep the framework phone stack, omit telephony_vendor.mk (rild).
$(call inherit-product, $(SRC_TARGET_DIR)/product/aosp_base.mk)
$(call inherit-product, $(SRC_TARGET_DIR)/product/telephony_system.mk)
$(call inherit-product, $(SRC_TARGET_DIR)/product/telephony_system_ext.mk)
$(call inherit-product, $(SRC_TARGET_DIR)/product/telephony_product.mk)
$(call inherit-product, device/xiaomi/pandora/telephony.mk)
$(call inherit-product, device/xiaomi/pandora/esim.mk)

$(call inherit-product, device/xiaomi/pandora/device.mk)
$(call inherit-product, vendor/lineage/config/common_full_phone.mk)

PRODUCT_NAME := lineage_pandora
PRODUCT_DEVICE := pandora
PRODUCT_BRAND := Xiaomi
PRODUCT_MODEL := 25098PN5AC
PRODUCT_MANUFACTURER := Xiaomi
