package info.skyblond.nsp.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp

object HomeSkeletonTestTags {
    const val SKELETON = "home_skeleton"
    const val HERO = "home_skeleton_hero"
    const val MAP = "home_skeleton_map"
    const val TILES = "home_skeleton_tiles"
}

/**
 * Static Home placeholder shown until the first service snapshot is copied into UI state. It
 * mirrors the final structure (hero card, 200dp map preview, info tile grid) so the content fades
 * in without surprise blocks, and deliberately has no animation so previews and screenshot tests
 * stay deterministic.
 */
@Composable
fun HomeSkeleton(
    showMapPreview: Boolean,
    modifier: Modifier = Modifier
) {
    val cardShape = RoundedCornerShape(20.dp)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag(HomeSkeletonTestTags.SKELETON),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .testTag(HomeSkeletonTestTags.HERO),
            shape = cardShape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                SkeletonBar(
                    modifier = Modifier
                        .width(88.dp)
                        .height(24.dp),
                    shape = RoundedCornerShape(12.dp)
                )
                SkeletonBar(
                    modifier = Modifier
                        .fillMaxWidth(0.58f)
                        .height(28.dp),
                    shape = RoundedCornerShape(8.dp)
                )
                SkeletonBar(
                    modifier = Modifier
                        .fillMaxWidth(0.42f)
                        .height(16.dp),
                    shape = RoundedCornerShape(6.dp)
                )
                Spacer(Modifier.height(4.dp))
                SkeletonBar(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp),
                    shape = RoundedCornerShape(16.dp)
                )
            }
        }
        if (showMapPreview) {
            MapSurfaceSkeleton(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(200.dp)
                    .clip(cardShape)
                    .testTag(HomeSkeletonTestTags.MAP)
            )
        }
        Column(
            modifier = Modifier.testTag(HomeSkeletonTestTags.TILES),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                SkeletonTile(modifier = Modifier.weight(1f))
                SkeletonTile(modifier = Modifier.weight(1f))
            }
            SkeletonTile(modifier = Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun SkeletonTile(modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            SkeletonBar(
                modifier = Modifier
                    .fillMaxWidth(0.55f)
                    .height(14.dp),
                shape = RoundedCornerShape(6.dp)
            )
            SkeletonBar(
                modifier = Modifier
                    .fillMaxWidth(0.45f)
                    .height(24.dp),
                shape = RoundedCornerShape(8.dp)
            )
        }
    }
}

@Composable
private fun SkeletonBar(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(6.dp),
    color: Color = MaterialTheme.colorScheme.surfaceContainerHighest
) {
    Box(modifier = modifier.background(color, shape))
}

/**
 * Neutral map surface placeholder. The real map stays hidden behind this until its style and the
 * initial camera position are ready (or loading failed), then fades in over it.
 */
@Composable
fun MapSurfaceSkeleton(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier.background(MaterialTheme.colorScheme.surfaceContainerHighest)
    )
}
