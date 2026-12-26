// Adapted from MoHamed-B-M/Google-phone-enhancement (GPLv3).
package io.github.imhiccup7.dialer

import app.morphe.patcher.patch.patch
import app.morphe.patcher.patch.resourceXml

/**
 * F. Optional telephony-required flag relaxation.
 *
 * Manifest-only and deliberately idempotent: builds without the telephony feature declaration
 * are left unchanged. Package identity, providers, InCallService and dialer routing are untouched.
 */
@Suppress("unused")
val telephonyNotRequiredPatch = patch(
    name = "Do not require telephony hardware (optional)",
    description = "Sets android:required=\"false\" on <uses-feature android:name=\"android.hardware.telephony\" /> when it is declared.",
    default = false,
) {
    compatibleWith(GOOGLE_PHONE_COMPATIBILITY)

    execute {
        requireGooglePhone("TelephonyNotRequiredPatch")

        resourceXml("AndroidManifest.xml").use { manifest ->
            manifest.elements("uses-feature")
                .filter { it.attribute("android:name") == "android.hardware.telephony" }
                .forEach { it.setAttribute("android:required", "false") }
        }
    }
}
