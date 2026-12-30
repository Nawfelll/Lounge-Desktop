package com.nuvio.app.nawflix

import com.nuvio.app.features.details.MetaVideo
import kotlinx.serialization.Serializable

/** How a playlist plays. */
enum class ChannelMode {
    /** Any title, any episode. */
    RANDOM,

    /** Any title, but each series goes on after its last episode. */
    MIXED,

    /** The list from top to bottom, films and series alike, from where the user stands. */
    LINE,
}

/** Where a playlist stands: the titles passed, and when it was last started over. */
@Serializable
data class PlaylistRun(val since: Long = 0L, val passed: Set<String> = emptySet())

/** The rules of [ChannelMode.LINE], the same on the PC and on the TV. No network here, so they can be tested. */
object PlaylistLine {
    private const val BEFORE_FIRST = "0:0"

    /** @param seenAt when the film was last seen to its end, wherever that was. */
    fun isFilmDone(item: PlaylistItem, run: PlaylistRun, seenAt: Long?): Boolean =
        item.key in run.passed || (seenAt != null && seenAt >= run.since)

    /** The place a series is followed from. Once the playlist is started over, an older place no longer counts. */
    fun placeSince(saved: SeriesPlace?, since: Long): SeriesPlace? = when {
        since == 0L || (saved != null && saved.at >= since) -> saved
        else -> SeriesPlace(BEFORE_FIRST, since)
    }

    /** The episode after [lastKey]. Null after the last one: the list then goes on with the next title. */
    fun episodeAfter(videos: List<MetaVideo>, hiddenSeasons: List<Int>, lastKey: String?): MetaVideo? {
        val inOrder = PlaylistDraw.pool(videos, hiddenSeasons).sortedWith(compareBy({ it.season }, { it.episode }))
        val last = lastKey?.split(':')?.mapNotNull { it.toIntOrNull() }?.takeIf { it.size == 2 } ?: return inOrder.firstOrNull()
        return inOrder.firstOrNull {
            val season = it.season ?: 0
            season > last[0] || (season == last[0] && (it.episode ?: 0) > last[1])
        }
    }
}

/** Puts the item [itemKey] [by] places further, or earlier when negative. */
fun Playlist.moved(itemKey: String, by: Int): Playlist {
    val from = items.indexOfFirst { it.key == itemKey }
    if (from < 0) return this
    val to = (from + by).coerceIn(0, items.lastIndex)
    if (to == from) return this
    return copy(items = items.toMutableList().apply { add(to, removeAt(from)) })
}
