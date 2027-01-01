package info.skyblond.nsp.data

import org.json.JSONObject

/**
 * A previously paired Nikon camera. [device] and [nonce] are stored as unsigned 32-bit values.
 * [address] is the last-known BLE address; because the camera uses a random BLE address that
 * can change between sessions, the app scans for the camera by [name] when reconnecting.
 * [classicAddress] is the camera's classic Bluetooth address we bonded with (the camera keeps
 * its own advertised name in the system bond list, e.g. "Mock_Camera_0001"); optional for old
 * records.
 */
data class PairedCamera(
    val name: String,
    val address: String,
    val addressType: Int,
    val device: Long,
    val nonce: Long,
    val controllerName: String,
    val classicAddress: String? = null,
    /** Serial number reported by the camera in handshake stage 4, when known. */
    val serial: String? = null,
    /** User-chosen nickname shown in the UI, logs and notifications; [name] stays the identifier. */
    val alias: String? = null
) {
    /** Name shown to the user: the nickname when set, otherwise the camera's advertised name. */
    val displayName: String
        get() = alias?.trim()?.takeIf { it.isNotEmpty() } ?: name

    fun toJson(): String = JSONObject().apply {
        put("name", name)
        put("address", address)
        put("addressType", addressType)
        put("device", device)
        put("nonce", nonce)
        put("controllerName", controllerName)
        if (classicAddress != null) put("classicAddress", classicAddress)
        if (serial != null) put("serial", serial)
        if (alias != null) put("alias", alias)
    }.toString()

    companion object {
        const val MAX_ALIAS_LENGTH = 40

        fun normalizeAlias(raw: String?): String? =
            raw?.trim()?.takeIf { it.isNotEmpty() }?.take(MAX_ALIAS_LENGTH)

        fun fromJson(json: String): PairedCamera {
            val obj = JSONObject(json)
            return PairedCamera(
                name = obj.getString("name"),
                address = obj.getString("address"),
                addressType = obj.getInt("addressType"),
                device = obj.getLong("device"),
                nonce = obj.getLong("nonce"),
                controllerName = obj.getString("controllerName"),
                classicAddress = obj.optString("classicAddress", "").takeIf { it.isNotBlank() },
                serial = obj.optString("serial", "").takeIf { it.isNotBlank() },
                alias = normalizeAlias(obj.optString("alias", ""))
            )
        }
    }
}
