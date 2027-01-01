package com.theveloper.pixelplay.presentation.share

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.theveloper.pixelplay.R
import java.text.DateFormat
import java.util.Date
import kotlin.math.roundToInt

private val DisplayFont = FontFamily(Font(R.font.gflex_variable, FontWeight.Normal))
private val DisplayBold = FontFamily(Font(R.font.gflex_variable, FontWeight.Bold))
private val MonoFont = FontFamily.Monospace

@Composable
internal fun ShareCard(
    content: ShareCardContent,
    options: ShareCardOptions,
    artwork: ImageBitmap?,
    colors: ShareCardColors,
    modifier: Modifier = Modifier,
) {
    val cover = artwork.takeIf { options.showCover }
    val showSubject = options.showTitleArtist || !content.hasOptionalTitle
    val root = modifier.fillMaxSize().clipToBounds()
    when (options.theme) {
        ShareCardTheme.ARTWORK -> ArtworkCard(content, options.aspect, cover, options.showCover, showSubject, colors, root)
        ShareCardTheme.MINIMAL -> QuoteCard(content, cover, showSubject, colors, root)
        ShareCardTheme.POSTER -> PosterCard(content, options.aspect, cover, showSubject, colors, root)
        ShareCardTheme.POLAROID -> PolaroidCard(content, options.aspect, cover, options.showCover, showSubject, colors, root)
        ShareCardTheme.BLOCK -> BlockCard(content, options.aspect, cover, showSubject, colors, root)
        ShareCardTheme.RECEIPT -> ReceiptCard(content, options.aspect, cover, showSubject, colors, root)
    }
}

@Composable
internal fun ShareCardFrame(
    aspect: ShareCardAspect,
    layer: GraphicsLayer,
    modifier: Modifier = Modifier,
    heightPx: Int = aspect.heightPx,
    content: @Composable () -> Unit,
) {
    val cardDensity = remember(aspect) { Density(density = aspect.widthPx / CARD_DESIGN_WIDTH_DP, fontScale = 1f) }
    val resolvedHeight = heightPx.coerceAtLeast(1)
    Box(
        modifier
            .aspectRatio(aspect.widthPx.toFloat() / resolvedHeight)
            .layout { measurable, constraints ->
                val placeable = measurable.measure(Constraints.fixed(aspect.widthPx, resolvedHeight))
                val scale = constraints.maxWidth.toFloat() / aspect.widthPx
                layout(constraints.maxWidth, constraints.maxHeight) {
                    placeable.placeWithLayer(0, 0) {
                        scaleX = scale
                        scaleY = scale
                        transformOrigin = TransformOrigin(0f, 0f)
                    }
                }
            }
            .drawWithContent {
                layer.record { this@drawWithContent.drawContent() }
                drawLayer(layer)
            }
    ) {
        CompositionLocalProvider(LocalDensity provides cardDensity) {
            content()
        }
    }
}

@Composable
private fun ArtworkCard(
    content: ShareCardContent,
    aspect: ShareCardAspect,
    cover: ImageBitmap?,
    showCover: Boolean,
    showSubject: Boolean,
    colors: ShareCardColors,
    modifier: Modifier,
) {
    val ink = colors.onAccentContainer
    Box(modifier.background(Brush.verticalGradient(listOf(colors.accentContainer, colors.background)))) {
        Box(
            Modifier.size(340.dp).offset(x = 140.dp, y = (-120).dp)
                .background(Brush.radialGradient(listOf(colors.accent.copy(alpha = 0.38f), Color.Transparent)), CircleShape)
        )
        Column(Modifier.fillMaxSize().padding(28.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Wordmark(ink)
                Spacer(Modifier.weight(1f))
                CardLabel(content, ink.copy(alpha = 0.7f))
            }
            Spacer(Modifier.height(20.dp))
            val lyrics = (content as? ShareCardContent.Lyrics)?.lines
            if (lyrics != null) {
                if (showCover) {
                    CardCover(
                        cover, colors,
                        Modifier.fillMaxWidth().height(190.dp).clip(RoundedCornerShape(22.dp))
                    )
                    Spacer(Modifier.height(14.dp))
                }
                LyricStage(content, ink, colors.accent, Modifier.weight(1f).fillMaxWidth())
            } else if (showCover) {
                CardCover(
                    cover, colors,
                    Modifier.fillMaxWidth().weight(1f).clip(RoundedCornerShape(22.dp))
                )
            } else {
                LyricStage(content, ink, colors.accent, Modifier.weight(1f))
            }
            Spacer(Modifier.height(18.dp))
            if (showSubject) SubjectBlock(content.subject, ink, ink.copy(alpha = 0.72f))
        }
    }
}

@Composable
private fun QuoteCard(
    content: ShareCardContent,
    cover: ImageBitmap?,
    showSubject: Boolean,
    colors: ShareCardColors,
    modifier: Modifier,
) {
    Box(modifier.background(colors.background).padding(30.dp)) {
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceBetween) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CardCover(cover, colors, Modifier.size(54.dp).clip(CircleShape))
                Spacer(Modifier.width(12.dp))
                Wordmark(colors.contentMuted)
            }
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                val lines = (content as? ShareCardContent.Lyrics)?.lines
                if (lines != null) {
                    CardLyrics(lines, colors.content, colors.accent, align = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                } else {
                    TextLine(
                        (content as? ShareCardContent.NowPlaying)?.let { stringResource(it.headlineRes) } ?: "",
                        colors.content, 28f, DisplayBold, TextAlign.Center, modifier = Modifier.fillMaxWidth()
                    )
                }
            }
            if (showSubject) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Box(Modifier.width(34.dp).height(3.dp).background(colors.accent, RoundedCornerShape(2.dp)))
                    Spacer(Modifier.height(6.dp))
                    SubjectBlock(content.subject, colors.content, colors.contentMuted)
                }
            }
        }
    }
}

@Composable
private fun PosterCard(
    content: ShareCardContent,
    aspect: ShareCardAspect,
    cover: ImageBitmap?,
    showSubject: Boolean,
    colors: ShareCardColors,
    modifier: Modifier,
) {
    Box(modifier.background(colors.background)) {
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxWidth().weight(0.56f)) {
                CardCover(cover, colors, Modifier.fillMaxSize())
                Box(
                    Modifier.fillMaxSize().background(
                        Brush.verticalGradient(listOf(Color.Transparent, colors.background.copy(alpha = 0.92f)))
                    )
                )
                TextLine(
                    stringResource(R.string.share_card_brand).uppercase(LocalConfiguration.current.locales[0]),
                    Color.White, 12f, DisplayBold, modifier = Modifier.padding(22.dp).align(Alignment.TopStart)
                )
            }
            Column(Modifier.fillMaxWidth().weight(0.44f).padding(horizontal = 26.dp, vertical = 18.dp)) {
                val lines = (content as? ShareCardContent.Lyrics)?.lines
                if (lines != null) {
                    CardLyrics(
                        lines, colors.content, colors.accent,
                        modifier = Modifier.weight(1f).fillMaxWidth()
                    )
                } else {
                    Spacer(Modifier.weight(1f))
                }
                if (showSubject) {
                    Box(Modifier.width(46.dp).height(4.dp).background(colors.accent, RoundedCornerShape(2.dp)))
                    Spacer(Modifier.height(12.dp))
                    SubjectBlock(content.subject, colors.content, colors.contentMuted)
                }
            }
        }
    }
}

@Composable
private fun PolaroidCard(
    content: ShareCardContent,
    aspect: ShareCardAspect,
    cover: ImageBitmap?,
    showCover: Boolean,
    showSubject: Boolean,
    colors: ShareCardColors,
    modifier: Modifier,
) {
    Box(modifier.background(colors.paper).padding(24.dp)) {
        Column(
            Modifier.fillMaxSize().graphicsLayer { rotationZ = -1.2f }.background(colors.paper, RoundedCornerShape(6.dp)).padding(16.dp)
        ) {
            if (showCover) {
                CardCover(cover, colors, Modifier.fillMaxWidth().weight(1f).clip(RoundedCornerShape(3.dp)))
                Spacer(Modifier.height(14.dp))
            }
            val lines = (content as? ShareCardContent.Lyrics)?.lines
            if (lines != null) {
                CardLyrics(lines, colors.onPaper, colors.accent, modifier = Modifier.fillMaxWidth().weight(if (showCover) 0.55f else 1f, fill = false))
                Spacer(Modifier.height(8.dp))
            }
            if (showSubject) {
                SubjectBlock(content.subject, colors.onPaper, colors.onPaper.copy(alpha = 0.62f))
            }
        }
    }
}

@Composable
private fun BlockCard(
    content: ShareCardContent,
    aspect: ShareCardAspect,
    cover: ImageBitmap?,
    showSubject: Boolean,
    colors: ShareCardColors,
    modifier: Modifier,
) {
    Box(modifier.background(colors.accentContainer)) {
        Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(colors.accentContainer, colors.accent.copy(alpha = 0.7f)))))
        Column(Modifier.fillMaxSize().padding(26.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CardCover(cover, colors, Modifier.size(70.dp).clip(RoundedCornerShape(18.dp)))
                Spacer(Modifier.width(14.dp))
                Wordmark(colors.onAccentContainer)
            }
            Spacer(Modifier.height(20.dp))
            val lines = (content as? ShareCardContent.Lyrics)?.lines
            if (lines != null) {
                Box(
                    Modifier.fillMaxWidth().weight(1f).clip(RoundedCornerShape(22.dp))
                        .background(colors.background.copy(alpha = 0.94f)).padding(20.dp)
                ) {
                    CardLyrics(lines, colors.content, colors.accent, modifier = Modifier.fillMaxSize())
                }
            } else {
                Spacer(Modifier.weight(1f))
            }
            if (showSubject) {
                Spacer(Modifier.height(18.dp))
                SubjectBlock(content.subject, colors.onAccentContainer, colors.onAccentContainer.copy(alpha = 0.75f))
            }
        }
    }
}

@Composable
private fun ReceiptCard(
    content: ShareCardContent,
    aspect: ShareCardAspect,
    cover: ImageBitmap?,
    showSubject: Boolean,
    colors: ShareCardColors,
    modifier: Modifier,
) {
    val ink = colors.onPaper
    val faded = ink.copy(alpha = 0.55f)
    val date = remember { DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date()) }
    Box(modifier.background(colors.background).padding(22.dp), contentAlignment = Alignment.Center) {
        Column(
            Modifier.fillMaxWidth().fillMaxHeight().clip(RoundedCornerShape(8.dp))
                .background(colors.paper).padding(horizontal = 18.dp, vertical = 20.dp)
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                CardCover(cover, colors, Modifier.size(42.dp).clip(RoundedCornerShape(8.dp)))
                Spacer(Modifier.width(10.dp))
                TextLine(stringResource(R.string.share_card_brand).uppercase(), ink, 20f, MonoFont)
                Spacer(Modifier.weight(1f))
                DotMatrix(faded, Modifier.width(54.dp).height(18.dp))
            }
            Spacer(Modifier.height(12.dp))
            DashedLine(faded)
            Spacer(Modifier.height(10.dp))
            val lines = (content as? ShareCardContent.Lyrics)?.lines
            if (lines != null) {
                TextLine(stringResource(R.string.share_card_receipt_lyrics), faded, 11f, MonoFont)
                Spacer(Modifier.height(6.dp))
                Box(Modifier.fillMaxWidth().weight(1f)) {
                    CardLyrics(lines, ink, colors.accent, font = MonoFont, modifier = Modifier.fillMaxSize())
                }
            } else {
                Spacer(Modifier.weight(1f))
            }
            if (showSubject) {
                Spacer(Modifier.height(8.dp))
                DashedLine(faded)
                Spacer(Modifier.height(8.dp))
                ReceiptRow(stringResource(R.string.share_card_receipt_date), date, ink)
                Spacer(Modifier.height(4.dp))
                ReceiptRow(content.subject.title, content.subject.artist, ink)
            }
            Spacer(Modifier.height(10.dp))
            DashedLine(faded)
            Spacer(Modifier.height(8.dp))
            TextLine(stringResource(R.string.share_card_receipt_thanks), faded, 11f, MonoFont, TextAlign.Center, Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun ReceiptRow(label: String, value: String, color: Color) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        TextLine(label, color, 11f, MonoFont, modifier = Modifier.weight(1f), maxLines = 1)
        Spacer(Modifier.width(8.dp))
        TextLine(value, color, 11f, MonoFont, maxLines = 1)
    }
}

@Composable
private fun DashedLine(color: Color) {
    Canvas(Modifier.fillMaxWidth().height(1.dp)) {
        val dash = 4.dp.toPx()
        var x = 0f
        while (x < size.width) {
            drawLine(color.copy(alpha = 0.45f), Offset(x, 0f), Offset((x + dash).coerceAtMost(size.width), 0f), strokeWidth = 1.dp.toPx())
            x += dash * 2
        }
    }
}

@Composable
private fun DotMatrix(color: Color, modifier: Modifier) {
    Canvas(modifier) {
        val cols = 12
        val cell = size.width / cols
        repeat(cols) { i ->
            val h = if ((i * 7 + 3) % 4 == 0) 0.55f else 1f
            drawRect(color.copy(alpha = 0.55f), Offset(i * cell, (1f - h) * size.height), Size(cell * 0.65f, h * size.height))
        }
    }
}

@Composable
private fun CardLabel(content: ShareCardContent, color: Color) {
    val text = when (content) {
        is ShareCardContent.NowPlaying -> stringResource(content.headlineRes)
        is ShareCardContent.Lyrics -> ""
    }
    if (text.isNotEmpty()) TextLine(text, color, 11f, DisplayFont)
}

@Composable
private fun LyricStage(content: ShareCardContent, ink: Color, accent: Color, modifier: Modifier) {
    val lines = (content as? ShareCardContent.Lyrics)?.lines
    Box(
        modifier.clip(RoundedCornerShape(22.dp)).background(Color.White.copy(alpha = 0.28f)).padding(20.dp),
        contentAlignment = Alignment.Center
    ) {
        if (lines != null) {
            CardLyrics(lines, ink, accent, modifier = Modifier.fillMaxWidth())
        } else {
            TextLine(
                (content as? ShareCardContent.NowPlaying)?.let { stringResource(it.headlineRes) } ?: content.subject.title,
                ink, 30f, DisplayBold, modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun SubjectBlock(subject: ShareCardSubject, primary: Color, secondary: Color) {
    TextLine(subject.title, primary, 19f, DisplayBold, maxLines = 2, modifier = Modifier.fillMaxWidth())
    Spacer(Modifier.height(4.dp))
    TextLine(subject.artist, secondary, 13f, DisplayFont, maxLines = 1, modifier = Modifier.fillMaxWidth())
}

@Composable
private fun CardLyrics(
    lines: List<String>,
    color: Color,
    accent: Color,
    font: FontFamily = DisplayFont,
    align: TextAlign = TextAlign.Start,
    modifier: Modifier = Modifier,
) {
    val shown = remember(lines) { lines.filter { it.isNotBlank() }.map { ShareCardText.truncateAtWord(ShareCardText.normalize(it), 160) } }
    val metrics = remember(shown.size) { shareCardLyricMetrics(shown.size) }
    val fontSize = metrics.fontSizeSp
    Column(
        modifier,
        verticalArrangement = Arrangement.spacedBy(metrics.gapDp.dp)
    ) {
        shown.forEachIndexed { index, line ->
            BasicText(
                text = line,
                style = TextStyle(
                    color = if (index == 0) accent else color,
                    fontFamily = font,
                    fontSize = fontSize.sp,
                    lineHeight = (fontSize * 1.34f).sp,
                    fontWeight = if (index == 0) FontWeight.Bold else FontWeight.Normal,
                    textAlign = align,
                ),
            )
        }
    }
}

@Composable
private fun TextLine(
    text: String,
    color: Color,
    sizeSp: Float,
    font: FontFamily,
    align: TextAlign = TextAlign.Start,
    modifier: Modifier = Modifier,
    maxLines: Int = Int.MAX_VALUE,
) {
    BasicText(
        text = text,
        modifier = modifier,
        style = TextStyle(
            color = color,
            fontFamily = font,
            fontSize = sizeSp.sp,
            lineHeight = (sizeSp * 1.2f).sp,
            fontWeight = FontWeight.Normal,
            textAlign = align,
        ),
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun CardCover(image: ImageBitmap?, colors: ShareCardColors, modifier: Modifier) {
    if (image != null) {
        Image(image, contentDescription = null, contentScale = ContentScale.Crop, modifier = modifier)
    } else {
        val note = rememberVectorPainter(Icons.Rounded.MusicNote)
        Box(
            modifier.background(Brush.linearGradient(listOf(colors.accent, colors.accentContainer))),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                painter = note,
                contentDescription = null,
                colorFilter = ColorFilter.tint(colors.onAccent.copy(alpha = 0.5f)),
                modifier = Modifier.fillMaxSize(0.36f).aspectRatio(1f),
            )
        }
    }
}

@Composable
private fun Wordmark(color: Color, modifier: Modifier = Modifier) {
    TextLine(stringResource(R.string.share_card_brand), color, 12f, DisplayBold, modifier = modifier)
}
