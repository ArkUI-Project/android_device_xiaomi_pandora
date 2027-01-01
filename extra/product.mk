#
# SPDX-License-Identifier: Apache-2.0
#
# Hook of vendor/lineage for a generic image with the parts of the Xiaomi 17 Pro. Link this folder to
# vendor/extra and set PANDORA_TEST_IMAGE=true. Without the variable nothing changes. For Google
# services build the product lineage_gsi_arkui_gms_arm64 (needs vendor/gapps).

ifeq ($(PANDORA_TEST_IMAGE),true)
$(call inherit-product, device/xiaomi/pandora/system_extras.mk)
$(call inherit-product, device/xiaomi/pandora/telephony.mk)
$(call inherit-product, device/xiaomi/pandora/esim.mk)

# Test images only: allow "adb root" from an authorized computer. The product properties load last.
PRODUCT_PRODUCT_PROPERTIES += ro.debuggable=1
endif
