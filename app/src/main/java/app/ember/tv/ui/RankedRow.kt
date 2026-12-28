package app.ember.tv.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import app.ember.tv.data.HomeWidgets

/** #932: the rank a card shows with its name, in a Numbered row drawn [HomeWidgets.RANK_LABEL]; null elsewhere. */
internal val LocalCardRank = staticCompositionLocalOf<Int?> { null }

/**
 * #932: a Numbered row's card with its number in the row's style: on the picture's corner, a large
 * outlined figure beside the card and tucked behind it, or leading the name under the card.
 */
@Composable
internal fun RankedCard(rank: Int, style: String, width: Dp, artHeight: Dp, card: @Composable () -> Unit) {
    when (style) {
        HomeWidgets.RANK_BESIDE -> Row(verticalAlignment = Alignment.Top) {
            RankBeside(rank, artHeight)
            card()
        }
        HomeWidgets.RANK_LABEL -> CompositionLocalProvider(LocalCardRank provides rank) { card() }
        else -> Box {
            card()
            RankCorner(rank, width, artHeight)
        }
    }
}

/** #932: the figure beside a card: as tall as most of the picture, outlined in the theme colour; the card covers its right part. */
@Composable
internal fun RankBeside(rank: Int, artHeight: Dp, modifier: Modifier = Modifier) {
    val density = LocalDensity.current
    val font = with(density) { (artHeight * RankBesideSize.HEIGHT).toSp() }
    val stroke = with(density) { RankBesideSize.STROKE.dp.toPx() }
    val accent = MaterialTheme.colorScheme.primary
    Box(modifier.height(artHeight).clearAndSetSemantics { }, contentAlignment = Alignment.BottomEnd) {
        Text(rank.toString(),
            Modifier.layout { measurable, constraints ->
                // The card is drawn after the figure and covers its last part.
                val p = measurable.measure(constraints)
                val tuck = (p.height * RankBesideSize.TUCK).toInt()
                layout((p.width - tuck).coerceAtLeast(0), p.height) { p.place(0, 0) }
            },
            fontSize = font, lineHeight = font, fontWeight = FontWeight.Black, color = accent, maxLines = 1, softWrap = false,
            letterSpacing = (-0.06f * font.value).sp,
            style = TextStyle(fontFamily = EmberFont, drawStyle = Stroke(width = stroke)))
    }
}

internal object RankBesideSize {
    /** The figure's size against the picture's height. */
    const val HEIGHT = .82f
    /** How much of the figure (against its height) the card covers. */
    const val TUCK = .14f
    const val STROKE = 2.5f
}

/** #932: the number before a name under a card. */
@Composable
internal fun RankName(rank: Int, name: String, nameSize: androidx.compose.ui.unit.TextUnit, modifier: Modifier = Modifier) {
    Row(modifier.clearAndSetSemantics { }, verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(rank.toString(), fontSize = 22.sp, lineHeight = 22.sp, fontWeight = FontWeight.Black, color = MaterialTheme.colorScheme.primary,
            maxLines = 1, softWrap = false, style = TextStyle(fontFamily = EmberFont))
        Text(name, Modifier.weight(1f, fill = false), fontSize = nameSize, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
