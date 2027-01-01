package info.skyblond.nsp.update

import org.json.JSONObject

/** SemVer 2.0.0 precedence: `1.0.0-alpha < 1.0.0`, build metadata is ignored. */
data class AppVersion(val core: List<Int>, val prerelease: List<String>? = null) : Comparable<AppVersion> {

    override fun compareTo(other: AppVersion): Int {
        val maxLen = maxOf(core.size, other.core.size)
        for (i in 0 until maxLen) {
            val a = core.getOrElse(i) { 0 }
            val b = other.core.getOrElse(i) { 0 }
            if (a != b) return a.compareTo(b)
        }
        val aPre = prerelease
        val bPre = other.prerelease
        return when {
            aPre == null && bPre == null -> 0
            aPre != null && bPre == null -> -1
            aPre == null && bPre != null -> 1
            else -> comparePrerelease(aPre!!, bPre!!)
        }
    }

    private fun comparePrerelease(a: List<String>, b: List<String>): Int {
        val maxLen = maxOf(a.size, b.size)
        for (i in 0 until maxLen) {
            if (i >= a.size) return -1
            if (i >= b.size) return 1
            val aNum = a[i].toIntOrNull()
            val bNum = b[i].toIntOrNull()
            val cmp = when {
                aNum != null && bNum != null -> aNum.compareTo(bNum)
                aNum != null -> -1
                bNum != null -> 1
                else -> a[i].compareTo(b[i])
            }
            if (cmp != 0) return cmp
        }
        return 0
    }

    companion object {
        /** Parses `1.2.3`, `v1.2.3`, `1.2.3-rc.1`, `1.2.3+5`; null when the core is not numeric. */
        fun parse(raw: String): AppVersion? {
            val withoutBuild = raw.trim().removePrefix("v").substringBefore("+")
            if (withoutBuild.isEmpty()) return null
            val hyphen = withoutBuild.indexOf('-')
            val corePart = if (hyphen >= 0) withoutBuild.substring(0, hyphen) else withoutBuild
            val prePart = if (hyphen >= 0) withoutBuild.substring(hyphen + 1) else null
            val core = corePart.split('.').map { it.toIntOrNull() ?: return null }
            if (core.isEmpty() || core.any { it < 0 }) return null
            val prerelease = prePart?.split('.')?.takeIf { it.isNotEmpty() && it.all(String::isNotEmpty) }
            if (prePart != null && prerelease == null) return null
            return AppVersion(core, prerelease)
        }
    }
}

/** One downloadable APK listed by the update manifest. */
data class UpdateAsset(
    val name: String,
    val url: String,
    val sizeBytes: Long,
    val sha256: String
) {
    /** Human-readable size shown next to the download action ("8.3 MB"), empty when unknown. */
    val sizeLabel: String
        get() = if (sizeBytes <= 0) "" else "%.1f MB".format(sizeBytes / 1_048_576.0)
}

/** Contents of the `update-manifest.json` asset published with every release. */
data class UpdateManifest(
    val versionName: String,
    val versionCode: Int,
    val tag: String,
    val publishedAt: String,
    val notes: String,
    val apk: UpdateAsset
) {
    fun toJson(): String = JSONObject()
        .put("versionName", versionName)
        .put("versionCode", versionCode)
        .put("tag", tag)
        .put("publishedAt", publishedAt)
        .put("notes", notes)
        .put(
            "apk",
            JSONObject()
                .put("name", apk.name)
                .put("url", apk.url)
                .put("size", apk.sizeBytes)
                .put("sha256", apk.sha256)
        )
        .toString()

    companion object {
        /** Inverse of [toJson] for the last-check cache; applies the same safety checks. */
        fun fromJson(text: String): UpdateManifest? {
            return try {
                val json = JSONObject(text)
                val apk = json.getJSONObject("apk")
                val versionName = json.getString("versionName")
                val tag = json.getString("tag")
                val url = apk.getString("url")
                if (AppVersion.parse(versionName) == null || tag != "v$versionName") return null
                if (!url.startsWith("https://")) return null
                UpdateManifest(
                    versionName = versionName,
                    versionCode = json.getInt("versionCode"),
                    tag = tag,
                    publishedAt = json.optString("publishedAt"),
                    notes = json.optString("notes"),
                    apk = UpdateAsset(
                        name = apk.optString("name"),
                        url = url,
                        sizeBytes = apk.optLong("size"),
                        sha256 = apk.optString("sha256")
                    )
                )
            } catch (_: Exception) {
                null
            }
        }

        /**
         * Parses the manifest and rejects anything that cannot be installed safely: a tag that
         * does not match `versionName`, or an APK URL that is not HTTPS, would turn a stale or
         * tampered asset into a broken install.
         */
        fun parse(text: String): UpdateManifest? {
            return try {
                val json = JSONObject(text)
                val apkJson = json.getJSONObject("apk")
                val versionName = json.getString("versionName")
                val tag = json.getString("tag")
                val url = apkJson.getString("url")
                if (AppVersion.parse(versionName) == null) return null
                if (tag != "v$versionName") return null
                if (!url.startsWith("https://")) return null
                UpdateManifest(
                    versionName = versionName,
                    versionCode = json.getInt("versionCode"),
                    tag = tag,
                    publishedAt = json.optString("publishedAt"),
                    notes = json.optString("notes"),
                    apk = UpdateAsset(
                        name = apkJson.optString("name"),
                        url = url,
                        sizeBytes = apkJson.optLong("size"),
                        sha256 = apkJson.optString("sha256")
                    )
                )
            } catch (_: Exception) {
                null
            }
        }
    }
}

/** State of the APK download for the available update. */
enum class DownloadState { IDLE, DOWNLOADING, READY, FAILED }

/** State of a manual update check, owned by `MainViewModel`. */
sealed interface UpdateUiState {
    data object Idle : UpdateUiState
    data object Checking : UpdateUiState
    data class UpToDate(val currentVersionName: String) : UpdateUiState
    data class Available(val manifest: UpdateManifest) : UpdateUiState
    data class Failed(val reason: String) : UpdateUiState
}

/** Outcome of [UpdateChecker.check]; the controller persists it and maps it to [UpdateUiState]. */
sealed interface UpdateCheckResult {
    data class UpToDate(val currentVersionName: String) : UpdateCheckResult
    data class Available(val manifest: UpdateManifest) : UpdateCheckResult
    data class Failed(val reason: String) : UpdateCheckResult
}

/** Compares [currentVersionName] with the manifest's version. */
fun evaluateUpdate(currentVersionName: String, manifest: UpdateManifest): UpdateCheckResult {
    val current = AppVersion.parse(currentVersionName)
        ?: return UpdateCheckResult.Failed("Unrecognised version $currentVersionName")
    val latest = AppVersion.parse(manifest.versionName)
        ?: return UpdateCheckResult.Failed("Unrecognised version ${manifest.versionName}")
    return if (latest > current) UpdateCheckResult.Available(manifest)
    else UpdateCheckResult.UpToDate(currentVersionName)
}
