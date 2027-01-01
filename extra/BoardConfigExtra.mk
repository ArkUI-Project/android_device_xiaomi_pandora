#
# SPDX-License-Identifier: Apache-2.0
#
# See product.mk. The Qualcomm calling packages need their own domain to reach the modem
# services. Only the system-side policy is added: the phone's vendor policy stays as it is.

ifeq ($(PANDORA_TEST_IMAGE),true)
TARGET_USES_PREBUILT_VENDOR_SEPOLICY := true
include device/qcom/sepolicy/SEPolicy.mk
SYSTEM_EXT_PRIVATE_SEPOLICY_DIRS += device/xiaomi/pandora/sepolicy/system_ext/private
endif
