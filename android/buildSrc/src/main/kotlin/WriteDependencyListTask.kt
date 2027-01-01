import org.gradle.api.DefaultTask
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.TaskAction

/** A project entry as written into `dependencies.json`. */
private data class ProjectEntry(val name: String, val url: String, val license: String)

private const val APACHE_2 = "Apache License 2.0"

/**
 * Maps a Maven group or `group:module` prefix to the project it belongs to. The first matching
 * prefix wins, so module-specific entries (org.jetbrains.kotlinx:kotlinx-serialization) must
 * come before broader group entries (org.jetbrains.kotlinx). Add an entry when a new library
 * is introduced; unmapped dependencies are reported as warnings so a missing licence entry
 * cannot silently disappear from the About screen.
 */
private val projectByCoordinatePrefix: List<Pair<String, ProjectEntry>> = listOf(
    "androidx." to ProjectEntry("AndroidX", "https://developer.android.com/jetpack/androidx", APACHE_2),
    "com.google.android." to ProjectEntry("AndroidX", "https://developer.android.com/jetpack/androidx", APACHE_2),
    "com.google.guava" to ProjectEntry("Guava", "https://github.com/google/guava", APACHE_2),
    "com.google.code.findbugs" to ProjectEntry("JSR 305", "https://code.google.com/archive/p/jsr-305/", "BSD 3-Clause License"),
    "org.jetbrains.kotlinx:kotlinx-serialization" to ProjectEntry(
        "kotlinx.serialization", "https://github.com/Kotlin/kotlinx.serialization", APACHE_2
    ),
    "org.jetbrains.kotlinx" to ProjectEntry(
        "kotlinx.coroutines", "https://github.com/Kotlin/kotlinx.coroutines", APACHE_2
    ),
    "org.jetbrains.kotlin" to ProjectEntry("Kotlin", "https://github.com/JetBrains/kotlin", APACHE_2),
    "org.jetbrains" to ProjectEntry(
        "JetBrains Annotations", "https://github.com/JetBrains/java-annotations", APACHE_2
    ),
    "com.android.tools" to ProjectEntry(
        "AndroidX Core Library Desugaring", "https://developer.android.com/jetpack/androidx/releases/core", APACHE_2
    ),
    "org.jspecify" to ProjectEntry("JSpecify", "https://github.com/jspecify/jspecify", APACHE_2),
    "org.maplibre" to ProjectEntry(
        "MapLibre Native", "https://github.com/maplibre/maplibre-native", "BSD 2-Clause License"
    ),
    "com.squareup.okhttp3" to ProjectEntry(
        "OkHttp", "https://github.com/square/okhttp", APACHE_2
    ),
    "com.squareup.okio" to ProjectEntry(
        "Okio", "https://github.com/square/okio", APACHE_2
    ),
    "com.google.code.gson" to ProjectEntry(
        "Gson", "https://github.com/google/gson", APACHE_2
    ),
    "com.jakewharton.timber" to ProjectEntry(
        "Timber", "https://github.com/JakeWharton/timber", APACHE_2
    )
)

/**
 * Writes `dependencies.json` from the resolved runtime dependencies, so the in-app licence
 * list matches what actually ships in the APK instead of drifting.
 */
abstract class WriteDependencyListTask : DefaultTask() {
    /** `group:module:version` coordinates of the resolved runtime artifacts. */
    @get:Input
    abstract val artifactCoordinates: ListProperty<String>

    @get:Input
    abstract val projectName: Property<String>

    @get:OutputDirectory
    abstract val output: DirectoryProperty

    @TaskAction
    fun write() {
        val entries = artifactCoordinates.get()
            .map { raw ->
                val group = raw.substringBefore(':')
                val module = raw.substringAfter(':').substringBefore(':')
                group to module
            }
            .distinct()
            .mapNotNull { (group, module) ->
                val coordinate = "$group:$module"
                projectByCoordinatePrefix.firstOrNull { (prefix, _) ->
                    if (prefix.contains(':')) coordinate.startsWith(prefix) else group.startsWith(prefix)
                }?.second
                    ?: run {
                        logger.warn("WriteDependencyListTask: unmapped dependency $coordinate")
                        null
                    }
            }
            .let { all ->
                val seen = mutableListOf<String>()
                val result = mutableListOf<ProjectEntry>()
                for (e in all) {
                    if (!seen.contains(e.name)) {
                        seen.add(e.name)
                        result.add(e)
                    }
                }
                result
            }
            .sortedBy { it.name }

        val json = buildString {
            append("{\n")
            append("  \"projectName\": \"").append(projectName.get()).append("\",\n")
            append("  \"projects\": [\n")
            entries.forEachIndexed { index, entry ->
                append("    {\n")
                append("      \"name\": \"").append(entry.name).append("\",\n")
                append("      \"url\": \"").append(entry.url).append("\",\n")
                append("      \"license\": \"").append(entry.license).append("\"\n")
                append("    }").append(if (index == entries.lastIndex) "\n" else ",\n")
            }
            append("  ]\n")
            append("}\n")
        }
        val target = output.file("raw/dependencies.json").get().asFile
        target.parentFile.mkdirs()
        target.writeText(json)
    }
}
