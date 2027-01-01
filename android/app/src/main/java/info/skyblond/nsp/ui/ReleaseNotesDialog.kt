package info.skyblond.nsp.ui

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.List
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import info.skyblond.nsp.R
import info.skyblond.nsp.ui.theme.Motion
import info.skyblond.nsp.update.DownloadState
import info.skyblond.nsp.update.UpdateManifest
import info.skyblond.nsp.update.VersionNotes
import java.util.Locale

/**
 * In-window dialog overlay for release notes.
 *
 * It is drawn above the About screen instead of using a platform [androidx.compose.ui.window.Dialog]
 * so the app's [PredictiveBackHandler] receives the back gesture and can animate the card and
 * scrim with the finger, matching the rest of the app's navigation.
 */
@Composable
fun ReleaseNotesOverlay(
    visible: Boolean,
    currentVersionName: String,
    manifest: UpdateManifest,
    versions: List<VersionNotes>,
    download: DownloadState,
    downloadError: String?,
    onDismiss: () -> Unit,
    onOpenUrl: (String) -> Unit,
    onOpenReleasePage: () -> Unit,
    onDownload: () -> Unit,
    onCancelDownload: () -> Unit,
    onInstall: () -> Unit
) {
    var backProgress by remember { mutableFloatStateOf(0f) }
    val currentOnDismiss by rememberUpdatedState(onDismiss)
    PredictiveBackHandler(enabled = visible) { events ->
        try {
            events.collect { event -> backProgress = event.progress }
            currentOnDismiss()
        } finally {
            backProgress = 0f
        }
    }
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(Motion.DurationShort)) + scaleIn(
            initialScale = 0.94f,
            animationSpec = tween(Motion.DurationMedium, easing = Motion.EmphasizedDecelerate)
        ),
        exit = fadeOut(tween(Motion.DurationShort)) + scaleOut(
            targetScale = 0.96f,
            animationSpec = tween(Motion.DurationShort, easing = Motion.EmphasizedAccelerate)
        )
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black)
                    .graphicsLayer {
                        alpha = 0.32f * (1f - 0.6f * backProgress)
                    }
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onDismiss
                    )
            )
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 20.dp, vertical = 24.dp),
                contentAlignment = Alignment.Center
            ) {
                ReleaseNotesCard(
                    versionName = manifest.versionName,
                    currentVersionName = currentVersionName,
                    versions = versions,
                    apkSizeLabel = manifest.apk.sizeLabel,
                    apkUrl = manifest.apk.url,
                    download = download,
                    downloadError = downloadError,
                    onDismiss = onDismiss,
                    onOpenUrl = onOpenUrl,
                    onOpenReleasePage = onOpenReleasePage,
                    onDownload = onDownload,
                    onCancelDownload = onCancelDownload,
                    onInstall = onInstall,
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 560.dp)
                        .heightIn(max = maxHeight)
                        // Swallow taps on the card surface so they do not reach the scrim.
                        .pointerInput(Unit) { detectTapGestures { } }
                        .graphicsLayer {
                            val scale = 1f - 0.08f * backProgress
                            scaleX = scale
                            scaleY = scale
                            alpha = 1f - 0.25f * backProgress
                        }
                )
            }
        }
    }
}

/**
 * The dialog surface itself: pinned header, optional language switch, scrollable Markdown body
 * (merged per skipped version), pinned actions. Wraps its content for short notes and caps at
 * the available height for long ones.
 */
@Composable
fun ReleaseNotesCard(
    versionName: String,
    currentVersionName: String,
    versions: List<VersionNotes>,
    apkSizeLabel: String,
    apkUrl: String,
    download: DownloadState,
    downloadError: String?,
    onDismiss: () -> Unit,
    onOpenUrl: (String) -> Unit,
    onOpenReleasePage: () -> Unit,
    onDownload: () -> Unit,
    onCancelDownload: () -> Unit,
    onInstall: () -> Unit,
    modifier: Modifier = Modifier,
    initialLanguage: ReleaseNoteLanguage? = null
) {
    val surfaceColor = MaterialTheme.colorScheme.surfaceContainerHigh
    val scrollState = rememberScrollState()
    val parsed = remember(versions) {
        versions.map { entry ->
            entry.versionName to splitReleaseNotesByLanguage(parseReleaseNotes(entry.notes))
        }
    }
    val availableLanguages = remember(parsed) {
        ReleaseNoteLanguage.entries.filter { language ->
            parsed.any { (_, blocks) -> blocks.containsKey(language) }
        }
    }
    val systemLanguage = remember {
        if (Locale.getDefault().language.startsWith("zh")) {
            ReleaseNoteLanguage.Chinese
        } else {
            ReleaseNoteLanguage.English
        }
    }
    var selectedName by rememberSaveable(versions.joinToString(",") { it.versionName }) {
        mutableStateOf((initialLanguage ?: systemLanguage).name)
    }
    val requested = ReleaseNoteLanguage.entries.firstOrNull { it.name == selectedName } ?: systemLanguage
    val activeLanguage = if (availableLanguages.isEmpty() || requested in availableLanguages) {
        requested
    } else {
        availableLanguages.first()
    }
    val versionText = if (currentVersionName.isNotBlank() && currentVersionName != versionName) {
        stringResource(R.string.about_release_notes_upgrade, currentVersionName, versionName)
    } else {
        stringResource(R.string.about_version, versionName)
    }

    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.extraLarge,
        color = surfaceColor
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 12.dp, top = 16.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                GlyphBadge(
                    size = 40.dp,
                    shape = RoundedCornerShape(16.dp),
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                ) {
                    Icon(Icons.Filled.List, contentDescription = null, modifier = Modifier.size(20.dp))
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = stringResource(R.string.about_release_notes_title),
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold)
                    )
                    Text(
                        text = versionText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(
                        Icons.Filled.Close,
                        contentDescription = stringResource(R.string.action_close)
                    )
                }
            }
            if (availableLanguages.size > 1) {
                SingleChoiceSegmentedButtonRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp)
                        .padding(bottom = 12.dp)
                ) {
                    availableLanguages.forEachIndexed { index, language ->
                        SegmentedButton(
                            selected = activeLanguage == language,
                            onClick = { selectedName = language.name },
                            shape = SegmentedButtonDefaults.itemShape(
                                index = index,
                                count = availableLanguages.size
                            ),
                            colors = SegmentedButtonDefaults.colors(
                                activeContainerColor = MaterialTheme.colorScheme.primary,
                                activeContentColor = MaterialTheme.colorScheme.onPrimary,
                                activeBorderColor = Color.Transparent,
                                inactiveContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                inactiveContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                inactiveBorderColor = Color.Transparent
                            ),
                            icon = {},
                            label = {
                                Text(
                                    stringResource(
                                        when (language) {
                                            ReleaseNoteLanguage.Chinese -> R.string.about_release_notes_language_chinese
                                            ReleaseNoteLanguage.English -> R.string.about_release_notes_language_english
                                        }
                                    )
                                )
                            }
                        )
                    }
                }
            }
            Box(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(scrollState)
                        .padding(horizontal = 20.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        versions.forEachIndexed { index, entry ->
                            val byLanguage = parsed[index].second
                            val blocks = byLanguage[activeLanguage]
                                ?: byLanguage.values.firstOrNull().orEmpty()
                            if (blocks.isEmpty()) return@forEachIndexed
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                // The newest version is already named in the header subtitle;
                                // only older sections carry a pill so no version is shown twice.
                                if (versions.size > 1 && index > 0) {
                                    StatusPill(text = "v${entry.versionName}")
                                }
                                ReleaseNotesMarkdown(blocks = blocks, onOpenUrl = onOpenUrl)
                            }
                        }
                    }
                    if (apkUrl.isNotBlank()) {
                        Spacer(Modifier.height(16.dp))
                        Text(
                            text = stringResource(R.string.about_release_notes_apk_link),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = apkUrl,
                            style = MaterialTheme.typography.bodySmall.copy(
                                textDecoration = TextDecoration.Underline
                            ),
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.clickable { onOpenUrl(apkUrl) }
                        )
                    }
                    Spacer(Modifier.height(20.dp))
                }
                // Fades the clipped edge while more notes remain below the fold.
                if (scrollState.canScrollForward) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .height(20.dp)
                            .background(
                                Brush.verticalGradient(
                                    listOf(Color.Transparent, surfaceColor)
                                )
                            )
                    )
                }
            }
            if (download == DownloadState.FAILED && !downloadError.isNullOrBlank()) {
                Text(
                    text = stringResource(R.string.about_update_download_failed, downloadError),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(horizontal = 20.dp)
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 8.dp, end = 12.dp, top = 4.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TextButton(onClick = onOpenReleasePage) {
                    Text(stringResource(R.string.about_release_notes_view_on_github))
                }
                Spacer(Modifier.weight(1f))
                UpdateActionButton(
                    sizeLabel = apkSizeLabel,
                    download = download,
                    onDownload = onDownload,
                    onCancelDownload = onCancelDownload,
                    onInstall = onInstall
                )
            }
        }
    }
}

/** Download → cancel → install button shared by the update card and the release-notes dialog. */
@Composable
internal fun UpdateActionButton(
    sizeLabel: String,
    download: DownloadState,
    onDownload: () -> Unit,
    onCancelDownload: () -> Unit,
    onInstall: () -> Unit,
    modifier: Modifier = Modifier
) {
    val actionModifier = modifier.heightIn(min = 48.dp)
    when (download) {
        DownloadState.IDLE, DownloadState.FAILED -> Button(
            onClick = onDownload,
            modifier = actionModifier
        ) {
            Text(
                if (sizeLabel.isBlank()) stringResource(R.string.about_update_download)
                else stringResource(R.string.about_update_download_size, sizeLabel)
            )
        }

        DownloadState.DOWNLOADING -> OutlinedButton(
            onClick = onCancelDownload,
            modifier = actionModifier
        ) {
            AppLoadingIndicator(size = 18.dp)
            Spacer(Modifier.size(8.dp))
            Text(stringResource(R.string.about_update_cancel_download))
        }

        DownloadState.READY -> Button(
            onClick = onInstall,
            modifier = actionModifier
        ) {
            Text(stringResource(R.string.about_update_install))
        }
    }
}

/** Renders parsed release notes with the app's Material typography. */
@Composable
internal fun ReleaseNotesMarkdown(
    blocks: List<ReleaseNoteBlock>,
    onOpenUrl: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        blocks.forEach { block ->
            when (block) {
                is ReleaseNoteBlock.Heading -> {
                    val style = (if (block.level <= 2) {
                        MaterialTheme.typography.titleMedium
                    } else {
                        MaterialTheme.typography.titleSmall
                    }).copy(fontWeight = FontWeight.SemiBold)
                    Text(
                        text = releaseNoteAnnotated(block.text, onOpenUrl),
                        style = style,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }

                is ReleaseNoteBlock.Paragraph -> Text(
                    text = releaseNoteAnnotated(block.text, onOpenUrl),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )

                is ReleaseNoteBlock.BulletList -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    block.items.forEach { item ->
                        ReleaseNoteListItem(marker = "•", item = item, onOpenUrl = onOpenUrl)
                    }
                }

                is ReleaseNoteBlock.OrderedList -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    block.items.forEachIndexed { index, item ->
                        ReleaseNoteListItem(marker = "${index + 1}.", item = item, onOpenUrl = onOpenUrl)
                    }
                }
            }
        }
    }
}

@Composable
private fun ReleaseNoteListItem(
    marker: String,
    item: ReleaseNoteItem,
    onOpenUrl: (String) -> Unit
) {
    val bodyStyle = MaterialTheme.typography.bodyMedium
    Row(
        modifier = Modifier.padding(start = (item.depth * 16).dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = marker,
            style = bodyStyle,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.widthIn(min = 14.dp)
        )
        Text(
            text = releaseNoteAnnotated(item.text, onOpenUrl),
            style = bodyStyle,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun releaseNoteAnnotated(text: String, onOpenUrl: (String) -> Unit): AnnotatedString {
    val linkColor = MaterialTheme.colorScheme.primary
    val codeBackground = MaterialTheme.colorScheme.surfaceContainerHighest
    val codeColor = MaterialTheme.colorScheme.onSurface
    val currentOnOpenUrl by rememberUpdatedState(onOpenUrl)
    return remember(text, linkColor, codeBackground, codeColor) {
        val styles = ReleaseNoteInlineStyles(
            linkColor = linkColor,
            codeBackground = codeBackground,
            codeColor = codeColor,
            onOpenUrl = { url -> currentOnOpenUrl(url) }
        )
        buildAnnotatedString {
            appendReleaseNoteInlines(parseReleaseNoteInline(text), styles, IntArray(1))
        }
    }
}

private class ReleaseNoteInlineStyles(
    val linkColor: Color,
    val codeBackground: Color,
    val codeColor: Color,
    val onOpenUrl: (String) -> Unit
)

private fun AnnotatedString.Builder.appendReleaseNoteInlines(
    nodes: List<ReleaseNoteInline>,
    styles: ReleaseNoteInlineStyles,
    linkCounter: IntArray
) {
    nodes.forEach { node ->
        when (node) {
            is ReleaseNoteInline.Text -> append(node.text)

            is ReleaseNoteInline.Bold -> withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) {
                appendReleaseNoteInlines(node.children, styles, linkCounter)
            }

            is ReleaseNoteInline.Italic -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) {
                appendReleaseNoteInlines(node.children, styles, linkCounter)
            }

            is ReleaseNoteInline.Strikethrough -> withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough)) {
                appendReleaseNoteInlines(node.children, styles, linkCounter)
            }

            is ReleaseNoteInline.Code -> withStyle(
                SpanStyle(
                    fontFamily = FontFamily.Monospace,
                    background = styles.codeBackground,
                    color = styles.codeColor
                )
            ) {
                append(node.text)
            }

            is ReleaseNoteInline.Link -> {
                val link = LinkAnnotation.Clickable(
                    tag = "release-note-link-${linkCounter[0]++}",
                    styles = TextLinkStyles(
                        style = SpanStyle(
                            color = styles.linkColor,
                            fontWeight = FontWeight.Medium,
                            textDecoration = TextDecoration.Underline
                        )
                    ),
                    linkInteractionListener = { styles.onOpenUrl(node.url) }
                )
                withLink(link) {
                    appendReleaseNoteInlines(node.children, styles, linkCounter)
                }
            }
        }
    }
}
