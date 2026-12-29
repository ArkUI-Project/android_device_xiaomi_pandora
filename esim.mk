#
# SPDX-License-Identifier: Apache-2.0
#
# The phone has no eUICC of its own. frameworks/opt/telephony recognizes removable ones by their
# ISD-R, OpenEUICC is the LPA behind the eSIM pages of Settings.

PRODUCT_PACKAGES += \
    OpenEUICC
