#
# SPDX-License-Identifier: Apache-2.0
#
# Everything the phone needs on the system side. Used by the full device build and, for test boots,
# by the generic image.

# ODM declares this system shared library in com.android.nfc_extras.xml.
PRODUCT_PACKAGES += com.android.nfc_extras

# Overlays
$(call inherit-product, device/xiaomi/pandora/overlays/pandora.mk)

# Brightness maps of both panels, from the stock product partition
PRODUCT_COPY_FILES += \
    device/xiaomi/pandora/configs/displayconfig/display_id_4630946949513469331.xml:$(TARGET_COPY_OUT_PRODUCT)/etc/displayconfig/display_id_4630946949513469331.xml \
    device/xiaomi/pandora/configs/displayconfig/display_id_4630946949513469332.xml:$(TARGET_COPY_OUT_PRODUCT)/etc/displayconfig/display_id_4630946949513469332.xml \
    device/xiaomi/pandora/configs/displayconfig/display_layout_configuration.xml:$(TARGET_COPY_OUT_PRODUCT)/etc/displayconfig/display_layout_configuration.xml

# Rules for the start that only a test build needs
PRODUCT_COPY_FILES += \
    device/xiaomi/pandora/configs/init/pandora-test-build.rc:$(TARGET_COPY_OUT_SYSTEM_EXT)/etc/init/pandora-test-build.rc

# Rear display page
PRODUCT_PACKAGES += PandoraRearDisplay

# Bluetooth. Stock enables the profiles in system_ext, without them there are neither headsets nor
# calls nor keyboards. The LE audio ones come from vendor.
PRODUCT_SYSTEM_EXT_PROPERTIES += \
    bluetooth.device.class_of_device=90,2,12 \
    bluetooth.device.default_name=Xiaomi17Pro \
    bluetooth.profile.a2dp.source.enabled=true \
    bluetooth.profile.asha.central.enabled=true \
    bluetooth.profile.avrcp.target.enabled=true \
    bluetooth.profile.bas.client.enabled=true \
    bluetooth.profile.gatt.enabled=true \
    bluetooth.profile.hfp.ag.enabled=true \
    bluetooth.profile.hid.device.enabled=true \
    bluetooth.profile.hid.host.enabled=true \
    bluetooth.profile.map.server.enabled=true \
    bluetooth.profile.opp.enabled=true \
    bluetooth.profile.pan.nap.enabled=true \
    bluetooth.profile.pan.panu.enabled=true \
    bluetooth.profile.pbap.server.enabled=true \
    bluetooth.profile.pbap.sim.enabled=true \
    bluetooth.profile.sap.server.enabled=true

# The audio HAL starts the voice path of a call on vendor parameters, which need a translator.
PRODUCT_SOONG_NAMESPACES += vendor/xiaomi/pandora-audio
PRODUCT_PACKAGES += \
    android.hardware.audio.parameter_parser.example_service \
    libaudiohalvendorextn \
    qti-audio-types-aidl-V1-ndk
PRODUCT_SYSTEM_EXT_PROPERTIES += \
    ro.audio.ihaladaptervendorextension_enabled=true \
    ro.audio.ihaladaptervendorextension_libname=libaudiohalvendorextn.so

# App compilation: as many threads as stock, and the apps in daily use ahead of time
PRODUCT_SYSTEM_EXT_PROPERTIES += \
    dalvik.vm.background-dex2oat-threads=4 \
    dalvik.vm.boot-dex2oat-threads=6 \
    dalvik.vm.dex2oat-threads=6
PRODUCT_DEXPREOPT_SPEED_APPS += \
    Dialer \
    Settings \
    TeleService

# Orientation of the rear touch panel
PRODUCT_COPY_FILES += \
    device/xiaomi/pandora/configs/idc/Xiaomi_Touch_Input_1.idc:$(TARGET_COPY_OUT_SYSTEM_EXT)/usr/idc/Xiaomi_Touch_Input_1.idc

# Attestation keys come from Google's provisioning server, as in the stock system. Apps that check
# the device's integrity ask for them.
PRODUCT_SYSTEM_EXT_PROPERTIES += \
    remote_provisioning.hostname=remoteprovisioning.googleapis.com \
    remote_provisioning.skip_network_consent_check=true

# Round corners with a continuous curvature, for windows as well as inside of apps
PRODUCT_SYSTEM_EXT_PROPERTIES += \
    debug.arkui.continuous_corners=true

# Two displays with clocks of their own. Without the first property every frame of the front display is presented
# together with one of the rear display, and waits for it whenever the two are out of step: up to every second frame
# was lost, for as long as the displays stayed on. With the other two, the front display always sets the pace while it
# is on, and not the one that happens to be faster at the moment or was on first.
PRODUCT_SYSTEM_EXT_PROPERTIES += \
    debug.sf.follower_display_backpressure=true \
    debug.sf.pacesetter_selection=false \
    debug.sf.primary_display_leads=true
