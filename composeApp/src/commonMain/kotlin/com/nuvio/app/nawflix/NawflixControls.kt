package com.nuvio.app.nawflix

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nuvio.app.core.ui.themePalette

private val ButtonRadius get() = if (Glass.on) 23.dp else 12.dp
private val ButtonShape get() = RoundedCornerShape(ButtonRadius)
private val Ink = Color(0xFF111216)

/** A clear pane, for the buttons. */
internal val PaleGlass = Color.White.copy(alpha = .12f)

/** The main action is candy glass, the others clear glass. White means "under the pointer". */
@Composable
fun NawflixButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    primary: Boolean = false,
    enabled: Boolean = true,
    cue: NawflixCue = NawflixCue.SELECT,
) {
    val palette = MaterialTheme.themePalette
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    val focused by source.collectIsFocusedAsState()
    val lit = enabled && (hovered || focused)
    val background = when {
        primary -> if (Glass.on) Color.Transparent else palette.secondary
        lit -> Color.White
        Glass.on -> Color.Transparent
        else -> Color.White.copy(alpha = .14f)
    }
    val content = when {
        primary -> palette.onSecondary
        lit -> Ink
        else -> Color.White
    }
    Row(
        modifier
            .alpha(if (enabled) 1f else .45f)
            .height(46.dp)
            .liquidTouch(source)
            .then(
                if (Glass.on && primary) {
                    Modifier.candyGlass(ButtonRadius, palette.secondary, lit)
                } else if (Glass.on && !lit) {
                    Modifier.liquidGlass(ButtonRadius, LocalGlassBackdrop.current, PaleGlass, shadow = .2f)
                } else {
                    Modifier
                },
            )
            .clip(ButtonShape)
            .hoverable(source)
            .background(background)
            .then(if (lit) Modifier.border(if (primary) 2.dp else 3.dp, if (primary) Color.White else palette.secondary.copy(alpha = .5f), ButtonShape) else Modifier)
            .clickable(source, indication = null, enabled = enabled, role = Role.Button) {
                Nawflix.platform.play(cue)
                onClick()
            }
            .padding(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) Icon(icon, contentDescription = null, tint = content, modifier = Modifier.size(20.dp))
        Text(
            label,
            color = content,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
