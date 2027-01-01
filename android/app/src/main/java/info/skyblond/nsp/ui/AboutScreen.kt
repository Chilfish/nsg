package info.skyblond.nsp.ui

import android.content.res.Resources
import androidx.annotation.RawRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import info.skyblond.nsp.BuildConfig
import info.skyblond.nsp.R
import info.skyblond.nsp.ui.theme.Motion
import info.skyblond.nsp.update.DownloadState
import info.skyblond.nsp.update.UpdateManifest
import info.skyblond.nsp.update.UpdateSnapshot
import info.skyblond.nsp.update.UpdateUiState
import org.json.JSONObject
import java.util.Locale

const val APP_REPOSITORY_URL = "https://github.com/Chilfish/nsg"
const val APP_REPOSITORY_ISSUES_URL = "$APP_REPOSITORY_URL/issues"
const val APP_UPSTREAM_URL = "https://github.com/hurui200320/nsg"
const val APP_LICENSE_URL = "$APP_REPOSITORY_URL/blob/master/LICENSE"
const val APP_LICENSE_NAME = "GNU AGPL-3.0-only"

/** One third-party project from `res/raw/dependencies.json`. */
data class OpenSourceDependency(val name: String, val url: String, val license: String)

/** Reads the licence list generated at build time from the jars that end up in the APK. */
fun readDependencies(resources: Resources, @RawRes rawId: Int = R.raw.dependencies): List<OpenSourceDependency> {
    val text = resources.openRawResource(rawId).bufferedReader().use { it.readText() }
    val projects = JSONObject(text).optJSONArray("projects") ?: return emptyList()
    return buildList {
        for (index in 0 until projects.length()) {
            val project = projects.optJSONObject(index) ?: continue
            val name = project.optString("name")
            if (name.isBlank()) continue
            add(
                OpenSourceDependency(
                    name = name,
                    url = project.optString("url"),
                    license = project.optString("license")
                )
            )
        }
    }
}

/**
 * Standard About page: app identity, repository and licence links, and the third-party
 * licence list. Links open in the browser through [onOpenUrl]; the screen itself has no
 * Android dependencies so it can be previewed and driven in instrumented tests.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AboutScreen(
    onBack: () -> Unit,
    onOpenUrl: (String) -> Unit,
    dependencies: List<OpenSourceDependency>,
    modifier: Modifier = Modifier,
    versionName: String = BuildConfig.VERSION_NAME,
    initiallyExpanded: Boolean = false,
    updateState: UpdateSnapshot = UpdateSnapshot(),
    onCheckUpdate: () -> Unit = {},
    onDownloadUpdate: () -> Unit = {},
    onCancelUpdateDownload: () -> Unit = {},
    onInstallUpdate: () -> Unit = {}
) {
    var licensesExpanded by rememberSaveable { mutableStateOf(initiallyExpanded) }
    val available = updateState.check as? UpdateUiState.Available
    var showReleaseNotes by rememberSaveable(available?.manifest?.versionName) { mutableStateOf(false) }

    Box(modifier = modifier.fillMaxSize()) {
        Scaffold(modifier = Modifier.fillMaxSize()) { padding ->
            ScreenColumn(
                contentPadding = padding,
                verticalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                AboutHeader(onBack = onBack)

                AboutIdentity(versionName = versionName)

                AboutUpdateSection(
                    state = updateState,
                    onCheck = onCheckUpdate,
                    onDownload = onDownloadUpdate,
                    onCancelDownload = onCancelUpdateDownload,
                    onInstall = onInstallUpdate,
                    onOpenUrl = onOpenUrl,
                    onShowReleaseNotes = { showReleaseNotes = true }
                )

                AboutSection(title = stringResource(R.string.about_section_links)) {
                    AboutLinkRow(
                        title = stringResource(R.string.about_source_code),
                        subtitle = stringResource(R.string.about_source_code_body),
                        icon = { Icon(Icons.Filled.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp)) },
                        onClick = { onOpenUrl(APP_REPOSITORY_URL) }
                    )
                    AboutLinkRow(
                        title = stringResource(R.string.about_upstream_project),
                        subtitle = stringResource(R.string.about_upstream_project_body),
                        icon = { Icon(Icons.Filled.Info, contentDescription = null, modifier = Modifier.size(18.dp)) },
                        onClick = { onOpenUrl(APP_UPSTREAM_URL) }
                    )
                    AboutLinkRow(
                        title = stringResource(R.string.about_report_issue),
                        subtitle = stringResource(R.string.about_report_issue_body),
                        icon = { Icon(Icons.Filled.Build, contentDescription = null, modifier = Modifier.size(18.dp)) },
                        onClick = { onOpenUrl(APP_REPOSITORY_ISSUES_URL) }
                    )
                }

                AboutSection(title = stringResource(R.string.about_section_license)) {
                    AboutLinkRow(
                        title = stringResource(R.string.about_license, APP_LICENSE_NAME),
                        subtitle = stringResource(R.string.about_license_body),
                        icon = { Icon(Icons.Filled.Info, contentDescription = null, modifier = Modifier.size(18.dp)) },
                        onClick = { onOpenUrl(APP_LICENSE_URL) }
                    )
                    AboutExpandableRow(
                        title = stringResource(R.string.about_open_source_licenses),
                        subtitle = pluralStringResource(R.plurals.about_open_source_licenses_count, dependencies.size, dependencies.size),
                        expanded = licensesExpanded,
                        onToggle = { licensesExpanded = !licensesExpanded }
                    ) {
                        Column(
                            modifier = Modifier.padding(start = 48.dp, end = 16.dp, bottom = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            if (dependencies.isEmpty()) {
                                Text(
                                    text = stringResource(R.string.about_open_source_licenses_empty),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            } else {
                                dependencies.forEach { dependency ->
                                    DependencyRow(dependency = dependency, onOpenUrl = onOpenUrl)
                                }
                            }
                            Text(
                                text = stringResource(R.string.about_credits),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                Text(
                    text = stringResource(R.string.about_disclaimer),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 16.dp)
                )
            }
        }

        if (available != null) {
            val manifest = available.manifest
            val versions = remember(manifest, versionName) { manifest.notesFor(versionName) }
            ReleaseNotesOverlay(
                visible = showReleaseNotes,
                currentVersionName = versionName,
                manifest = manifest,
                versions = versions,
                download = updateState.download,
                downloadError = updateState.downloadError,
                onDismiss = { showReleaseNotes = false },
                onOpenUrl = onOpenUrl,
                onOpenReleasePage = { onOpenUrl(releaseUrl(manifest.tag)) },
                onDownload = onDownloadUpdate,
                onCancelDownload = onCancelUpdateDownload,
                onInstall = onInstallUpdate
            )
        }
    }
}

@Composable
private fun AboutHeader(onBack: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        FilledTonalIconButton(onClick = onBack) {
            Icon(
                Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = stringResource(R.string.cd_back)
            )
        }
        Spacer(Modifier.width(12.dp))
        Text(
            text = stringResource(R.string.about_title),
            style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.SemiBold)
        )
    }
}

@Composable
private fun AboutIdentity(versionName: String) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Image(
            painter = painterResource(R.drawable.ic_about_app),
            contentDescription = null,
            modifier = Modifier.clip(RoundedCornerShape(22.dp)).size(72.dp)
        )
        Text(
            text = stringResource(R.string.app_name),
            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.SemiBold)
        )
        Text(
            text = stringResource(R.string.about_version, versionName),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = stringResource(R.string.about_summary),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .padding(top = 4.dp)
                .widthIn(max = 480.dp)
        )
    }
}

/**
 * Manual update entry: a row to check the published manifest and, when a newer version exists,
 * the release notes with a download → install action. Never checks on its own.
 */
@Composable
private fun AboutUpdateSection(
    state: UpdateSnapshot,
    onCheck: () -> Unit,
    onDownload: () -> Unit,
    onCancelDownload: () -> Unit,
    onInstall: () -> Unit,
    onOpenUrl: (String) -> Unit,
    onShowReleaseNotes: () -> Unit
) {
    val checking = state.check == UpdateUiState.Checking
    val status = when (val check = state.check) {
        UpdateUiState.Idle -> stringResource(R.string.about_update_idle)
        UpdateUiState.Checking -> stringResource(R.string.about_update_checking)
        is UpdateUiState.UpToDate -> stringResource(R.string.about_update_up_to_date)
        is UpdateUiState.Available -> stringResource(R.string.about_update_available, check.manifest.versionName)
        is UpdateUiState.Failed -> stringResource(R.string.about_update_failed, check.reason)
    }
    // A failed re-check keeps the version already offered and shows the error as a second line.
    val failureLine = when {
        state.check is UpdateUiState.Failed -> null // already the status line
        !state.checkError.isNullOrBlank() -> stringResource(R.string.about_update_failed, state.checkError)
        else -> null
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = stringResource(R.string.about_section_update),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 12.dp)
        )
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surfaceContainerLow
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    GlyphBadge(
                        size = 36.dp,
                        shape = RoundedCornerShape(14.dp),
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                    ) {
                        Icon(
                            Icons.Filled.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.about_update_title),
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = status,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (state.check is UpdateUiState.Failed) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }
                    FilledTonalButton(
                        onClick = onCheck,
                        enabled = !checking,
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        if (checking) {
                            AppLoadingIndicator(size = 18.dp)
                            Spacer(Modifier.width(8.dp))
                        }
                        Text(stringResource(R.string.about_update_check))
                    }
                }
                if (failureLine != null) {
                    Text(
                        text = failureLine,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
                val available = state.check as? UpdateUiState.Available
                if (available != null) {
                    AboutUpdateDetails(
                        manifest = available.manifest,
                        download = state.download,
                        onDownload = onDownload,
                        onCancelDownload = onCancelDownload,
                        onInstall = onInstall,
                        onShowReleaseNotes = onShowReleaseNotes,
                        onOpenReleaseNotes = { onOpenUrl(releaseUrl(available.manifest.tag)) }
                    )
                }
                if (state.download == DownloadState.FAILED && !state.downloadError.isNullOrBlank()) {
                    Text(
                        text = stringResource(R.string.about_update_download_failed, state.downloadError),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        }
    }
}

private fun releaseUrl(tag: String): String = "$APP_REPOSITORY_URL/releases/tag/$tag"

@Composable
private fun AboutUpdateDetails(
    manifest: UpdateManifest,
    download: DownloadState,
    onDownload: () -> Unit,
    onCancelDownload: () -> Unit,
    onInstall: () -> Unit,
    onShowReleaseNotes: () -> Unit,
    onOpenReleaseNotes: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (manifest.notes.isNotBlank()) {
            ReleaseNotesPreview(
                notes = manifest.notes,
                onClick = onShowReleaseNotes
            )
        } else {
            Text(
                text = stringResource(R.string.about_update_no_notes),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            TextButton(onClick = onOpenReleaseNotes) {
                Text(stringResource(R.string.about_update_release_notes))
            }
        }
        UpdateActionButton(
            sizeLabel = manifest.apk.sizeLabel,
            download = download,
            onDownload = onDownload,
            onCancelDownload = onCancelDownload,
            onInstall = onInstall,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

/**
 * Collapsed release-notes teaser in the update card: two plain-text lines in the system
 * language, tapping opens the full Markdown dialog so long notes never stretch the About page.
 */
@Composable
private fun ReleaseNotesPreview(notes: String, onClick: () -> Unit) {
    val language = remember {
        if (Locale.getDefault().language.startsWith("zh")) {
            ReleaseNoteLanguage.Chinese
        } else {
            ReleaseNoteLanguage.English
        }
    }
    val preview = remember(notes, language) { releaseNotesPlainText(notes, language) }
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClick = onClick),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        Row(
            modifier = Modifier.padding(start = 14.dp, end = 10.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = stringResource(R.string.about_update_release_notes),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = preview,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun AboutSection(
    title: String,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 12.dp)
        )
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surfaceContainerLow
        ) {
            Column(content = content)
        }
    }
}

@Composable
private fun AboutLinkRow(
    title: String,
    subtitle: String?,
    icon: @Composable () -> Unit,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        GlyphBadge(
            size = 36.dp,
            shape = RoundedCornerShape(14.dp),
            containerColor = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer
        ) { icon() }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(text = title, style = MaterialTheme.typography.titleMedium)
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Icon(
            Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
private fun AboutExpandableRow(
    title: String,
    subtitle: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    content: @Composable () -> Unit
) {
    val rotation by animateFloatAsState(
        targetValue = if (expanded) 90f else 0f,
        animationSpec = tween(Motion.DurationMedium, easing = Motion.EmphasizedDecelerate),
        label = "licensesChevron"
    )
    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .clickable(onClick = onToggle)
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            GlyphBadge(
                size = 36.dp,
                shape = RoundedCornerShape(14.dp),
                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer
            ) {
                Icon(Icons.Filled.List, contentDescription = null, modifier = Modifier.size(18.dp))
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(text = title, style = MaterialTheme.typography.titleMedium)
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .size(18.dp)
                    .graphicsLayer { rotationZ = rotation }
            )
        }
        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically(tween(Motion.DurationMedium, easing = Motion.EmphasizedDecelerate)) +
                fadeIn(tween(Motion.DurationMedium)),
            exit = shrinkVertically(tween(Motion.DurationShort, easing = Motion.EmphasizedAccelerate)) +
                fadeOut(tween(Motion.DurationShort))
        ) {
            content()
        }
    }
}

@Composable
private fun DependencyRow(
    dependency: OpenSourceDependency,
    onOpenUrl: (String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = dependency.name,
            style = MaterialTheme.typography.bodyLarge
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = dependency.license,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (dependency.url.isNotBlank()) {
                Text(
                    text = "\u00B7",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = stringResource(R.string.about_view_project),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .clickable { onOpenUrl(dependency.url) }
                        .padding(vertical = 2.dp)
                )
            }
        }
    }
}
