package com.theveloper.pixelplay.presentation.screens

import androidx.compose.animation.core.animateDp
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.util.UnstableApi
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Size
import com.theveloper.pixelplay.R
import com.theveloper.pixelplay.data.model.Album
import com.theveloper.pixelplay.data.model.Artist
import com.theveloper.pixelplay.data.netease.NeteaseArtistAvatarResolver
import com.theveloper.pixelplay.data.preferences.AlbumCardStyle
import com.theveloper.pixelplay.presentation.components.ShimmerBox
import com.theveloper.pixelplay.presentation.components.SmartImage
import com.theveloper.pixelplay.presentation.components.albumTitleMarquee
import com.theveloper.pixelplay.presentation.screens.search.components.GenreTypography
import com.theveloper.pixelplay.presentation.utils.clipCardCornersFallback
import com.theveloper.pixelplay.presentation.utils.endHalfShape
import com.theveloper.pixelplay.presentation.utils.seamlessSelectionScale
import com.theveloper.pixelplay.presentation.utils.startHalfShape
import com.theveloper.pixelplay.presentation.viewmodel.ColorSchemePair
import com.theveloper.pixelplay.ui.theme.withTitleFont
import com.theveloper.pixelplay.utils.albumLabel
import com.theveloper.pixelplay.utils.artistLabel
import com.theveloper.pixelplay.utils.formatSongCount
import kotlinx.coroutines.flow.StateFlow

private const val SecondaryOnPrimaryContainerAlpha = 0.85f
private val AlbumGridTargetSize = Size(384, 384)
private val AlbumListTargetSize = Size(256, 256)
private val AlbumGridFallbackShape = RoundedCornerShape(20.dp)
private val ArtistListFallbackShape = RoundedCornerShape(18.dp)

@EntryPoint
@InstallIn(SingletonComponent::class)
interface LibraryArtistAvatarEntryPoint {
    fun neteaseArtistAvatarResolver(): NeteaseArtistAvatarResolver
}

@Composable
private fun rememberNeteaseArtistAvatar(artist: Artist): String? {
    val effective = artist.effectiveImageUrl
    if (!effective.isNullOrEmpty()) return effective
    if (!NeteaseArtistAvatarResolver.isNeteaseCloudArtistId(artist.id)) return null

    val context = LocalContext.current
    val resolver = remember(context) {
        EntryPointAccessors.fromApplication(
            context.applicationContext,
            LibraryArtistAvatarEntryPoint::class.java
        ).neteaseArtistAvatarResolver()
    }
    var resolved by remember(artist.id) { mutableStateOf<String?>(null) }
    LaunchedEffect(artist.id, artist.name) {
        resolved = resolver.resolveAvatarUrl(artist.id, artist.name)
    }
    return resolved
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
fun AlbumGridItemRedesigned(
    album: Album,
    albumColorSchemePairFlow: StateFlow<ColorSchemePair?>,
    cardStyle: AlbumCardStyle = AlbumCardStyle.FADE,
    onClick: () -> Unit,
    isLoading: Boolean = false,
    isSelectionMode: Boolean = false,
    isSelected: Boolean = false,
    selectionIndex: Int? = null,
    onLongPress: () -> Unit = {},
    onSelectionToggle: () -> Unit = {},
    customShape: androidx.compose.ui.graphics.Shape? = null,
    animateTitle: Boolean = false,
) {
    val cardColors = rememberAlbumCardColors(albumColorSchemePairFlow)
    val textHeight = albumCardTextHeight()
    val coverAspectRatio = cardStyle.coverAspectRatio
    val showsText = cardStyle != AlbumCardStyle.COVER_ONLY
    val cardShape = customShape ?: AlbumGridFallbackShape
    val selectionTransition = androidx.compose.animation.core.updateTransition(
        targetState = isSelected,
        label = "albumGridSelection"
    )
    val selectionScaleState = selectionTransition.animateFloat(
        transitionSpec = { tween(durationMillis = 220) },
        label = "albumGridSelectionScale"
    ) { selected -> if (selected) 0.985f else 1f }
    val selectionBorderWidth by selectionTransition.animateDp(
        transitionSpec = { tween(durationMillis = 220) },
        label = "albumGridSelectionBorder"
    ) { selected -> if (selected) 2.dp else 0.dp }

    if (isLoading) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = cardShape,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f))
        ) {
            Column(
                modifier = Modifier.background(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = cardShape
                )
            ) {
                ShimmerBox(
                    modifier = Modifier
                        .aspectRatio(coverAspectRatio)
                        .fillMaxSize()
                )
                if (showsText) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(textHeight)
                            .padding(12.dp),
                        verticalArrangement = Arrangement.Center
                    ) {
                        ShimmerBox(
                            modifier = Modifier
                                .fillMaxWidth(0.8f)
                                .height(20.dp)
                                .clip(RoundedCornerShape(4.dp))
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        ShimmerBox(
                            modifier = Modifier
                                .fillMaxWidth(0.6f)
                                .height(16.dp)
                                .clip(RoundedCornerShape(4.dp))
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        ShimmerBox(
                            modifier = Modifier
                                .fillMaxWidth(0.4f)
                                .height(16.dp)
                                .clip(RoundedCornerShape(4.dp))
                        )
                    }
                }
            }
        }
    } else {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (isSelectionMode || isSelected) {
                        Modifier.seamlessSelectionScale { selectionScaleState.value }
                    } else {
                        Modifier
                    }
                )
                .then(
                    if (isSelected) {
                        Modifier.border(
                            width = selectionBorderWidth,
                            color = MaterialTheme.colorScheme.primary,
                            shape = cardShape
                        )
                    } else {
                        Modifier
                    }
                )
                .clipCardCornersFallback(cardShape)
                .combinedClickable(
                    onClick = {
                        if (isSelectionMode) {
                            onSelectionToggle()
                        } else {
                            onClick()
                        }
                    },
                    onLongClick = onLongPress
                ),
            shape = cardShape,
            colors = CardDefaults.cardColors(containerColor = Color.Transparent)
        ) {
            Box {
                Column(modifier = Modifier.albumCardBackground(cardColors, cardShape)) {
                    Box(contentAlignment = Alignment.BottomStart) {
                        SmartImage(
                            model = album.albumArtUriString,
                            contentDescription = stringResource(R.string.cd_album_art_for_title, album.title),
                            contentScale = ContentScale.Crop,
                            targetSize = AlbumGridTargetSize,
                            modifier = Modifier
                                .aspectRatio(coverAspectRatio)
                                .fillMaxSize()
                        )
                        if (cardStyle == AlbumCardStyle.FADE) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .aspectRatio(coverAspectRatio)
                                    .albumArtworkFade(cardColors, RectangleShape, downwards = true)
                            )
                        }
                    }
                    if (showsText) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(textHeight)
                                .padding(12.dp),
                            verticalArrangement = Arrangement.Center
                        ) {
                            Text(
                                albumLabel(album.title),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = cardColors.content,
                                modifier = Modifier.albumTitleMarquee(album.title, animateTitle),
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(artistLabel(album.artist), style = MaterialTheme.typography.bodySmall, color = cardColors.content.copy(alpha = 0.85f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(formatSongCount(album.songCount), style = MaterialTheme.typography.bodySmall, color = cardColors.content.copy(alpha = SecondaryOnPrimaryContainerAlpha), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }

                if (isSelectionMode && isSelected) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(10.dp)
                            .size(28.dp)
                            .background(
                                color = MaterialTheme.colorScheme.primary,
                                shape = CircleShape
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = selectionIndex?.toString() ?: "✓",
                            color = MaterialTheme.colorScheme.onPrimary,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
fun ArtistListItem(
    artist: Artist,
    onClick: () -> Unit,
    isLoading: Boolean = false,
    isSelectionMode: Boolean = false,
    isSelected: Boolean = false,
    selectionIndex: Int? = null,
    onLongPress: () -> Unit = {},
    onSelectionToggle: () -> Unit = {},
    customShape: androidx.compose.ui.graphics.Shape? = null
) {
    val cardShape = customShape ?: ArtistListFallbackShape
    val selectionTransition = androidx.compose.animation.core.updateTransition(
        targetState = isSelected,
        label = "artistSelection"
    )
    val selectionScaleState = selectionTransition.animateFloat(
        transitionSpec = { tween(durationMillis = 200) },
        label = "artistSelectionScale"
    ) { selected -> if (selected) 0.99f else 1f }
    val selectionBorderWidth by selectionTransition.animateDp(
        transitionSpec = { tween(durationMillis = 200) },
        label = "artistSelectionBorder"
    ) { selected -> if (selected) 2.dp else 0.dp }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (isSelectionMode || isSelected) {
                    Modifier.seamlessSelectionScale { selectionScaleState.value }
                } else {
                    Modifier
                }
            )
            .then(
                if (isSelected) {
                    Modifier.border(
                        width = selectionBorderWidth,
                        color = MaterialTheme.colorScheme.primary,
                        shape = cardShape
                    )
                } else {
                    Modifier
                }
            )
            .clipCardCornersFallback(cardShape)
            .combinedClickable(
                enabled = !isLoading,
                onClick = {
                    if (isSelectionMode) onSelectionToggle() else onClick()
                },
                onLongClick = onLongPress
            ),
        shape = cardShape,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        )
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        start = 12.dp,
                        top = 12.dp,
                        end = if (isSelected) 54.dp else 12.dp,
                        bottom = 12.dp
                    ),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (isLoading) {
                    ShimmerBox(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                    )
                    Spacer(modifier = Modifier.width(16.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        ShimmerBox(
                            modifier = Modifier
                                .fillMaxWidth(0.6f)
                                .height(20.dp)
                                .clip(RoundedCornerShape(4.dp))
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        ShimmerBox(
                            modifier = Modifier
                                .fillMaxWidth(0.3f)
                                .height(16.dp)
                                .clip(RoundedCornerShape(4.dp))
                        )
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        val artistImageUrl = rememberNeteaseArtistAvatar(artist)
                        if (!artistImageUrl.isNullOrEmpty()) {
                            val context = LocalContext.current
                            val artistImageRequest = remember(context, artistImageUrl) {
                                ImageRequest.Builder(context)
                                    .data(artistImageUrl)
                                    .size(144, 144)
                                    .crossfade(true)
                                    .build()
                            }
                            AsyncImage(
                                model = artistImageRequest,
                                contentDescription = artistLabel(artist.name),
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Icon(
                                painter = painterResource(R.drawable.rounded_artist_24),
                                contentDescription = stringResource(R.string.presentation_batch_d_cd_artist),
                                modifier = Modifier.padding(8.dp),
                                tint = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(16.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(artistLabel(artist.name), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text(formatSongCount(artist.songCount), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }

            if (isSelectionMode && isSelected) {
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .padding(end = 14.dp)
                        .size(28.dp)
                        .background(MaterialTheme.colorScheme.primary, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = selectionIndex?.toString() ?: "✓",
                        color = MaterialTheme.colorScheme.onPrimary,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
fun AlbumListItem(
    album: Album,
    albumColorSchemePairFlow: StateFlow<ColorSchemePair?>,
    onClick: () -> Unit,
    isLoading: Boolean = false,
    isSelectionMode: Boolean = false,
    isSelected: Boolean = false,
    selectionIndex: Int? = null,
    onLongPress: () -> Unit = {},
    onSelectionToggle: () -> Unit = {},
    customShape: androidx.compose.ui.graphics.Shape? = null,
    animateTitle: Boolean = false,
) {
    val cardColors = rememberAlbumCardColors(albumColorSchemePairFlow)
    val rowHeight = albumRowHeight()
    val cardShape = remember(customShape) { customShape ?: RoundedCornerShape(16.dp) }
    // The artwork and the title panel are full-bleed pieces meeting at a straight seam.
    // Shape each piece to its half of the row instead of leaving both square and relying
    // on the card's clip for every outer corner: that clip can drop the end side when the
    // row is wrapped in another clip or layer (the list container clip, the selection
    // scale), which squared the title panel's corners while the artwork side stayed
    // rounded. The seam corners stay square, so no rounding appears beside the title.
    val artworkShape = remember(cardShape) {
        (cardShape as? RoundedCornerShape)?.startHalfShape() ?: RectangleShape
    }
    val titlePanelShape = remember(cardShape) {
        (cardShape as? RoundedCornerShape)?.endHalfShape() ?: RectangleShape
    }
    val selectionTransition = androidx.compose.animation.core.updateTransition(
        targetState = isSelected,
        label = "albumListSelection"
    )
    val selectionScaleState = selectionTransition.animateFloat(
        transitionSpec = { tween(durationMillis = 200) },
        label = "albumListSelectionScale"
    ) { selected -> if (selected) 0.99f else 1f }
    val selectionBorderWidth by selectionTransition.animateDp(
        transitionSpec = { tween(durationMillis = 200) },
        label = "albumListSelectionBorder"
    ) { selected -> if (selected) 2.dp else 0.dp }

    if (isLoading) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .height(rowHeight)
                .clipCardCornersFallback(cardShape),
            shape = cardShape,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f))
        ) {
            Row(modifier = Modifier.fillMaxSize()) {
                ShimmerBox(
                    modifier = Modifier
                        .aspectRatio(1f)
                        .fillMaxHeight()
                        .clip(artworkShape)
                )
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(12.dp),
                    verticalArrangement = Arrangement.Center
                ) {
                    ShimmerBox(
                        modifier = Modifier
                            .fillMaxWidth(0.6f)
                            .height(16.dp)
                            .clip(RoundedCornerShape(4.dp))
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    ShimmerBox(
                        modifier = Modifier
                            .fillMaxWidth(0.4f)
                            .height(14.dp)
                            .clip(RoundedCornerShape(4.dp))
                    )
                }
            }
        }
    } else {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .height(rowHeight)
                .then(
                    if (isSelectionMode || isSelected) {
                        Modifier.seamlessSelectionScale { selectionScaleState.value }
                    } else {
                        Modifier
                    }
                )
                .then(
                    if (isSelected) {
                        Modifier.border(
                            width = selectionBorderWidth,
                            color = MaterialTheme.colorScheme.primary,
                            shape = cardShape
                        )
                    } else {
                        Modifier
                    }
                )
                .clipCardCornersFallback(cardShape)
                .combinedClickable(
                    onClick = {
                        if (isSelectionMode) {
                            onSelectionToggle()
                        } else {
                            onClick()
                        }
                    },
                    onLongClick = onLongPress
                ),
            shape = cardShape,
            colors = CardDefaults.cardColors(containerColor = Color.Transparent)
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        // Shaped backstop behind both pieces, as in the grid item, so the
                        // seam and the outer corners are filled to the row shape even if
                        // a piece above is clipped short.
                        .albumCardBackground(cardColors, cardShape)
                ) {
                    Box(
                        modifier = Modifier
                            .aspectRatio(1f)
                            .fillMaxHeight()
                    ) {
                        SmartImage(
                            model = album.albumArtUriString,
                            contentDescription = stringResource(R.string.cd_album_art_for_title, album.title),
                            contentScale = ContentScale.Crop,
                            targetSize = AlbumListTargetSize,
                            shape = artworkShape,
                            modifier = Modifier.fillMaxSize()
                        )

                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .albumArtworkFade(cardColors, artworkShape, downwards = false)
                        )
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .albumCardBackground(cardColors, titlePanelShape)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.Center
                        ) {
                            val variableTextStyle = remember(album.id, album.title) {
                                GenreTypography.getGenreStyle(album.id.toString(), album.title)
                                    .copy(fontSize = 22.sp)
                            }.withTitleFont()

                            Text(
                                albumLabel(album.title),
                                style = variableTextStyle,
                                color = cardColors.content,
                                modifier = Modifier.albumTitleMarquee(album.title, animateTitle),
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(
                                modifier = Modifier.height(4.dp)
                            )
                            Text(
                                artistLabel(album.artist),
                                style = MaterialTheme.typography.bodySmall,
                                color = cardColors.content.copy(alpha = 0.85f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                formatSongCount(album.songCount),
                                style = MaterialTheme.typography.bodySmall,
                                color = cardColors.content.copy(alpha = SecondaryOnPrimaryContainerAlpha),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                if (isSelectionMode && isSelected) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(8.dp)
                            .size(24.dp)
                            .background(
                                color = MaterialTheme.colorScheme.primary,
                                shape = CircleShape
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = selectionIndex?.toString() ?: "✓",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimary,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}
