package com.nuvio.app.features.player

import com.nuvio.app.features.home.MetaPreview
import com.nuvio.app.features.player.skip.SkipInterval
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PlayerEndIdeasTest {
    private val film = 120 * 60_000L
    private fun at(minute: Double) = (minute * 60_000).toLong()
    private fun part(type: String, from: Double, to: Double) = SkipInterval(from * 60, to * 60, type, "test")

    @Test
    fun theyComeWithTheCreditsOrNearTheEnd() {
        assertFalse(isTimeForEndIdeas(at(110.0), film, emptyList()))
        assertTrue(isTimeForEndIdeas(at(117.0), film, emptyList()))
        val credits = listOf(part("movie-credits", 112.0, 120.0))
        assertFalse(isTimeForEndIdeas(at(111.0), film, credits))
        assertTrue(isTimeForEndIdeas(at(112.1), film, credits))
    }

    @Test
    fun aSceneAfterTheCreditsIsNeverCovered() {
        val parts = listOf(part("movie-credits", 110.0, 118.0), part("post-credits", 118.0, 119.5))
        assertFalse(isTimeForEndIdeas(at(112.0), film, parts))
        assertFalse(isTimeForEndIdeas(at(119.0), film, parts))
        assertTrue(isTimeForEndIdeas(at(119.6), film, parts))
    }

    @Test
    fun theNextFilmOfTheSagaIsTheFirstOneNotSeen() {
        // Rogue One came out after Episode VII, then Episode VIII.
        assertEquals("tt3748528", nextInSaga("tt2488496") { false }?.id)
        assertEquals("tt2527336", nextInSaga("tt2488496") { it == "tt3748528" }?.id)
        assertNull(nextInSaga("tt2527338") { false })
        assertNull(nextInSaga("tt0000001") { false })
        assertNull(nextInSaga(null) { false })
    }

    @Test
    fun theFilmsWithTheMostGenresInCommonComeFirst() {
        fun film(id: String, vararg genres: String) = MetaPreview(id = id, type = "movie", name = id, genres = genres.toList())
        val films = listOf(film("a", "Drama"), film("b", "Action", "Drama"), film("c", "Comedy"), film("b", "Action", "Drama"), film("d", "Drama"))
        assertEquals(listOf("b", "a", "d", "c"), closestByGenre(films, listOf("Action", "Drama")).map { it.id })
    }

    @Test
    fun theLengthReadsTheSameWhateverItsSource() {
        assertEquals("1 h 48", endIdeaRuntime("108 min"))
        assertEquals("1 h 48", endIdeaRuntime("1h 48min"))
        assertEquals("2 h 05", endIdeaRuntime("2h 5m"))
        assertEquals("2 h 00", endIdeaRuntime("2h"))
        assertEquals("47 min", endIdeaRuntime("47"))
        assertNull(endIdeaRuntime("N/A"))
        assertNull(endIdeaRuntime(null))
    }
}
