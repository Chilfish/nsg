package info.skyblond.nsp.data

import android.content.Context
import android.os.Build
import android.provider.Settings
import info.skyblond.nsp.service.BleHelpers
import java.security.MessageDigest
import java.util.Locale

/**
 * Controller identity used when there is no saved camera, fixed ID or advertised ID to reuse.
 *
 * It is derived from a value that survives uninstall/reinstall (ANDROID_ID is scoped to the
 * signing key and user since Android 8) instead of being generated randomly. The camera stores
 * the device ID + nonce from the first pairing, so a reinstalled app can recreate the same
 * identity, recognize the camera's advertisement and reconnect without deleting the pairing
 * on either side.
 */
data class ControllerIdentity(
    val device: Long,
    val nonce: Long,
    val controllerName: String
) {
    companion object {
        fun fromContext(context: Context): ControllerIdentity {
            val androidId = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ANDROID_ID
            ) ?: Build.FINGERPRINT
            return derive(androidId, Build.MODEL)
        }

        /** Pure derivation so the stability and wire constraints can be unit tested. */
        fun derive(seed: String, model: String): ControllerIdentity {
            val digest = MessageDigest.getInstance("SHA-256")
                .digest("nsg-controller-v1:$seed".toByteArray(Charsets.UTF_8))
            // Stage 1 requires the first byte on the wire (the LSB of the little-endian uint32)
            // to be 0x01; the other three bytes are derived from the digest.
            val device = (((digest[0].toLong() and 0xFF) shl 24) or
                ((digest[1].toLong() and 0xFF) shl 16) or
                ((digest[2].toLong() and 0xFF) shl 8) or 0x01L) and 0xFFFFFFFFL
            val nonce = (((digest[3].toLong() and 0xFF) shl 24) or
                ((digest[4].toLong() and 0xFF) shl 16) or
                ((digest[5].toLong() and 0xFF) shl 8) or
                (digest[6].toLong() and 0xFF)) and 0xFFFFFFFFL
            val suffixValue = ((digest[7].toInt() and 0xFF) shl 8) or (digest[8].toInt() and 0xFF)
            val suffix = String.format(Locale.US, "_%04d", suffixValue % 10000)
            return ControllerIdentity(
                device = device,
                nonce = nonce,
                controllerName = BleHelpers.snapBridgeControllerName(model, suffix)
            )
        }
    }
}
