package com.spotify.expressive.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * GPU-schonender Material 3 Expressive Shimmer-Effekt für Lade-Platzhalter-Gerüste.
 * Funktioniert kontrastreich in Dark-, OLED-Pitch-Black- und Light-Themes.
 */
fun Modifier.expressiveShimmer(
    baseColor: Color = Color.Unspecified,
    highlightColor: Color = Color.Unspecified,
): Modifier = composed {
    val scheme = MaterialTheme.colorScheme
    val resolvedBase = if (baseColor != Color.Unspecified) baseColor else scheme.surfaceContainerHigh
    val resolvedHighlight = if (highlightColor != Color.Unspecified) {
        highlightColor
    } else {
        scheme.surfaceContainerHighest.copy(alpha = 0.96f)
    }

    val transition = rememberInfiniteTransition(label = "expressiveShimmer")
    val translate = transition.animateFloat(
        initialValue = -600f,
        targetValue = 1200f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1250, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "shimmerOffset",
    )

    val shimmerColors = listOf(
        resolvedBase,
        resolvedHighlight,
        scheme.primary.copy(alpha = 0.08f),
        resolvedHighlight,
        resolvedBase,
    )
    // Die Position erst beim Zeichnen lesen: sonst setzt jeder Platzhalter seinen Inhalt in jedem Frame neu zusammen
    this.drawBehind {
        val x = translate.value
        drawRect(
            Brush.linearGradient(
                colors = shimmerColors,
                start = Offset(x = x, y = x * 0.35f),
                end = Offset(x = x + 520f, y = x * 0.35f + 220f),
            ),
        )
    }
}

@Composable
private fun SkeletonBlock(
    modifier: Modifier,
    shape: Shape = RoundedCornerShape(10.dp),
) {
    Box(
        modifier = modifier
            .clip(shape)
            .expressiveShimmer(),
    )
}

/**
 * Platzhalter-Gerüst für Song-/Episodenlisten (Playlists, Alben, Suche, Profile, Podcasts).
 */
@Composable
fun TrackListSkeleton(
    count: Int = 8,
    horizontalPadding: Dp = 16.dp,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = horizontalPadding),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        repeat(count) { idx ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.65f))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SkeletonBlock(
                    modifier = Modifier.size(52.dp),
                    shape = RoundedCornerShape(12.dp),
                )
                Spacer(Modifier.width(12.dp))
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SkeletonBlock(
                        modifier = Modifier
                            .fillMaxWidth(if (idx % 2 == 0) 0.66f else 0.54f)
                            .height(14.dp),
                    )
                    SkeletonBlock(
                        modifier = Modifier
                            .fillMaxWidth(if (idx % 3 == 0) 0.42f else 0.34f)
                            .height(11.dp),
                    )
                }
                Spacer(Modifier.width(12.dp))
                SkeletonBlock(
                    modifier = Modifier
                        .width(36.dp)
                        .height(12.dp),
                    shape = CircleShape,
                )
            }
        }
    }
}

/**
 * Platzhalter-Gerüst für den HomeScreen (Header, Filter-Chips, Bento-Grid & Karussell).
 */
@Composable
fun HomeScreenSkeleton(
    bottomContentPadding: Dp,
    modifier: Modifier = Modifier,
) {
    val statusBarTopPadding = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        userScrollEnabled = false,
        contentPadding = PaddingValues(
            top = statusBarTopPadding + 16.dp,
            bottom = bottomContentPadding + 28.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(22.dp),
    ) {
        // Greeting header
        item(key = "sk_home_header") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SkeletonBlock(modifier = Modifier.size(56.dp), shape = CircleShape)
                Spacer(Modifier.width(14.dp))
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    SkeletonBlock(modifier = Modifier.width(110.dp).height(11.dp))
                    SkeletonBlock(modifier = Modifier.width(170.dp).height(22.dp))
                    SkeletonBlock(modifier = Modifier.width(140.dp).height(10.dp))
                }
                Spacer(Modifier.width(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    repeat(3) {
                        SkeletonBlock(modifier = Modifier.size(40.dp), shape = CircleShape)
                    }
                }
            }
        }

        // Filter chips
        item(key = "sk_home_chips") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SkeletonBlock(modifier = Modifier.width(66.dp).height(34.dp), shape = RoundedCornerShape(14.dp))
                SkeletonBlock(modifier = Modifier.width(78.dp).height(34.dp), shape = RoundedCornerShape(14.dp))
                SkeletonBlock(modifier = Modifier.width(96.dp).height(34.dp), shape = RoundedCornerShape(14.dp))
                SkeletonBlock(modifier = Modifier.width(84.dp).height(34.dp), shape = RoundedCornerShape(14.dp))
            }
        }

        // Bento Grid
        item(key = "sk_home_bento") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                SkeletonBlock(modifier = Modifier.width(160.dp).height(20.dp))
                SkeletonBlock(modifier = Modifier.width(220.dp).height(12.dp))
                Spacer(Modifier.height(2.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    SkeletonBlock(
                        modifier = Modifier
                            .weight(1.08f)
                            .height(236.dp),
                        shape = RoundedCornerShape(28.dp),
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        SkeletonBlock(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(112.dp),
                            shape = RoundedCornerShape(24.dp),
                        )
                        SkeletonBlock(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(112.dp),
                            shape = RoundedCornerShape(24.dp),
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    SkeletonBlock(
                        modifier = Modifier
                            .weight(1f)
                            .height(62.dp),
                        shape = RoundedCornerShape(20.dp),
                    )
                    SkeletonBlock(
                        modifier = Modifier
                            .weight(1f)
                            .height(62.dp),
                        shape = RoundedCornerShape(20.dp),
                    )
                }
            }
        }

        // Horizontal carousel skeleton
        item(key = "sk_home_carousel") {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    SkeletonBlock(modifier = Modifier.width(180.dp).height(20.dp))
                    SkeletonBlock(modifier = Modifier.width(210.dp).height(12.dp))
                }
                Row(
                    modifier = Modifier.padding(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    repeat(3) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            SkeletonBlock(
                                modifier = Modifier.size(148.dp),
                                shape = RoundedCornerShape(24.dp),
                            )
                            SkeletonBlock(modifier = Modifier.width(118.dp).height(13.dp))
                            SkeletonBlock(modifier = Modifier.width(84.dp).height(10.dp))
                        }
                    }
                }
            }
        }
    }
}

/**
 * Platzhalter-Gerüst für den LibraryScreen.
 */
@Composable
fun LibraryScreenSkeleton(
    bottomContentPadding: Dp,
    modifier: Modifier = Modifier,
) {
    val statusBarTopPadding = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        userScrollEnabled = false,
        contentPadding = PaddingValues(
            start = 20.dp,
            end = 20.dp,
            top = statusBarTopPadding + 14.dp,
            bottom = bottomContentPadding + 28.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item(key = "sk_lib_header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SkeletonBlock(modifier = Modifier.width(165.dp).height(30.dp))
                    SkeletonBlock(modifier = Modifier.width(220.dp).height(12.dp))
                }
                SkeletonBlock(modifier = Modifier.width(126.dp).height(40.dp), shape = CircleShape)
            }
        }
        item(key = "sk_lib_chips") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                repeat(4) {
                    SkeletonBlock(modifier = Modifier.width(74.dp).height(34.dp), shape = RoundedCornerShape(14.dp))
                }
            }
        }
        item(key = "sk_lib_hero") {
            SkeletonBlock(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(172.dp),
                shape = RoundedCornerShape(30.dp),
            )
        }
        item(key = "sk_lib_follows") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SkeletonBlock(modifier = Modifier.width(150.dp).height(18.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    repeat(4) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            SkeletonBlock(modifier = Modifier.size(84.dp), shape = CircleShape)
                            SkeletonBlock(modifier = Modifier.width(72.dp).height(11.dp))
                        }
                    }
                }
            }
        }
        item(key = "sk_lib_playlists") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SkeletonBlock(modifier = Modifier.width(160.dp).height(18.dp))
                TrackListSkeleton(count = 5, horizontalPadding = 0.dp)
            }
        }
    }
}

/**
 * Platzhalter-Gerüst für den StatsScreen.
 */
@Composable
fun StatsScreenSkeleton(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SkeletonBlock(
                modifier = Modifier
                    .weight(1f)
                    .height(168.dp),
                shape = RoundedCornerShape(26.dp),
            )
            SkeletonBlock(
                modifier = Modifier
                    .weight(1f)
                    .height(168.dp),
                shape = RoundedCornerShape(26.dp),
            )
        }
        SkeletonBlock(
            modifier = Modifier
                .fillMaxWidth()
                .height(180.dp),
            shape = RoundedCornerShape(26.dp),
        )
        TrackListSkeleton(count = 5, horizontalPadding = 0.dp)
    }
}

/**
 * Platzhalter-Gerüst für die Künstler-Diskografie (2-Spalten-Raster).
 */
@Composable
fun ArtistDiscographySkeleton(
    columns: Int = 2,
    rows: Int = 3,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        repeat(rows) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                repeat(columns) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        SkeletonBlock(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(1f),
                            shape = RoundedCornerShape(22.dp),
                        )
                        SkeletonBlock(modifier = Modifier.fillMaxWidth(0.76f).height(13.dp))
                        SkeletonBlock(modifier = Modifier.fillMaxWidth(0.45f).height(10.dp))
                    }
                }
            }
        }
    }
}
