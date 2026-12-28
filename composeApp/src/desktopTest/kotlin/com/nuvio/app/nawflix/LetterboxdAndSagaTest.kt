package com.nuvio.app.nawflix

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LetterboxdAndSagaTest {
    @Test
    fun readsTheExportWithCommasAndQuotes() {
        val csv = "\uFEFFDate,Name,Year,Letterboxd URI\r\n" +
            "2024-01-02,\"Monsters, Inc.\",2001,https://boxd.it/a\r\n" +
            "2024-01-03,\"The \"\"Burbs\",1989,https://boxd.it/b\r\n"
        assertEquals(
            listOf(LetterboxdFilm("Monsters, Inc.", "2001"), LetterboxdFilm("The \"Burbs", "1989")),
            LetterboxdExport.films(csv),
        )
    }

    @Test
    fun personalSectionsAndRewatchesAreKeptApart(){
        val header="Date,Name,Year,Rating,Rewatch,Watched Date,Tags\n"
        val film="2025-11-03,\"Monsters, Inc.\",2001,4.5,Yes,2025-11-02,\"ab, cd\"\n"
        val data=parseFilms(mapOf("watched.csv" to header+film,"diary.csv" to header+film+film,
            "watchlist.csv" to header+"2025-11-03,Dune,2021,,,,\n","deleted/watched.csv" to header+film,
            "lists/mine.csv" to "Letterboxd list export v7\nDate,Name\n2024-01-08,Sélection\n\n"+header+film))
        assertEquals(4,data.size)
        assertEquals(listOf(LetterboxdFilm("Monsters, Inc.","2001")),data.seen())
        assertEquals("Dune",data.getValue("watchlist").single()[0])
        assertEquals(2,data.getValue("diary").size)
        assertEquals("2025-11-02",data.getValue("diary").first()[2])
        assertEquals("ab, cd",data.getValue("list:Sélection").single()[5])
    }

    @Test
    fun anotherFileGivesNothing() {
        assertTrue(LetterboxdExport.films("a,b\n1,2\n").isEmpty())
    }

    @Test
    fun starWarsHasTwoOrdersOfTheSameFilms() {
        val saga = Sagas.of("tt0076759")!!
        assertEquals(2, saga.orders.size)
        assertEquals("tt0076759", saga.orders[0].films.first().id)
        assertEquals("tt0120915", saga.orders[1].films.first().id)
        assertEquals(saga.orders[0].films.toSet(), saga.orders[1].films.toSet())
    }

    @Test
    fun theMarvelFilmsComeInTwoOrders() {
        val ironMan2 = Sagas.of("tt1228705")!!
        assertEquals("Marvel (MCU)", ironMan2.name)
        // Endgame, Thunderbolts*
        assertEquals(ironMan2, Sagas.of("tt4154796"))
        assertEquals(ironMan2, Sagas.of("tt20969586"))
        assertEquals("Iron Man", ironMan2.orders[0].films.first().name)
        assertEquals("Captain America : First Avenger", ironMan2.orders[1].films.first().name)
    }

    @Test
    fun everyOrderHoldsTheSameFilms() = Sagas.all.forEach { saga ->
        saga.orders.forEach { order ->
            assertEquals(saga.orders[0].films.size, order.films.size, saga.name)
            assertEquals(saga.orders[0].films.toSet(), order.films.toSet(), saga.name)
        }
    }

    @Test
    fun theSeriesFindTheirPlaceAmongTheFilms() {
        val starWars = Sagas.of("tt8111088")!!
        assertEquals("Star Wars", starWars.name)
        val (released, told) = SagaSeries.orders(starWars).map { order -> order.films.map { it.id } }
        // The Mandalorian: before Episode IX by release, right after Episode VI in the story.
        assertEquals(released.indexOf("tt2527338") - 1, released.indexOf("tt8111088"))
        assertEquals(told.indexOf("tt0086190") + 1, told.indexOf("tt8111088"))
        assertEquals("tt12262202", told.first())
        assertEquals("11 films  ·  14 séries", SagaSeries.orders(starWars)[0].contents())
        assertEquals(11, starWars.orders[0].films.size)
        // Solo, Andor, Rogue One, then Episode IV.
        assertEquals(listOf("tt9253284", "tt3748528", "tt0076759"), told.subList(told.indexOf("tt9253284"), told.indexOf("tt0076759") + 1))
        assertTrue(told.indexOf("tt3778644") < told.indexOf("tt8466564"))
        assertEquals(23, SagaSeries.count(Sagas.of("tt9140554")!!))
        Sagas.all.forEach { saga ->
            SagaSeries.orders(saga).zip(saga.orders).forEach { (mixed, films) ->
                assertEquals(films.films, mixed.films.filter { !it.isSeries }, saga.name)
                assertEquals(films.films.size + SagaSeries.count(saga), mixed.films.map { it.id }.toSet().size, saga.name)
            }
        }
        assertEquals(32, Sagas.all.count { SagaSeries.count(it) > 0 })
    }

    @Test
    fun noFilmIsTwiceInTheSagas() {
        val ids = Sagas.all.flatMap { it.orders.first().films }.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
        assertNull(Sagas.of("tt0000000"))
    }
}
