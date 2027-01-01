package info.skyblond.nsp.ble

import java.util.UUID

sealed class BleEvent {
    data object Connected : BleEvent()
    data class Disconnected(val status: Int = 0) : BleEvent()
    data object ServicesDiscovered : BleEvent()
    data object SubscriptionsEnabled : BleEvent()
    data class MtuChanged(val mtu: Int) : BleEvent()
    data class PairIndication(val data: ByteArray) : BleEvent()
    data class Not1Notification(val data: ByteArray) : BleEvent()
    data class WriteDone(val uuid: UUID, val status: Int) : BleEvent()
    data class Error(val message: String) : BleEvent()
    data class CameraInfoRead(val info: CameraInfo) : BleEvent()
}

/** What the camera reports about itself over GATT, when the characteristic is present. */
data class CameraInfo(
    /** ASCII model / name string from the device information service, e.g. "Mock Camera". */
    val model: String? = null,
    /** Camera serial number from handshake stage 4, when known. */
    val serial: String? = null,
    /** Battery level percentage (0-100) from Device Information 0x2A19, if supported. */
    val batteryPercent: Int? = null,
    /** True if the GATT table exposes a characteristic that the camera can notify (e.g. 0x200A). */
    val supportsCameraPush: Boolean = false
)
