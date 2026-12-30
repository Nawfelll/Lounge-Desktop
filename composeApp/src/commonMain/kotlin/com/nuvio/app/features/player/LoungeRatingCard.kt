package com.nuvio.app.features.player

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

/** The rating of the credits, where the player has no native controls to draw it. */
@Composable
internal fun LoungeRatingCard(modifier: Modifier = Modifier) {
    val state by LoungeRating.state.collectAsStateWithLifecycle()
    val rating = state ?: return
    val accent = MaterialTheme.colorScheme.primary
    val open = rating.phase == "ready" || rating.phase == "error"
    fun answer(stars: Int) { LoungeRating.answer?.invoke(rating.token, stars) }
    Column(
        modifier
            .widthIn(max = 320.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(Color(0xF216161C))
            // A tap beside a star must not reach the film.
            .pointerInput(Unit) { detectTapGestures { } }
            .padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f, fill = false).widthIn(min = 220.dp)) {
                Text(
                    when (rating.phase) {
                        "sent" -> "Note enregistrée · ${rating.stars}/5"
                        "saving" -> "Enregistrement…"
                        "error" -> "Note non enregistrée. Réessaie."
                        else -> "Ta note"
                    },
                    color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                )
                Text(rating.title, color = Color.White.copy(alpha = .65f), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Box(
                Modifier.size(44.dp).clip(CircleShape).semantics { contentDescription = "Fermer la notation" }.clickable { answer(0) },
                contentAlignment = Alignment.Center,
            ) { Text("×", color = Color.White.copy(alpha = .75f), fontSize = 24.sp) }
        }
        if (open) Row {
            for (star in 1..5) Box(
                Modifier.size(48.dp).clip(CircleShape).semantics { contentDescription = "Note $star sur 5" }.clickable { answer(star) },
                contentAlignment = Alignment.Center,
            ) { Text("★", color = if (star <= rating.stars) accent else Color.White.copy(alpha = .4f), fontSize = 30.sp) }
        }
    }
}
