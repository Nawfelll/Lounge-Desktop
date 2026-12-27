package com.nuvio.app.nawflix

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.nuvio.app.features.home.MetaPreview
import com.nuvio.app.features.home.stableKey
import com.nuvio.app.features.search.SearchRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

/** Lets the viewer pick the right title when the automatic match is wrong or missing. */
@Composable
fun LetterboxdFicheDialog(film: LetterboxdFilm, current: MetaPreview?, pinned: Boolean, onDismiss: () -> Unit) {
    var query by remember(film) { mutableStateOf(film.name) }
    var results by remember(film) { mutableStateOf<List<MetaPreview>?>(null) }
    LaunchedEffect(query) {
        results = null
        if (query.isBlank()) return@LaunchedEffect
        delay(350)
        results = try {
            SearchRepository.searchTitles(query.trim()).filter { it.fitsPlaylist }.distinctBy { it.stableKey() }.take(40)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }
    }
    Panel("Changer la fiche", onDismiss, width = 520.dp) {
        Text("Film Letterboxd : ${film.name} ${film.year}", color = Muted)
        Field(query, { query = it }, "Rechercher le bon titre")
        val found = results
        if (found == null) {
            Text("Recherche…", color = Muted)
        } else if (found.isEmpty()) {
            Text("Aucun titre trouvé. Essaie le titre original.", color = Muted)
        } else {
            LazyColumn(Modifier.heightIn(max = 380.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(found) { item ->
                    Row(
                        Modifier.fillMaxWidth().clickable {
                            LetterboxdImport.setFiche(film, item, current)
                            onDismiss()
                        }.padding(4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        AsyncImage(item.poster, null, Modifier.width(48.dp).height(72.dp))
                        Text(
                            listOfNotNull(item.name, item.releaseInfo, if (item.type.equals("series", true)) "Série" else "Film")
                                .joinToString(" · "),
                            color = Color.White,
                        )
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (pinned) NawflixButton("Fiche automatique", {
                LetterboxdImport.setFiche(film, null, current)
                onDismiss()
            })
            NawflixButton("Fermer", onDismiss)
        }
    }
}
