package info.skyblond.nsp.update

import android.content.Context
import info.skyblond.nsp.data.SettingsRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Snapshot the About page renders: check outcome plus the state of the APK download. */
data class UpdateSnapshot(
    val check: UpdateUiState = UpdateUiState.Idle,
    /** Error from the latest manual check; kept alongside an available result on flaky reads. */
    val checkError: String? = null,
    val download: DownloadState = DownloadState.IDLE,
    val downloadError: String? = null
)

/**
 * Holds the manual update flow for the whole app: check the manifest, download the APK with
 * DownloadManager and hand it to the system installer. Nothing runs automatically; the last
 * successful check is persisted so reopening About remembers it.
 */
class UpdateCenter(
    context: Context,
    private val currentVersionName: String,
    private val scope: CoroutineScope,
    private val checker: UpdateChecker = UpdateChecker()
) {
    private val appContext = context.applicationContext
    private val settings = SettingsRepository(appContext)
    private val downloads = ApkDownloadManager(appContext)
    private val _state = MutableStateFlow(UpdateSnapshot())
    val state: StateFlow<UpdateSnapshot> = _state.asStateFlow()

    private var checkJob: Job? = null
    private var downloadJob: Job? = null
    private var downloadId: Long? = null

    init {
        val restored = restoreCheck()
        _state.value = UpdateSnapshot(
            check = restored,
            download = if (restored is UpdateUiState.Available && downloads.isComplete(restored.manifest.apk)) {
                DownloadState.READY
            } else {
                DownloadState.IDLE
            }
        )
    }

    /** Reconciles the known download state with what is actually on disk. */
    fun refreshDownloadState() {
        if (_state.value.check == UpdateUiState.Checking) return // a check in flight owns the state
        val available = _state.value.check as? UpdateUiState.Available ?: run {
            _state.update { it.copy(download = DownloadState.IDLE, downloadError = null) }
            return
        }
        if (downloadId != null) return // an active download owns the state until it finishes
        val complete = downloads.isComplete(available.manifest.apk)
        _state.update {
            it.copy(
                download = if (complete) DownloadState.READY else DownloadState.IDLE,
                downloadError = if (complete) null else it.downloadError
            )
        }
    }

    fun checkNow() {
        if (_state.value.check == UpdateUiState.Checking) return
        checkJob?.cancel()
        _state.update { it.copy(check = UpdateUiState.Checking, checkError = null, downloadError = null) }
        checkJob = scope.launch {
            val result = withContext(Dispatchers.IO) { checker.check(currentVersionName) }
            if (result is UpdateCheckResult.Failed) {
                // A flaky network must not hide a newer version the user was already offered.
                _state.update {
                    it.copy(
                        check = if (it.check is UpdateUiState.Available) it.check else UpdateUiState.Failed(result.reason),
                        checkError = result.reason
                    )
                }
                return@launch
            }
            val next = when (result) {
                is UpdateCheckResult.UpToDate -> UpdateUiState.UpToDate(result.currentVersionName)
                is UpdateCheckResult.Available -> UpdateUiState.Available(result.manifest)
                is UpdateCheckResult.Failed -> error("handled above")
            }
            persist(next)
            _state.update {
                val available = next as? UpdateUiState.Available
                val complete = available != null && downloads.isComplete(available.manifest.apk)
                it.copy(
                    check = next,
                    checkError = null,
                    download = if (complete) DownloadState.READY else DownloadState.IDLE,
                    downloadError = null
                )
            }
        }
    }

    fun startDownload() {
        val available = _state.value.check as? UpdateUiState.Available ?: return
        val asset = available.manifest.apk
        if (downloads.isComplete(asset)) {
            _state.update { it.copy(download = DownloadState.READY, downloadError = null) }
            return
        }
        if (_state.value.download == DownloadState.DOWNLOADING) return
        _state.update { it.copy(download = DownloadState.DOWNLOADING, downloadError = null) }
        downloadJob = scope.launch {
            try {
                val id = withContext(Dispatchers.IO) { downloads.download(asset) }
                downloadId = id
                withContext(Dispatchers.IO) { downloads.awaitFile(id, asset) }
                _state.update { it.copy(download = DownloadState.READY, downloadError = null) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update {
                    it.copy(download = DownloadState.FAILED, downloadError = e.message ?: "Download failed")
                }
            } finally {
                downloadId = null
            }
        }
    }

    fun cancelDownload() {
        downloadJob?.cancel()
        downloadJob = null
        downloadId?.let { downloads.remove(it) }
        downloadId = null
        _state.update { it.copy(download = DownloadState.IDLE, downloadError = null) }
    }

    /** Opens the system installer for the verified APK, or the unknown-apps setting first. */
    fun install() {
        val available = _state.value.check as? UpdateUiState.Available ?: return
        if (!ApkInstaller.canInstallUnknownApps(appContext)) {
            ApkInstaller.openInstallPermissionSettings(appContext)
            return
        }
        val file = downloads.fileFor(available.manifest.apk) ?: run {
            _state.update { it.copy(download = DownloadState.IDLE, downloadError = "Downloaded file is missing") }
            return
        }
        try {
            ApkInstaller.install(appContext, file)
        } catch (e: Exception) {
            _state.update { it.copy(downloadError = e.message ?: "Could not open installer") }
        }
    }

    private fun persist(state: UpdateUiState) {
        val value = when (state) {
            is UpdateUiState.Available -> state.manifest.toJson()
            is UpdateUiState.UpToDate -> state.currentVersionName
            else -> null
        }
        settings.setLastUpdateCheck(value)
    }

    private fun restoreCheck(): UpdateUiState {
        val raw = settings.lastUpdateCheck() ?: return UpdateUiState.Idle
        if (raw.startsWith("{")) {
            val manifest = UpdateManifest.fromJson(raw)
            if (manifest != null) return UpdateUiState.Available(manifest)
        } else if (raw.isNotBlank()) {
            return UpdateUiState.UpToDate(raw)
        }
        return UpdateUiState.Idle
    }
}
