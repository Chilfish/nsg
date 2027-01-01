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
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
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
import androidx.compose.ui.unit.dp
import info.skyblond.nsp.BuildConfig
import info.skyblond.nsp.R
import info.skyblond.nsp.ui.theme.Motion
import org.json.JSONObject

const val APP_REPOSITORY_URL = "https://github.com/Chilfish/nsg"
const val APP_REPOSITORY_ISSUES_URL = "$APP_REPOSITORY_URL/issues"
const val APP_LICENSE_URL = "$APP_REPOSITORY_URL/blob/main/LICENSE"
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
    initiallyExpanded: Boolean = false
) {
    var licensesExpanded by rememberSaveable { mutableStateOf(initiallyExpanded) }

    Scaffold(modifier = modifier) { padding ->
        ScreenColumn(
            contentPadding = padding,
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            AboutHeader(onBack = onBack)

            AboutIdentity(versionName = versionName)

            AboutSection(title = stringResource(R.string.about_section_links)) {
                AboutLinkRow(
                    title = stringResource(R.string.about_source_code),
                    subtitle = stringResource(R.string.about_source_code_body),
                    icon = { Icon(Icons.Filled.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    onClick = { onOpenUrl(APP_REPOSITORY_URL) }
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
