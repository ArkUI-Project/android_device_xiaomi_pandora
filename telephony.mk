# SPDX-License-Identifier: Apache-2.0
# The packages come from a subset made by make-pandora-telephony.py.
PRODUCT_SOONG_NAMESPACES += vendor/xiaomi/pandora-telephony

# These imported 4 KiB ELF prebuilts have no per-module exemption.
# Keep platform linker alignment at 16 KiB. Requires a compatible runtime.
PRODUCT_CHECK_PREBUILT_MAX_PAGE_SIZE := false

PRODUCT_SYSTEM_EXT_PROPERTIES += ro.telephony.sim_slots.count=2 telephony.active_modems.max_count=2

PRODUCT_PACKAGES += TelephonyResPandora CarrierConfigResPandora
PRODUCT_PACKAGES += telephony-ext xiaomi-telephony-stub
PRODUCT_BOOT_JARS += telephony-ext xiaomi-telephony-stub

PRODUCT_PACKAGES += extphonelib extphonelib.xml ims-ext-common ims_ext_common.xml
PRODUCT_PACKAGES += qti-telephony-utils qti_telephony_utils.xml
PRODUCT_PACKAGES += qti-telephony-hidl-wrapper qti_telephony_hidl_wrapper.xml
PRODUCT_PACKAGES += qti-telephony-hidl-wrapper-prd qti_telephony_hidl_wrapper_prd.xml

PRODUCT_PACKAGES += \
    ims \
    QtiTelephony \
    qcrilmsgtunnel \
    QtiTelephonyService \
    ImsRcsService \
    uimgbaservice \
    QtiTelephonyCompat \
    qcrilhook \
    vendor.qti.ims.factory-V2.0-java \
    vendor.qti.ims.connection-V1.0-java \
    vendor.qti.ims.rcsuce-V1.0-java \
    vendor.qti.ims.rcssip-V1.0-java \
    vendor.qti.ims.factory-V2.1-java \
    vendor.qti.ims.rcsuce-V1.1-java \
    vendor.qti.ims.rcssip-V1.1-java \
    vendor.qti.ims.factory-V2.2-java \
    vendor.qti.ims.rcsuce-V1.2-java \
    vendor.qti.ims.rcssip-V1.2-java \
    vendor.qti.ims.factoryaidlservice-V1-java \
    vendor.qti.ims.rcssipaidlservice-V1-java \
    vendor.qti.ims.rcsuceaidlservice-V1-java \
    vendor.qti.ims.connectionaidlservice-V1-java \
    uimgbalibrary \
    uimgbamanagerlibrary \
    uimservicelibrary

# libimsmedia_jni loads lib-imsvt.so via dlopen. All imports are arm64 only.
PRODUCT_PACKAGES += \
    libimsmedia_jni \
    libimscamera_jni \
    lib-imsvt \
    lib-imsvideocodec \
    lib-imsvtutils \
    vendor.qti.imsrtpservice@3.0 \
    vendor.qti.imsrtpservice@3.1 \
    vendor.qti.ImsRtpService-V1-ndk \
    libdiag_system \
    lib-imsvtextutils \
    vendor.qti.diaghal@1.0 \
    vendor.qti.diaghal-V1-ndk

# These XML files are copy rules in the donor, not Soong modules.
PRODUCT_COPY_FILES += \
    vendor/xiaomi/pandora-telephony/proprietary/system_ext/etc/permissions/qcrilhook.xml:$(TARGET_COPY_OUT_SYSTEM_EXT)/etc/permissions/qcrilhook.xml \
    vendor/xiaomi/pandora-telephony/proprietary/system_ext/etc/permissions/qti_permissions.xml:$(TARGET_COPY_OUT_SYSTEM_EXT)/etc/permissions/qti_permissions.xml \
    vendor/xiaomi/pandora-telephony/proprietary/system_ext/etc/permissions/telephony_system-ext_privapp-permissions-qti.xml:$(TARGET_COPY_OUT_SYSTEM_EXT)/etc/permissions/telephony_system-ext_privapp-permissions-qti.xml \
    vendor/xiaomi/pandora-telephony/proprietary/system_ext/etc/permissions/vendor.qti.ims.rcsservice.xml:$(TARGET_COPY_OUT_SYSTEM_EXT)/etc/permissions/vendor.qti.ims.rcsservice.xml \
    vendor/xiaomi/pandora-telephony/proprietary/system_ext/etc/sysconfig/qti_telephony_system_packages_config.xml:$(TARGET_COPY_OUT_SYSTEM_EXT)/etc/sysconfig/qti_telephony_system_packages_config.xml \
    vendor/xiaomi/pandora-telephony/proprietary/product/etc/permissions/UimGba.xml:$(TARGET_COPY_OUT_PRODUCT)/etc/permissions/UimGba.xml \
    vendor/xiaomi/pandora-telephony/proprietary/product/etc/permissions/UimGbaManager.xml:$(TARGET_COPY_OUT_PRODUCT)/etc/permissions/UimGbaManager.xml \
    vendor/xiaomi/pandora-telephony/proprietary/product/etc/permissions/UimService.xml:$(TARGET_COPY_OUT_PRODUCT)/etc/permissions/UimService.xml
