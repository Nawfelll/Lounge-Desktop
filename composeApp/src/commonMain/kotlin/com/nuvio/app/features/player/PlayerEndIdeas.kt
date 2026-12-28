package com.nuvio.app.features.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import com.nuvio.app.features.addons.fetchAddonResponseText
import com.nuvio.app.features.details.MetaDetails
import com.nuvio.app.features.details.MetaDetailsRepository
import com.nuvio.app.features.home.HomeCatalogParser
import com.nuvio.app.features.home.MetaPreview
import com.nuvio.app.features.home.filterReleasedItems
import com.nuvio.app.features.party.PartyRepository
import com.nuvio.app.features.player.skip.SkipInterval
import com.nuvio.app.features.watched.WatchedRepository
import com.nuvio.app.features.watchprogress.CurrentDateProvider
import com.nuvio.app.features.watching.domain.isShortPlaceholderDuration
import com.nuvio.app.isDesktop
import com.nuvio.app.nawflix.ExtensionsPage
import com.nuvio.app.nawflix.Sagas
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject

data class PlayerControlEndIdea(val name: String, val details: String, val poster: String)

private const val END_IDEAS = 3
private const val END_IDEAS_CANDIDATES = 6
private const val END_IDEA_TIMEOUT_MS = 12_000L
/** Asked for well before the end, so the screen opens complete. */
private const val END_IDEAS_LEAD_MS = 8 * 60_000L

/**
 * At the credits when they are known, otherwise in the last 3 % of the film. A scene after the credits is never covered,
 * and a long stretch nobody described after them is taken for one. Same rules as on the TV.
 */
internal fun isTimeForEndIdeas(positionMs: Long, durationMs: Long, skipIntervals: List<SkipInterval>): Boolean {
    if (durationMs <= 0L || isShortPlaceholderDuration(durationMs)) return false
    val tail = durationMs * 3 / 100
    val parts = skipIntervals.filter { it.startTime > 0.0 && it.endTime > it.startTime && it.startTime * 1_000.0 < durationMs }
    val credits = parts.filter { it.type in ratingCreditTypes }
    val creditsStart = credits.minOfOrNull { it.startTime }
    val scenes = parts.filter { it.type == "post-credits" && (creditsStart == null || it.startTime >= creditsStart) }
    val start = when {
        scenes.isNotEmpty() -> (scenes.maxOf { it.endTime } * 1_000.0).toLong().coerceAtMost(durationMs)
        creditsStart == null -> durationMs - tail
        else -> {
            val creditsEnd = (credits.maxOf { it.endTime } * 1_000.0).toLong()
            if (durationMs - creditsEnd > tail) durationMs - tail else (creditsStart * 1_000.0).toLong()
        }
    }
    return positionMs >= start
}

/** "108 min" or "1h 48min" become "1 h 48". */
internal fun endIdeaRuntime(runtime: String?): String? {
    val text = runtime?.trim()?.lowercase()?.takeIf(String::isNotEmpty) ?: return null
    val hours = Regex("""(\d+)\s*h""").find(text)?.groupValues?.get(1)?.toIntOrNull()
    val rest = if (hours == null) text else text.substringAfter('h')
    val minutes = Regex("""\d+""").find(rest)?.value?.toIntOrNull() ?: 0
    val total = (hours ?: 0) * 60 + minutes
    if (total !in 1..1_000) return null
    return if (total < 60) "$total min" else "${total / 60} h ${(total % 60).toString().padStart(2, '0')}"
}

internal fun MetaDetails.toEndIdea(): PlayerControlEndIdea = PlayerControlEndIdea(
    name = name,
    details = listOfNotNull(
        releaseInfo?.take(4)?.takeIf { year -> year.length == 4 && year.all(Char::isDigit) },
        endIdeaRuntime(runtime),
        genres.firstOrNull()?.takeIf(String::isNotBlank),
    ).joinToString(" · "),
    poster = poster.orEmpty(),
)

private fun isSeen(id: String): Boolean = WatchedRepository.isWatched(id = id, type = "movie")

/** The names of the genres in the starting catalogue, which speaks English. */
private val FrenchGenres = mapOf(
    "Adventure" to "Aventure", "Biography" to "Biographie", "Comedy" to "Comédie", "Crime" to "Policier",
    "Documentary" to "Documentaire", "Drama" to "Drame", "Family" to "Famille", "Fantasy" to "Fantastique",
    "History" to "Historique", "Horror" to "Horreur", "Musical" to "Comédie musicale", "Mystery" to "Mystère",
    "Sci-Fi" to "Science-fiction", "War" to "Guerre",
)

/** The film that follows in the saga, in the order of the releases. */
internal fun nextInSaga(imdbId: String?, seen: (String) -> Boolean): MetaPreview? {
    val films = Sagas.of(imdbId)?.orders?.first()?.films.orEmpty()
    val next = films.drop(films.indexOfFirst { it.id == imdbId } + 1).firstOrNull { !seen(it.id) } ?: return null
    return MetaPreview(id = next.id, type = "movie", name = next.name, poster = next.poster, releaseInfo = next.year)
        .takeIf { films.any { film -> film.id == imdbId } }
}

/** Films that share the most genres with [genres] come first; the popular ones stay ahead among equals. */
internal fun closestByGenre(films: List<MetaPreview>, genres: List<String>): List<MetaPreview> = films
    .distinctBy { it.id }
    .sortedByDescending { film -> film.genres.count(genres::contains) }

private val CATALOGUE = ExtensionsPage.CATALOGUE.removeSuffix("/manifest.json")

/** A film as the starting catalogue knows it, with its release date, length and genres. */
private suspend fun catalogueFilm(imdbId: String): MetaPreview? = attempt {
    val film = Json.parseToJsonElement(fetchAddonResponseText("$CATALOGUE/meta/movie/$imdbId.json")).jsonObject["meta"]
    HomeCatalogParser.parseCatalog("""{"metas":[$film]}""").firstOrNull()
}

/** Without TMDB nothing says which films look alike: the starting catalogue gives the popular ones of the same genres. */
private suspend fun sameGenre(imdbId: String): List<MetaPreview> = coroutineScope {
    val genres = catalogueFilm(imdbId)?.genres.orEmpty()
    val films = genres.take(3).map { genre ->
        async {
            attempt { HomeCatalogParser.parseCatalog(fetchAddonResponseText("$CATALOGUE/catalog/movie/top/genre=$genre.json")) }.orEmpty()
        }
    }.awaitAll().flatten()
    closestByGenre(films.filter { it.isOut() }, genres)
}

private fun MetaPreview.isOut() = listOf(this).filterReleasedItems(CurrentDateProvider.todayIsoDate()).isNotEmpty()

private suspend fun <T> attempt(load: suspend () -> T): T? = try {
    withTimeoutOrNull(END_IDEA_TIMEOUT_MS) { load() }
} catch (stopped: CancellationException) {
    throw stopped
} catch (_: Exception) {
    null
}

private fun MetaPreview.toDetails() = MetaDetails(
    id = id,
    type = type,
    name = name,
    imdbId = id.takeIf { it.startsWith("tt") },
    poster = poster,
    background = banner,
    logo = logo,
    description = description,
    releaseInfo = releaseInfo,
    runtime = runtime,
    genres = genres.map { FrenchGenres[it] ?: it },
)

private suspend fun loadEndIdeas(film: MetaDetails, playing: Set<String>): List<MetaDetails> = coroutineScope {
    val imdbId = playing.firstOrNull { it.startsWith("tt") }
    fun MetaPreview.fits() = type == "movie" && !poster.isNullOrBlank() && id !in playing && !isSeen(id)
    // The French name of the list, on a film that is really out.
    val saga = nextInSaga(imdbId, ::isSeen)?.let { next ->
        catalogueFilm(next.id)?.copy(name = next.name, poster = next.poster)?.takeIf { it.isOut() }
    }
    val similar = (listOfNotNull(saga) + film.moreLikeThis).filter { it.fits() }
    val candidates = if (similar.size >= END_IDEAS || imdbId == null) similar
        else similar + sameGenre(imdbId).filter { it.fits() }
    candidates
        .distinctBy { it.id }
        .take(END_IDEAS_CANDIDATES)
        .map { preview ->
            async {
                val known = attempt { MetaDetailsRepository.fetch("movie", preview.id) }
                    ?: preview.toDetails().takeIf { it.imdbId != null }
                known?.copy(
                    // The saga has the French names.
                    name = if (preview === saga) preview.name else known.name,
                    poster = preview.poster,
                    genres = known.genres.map { FrenchGenres[it] ?: it },
                )
            }
        }
        .awaitAll()
        .filterNotNull()
        .filter { it.id !in playing && it.imdbId !in playing && !isSeen(it.id) && it.imdbId?.let(::isSeen) != true }
        .distinctBy { it.imdbId ?: it.id }
        .take(END_IDEAS)
}

/** At the end of a film, the picture shrinks and three films appear beside it. A series has its next episode instead. */
@Composable
internal fun PlayerScreenRuntime.BindEndIdeasEffects() {
    if (!isDesktop || onChannel || args.onPlayNext == null) return
    if (!(contentType ?: parentMetaType).equals("movie", ignoreCase = true)) return

    LaunchedEffect(parentMetaId, activeVideoId) {
        endIdeas = emptyList()
        endIdeasRequested = false
        endIdeasDismissed = false
        showEndIdeas = false
    }

    LaunchedEffect(playbackSnapshot.isEnded) {
        if (playbackSnapshot.isEnded) endIdeasDismissed = false
    }

    LaunchedEffect(
        activePlaybackKey,
        playbackSnapshot,
        playbackSnapshotKey,
        initialSeekApplied,
        isScrubbingTimeline,
        errorMessage,
        skipIntervals,
        endIdeas,
        endIdeasDismissed,
        playerMeta,
    ) {
        val ready = playbackSnapshotKey == activePlaybackKey && !playbackSnapshot.isLoading && initialSeekApplied &&
            !isScrubbingTimeline && errorMessage == null
        // A loading picture keeps the screen as it is: it must not come and go while the network catches up.
        if (!ready) {
            if (errorMessage != null || playbackSnapshotKey != activePlaybackKey) showEndIdeas = false
            return@LaunchedEffect
        }
        val position = playbackSnapshot.positionMs
        val duration = playbackSnapshot.durationMs
        if (!endIdeasRequested && isTimeForEndIdeas(position + END_IDEAS_LEAD_MS, duration, skipIntervals) && !isNetworkOffline()) {
            endIdeasRequested = true
            val film = parentMetaId
            val meta = metaUiState.meta?.takeIf { it.id == film } ?: playerMeta
                ?: MetaDetails(id = film, type = "movie", name = title)
            scope.launch {
                val found = loadEndIdeas(meta, setOfNotNull(film, meta.id, meta.imdbId))
                if (film == parentMetaId) endIdeas = found
            }
        }
        showEndIdeas = endIdeas.isNotEmpty() && !endIdeasDismissed && PartyRepository.state.value.party == null &&
            (playbackSnapshot.isEnded || isTimeForEndIdeas(position, duration, skipIntervals))
    }
}
