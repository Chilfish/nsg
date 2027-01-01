package info.skyblond.nsp.update

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * Fetches the release manifest published as a release asset. The manifest lives next to the
 * APK at `github.com/.../releases/latest/download/`, which redirects to the newest published
 * release, so the app never touches the GitHub API and cannot hit its anonymous rate limit.
 */
class UpdateChecker(
    private val manifestUrl: String = DEFAULT_MANIFEST_URL,
    private val fetch: (String) -> String = ::httpGet
) {
    /** Blocking; call from a background dispatcher. */
    fun check(currentVersionName: String): UpdateCheckResult {
        val text = try {
            fetch(manifestUrl)
        } catch (e: IOException) {
            return UpdateCheckResult.Failed(e.message ?: "Network error")
        }
        val manifest = UpdateManifest.parse(text)
            ?: return UpdateCheckResult.Failed("Malformed update manifest")
        return when (val result = evaluateUpdate(currentVersionName, manifest)) {
            is UpdateCheckResult.Available -> UpdateCheckResult.Available(
                result.manifest.copy(history = fetchHistory(currentVersionName, result.manifest))
            )
            else -> result
        }
    }

    /**
     * Pulls the release notes of every version between the installed one and the latest, from
     * each release's published manifest. Failures are skipped so a missing old asset never
     * blocks the update itself.
     */
    private fun fetchHistory(currentVersionName: String, manifest: UpdateManifest): List<VersionNotes> {
        if (manifest.previousVersions.isEmpty()) return emptyList()
        val current = AppVersion.parse(currentVersionName) ?: return emptyList()
        val latest = AppVersion.parse(manifest.versionName) ?: return emptyList()
        val repoBase = manifest.apk.url.substringBefore("/releases/download/")
            .takeIf { it != manifest.apk.url }
            ?: return emptyList()
        return manifest.previousVersions
            .mapNotNull { raw ->
                val version = raw.trim().removePrefix("v")
                val parsed = AppVersion.parse(version) ?: return@mapNotNull null
                if (parsed <= current || parsed >= latest) null else version to parsed
            }
            .sortedByDescending { it.second }
            .mapNotNull { (version, _) ->
                try {
                    val previous = UpdateManifest.parse(
                        fetch("$repoBase/releases/download/v$version/update-manifest.json")
                    ) ?: return@mapNotNull null
                    if (previous.versionName != version || previous.notes.isBlank()) return@mapNotNull null
                    VersionNotes(version, previous.notes)
                } catch (_: Exception) {
                    null
                }
            }
    }

    companion object {
        const val DEFAULT_MANIFEST_URL =
            "https://github.com/Chilfish/nsg/releases/latest/download/update-manifest.json"

        private const val CONNECT_TIMEOUT_MS = 10_000
        private const val READ_TIMEOUT_MS = 10_000

        fun httpGet(url: String): String {
            val connection = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                instanceFollowRedirects = true
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", "NSG-Android")
            }
            try {
                val code = connection.responseCode
                if (code !in 200..299) {
                    throw IOException("Update server returned HTTP $code")
                }
                return connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            } finally {
                connection.disconnect()
            }
        }
    }
}
