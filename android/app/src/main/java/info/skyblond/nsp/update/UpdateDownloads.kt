package info.skyblond.nsp.update

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.provider.Settings
import androidx.core.content.FileProvider
import java.io.File
import java.security.MessageDigest

/**
 * Turns a downloaded APK over to the system installer. Android never lets an app install a
 * package silently: the user confirms the system dialog after granting "install unknown apps".
 */
object ApkInstaller {

    fun canInstallUnknownApps(context: Context): Boolean = context.packageManager.canRequestPackageInstalls()

    /** Opens the per-app "install unknown apps" switch. */
    fun openInstallPermissionSettings(context: Context) {
        val intent = Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${context.packageName}")
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }

    /** Fires the system package installer for [file], served through our FileProvider. */
    fun install(context: Context, file: File) {
        check(file.exists()) { "APK file is missing: ${file.name}" }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }
}

/**
 * Thin wrapper over [DownloadManager]. Files land in the app's private external files dir
 * (`Android/data/<package>/files/Download/updates/`), so no storage permission is needed and
 * development and release builds never collide.
 */
class ApkDownloadManager(private val context: Context) {

    private val manager: DownloadManager
        get() = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager

    /** Directory DownloadManager writes into; must match [download]. */
    val directory: File
        get() = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)?.let { File(it, "updates") }
            ?: File(context.filesDir, "updates")

    fun download(asset: UpdateAsset): Long {
        directory.mkdirs()
        val request = DownloadManager.Request(Uri.parse(asset.url)).apply {
            setTitle(asset.name)
            setDescription("Nikon Smart GPS update")
            setMimeType("application/vnd.android.package-archive")
            setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            setDestinationInExternalFilesDir(context, Environment.DIRECTORY_DOWNLOADS, "updates/${asset.name}")
            setAllowedOverMetered(true)
            setAllowedOverRoaming(false)
        }
        return manager.enqueue(request)
    }

    /** The file for [asset] once the download finished, or null when it is still missing. */
    fun fileFor(asset: UpdateAsset): File? = File(directory, asset.name).takeIf { it.isFile && it.length() > 0 }

    /**
     * Waits for [downloadId] to finish. Blocking; call from an IO dispatcher. Returns the APK
     * file after its sha256 matches the manifest (the file is deleted on mismatch).
     */
    fun awaitFile(downloadId: Long, asset: UpdateAsset, pollMs: Long = 500L): File {
        val query = DownloadManager.Query().setFilterById(downloadId)
        while (true) {
            val cursor = manager.query(query) ?: throw IllegalStateException("Download query failed")
            val status = cursor.use {
                if (!it.moveToFirst()) throw IllegalStateException("Download not found")
                it.getInt(it.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)) to
                    it.getInt(it.getColumnIndexOrThrow(DownloadManager.COLUMN_REASON))
            }
            when (status.first) {
                DownloadManager.STATUS_SUCCESSFUL -> break
                DownloadManager.STATUS_FAILED -> throw IllegalStateException("Download failed (reason ${status.second})")
                DownloadManager.STATUS_RUNNING, DownloadManager.STATUS_PENDING -> Thread.sleep(pollMs)
                else -> throw IllegalStateException("Unexpected download status ${status.first}")
            }
        }
        val file = fileFor(asset) ?: throw IllegalStateException("Downloaded file is missing")
        if (asset.sha256.isNotBlank() && !sha256Matches(file, asset.sha256)) {
            file.delete()
            throw IllegalStateException("Checksum mismatch")
        }
        return file
    }

    fun remove(downloadId: Long) {
        manager.remove(downloadId)
    }

    /** True when the file on disk already matches the manifest checksum (a finished download). */
    fun isComplete(asset: UpdateAsset): Boolean {
        val file = fileFor(asset) ?: return false
        return asset.sha256.isBlank() || sha256Matches(file, asset.sha256)
    }

    companion object {
        fun sha256Matches(file: File, expectedHex: String): Boolean {
            val digest = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { input ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    digest.update(buffer, 0, read)
                }
            }
            val actual = digest.digest().joinToString("") { "%02x".format(it) }
            return actual.equals(expectedHex.trim(), ignoreCase = true)
        }
    }
}
