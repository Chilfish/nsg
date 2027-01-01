package info.skyblond.nsp.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppVersionTest {

    @Test
    fun parse_acceptsPlainPrefixedAndPrereleaseVersions() {
        assertEquals(listOf(1, 0, 2), AppVersion.parse("1.0.2")?.core)
        assertEquals(listOf(1, 0, 2), AppVersion.parse("v1.0.2")?.core)
        val rc = AppVersion.parse("1.0.3-rc.1+5")
        assertEquals(listOf(1, 0, 3), rc?.core)
        assertEquals(listOf("rc", "1"), rc?.prerelease)
    }

    @Test
    fun parse_rejectsNonNumericOrMalformedInput() {
        assertNull(AppVersion.parse(""))
        assertNull(AppVersion.parse("v"))
        assertNull(AppVersion.parse("1.x.0"))
        assertNull(AppVersion.parse("1.0.0-"))
    }

    @Test
    fun compare_ordersByCoreThenPrerelease() {
        assertTrue(AppVersion.parse("1.0.10")!! > AppVersion.parse("1.0.9")!!)
        assertTrue(AppVersion.parse("1.1.0")!! > AppVersion.parse("1.0.99")!!)
        assertTrue(AppVersion.parse("2.0.0")!! > AppVersion.parse("1.99.99")!!)
        assertTrue(AppVersion.parse("1.0.0")!! > AppVersion.parse("1.0.0-rc.1")!!)
        assertTrue(AppVersion.parse("1.0.0-rc.2")!! > AppVersion.parse("1.0.0-rc.1")!!)
        assertTrue(AppVersion.parse("1.0.0-rc")!! > AppVersion.parse("1.0.0-beta")!!)
        assertEquals(0, AppVersion.parse("1.0.0+build.5")!!.compareTo(AppVersion.parse("1.0.0")!!))
        assertEquals(0, AppVersion.parse("v1.2")!!.compareTo(AppVersion.parse("1.2.0")!!))
    }
}

class UpdateManifestTest {

    private val validManifest = """
        {
          "versionName": "1.0.4",
          "versionCode": 5,
          "tag": "v1.0.4",
          "publishedAt": "2027-01-01T12:00:00Z",
          "notes": "Fixes camera wake on standby.",
          "apk": {
            "name": "nsg.apk",
            "url": "https://github.com/Chilfish/nsg/releases/download/v1.0.4/nsg.apk",
            "size": 8716288,
            "sha256": "abc123"
          }
        }
    """.trimIndent()

    @Test
    fun parse_readsTheFullManifest() {
        val manifest = UpdateManifest.parse(validManifest)!!
        assertEquals("1.0.4", manifest.versionName)
        assertEquals(5, manifest.versionCode)
        assertEquals("v1.0.4", manifest.tag)
        assertEquals("nsg.apk", manifest.apk.name)
        assertEquals(8_716_288L, manifest.apk.sizeBytes)
        assertEquals("8.3 MB", manifest.apk.sizeLabel)
    }

    @Test
    fun parse_rejectsTagThatDoesNotMatchVersionName() {
        assertNull(UpdateManifest.parse(validManifest.replace("\"v1.0.4\"", "\"v1.0.3\"")))
    }

    @Test
    fun parse_rejectsNonHttpsDownloadUrl() {
        assertNull(UpdateManifest.parse(validManifest.replace("https://github.com", "http://example.com")))
    }

    @Test
    fun parse_rejectsMalformedJsonAndMissingFields() {
        assertNull(UpdateManifest.parse("not json"))
        assertNull(UpdateManifest.parse("{}"))
        assertNull(UpdateManifest.parse(validManifest.replace("\"versionName\": \"1.0.4\",", "")))
    }

    @Test
    fun toJsonFromJson_roundTrips() {
        val manifest = UpdateManifest.parse(validManifest)!!
        assertEquals(manifest, UpdateManifest.fromJson(manifest.toJson()))
    }

    @Test
    fun evaluate_newerManifestIsAvailable() {
        val manifest = UpdateManifest.parse(validManifest)!!
        val result = evaluateUpdate("1.0.2", manifest)
        assertEquals(UpdateCheckResult.Available(manifest), result)
    }

    @Test
    fun evaluate_sameOrOlderManifestIsUpToDate() {
        val manifest = UpdateManifest.parse(validManifest)!!
        assertEquals(
            UpdateCheckResult.UpToDate("1.0.4"),
            evaluateUpdate("1.0.4", manifest)
        )
        assertEquals(
            UpdateCheckResult.UpToDate("1.0.5"),
            evaluateUpdate("1.0.5", manifest)
        )
    }

    @Test
    fun evaluate_badLocalVersionFailsInsteadOfClaimingUpToDate() {
        val manifest = UpdateManifest.parse(validManifest)!!
        assertTrue(evaluateUpdate("dev", manifest) is UpdateCheckResult.Failed)
    }

    @Test
    fun parseAndToJson_keepPreviousVersionsAndHistory() {
        val text = """
            {
              "versionName": "1.2.0",
              "versionCode": 7,
              "tag": "v1.2.0",
              "publishedAt": "2027-01-02T12:00:00Z",
              "notes": "- Latest notes",
              "previousVersions": ["1.1.0", "1.0.3"],
              "history": [
                { "versionName": "1.1.0", "notes": "- Older notes" }
              ],
              "apk": {
                "name": "nsg.apk",
                "url": "https://github.com/Chilfish/nsg/releases/download/v1.2.0/nsg.apk",
                "size": 8716288,
                "sha256": "abc123"
              }
            }
        """.trimIndent()
        val manifest = UpdateManifest.parse(text)!!
        assertEquals(listOf("1.1.0", "1.0.3"), manifest.previousVersions)
        assertEquals(listOf(VersionNotes("1.1.0", "- Older notes")), manifest.history)
        assertEquals(manifest, UpdateManifest.fromJson(manifest.toJson()))
    }

    @Test
    fun notesFor_mergesSkippedVersionsNewestFirst() {
        val manifest = UpdateManifest.parse(validManifest)!!.copy(
            versionName = "1.2.0",
            tag = "v1.2.0",
            notes = "- Latest notes",
            history = listOf(
                VersionNotes("1.0.3", "- Too old"),
                VersionNotes("1.1.0", "- Skipped notes"),
                VersionNotes("1.0.4", "- Current notes")
            )
        )
        assertEquals(
            listOf(
                VersionNotes("1.2.0", "- Latest notes"),
                VersionNotes("1.1.0", "- Skipped notes")
            ),
            manifest.notesFor("1.0.4")
        )
        assertEquals(
            listOf(
                VersionNotes("1.2.0", "- Latest notes"),
                VersionNotes("1.1.0", "- Skipped notes"),
                VersionNotes("1.0.4", "- Current notes"),
                VersionNotes("1.0.3", "- Too old")
            ),
            manifest.notesFor("1.0.2")
        )
    }
}

class UpdateCheckerTest {

    private val manifestText = """
        {
          "versionName": "1.0.4",
          "versionCode": 5,
          "tag": "v1.0.4",
          "publishedAt": "2027-01-01T12:00:00Z",
          "notes": "Fixes camera wake on standby.",
          "apk": {
            "name": "nsg.apk",
            "url": "https://github.com/Chilfish/nsg/releases/download/v1.0.4/nsg.apk",
            "size": 8716288,
            "sha256": "abc123"
          }
        }
    """.trimIndent()

    @Test
    fun check_reportsAvailableManifestFromTheFetchedUrl() {
        var requested: String? = null
        val checker = UpdateChecker(manifestUrl = "https://example.test/update-manifest.json") { url ->
            requested = url
            manifestText
        }
        val result = checker.check("1.0.2")
        assertEquals("https://example.test/update-manifest.json", requested)
        assertTrue(result is UpdateCheckResult.Available)
        assertEquals("1.0.4", (result as UpdateCheckResult.Available).manifest.versionName)
    }

    @Test
    fun check_reportsUpToDateWhenManifestIsNotNewer() {
        val checker = UpdateChecker { manifestText }
        assertEquals(UpdateCheckResult.UpToDate("1.0.4"), checker.check("1.0.4"))
    }

    @Test
    fun check_networkErrorBecomesFailedResult() {
        val checker = UpdateChecker { throw java.io.IOException("timeout") }
        val result = checker.check("1.0.2")
        assertEquals(UpdateCheckResult.Failed("timeout"), result)
    }

    @Test
    fun check_malformedManifestBecomesFailedResult() {
        val checker = UpdateChecker { "<html>not json</html>" }
        assertTrue(checker.check("1.0.2") is UpdateCheckResult.Failed)
    }

    @Test
    fun check_fetchesNotesForSkippedVersions() {
        val latest = """
            {
              "versionName": "1.2.0",
              "versionCode": 7,
              "tag": "v1.2.0",
              "publishedAt": "2027-01-02T12:00:00Z",
              "notes": "- Latest notes",
              "previousVersions": ["1.1.0", "1.0.4", "1.0.3"],
              "apk": {
                "name": "nsg.apk",
                "url": "https://github.com/owner/nsg/releases/download/v1.2.0/nsg.apk",
                "size": 8716288,
                "sha256": "abc123"
              }
            }
        """.trimIndent()
        fun older(version: String) = """
            {
              "versionName": "$version",
              "versionCode": 5,
              "tag": "v$version",
              "publishedAt": "2027-01-01T12:00:00Z",
              "notes": "- Notes for $version",
              "apk": {
                "name": "nsg.apk",
                "url": "https://github.com/owner/nsg/releases/download/v$version/nsg.apk",
                "size": 8716288,
                "sha256": "abc123"
              }
            }
        """.trimIndent()
        val requested = mutableListOf<String>()
        val checker = UpdateChecker(manifestUrl = "https://example.test/update-manifest.json") { url ->
            requested += url
            when {
                url == "https://example.test/update-manifest.json" -> latest
                url.endsWith("/v1.1.0/update-manifest.json") -> older("1.1.0")
                url.endsWith("/v1.0.4/update-manifest.json") -> older("1.0.4")
                url.endsWith("/v1.0.3/update-manifest.json") -> throw java.io.IOException("HTTP 404")
                else -> throw java.io.IOException("unexpected url $url")
            }
        }
        val result = checker.check("1.0.2") as UpdateCheckResult.Available
        // Only versions newer than the installed one are fetched; 1.0.3 fails and is skipped.
        assertEquals(
            listOf(
                VersionNotes("1.1.0", "- Notes for 1.1.0"),
                VersionNotes("1.0.4", "- Notes for 1.0.4")
            ),
            result.manifest.history
        )
        assertEquals(
            listOf(
                "https://example.test/update-manifest.json",
                "https://github.com/owner/nsg/releases/download/v1.1.0/update-manifest.json",
                "https://github.com/owner/nsg/releases/download/v1.0.4/update-manifest.json",
                "https://github.com/owner/nsg/releases/download/v1.0.3/update-manifest.json"
            ),
            requested
        )
    }
}
