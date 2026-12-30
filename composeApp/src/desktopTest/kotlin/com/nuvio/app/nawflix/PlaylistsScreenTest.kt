package com.nuvio.app.nawflix

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import com.nuvio.app.core.ui.NuvioTheme
import com.nuvio.app.features.details.MetaDetails
import com.nuvio.app.features.details.MetaVideo
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PlaylistsScreenTest {
    @Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")
    @OptIn(androidx.compose.ui.test.ExperimentalTestApi::class, androidx.compose.ui.InternalComposeUiApi::class, androidx.compose.ui.test.InternalTestApi::class)
    @get:Rule val compose = if(System.getenv("LOUNGE_HD_SHOTS")=="1")
        androidx.compose.ui.test.junit4.DesktopComposeTestRule(
            androidx.compose.ui.test.DesktopComposeUiTest(2048,1536,useStandardTestDispatcherForComposition=false,density=androidx.compose.ui.unit.Density(2f))
        ) else createComposeRule()


    private val saved = mutableMapOf<String, String>()
    private val sent = mutableListOf<String>()
    private val launched = mutableListOf<ChannelMode>()
    private var reply: ProjectorResult = ProjectorResult.Sent("Salon")
    private val previous = Nawflix.platform
    private val previousMeta = PlaylistChannel.readMeta
    private val previousSeen = PlaylistChannel.filmSeenAt
    private val seen = mutableMapOf<String, Long>()

    @Before
    fun useMemory() {
        Nawflix.platform = object : NawflixPlatform {
            override fun load(key: String) = saved[key]
            override fun save(key: String, value: String) {
                saved[key] = value
            }
            override suspend fun sendPlaylists(json: String, onStep: (ProjectorStep) -> Unit): ProjectorResult {
                sent += json
                return reply
            }
        }
        PlaylistChannel.filmSeenAt = { ids -> ids.mapNotNull { seen[it] }.maxOrNull() }
        clear()
    }

    @After
    fun restore() {
        clear()
        Nawflix.platform = previous
        PlaylistChannel.readMeta = previousMeta
        PlaylistChannel.filmSeenAt = previousSeen
    }

    private fun clear() = PlaylistRepository.playlists.value.forEach { PlaylistRepository.delete(it.id) }

    private val simpsons = PlaylistItem("tt0096697", "series", "Les Simpson")
    private val alien = PlaylistItem("tt0078748", "movie", "Alien")

    @Test
    fun aPlaylistIsCreatedRenamedAndDeleted() {
        show()
        compose.onNodeWithText("Envoyer les playlists").assertDoesNotExist()
        capture("vide")

        compose.onNodeWithText("Nouvelle playlist").performClick()
        compose.onNode(hasSetTextAction()).performTextInput("Funnn")
        compose.onNodeWithText("Créer").performClick()
        compose.runOnIdle { assertEquals(listOf("Funnn"), PlaylistRepository.playlists.value.map { it.name }) }
        compose.onNodeWithText("Lancer au hasard").assertIsNotEnabled()
        compose.onNodeWithText("Changer les saisons").assertDoesNotExist()

        compose.runOnIdle {
            val id = PlaylistRepository.playlists.value.single().id
            PlaylistRepository.toggle(id, simpsons)
            PlaylistRepository.toggle(id, alien)
        }
        compose.onNodeWithText("Changer les saisons").assertExists()
        compose.onNodeWithText("Lancer au hasard").performClick()
        compose.onNodeWithText("Alterner les séries").performClick()
        compose.onNodeWithText("Lancer").performClick()
        compose.runOnIdle { assertEquals(listOf(ChannelMode.RANDOM, ChannelMode.MIXED, ChannelMode.LINE), launched) }
        compose.onNodeWithText("2 titres", substring = true).assertExists()
        capture("detail")

        compose.onNodeWithText("Renommer").performClick()
        compose.onNode(hasSetTextAction()).performTextInput(" 2")
        compose.onAllNodesWithText("Renommer").onLast().performClick()
        compose.runOnIdle { assertTrue(PlaylistRepository.playlists.value.single().name.contains("2")) }

        compose.onNodeWithText("Supprimer").performClick()
        compose.onAllNodesWithText("Supprimer").onLast().performClick()
        compose.runOnIdle { assertTrue(PlaylistRepository.playlists.value.isEmpty()) }
        compose.onNodeWithText("Crée ta première playlist", substring = true).assertExists()
    }

    @Test
    fun syncIsAutomaticAndLocalOnlyCanStillEdit(){
        PlaylistRepository.create("Soirée",simpsons)
        PlaylistRepository.cloudStatus.value="Playlists synchronisées"
        try{
            show()
            compose.onNodeWithText("Envoyer les playlists").assertDoesNotExist()
            compose.onNodeWithText("Playlists synchronisées").assertExists()
            compose.runOnIdle{PlaylistRepository.cloudStatus.value="En attente du réseau"}
            compose.onNodeWithText("En attente du réseau").assertExists()
            assertTrue(sent.isEmpty())
        }finally{PlaylistRepository.cloudStatus.value=""}
    }

    @Test
    fun aPlaylistNeverContainsItself() {
        val a = PlaylistRepository.create("A", simpsons)
        val b = PlaylistRepository.create("B", PlaylistItem(a, PlaylistItem.PLAYLIST_TYPE, "A"))
        PlaylistRepository.toggle(a, PlaylistItem(b, PlaylistItem.PLAYLIST_TYPE, "B"))
        assertEquals(1, PlaylistRepository.playlists.value.first { it.id == a }.items.size)

        PlaylistRepository.rename(a, "C")
        assertEquals("C", PlaylistRepository.playlists.value.first { it.id == b }.items.single().name)
        PlaylistRepository.delete(a)
        assertTrue(PlaylistRepository.playlists.value.single().items.isEmpty())
    }

    @Test
    fun seasonsAreTakenOutOneByOneOrAllAtOnce() {
        PlaylistChannel.readMeta = { series(it, 1 to 2, 2 to 1) }
        val futurama = PlaylistItem("tt0149460", "series", "Futurama")
        val id = PlaylistRepository.create("Funnn", simpsons)
        PlaylistRepository.toggle(id, futurama)
        show()
        compose.onNodeWithText("Funnn").performClick()
        capture("detail")
        compose.onNodeWithText("Changer les saisons").performClick()
        compose.onAllNodesWithText("Futurama").onLast().performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithText("Saison 2").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Tout décocher").performClick()
        compose.onNodeWithText("Aucune saison", substring = true).assertExists()
        compose.onNodeWithText("Tout cocher").performClick()
        compose.onNodeWithText("Saison 2").performClick()
        compose.runOnIdle {
            val items = PlaylistRepository.playlists.value.single().items
            assertEquals(listOf(emptyList(), listOf(2)), items.map { it.hiddenSeasons })
        }
    }

    @Test
    fun inOrderAZappedEpisodeComesBackAndAWatchedOneMovesOn() = runBlocking {
        PlaylistChannel.readMeta = { series(it, 1 to 5) }
        val gumball = PlaylistItem("gumball", "series", "Gumball")
        val id = PlaylistRepository.create("Cartoon", gumball)
        PlaylistRepository.toggle(id, simpsons)

        suspend fun watch(pick: ChannelPick?): ChannelPick? {
            PlaylistChannel.onWatched()
            return PlaylistChannel.next()
        }
        val expected = mutableMapOf<String, Int>()
        var pick = PlaylistChannel.start(id, mode = ChannelMode.MIXED)
        repeat(6) {
            val key = pick!!.title.key
            assertEquals(expected.getOrElse(key) { 1 }, pick!!.episode)
            expected[key] = pick!!.episode!! % 5 + 1
            pick = watch(pick)
        }
        // Zapped: the other series comes on, then the same episode returns.
        val zapped = pick!!
        val other = PlaylistChannel.next()!!
        assertTrue(other.title.key != zapped.title.key)
        // The player of the zapped episode is still closing: what it reports must not count for the new pick.
        assertTrue(!PlaylistChannel.isShowing(zapped.meta.id, zapped.season, zapped.episode))
        assertTrue(PlaylistChannel.isShowing(other.meta.id, other.season, other.episode))
        val back = PlaylistChannel.next()!!
        assertEquals(zapped.title.key to zapped.episode, back.title.key to back.episode)
        // Left without watching: still there next time.
        PlaylistChannel.stop()
        assertEquals(expected.getOrElse(zapped.title.key) { 1 }, zapped.episode)
        repeat(10) {
            val again = PlaylistChannel.start(id, mode = ChannelMode.MIXED)!!
            assertEquals(expected.getOrElse(again.title.key) { 1 }, again.episode)
        }
        PlaylistChannel.stop()
    }

    @Test
    fun aPlaylistOfOneSeriesStillZapsForward() = runBlocking {
        PlaylistChannel.readMeta = { series(it, 1 to 5) }
        val id = PlaylistRepository.create("Seul", PlaylistItem("alone", "series", "Seule"))
        assertEquals(1, PlaylistChannel.start(id, mode = ChannelMode.MIXED)?.episode)
        assertEquals(2, PlaylistChannel.next()?.episode)
        assertEquals(3, PlaylistChannel.next()?.episode)
        PlaylistChannel.stop()
        assertEquals(1, PlaylistChannel.start(id, mode = ChannelMode.MIXED)?.episode)
        PlaylistChannel.stop()
    }

    /** What the channel plays, watched to the end each time. */
    private suspend fun watchAll(id: String): List<String> {
        val played = mutableListOf<String>()
        var pick = PlaylistChannel.start(id, ChannelMode.LINE)
        while (pick != null && played.size < 30) {
            played += pick.title.name + (pick.episode?.let { ":${pick!!.season}:$it" } ?: "")
            PlaylistChannel.onWatched()
            pick = PlaylistChannel.next()
        }
        return played
    }

    private fun film(name: String) = PlaylistItem("film-$name", "movie", name)
    private fun show(name: String) = PlaylistItem("serie-$name", "series", name)

    @Test
    fun theListPlaysInItsOrderFilmsAndSeriesAlikeAndGoesOnWhereItWasLeft() = runBlocking {
        PlaylistChannel.readMeta = { if (it.isMovie) series(it) else series(it, 1 to 2, 2 to 1) }
        val id = PlaylistRepository.create("Ligne", film("A"))
        listOf(show("L1"), film("B"), show("L2")).forEach { PlaylistRepository.toggle(id, it) }

        val first = PlaylistChannel.start(id, ChannelMode.LINE)!!
        assertEquals("A", first.title.name)
        // Left before the end: the same film is there next time.
        PlaylistChannel.stop()
        assertEquals("A", PlaylistChannel.start(id, ChannelMode.LINE)!!.title.name)
        PlaylistChannel.onWatched()
        assertEquals(1, PlaylistChannel.next()!!.episode)
        PlaylistChannel.onWatched()
        PlaylistChannel.stop()

        assertEquals(listOf("L1:1:2", "L1:2:1", "B", "L2:1:1", "L2:1:2", "L2:2:1"), watchAll(id))
        assertEquals("Playlist terminée.", PlaylistChannel.stopReason)
        PlaylistChannel.stop()
        assertEquals(null, PlaylistChannel.start(id, ChannelMode.LINE))
        PlaylistChannel.stop()

        // Started over, everything plays again, what was seen elsewhere before included.
        Thread.sleep(5)
        seen["film-B"] = System.currentTimeMillis()
        Thread.sleep(5)
        PlaylistRepository.startOver(id, System.currentTimeMillis())
        assertEquals(listOf("A", "L1:1:1", "L1:1:2", "L1:2:1", "B", "L2:1:1", "L2:1:2", "L2:2:1"), watchAll(id))
        PlaylistChannel.stop()
    }

    @Test
    fun theListSkipsWhatWasSeenElsewhereAndWhatIsPassed() = runBlocking {
        PlaylistChannel.readMeta = { if (it.isMovie) series(it) else series(it, 1 to 2, 2 to 1) }
        val id = PlaylistRepository.create("Vu", film("vu"))
        listOf(film("C"), show("L3"), film("D")).forEach { PlaylistRepository.toggle(id, it) }
        seen["film-vu"] = 1_000L
        assertEquals("C", PlaylistChannel.upcoming(id)!!.title.name)
        PlaylistChannel.skip(id, PlaylistChannel.upcoming(id)!!)
        assertEquals(1, PlaylistChannel.upcoming(id)!!.pick!!.episode)
        PlaylistChannel.skip(id, PlaylistChannel.upcoming(id)!!)
        assertEquals(2, PlaylistChannel.upcoming(id)!!.pick!!.episode)

        // The button of the player passes it too, and only once.
        PlaylistChannel.start(id, ChannelMode.LINE)
        PlaylistChannel.onZapped()
        val after = PlaylistChannel.next()!!
        assertEquals(2 to 1, after.season to after.episode)
        PlaylistChannel.stop()
        // Seasons taken out do not hold the list back.
        PlaylistRepository.setHiddenSeasons(id, "series:serie-L3", listOf(2))
        assertEquals("D", PlaylistChannel.upcoming(id)!!.title.name)
    }

    @Test
    fun aTitleThatDoesNotPlayStopsTheListInsteadOfBreakingItsOrder() = runBlocking {
        PlaylistChannel.readMeta = { if (it.id == "film-cassé") null else series(it) }
        val id = PlaylistRepository.create("Panne", film("E"))
        listOf(film("cassé"), film("F")).forEach { PlaylistRepository.toggle(id, it) }
        assertEquals("E", PlaylistChannel.start(id, ChannelMode.LINE)!!.title.name)
        assertEquals(null, PlaylistChannel.nextAfterFailure())
        assertTrue(PlaylistChannel.stopReason!!.contains("« E »"))
        PlaylistChannel.stop()
        assertEquals("E", PlaylistChannel.start(id, ChannelMode.LINE)!!.title.name)
        PlaylistChannel.onWatched()
        assertEquals(null, PlaylistChannel.next())
        assertTrue(PlaylistChannel.stopReason!!.contains("« cassé »"))
        PlaylistChannel.skip(id, PlaylistChannel.upcoming(id)!!)
        assertEquals("F", PlaylistChannel.start(id, ChannelMode.LINE)!!.title.name)
        PlaylistChannel.stop()
    }

    @Test
    fun aSagaOnlyPlaysInTheChosenOrder() {
        PlaylistChannel.readMeta = { series(it) }
        PlaylistRepository.createOrdered("Saga · Récit", listOf(film("4"), film("1"), film("2")))
        PlaylistRepository.createOrdered("Saga · Récit", listOf(film("1")))
        val saga = PlaylistRepository.playlists.value.single()
        assertEquals(true, saga.ordered)
        assertEquals(listOf("4", "1", "2"), saga.items.map { it.name })
        show()
        compose.onNodeWithText("Saga · Récit").performClick()
        compose.onNodeWithText("Lancer au hasard").assertDoesNotExist()
        compose.onNodeWithText("Alterner les séries").assertDoesNotExist()
        compose.waitUntil(5_000) { compose.onAllNodesWithText("À suivre : 4", substring = true).fetchSemanticsNodes().isNotEmpty() }
        capture("saga")
        repeat(3) { step ->
            compose.onNodeWithText("Passer").performClick()
            val text = listOf("À suivre : 1", "À suivre : 2", "Terminée")[step]
            compose.waitUntil(5_000) { compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }
        }
        compose.onNodeWithText("Lancer").assertDoesNotExist()
        capture("saga-finie")
        compose.onNodeWithText("Recommencer").performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithText("À suivre : 4", substring = true).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Lancer").performClick()
        compose.runOnIdle { assertEquals(listOf(ChannelMode.LINE), launched) }
    }

    @Test
    fun theOrderChosenIsKeptAndSaved() {
        val id = PlaylistRepository.create("Ordre", film("1"))
        listOf(film("2"), film("3")).forEach { PlaylistRepository.toggle(id, it) }
        fun names() = PlaylistRepository.playlists.value.single().items.map { it.name }
        assertEquals(listOf("1", "2", "3"), names())
        PlaylistRepository.move(id, "movie:film-3", -1)
        assertEquals(listOf("1", "3", "2"), names())
        PlaylistRepository.move(id, "movie:film-1", -1)
        PlaylistRepository.move(id, "movie:film-2", 1)
        assertEquals(listOf("1", "3", "2"), names())
        PlaylistRepository.move(id, "movie:film-1", 2)
        assertEquals(listOf("3", "2", "1"), names())
        assertTrue(saved.values.any { json -> json.indexOf("film-3") in 0 until json.indexOf("film-1") })
    }

    private fun series(item: PlaylistItem, vararg seasons: Pair<Int, Int>) = MetaDetails(
        id = item.id,
        type = item.type,
        name = item.name,
        videos = seasons.flatMap { (season, count) ->
            (1..count).map { MetaVideo(id = "${item.id}:$season:$it", title = "", season = season, episode = it) }
        },
    )

    @Test
    fun playlistPreview(){
        val dir=System.getenv("LOUNGE_POSTERS") ?: return
        fun group(title:String, vararg covers:String){
            val id=PlaylistRepository.create(title)
            covers.forEach{poster->
                PlaylistRepository.toggle(id,PlaylistItem(poster,if(poster.endsWith("-p"))"series" else "movie",poster,dir+"/"+poster+".png"))
            }
        }
        group("Ma chaîne du soir","dark-p","stranger-p","peaky-p")
        group("Star Wars · La trilogie originale","f0","f1","f2")
        group("Séries à revoir","breaking-p","last-p","dark-p")
        group("La prélogie","f3","f4","f5")
        group("Voyages dans l’espace","interstellar","f0","f8")
        group("La dernière trilogie","f6","f7","f8")
        PlaylistRepository.cloudStatus.value="Playlists synchronisées"
        try{
            show()
            repeat(24){compose.waitForIdle();Thread.sleep(150)}
            capture("synchronisation")
        }finally{PlaylistRepository.cloudStatus.value=""}
    }

    private fun show() = compose.setContent {
        NuvioTheme {
            Box(Modifier.fillMaxSize().testTag("screen")) {
                PlaylistsScreen(topPadding = 24.dp, onPlay = { _, mode -> launched += mode }, onTitleClick = null)
            }
        }
    }

    /** Pictures of the screen, only when NAWFLIX_SHOTS names a folder. */
    @OptIn(ExperimentalComposeUiApi::class)
    private fun capture(name: String) {
        val folder = System.getenv("NAWFLIX_SHOTS")?.let(::File) ?: return
        compose.waitForIdle()
        ImageIO.write(compose.onNodeWithTag("screen").captureToImage().toAwtImage(), "png", File(folder, "test-$name.png"))
    }
}
