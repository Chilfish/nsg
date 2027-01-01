package info.skyblond.nsp.data

/** Which app-saved pairing records the user chose to remove. */
data class PairingDataSelection(
    val cameraNames: Set<String> = emptySet(),
    val removeControllerName: Boolean = false,
    val removeFixedId: Boolean = false
) {
    val isEmpty: Boolean
        get() = cameraNames.isEmpty() && !removeControllerName && !removeFixedId
}
