package com.nawflix.friend

import com.nuvio.app.AppScreenTab
import com.nuvio.app.core.storage.DesktopStorage
import com.nuvio.app.features.profiles.ProfileRepository
import com.nuvio.app.features.profiles.NuvioProfile
import com.nuvio.app.core.auth.AuthRepository
import com.nuvio.app.core.ui.PresenceSnapshot
import com.nuvio.app.features.discordrpc.*
import androidx.compose.ui.test.*
import com.nuvio.app.features.player.LoungeRating
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import com.nuvio.app.nawflix.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.runtime.*
import com.nuvio.app.features.party.PartyRepository
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class FriendAlphaTest {
    @Test fun importKeepsRemoteTitlesAndLatestResume(){
        val p=com.nuvio.app.features.profiles.ProfilePushPayload(1,"Camille","#F8CFDF")
        fun copy(id:String,time:Int)=PlaybackArchive(1,p,false,mapOf(
            "nuvio_library" to mapOf("library_1" to """{"items":[{"id":"$id","type":"movie"}]}"""),
            "nuvio_watch_progress" to mapOf("watch_progress_1" to """{"entries":[{"videoId":"film","lastUpdatedEpochMs":$time}]}""")
        ))
        val merged=copy("one",2).mergePrevious(copy("two",4))
        val data=merged.data
        val library=Json.parseToJsonElement(data.getValue("nuvio_library").getValue("library_1")).jsonObject
        val progress=Json.parseToJsonElement(data.getValue("nuvio_watch_progress").getValue("watch_progress_1")).jsonObject
        assertEquals(2,library.getValue("items").jsonArray.size)
        assertEquals("4",progress.getValue("entries").jsonArray.single().jsonObject.str("lastUpdatedEpochMs"))
        assertEquals(merged,merged.mergePrevious(merged))
    }
    @Test fun portableArchiveScopesSettingsAndRefusesInjectedKeys(){
        val tmp=java.nio.file.Files.createTempDirectory("vault-fixture")
        val fake=mutableMapOf<String,DesktopStorage.Store>()
        fun store(name:String)=fake.getOrPut(name){DesktopStorage.Store(tmp.resolve(name+".properties"))}
        store("nuvio_addons").putString("installed_addon_urls_1","[\"other\"]")
        store("nuvio_addons").putString("installed_addon_urls_2","[\"mine\"]")
        store("nuvio_theme_settings").putString("selected_theme_2","pink")
        store("nuvio_player_settings").putString("introdb_api_key_2","secret")
        store("nuvio_auth").putString("token_2","private")
        store("nawflix").putString("playlists_2","[]")
        val archive=PlaybackArchive.capture(NuvioProfile(name="Camille",profileIndex=2),false,::store)
        assertEquals(archive,PlaybackArchive.unpack(archive.pack()))
        assertTrue("other" !in archive.toString() && "secret" !in archive.toString() && "private" !in archive.toString())
        assertTrue("mine" in archive.toString())
        val bad=archive.copy(data=mapOf("nuvio_theme_settings" to mapOf("selected_theme_1" to "unsafe")))
        assertTrue(runCatching{bad.install(::store)}.isFailure)
        store("nuvio_theme_settings").putString("selected_theme_2","blue")
        archive.install(::store)
        assertEquals("pink",store("nuvio_theme_settings").getString("selected_theme_2"))
        assertEquals("[\"other\"]",store("nuvio_addons").getString("installed_addon_urls_1"))
        assertTrue(runCatching{PlaybackArchive.unpack(listOf("bad-data"))}.isFailure)
    }

    @Test fun playbackSurvivesFullLogoutAndGoogleRestore() {
        val sandbox=System.getenv("NAWFLIX_TEST_ROOT")
        assumeTrue(sandbox!=null && System.getenv("FIXTURE_PORT")!=null)
        val root=DesktopStorage.rootDir.toAbsolutePath().normalize()
        check(root==java.nio.file.Path.of(sandbox).toAbsolutePath().normalize() && root.parent.fileName.toString()=="isolated-appdata")
        runBlocking {
            val old=Nawflix.platform
            try {
                Nawflix.platform=DesktopNawflixPlatform
                DesktopStorage.wipe()
                AuthRepository.signInAnonymously("vault-test-local")
                ProfileRepository.ensureLoaded("vault-test-local")
                ProfileRepository.pushProfiles(listOf(com.nuvio.app.features.profiles.ProfilePushPayload(2,"Camille","#F8CFDF")))
                ProfileRepository.switchToProfile(2)
                val token="b".repeat(64)
                val client=client(token)
                val account=checkNotNull(currentPlayback())
                val access=DesktopStorage.store("nawflix-duo")
                openPersonal(client,token,account,{true},access::getString,access::putString)
                val library=DesktopStorage.store("nuvio_library")
                library.putString("library_2","""{"items":[{"id":"tt1160419","name":"Dune","type":"movie","savedAtEpochMs":40}]}""")
                library.putString("library_1","""{"items":[{"id":"tt9999999","name":"Autre","type":"movie","savedAtEpochMs":50}]}""")
                DesktopStorage.store("nuvio_watched").putString("watched_2","""{"items":[{"id":"tt0816692","name":"Interstellar","type":"movie","markedAtEpochMs":70}]}""")
                DesktopStorage.store("nuvio_watch_progress").putString("watch_progress_2","""{"entries":[{"contentType":"movie","parentMetaId":"tt1160419","parentMetaType":"movie","videoId":"tt1160419","title":"Dune","lastPositionMs":1200,"durationMs":94000,"lastUpdatedEpochMs":999}]}""")
                DesktopStorage.store("nuvio_addons").putString("installed_addon_urls_2","""["https://fixture.invalid/manifest.json"]""")
                DesktopStorage.store("nuvio_addons").putString("addon_enabled_states_2","""{"https://fixture.invalid/manifest.json":false}""")
                DesktopStorage.store("nuvio_theme_settings").putString("amoled_enabled_2","true")
                DesktopStorage.store("nuvio_player_settings").putString("preferred_audio_language_2","fr")
                DesktopStorage.store("nawflix").putString("playlists_2","[]")
                savePlayback(account,client.vaultInfo(),true)
                assertTrue(client.vaultInfo().version.isNotEmpty())
                DesktopStorage.store("nuvio_player_settings").putString("preferred_audio_language_2","ja")
                DesktopNawflixPlatform.saveBeforeLogout()
                AuthRepository.signOut().getOrThrow()
                assertEquals(null,library.getString("library_2"))
                restorePlayback(client,token)
                assertEquals(2,ProfileRepository.activeProfileId)
                assertEquals("Camille",ProfileRepository.state.value.activeProfile?.name)
                assertEquals(null,library.getString("library_1"))
                assertEquals("Dune",com.nuvio.app.features.library.LibraryRepository.cinemaEntries(2).single().name)
                assertEquals("Interstellar",com.nuvio.app.features.watched.WatchedRepository.cinemaEntries(2).single().name)
                assertEquals(1200L,com.nuvio.app.features.watchprogress.WatchProgressRepository.cinemaEntries(2).single().lastPositionMs)
                assertTrue(DesktopStorage.store("nuvio_addons").getString("installed_addon_urls_2").orEmpty().contains("fixture.invalid"))
                assertEquals("ja",DesktopStorage.store("nuvio_player_settings").getString("preferred_audio_language_2"))
                assertEquals(true,DesktopStorage.store("nuvio_theme_settings").getBoolean("amoled_enabled_2"))
                assertTrue(currentPlayback()!=account && DesktopNawflixPlatform.playbackLinked())
            } finally {Nawflix.platform=old}
        }
    }

    @Test fun awardsTiesAndTicketAdmission(){
        val nominations=listOf("Alien","Heat","Dune").mapIndexed{i,film->buildJsonObject{
            put("category","film");put("nominee",film);put("score",if(i==2)1 else 2)
        }}
        assertEquals(listOf("Alien","Heat"),prizeWinners(nominations,"film"))
        assertEquals(emptyList<String>(),prizeWinners(nominations,"fan"))
        val torn=mutableStateOf(false)
        ui.setContent{
            Column(Modifier.fillMaxSize().background(Color(0xff08090c)).padding(18.dp)){
                val event=buildJsonObject{
                    put("seat",3);put("admission",true);if(torn.value)put("torn",3)
                }
                Admission(event,false){torn.value=true}
                MokaMoment(com.nuvio.app.nawflix.MokaPose.GALA,140)
                ArchiveReel("Semaine du 12 décembre")
            }
        }
        click("Déchirer")
        ui.onNodeWithText("Souche conservée dans ton profil").assertExists()
        capture("souvenir")
    }
    @Test fun roomFurnitureAndLight(){
        val room=buildJsonObject{put("light","unknown");put("items",buildJsonArray{add("film")})}
        assertEquals("lounge-room",RoomDesign.from(room).background)
        val design=RoomDesign("jade","blue","stars","tt0816692","tt1160419")
        assertEquals(design,RoomDesign.from(design.applyTo(room)))
        assertEquals(0,design.applyTo(room,preview=true).getValue("items").jsonArray.size)
        assertEquals(1,design.applyTo(room).getValue("items").jsonArray.size)
        for(seat in listOf("jade","linen","velvet"))for(light in listOf("amber","rose","blue")){
            val name=RoomDesign(seat,light).background
            assertEquals(true,javaClass.getResource("/friend/$name.webp")!=null)
        }
    }

    @Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")
    @OptIn(androidx.compose.ui.test.ExperimentalTestApi::class, androidx.compose.ui.InternalComposeUiApi::class, androidx.compose.ui.test.InternalTestApi::class)
    @get:Rule val ui = if(System.getenv("LOUNGE_HD_SHOTS")=="1")
        androidx.compose.ui.test.junit4.DesktopComposeTestRule(
            androidx.compose.ui.test.DesktopComposeUiTest(2048,1536,useStandardTestDispatcherForComposition=false,density=androidx.compose.ui.unit.Density(2f))
        ) else createComposeRule()
    val repo=PartyRepository
    private fun capture(name:String){
        val dir=System.getenv("NAWFLIX_DUO_SCREENSHOTS")?:return
        repeat(if(name=="covers")14 else 5){ui.waitForIdle();Thread.sleep(120)}
        ui.waitForIdle()
        val image=ui.onAllNodes(isRoot()).onLast().captureToImage().toAwtImage()
        javax.imageio.ImageIO.write(image,"png",java.io.File(dir, "friend-"+name+".png"))
    }
    private fun click(label:String)=ui.onNodeWithText(label).performClick()
    private fun scrollClick(label:String)=ui.onNodeWithText(label).performScrollTo().performClick()
    private fun waitFor(label:String)=ui.waitUntil(20000){ui.onAllNodesWithText(label).fetchSemanticsNodes().isNotEmpty()}
    private fun remote()=assumeTrue(System.getenv("NAWFLIX_DUO_SMOKE")=="1")
    private fun client(key:String)=FriendClient(friendDomain,key,{true},repo)
    @Test fun googleSignInIsExplicitAndCanBeCancelled(){
        remote()
        var accepted=false
        var cancelled by mutableStateOf(false)
        val session=client(deviceKey())
        ui.setContent {if(!cancelled) GoogleLogin(session,{accepted=true},{cancelled=true}) else Label("Fermé")}
        waitFor("Ouvrir mon navigateur")
        capture("google")
        click("Annuler")
        waitFor("Fermé")
        assertTrue(!accepted)
    }
    @Test fun welcomeUsesTheHousehold(){
        var local=false
        var nuvio=false
        ui.setContent {LoungeWelcome(repo,{local=true},{nuvio=true},{})}
        waitFor("Continuer avec Google")
        capture("foyer")
        click("Continuer sans compte")
        assertTrue(local && !nuvio)
        click("Migrer de Nuvio vers Lounge")
        assertTrue(nuvio)
    }
    @Test fun trackIsComplete(){
        val track=introTrack()
        assertEquals(198,track.size)
        assertTrue(track[56].seat.getBounds().width>80f)
        assertTrue(track[56].lettering.isEmpty)
        assertTrue(track.last().lettering.getBounds().width>175f)
    }
    @Test fun portraitIsScoped(){
        val prefs=mutableMapOf<String,String>()
        storePortrait("test|1","fleabag16"){k,v->prefs[k]=v}
        storePortrait("test|2","deckard82"){k,v->prefs[k]=v}
        assertEquals("fleabag16",prefs["portrait_"+friendStore("test|1")])
        assertEquals("deckard82",prefs["portrait_"+friendStore("test|2")])
        assertEquals(null,prefs["portrait_"+friendStore("test2|1")])
    }
    @Test fun ownFilmIsNotAButton(){
        val room=buildJsonObject{
            put("name","Ciné club")
            put("members",buildJsonArray{repeat(3){add(buildJsonObject{put("accepted",true);put("name","A"+it)})}})
            put("items",buildJsonArray{
                add(buildJsonObject{put("id","a");put("title","Dune");put("mine",true)})
                add(buildJsonObject{put("id","b");put("title","Interstellar")})
            })
        }
        var vote=""
        ui.setContent{GroupRoom(room,mapOf("films" to "Films"),"films",vote={vote=it.str("id")}){}}
        ui.onNodeWithContentDescription("Voter pour Dune").assertDoesNotExist()
        ui.onNodeWithContentDescription("Voter pour Interstellar").performClick()
        ui.runOnIdle{assertEquals("b",vote)}
    }
    @Test fun mokaReactions(){
        val dir=System.getenv("NAWFLIX_MOKA_PREVIEW")?.let{java.io.File(it,"actions")}
        var t by mutableFloatStateOf(.64f)
        val choices=listOf(Pick("Dune"),Pick("Interstellar"))
        ui.setContent{
            Row(Modifier.size(900.dp,296.dp).background(Color(0xFF09090D)).testTag("reactions"),
                verticalAlignment=androidx.compose.ui.Alignment.CenterVertically){
                for(label in listOf("Départage","Billet","Bienvenue")){
                    Column(Modifier.weight(1f),horizontalAlignment=androidx.compose.ui.Alignment.CenterHorizontally){
                        Box(Modifier.fillMaxWidth().height(204.dp),contentAlignment=androidx.compose.ui.Alignment.Center){
                            when(label){
                                "Départage"->DrawFrame(t,choices,choices.last())
                                "Billet"->MokaFigure(t,MokaPose.TICKET,Modifier.offset(y=35.dp).size(174.dp))
                                else->MokaFigure(t,MokaPose.WELCOME,Modifier.offset(y=35.dp).size(174.dp))
                            }
                        }
                        Label(label,17,pink,true)
                    }
                }
            }
        }
        ui.onNodeWithTag("reactions").assertIsDisplayed()
        if(dir==null)return
        dir.mkdirs()
        Thread.sleep(1000)
        for(i in 0..117){
            ui.runOnIdle{t=i/60f}
            val frame=ui.onNodeWithTag("reactions").captureToImage().toAwtImage()
            javax.imageio.ImageIO.write(frame,"png",java.io.File(dir,i.toString().padStart(3,'0')+".png"))
            frame.flush()
        }
    }
    @Test fun exportPreview(){
        val dir=System.getenv("NAWFLIX_DUO_SCREENSHOTS")?:return
        val art=ProfileArt("Camille","Camille#0184","fleabag16",null,"blade-runner","gold",listOf("Interstellar","Arcane"),listOf("tt0816692","tt11126994"))
        val bytes=profileImage(art,art.ids.associateWith(::filmLogo))
        assertTrue(bytes.size>8000)
        java.io.File(dir,"carte-profil.png").writeBytes(bytes)
    }
    @Test fun privateCopyOnlyIncludesPortableFields(){
        val movie=com.nuvio.app.features.library.LibraryItem(id="tt1160419",type="movie",name="Dune",poster="https://invalid.example",addonBaseUrl="secret",savedAtEpochMs=123L)
        val seen=com.nuvio.app.features.watched.WatchedItem("tt0816692","movie","Interstellar",markedAtEpochMs=777L)
        val progress=com.nuvio.app.features.watchprogress.WatchProgressEntry("movie","tt1160419","movie","tt1160419","Dune",lastPositionMs=33,durationMs=99,lastUpdatedEpochMs=10,lastSourceUrl="secret")
        val copy=cinemaCopy(List(430){movie},listOf(seen),listOf(progress))
        val pages=copy.pages()
        assertTrue(pages.size>=2 && pages.all{it.toByteArray().size<=30000})
        assertTrue(pages.none{"secret" in it || "invalid.example" in it})
        assertEquals(432,pages.sumOf{Json.parseToJsonElement(it).jsonArray.size})
        val mixed=cinemaCopy(listOf(movie.copy(id="file:///not-portable"),movie),emptyList(),listOf(progress.copy(videoId="C:\\films\\private.mp4")))
        assertEquals(2,mixed.skipped)
        assertEquals(1,mixed.count)
        assertTrue(mixed.pages().none{it.contains("not-portable")||it.contains("private.mp4")})
        assertTrue(sourceKey("test|1")!=sourceKey("test|2"))
    }
    @Test fun offerAndLater(){
        var choice=""
        ui.setContent{
            Column(Modifier.fillMaxSize().background(Color(0xFF0D0D11)).padding(40.dp),verticalArrangement=Arrangement.spacedBy(14.dp)){
                LoungeWordmark(pink,Modifier.width(180.dp))
                ProfileAccess("Camille",true,{choice="migrate"},{choice="home"})
            }
        }
        capture("migration")
        ui.runOnIdle{assertEquals("",choice)}
        click("Plus tard")
        ui.runOnIdle{assertEquals("home",choice)}
    }
    @Test fun mokaGuidesVerification(){
        var phase by mutableStateOf("confirm")
        ui.setContent{
            Column(Modifier.fillMaxSize().background(Color(0xFF0D0D11)).padding(40.dp),verticalArrangement=Arrangement.spacedBy(14.dp)){
                LoungeWordmark(pink,Modifier.width(172.dp))
                when(phase){
                    "confirm"->{
                        VerificationHeader(phase,"Compare les deux codes","Confirme uniquement si ces six chiffres sont identiques dans ton navigateur.")
                        Label("123  456",36,pink,true)
                        Button("Associer à ce profil",accent=true){phase="verified"}
                    }
                    "verified"->VerificationHeader(phase,"Compte associé","Vérification terminée.")
                    else->VerificationHeader(phase,"Connexion interrompue","La demande a expiré. Recommence pour obtenir un nouveau lien.")
                }
            }
        }
        ui.onNodeWithContentDescription("Moka").assertIsDisplayed()
        capture("verification")
        click("Associer à ce profil")
        waitFor("Compte associé")
        capture("valid")
        ui.runOnIdle{phase="error"}
        capture("error")
        assertEquals(MokaPose.OK,verificationPose("done"))
        assertEquals(MokaPose.OOPS,verificationPose("conflict"))
        assertEquals(MokaPose.BUSY,verificationPose("upload"))
    }
    @Test fun profileShortcuts(){
        val info=buildJsonObject {
            put("me","Camille");put("handle","Camille#0184");put("portrait","fleabag16");put("banner","hd-tt0892769")
            put("favorites",buildJsonArray{add("Interstellar");add("Arcane");add("Dark")})
            put("art",buildJsonArray{add("tt0816692");add("tt11126994");add("tt5753856")})
        }
        var photo by mutableStateOf(false)
        var picked=""
        ui.setContent{
            Column(Modifier.fillMaxSize().background(Color(0xFF0D0D11)).verticalScroll(rememberScrollState()).padding(26.dp),
                verticalArrangement=Arrangement.spacedBy(13.dp)){
                LoungeWordmark(pink,Modifier.width(160.dp))
                LoungeTabs("Profil",info){}
                ProfileDesign(info,null,photo,{photo=it},{},
                    {data->LoungeProfile(data,"Camille",{_,_->}){photo=true}}){style,_,_->picked=style}
            }
        }
        waitFor("Télécharger ma carte")
        val profile=ui.onNodeWithText("Profil").fetchSemanticsNode().boundsInRoot
        val activity=ui.onNodeWithText("Activité").fetchSemanticsNode().boundsInRoot
        assertTrue(profile.left>activity.right)
        ui.onNodeWithText("Paramètres").assertDoesNotExist()
        ui.onNodeWithText("Mon historique").assertExists()
        ui.onNodeWithContentDescription("Copier mon identifiant").assertExists()
        Thread.sleep(650)
        capture("profil344")
        click("Modifier mon pseudo")
        ui.onNodeWithContentDescription("Ton pseudo").assertExists()
        click("Annuler")
        scrollClick("Bannière")
        ui.onNodeWithContentDescription("The Batman").performScrollTo().performClick()
        scrollClick("Enregistrer")
        assertEquals("hd-tt1877830",picked)
        ui.onNodeWithContentDescription("Retirer Dark").performScrollTo().performClick()
        ui.onNodeWithContentDescription("Ajouter le titre 3").performClick()
        ui.onNodeWithContentDescription("Film ou série 3").assertExists()
        scrollClick("Fermer la recherche")
        ui.onNodeWithContentDescription("Modifier la photo de profil").performScrollTo().performClick()
        waitFor("Fermer les portraits")
    }
    @Test fun artworkComesFromPeriod(){
        val data=buildJsonObject{
            put("total",2);put("seconds",9370);put("genre","Drame")
            put("visuals",buildJsonArray{
                add(buildJsonObject{put("caption","Dragons");put("imdb","tt0892769")})
                add(buildJsonObject{put("caption","Dark · S1 E1");put("genre","Drame");put("imdb","tt5753856")})
            })
            put("favorites",buildJsonArray{add(buildJsonObject{put("caption","Dark · S1 E1");put("stars",5);put("imdb","tt5753856")})})
        }
        assertEquals("tt5753856",rewindArtwork(data,"Tes meilleures notes",0,emptyMap())?.id)
        assertEquals("Dark",rewindArtwork(data,"Ton genre le plus fréquent",0,emptyMap())?.title)
        assertEquals(null,rewindArtwork(buildJsonObject{},"Ton temps cinéma",0,emptyMap()))
        val legacy=buildJsonObject{put("visuals",buildJsonArray{add(buildJsonObject{put("caption","Le film");put("imdb","file:///private")})})}
        assertEquals(null,rewindArtwork(legacy,"",0,emptyMap()))
        assertEquals("tt0892769",rewindArtwork(legacy,"",0,mapOf("le film" to "tt0892769"))?.id)
        val period=Period(1,2,"Décembre 2026",0)
        var saved=false
        ui.setContent{
            Column(Modifier.fillMaxSize().background(Color(0xFF0D0D11)).verticalScroll(rememberScrollState()).padding(22.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
                LoungeWordmark(pink,Modifier.width(157.dp))
                LoungeTabs("Activité",buildJsonObject{put("me","Camille")}){}
                Strip(listOf("Journal","Mon historique","Top","Dimanche","Rewind"),"Rewind"){}
                CompositionLocalProvider(LocalCardWriter provides {card,_->
                    val png=checkNotNull(card.rendered)
                    check(png.size>40000 && card.art=="tt0892769")
                    System.getenv("NAWFLIX_DUO_SCREENSHOTS")?.let{java.io.File(it,"rewind-original.png").writeBytes(png)}
                    saved=true;"Carte enregistrée"
                }){RewindStory(period,data)}
            }
        }
        waitFor("Enregistrer la carte")
        capture("rewind344")
        scrollClick("Enregistrer la carte")
        waitFor("Carte enregistrée")
        assertTrue(saved)
        scrollClick("Carte suivante")
        waitFor("Enregistrer la carte")
        ui.onNodeWithContentDescription("Dark").assertExists()
        capture("rewind-best")
    }
    @Test fun walkPlantsEachFoot(){
        for(i in 0..3){
            val anchors=mutableListOf<Float>()
            for(sample in 0..20){
                val motion=MokaStep((i+.4f+.24f+sample*.025f)*.355f,MokaPose.OPEN)
                val shoe=motion.foot(i%2!=0)
                anchors+=motion.groundX+shoe.x
                assertTrue(kotlin.math.abs(shoe.angle)<.01f)
            }
            assertTrue(anchors.max()-anchors.min()<.01f)
        }
        assertTrue((0..183).minOf{MokaStep(it/60f,MokaPose.OPEN).hop} < -13)
        val m=MokaStep(3.05f,MokaPose.OPEN)
        assertEquals(0f,m.groundX)
        assertTrue(kotlin.math.abs(m.foot(true).y)<.01f && kotlin.math.abs(m.foot(false).y)<.01f)
    }
    @Test fun mokaOpeningPreview(){
        var t by mutableFloatStateOf(0f)
        ui.setContent{MokaOpening(t,Modifier.size(960.dp,540.dp).testTag("opening"))}
        val dir=System.getenv("NAWFLIX_MOKA_PREVIEW")?.let{java.io.File(it)}
        if(dir==null){ui.runOnIdle{t=2.3f};ui.onNodeWithTag("opening").assertIsDisplayed();return}
        dir.mkdirs()
        for(i in 0..183){
            ui.runOnIdle{t=i/60f}
            val frame=ui.onNodeWithTag("opening").captureToImage().toAwtImage()
            javax.imageio.ImageIO.write(frame,"png",java.io.File(dir,i.toString().padStart(3,'0')+".png"))
            frame.flush()
        }
    }
    @Test fun credentialsAndPrivacy(){
        for(error in listOf(null,400,409,410,429,500,502,503))assertEquals(false,forgetDevice(error,false))
        assertTrue(forgetDevice(401,false))
        assertTrue(forgetDevice(410,true))
        val legacy=FriendAccess.read(deviceKey()+"|false|false")!!
        assertEquals(false,legacy.recording)
        assertTrue(legacy.ask)
        assertEquals(legacy,FriendAccess.read(legacy.encode()))
        assertTrue(friendStore("user|1")!=friendStore("user|2"))
    }
    @Test fun privacyAndTitles(){
        for (input in listOf("https://media.example/video","D:\\Videos\\Title","/home/movie","a".repeat(130)+".mkv","film.MP4 (1080p)"))
            assertEquals("",watchTitle(input,1,1))
        assertEquals("Dark · S2 E4",watchTitle(" Dark ",2,4))
        assertEquals("paul atreides","Paul  Atréides".searchable())
        assertTrue(isFriendAddress(friendInput("nabC-deFg hjk2")))
        assertEquals(false,isFriendAddress("TABCDEFGHJK2"))
        assertEquals(false,completedPlayback(false,89999,100000))
        assertEquals(true,completedPlayback(false,90000,100000))
        assertEquals(false,completedPlayback(true,3000,3500))
    }
    @Test fun accountRequiresAction(){
        assertEquals(homeMarker("abc|1"),homeMarker("abc|2"))
        assertEquals(homeMarker("local|1|abc"),homeMarker("local|2|abc"))
        assertTrue(homeMarker("local|1|abc")!=homeMarker("local|1|def"))
        assertEquals(2,profileSlot("local|2|abc"))
        assertTrue(friendStore("abc|1")!=friendStore("abc|2"))
        var approved=0
        ui.setContent {Column{ProfileAccess("Maman",false,{approved++},{})}}
        ui.onNodeWithText("Continuer avec Nuvio").assertDoesNotExist()
        ui.runOnIdle{assertEquals(0,approved)}
        click("Continuer avec Google")
        ui.runOnIdle{assertEquals(1,approved)}
    }
    @Test fun aliasMigrationAndValidation(){
        fun pending(name:String,tag:String)=buildJsonObject{put("me",name);put("tag",tag)}.needsAlias()
        assertTrue(pending("Cinéphile YREU","NABCDEFGYREU"))
        assertTrue(!pending("Cinéphile","NABCDEFGYREU"))
        assertTrue(!pending("Cinéphile YREU",""))
        assertTrue(!pending("Nawfel","NABCDEFGYREU"))
        assertTrue(!usableAlias("  "))
        assertTrue(!usableAlias("https://example.test/"))
        assertTrue(usableAlias("Éva 35"))
        assertEquals("Éva 35",cleanAlias(" Éva   35  "))
        assertEquals(24,cleanAlias("m".repeat(26)).length)
        repeat(30){assertTrue(usableAlias(suggestedAlias("Nawfel")))}
        val art=libraryArt(sequenceOf("Premier contact" to "tt2543164","Dune" to "tt0087182","Dune" to "tt1160419","Dark" to "bad"))
        assertEquals("tt2543164",art[filmKey("Premier contact · S2 E4")])
        assertEquals(1,art.size)
    }
    @Test fun nicknameSelection(){
        var saved=""
        ui.setContent {
            Column(Modifier.fillMaxSize().background(Color(0xFF0D0D11)).padding(24.dp),verticalArrangement=Arrangement.spacedBy(14.dp)){
                com.nuvio.app.nawflix.LoungeWordmark(pink,Modifier.width(172.dp))
                FirstAlias("Nawfel","",false){alias,_->saved=alias}
            }
        }
        ui.onNodeWithContentDescription("Ton pseudo").assertTextEquals("Nawfel")
        capture("nickname")
        click("Générer un pseudo")
        ui.onNodeWithContentDescription("Ton pseudo").assert(!hasText("Nawfel"))
        click("Nom du profil")
        ui.onNodeWithContentDescription("Ton pseudo").assertTextEquals("Nawfel")
        ui.onNodeWithContentDescription("Ton pseudo").performTextReplacement("  Kira  ")
        ui.runOnIdle{assertEquals("",saved)}
        click("Valider mon pseudo")
        ui.runOnIdle{assertEquals("Kira",saved)}
    }
    @Test fun galleryLoads(){
        val info=buildJsonObject{
            put("me","Camille");put("banner","blade-runner");put("tag","NABCDEFGYREU")
            put("favorites",JsonArray(listOf(JsonPrimitive("Premier contact"),JsonPrimitive("Interstellar"))))
        }
        ui.setContent{
            Column(Modifier.fillMaxSize().background(Color(0xFF0D0D11)).verticalScroll(rememberScrollState()).padding(24.dp),verticalArrangement=Arrangement.spacedBy(14.dp)){
                com.nuvio.app.nawflix.LoungeWordmark(pink,Modifier.width(172.dp))
                Strip(listOf("Amis","Groupes","Activité","Soirée","Paramètres"),"Paramètres",true){}
                ProfileDesign(info,null,false,null,{},{}){_,_,_->}
            }
        }
        // Decode and recompose on the Compose test clock before checking the actual thumbnails.
        scrollClick("Bannière")
        click("Originales")
        for(key in banners.values.drop(1)){
            val node=ui.onNodeWithContentDescription(key).performScrollTo()
            ui.waitUntil(10000){
                val snap=node.captureToImage().toAwtImage()
                val colors=mutableSetOf<Int>()
                for(y in 6 until snap.height-6 step 3)for(x in 6 until snap.width-6 step 3)colors.add(snap.getRGB(x,y))
                colors.size>100
            }
        }
        scrollClick("Tout")
        ui.onNodeWithContentDescription("Dragons").performScrollTo()
        capture("gallery")
        scrollClick("Séries")
        ui.onNodeWithContentDescription("Stranger Things").assertExists()
        ui.onNodeWithContentDescription("Rechercher un film ou une série").performTextInput("dark")
        ui.onNodeWithContentDescription("Dark").performScrollTo().performClick()
        ui.onNodeWithText("Fermer la galerie").assertDoesNotExist()
        ui.onNodeWithText("Enregistrer").assertExists()
    }
    @Test fun invitationAndProfile(){
        var entry by mutableStateOf("")
        var sent=""
        ui.setContent{
            Column(Modifier.width(920.dp).background(Color(0xFF0D0D11)).padding(18.dp),verticalArrangement=Arrangement.spacedBy(14.dp)){
                InvitePage("Camille#0184","",entry,{entry=it},{sent=cleanAddress(entry)},{})
            }
        }
        ui.onNode(hasSetTextAction()).performTextInput("Alex#0543")
        capture("invite")
        click("Envoyer la demande")
        ui.runOnIdle{assertEquals("Alex#0543",sent)}
    }
    @Test fun cardRoundTrip(){
        val art=ProfileArt("Camille","Camille#0184","deckard82",null,"blade-runner","gold",listOf("Dune","Interstellar"))
        val bytes=profileImage(art)
        val dir=kotlin.io.path.createTempDirectory("lounge-profile-").toFile()
        try {
            val a=runBlocking{saveProfileImage(bytes,dir)}
            val b=runBlocking{saveProfileImage(bytes,dir)}
            assertTrue(a!=b && a.readBytes().contentEquals(bytes) && b.readBytes().contentEquals(bytes))
            val image=javax.imageio.ImageIO.read(a)
            assertEquals(1600,image.width)
            assertEquals(800,image.height)
            assertTrue(bytes.size>80000)
        }finally{dir.deleteRecursively()}
    }
    @Test fun wallRightsAndNarrowTabs(){
        var owner by mutableStateOf(false)
        var side=-1
        var tab by mutableStateOf("Groupes")
        ui.setContent{
            val info=buildJsonObject{put("mine",owner);put("me","Camille");put("name","Ciné club")}
            CompositionLocalProvider(LocalSmall provides true){
                Column(Modifier.width(552.dp).background(Color(0xFF0D0D11)).padding(12.dp)){
                    LoungeTabs(tab,info){tab=it}
                    GroupRoom(info,mapOf("films" to "Films à voir"),"films",decorate={side=it}){}
                }
            }
        }
        val left=ui.onNodeWithContentDescription("Changer le cadre de gauche")
        val right=ui.onNodeWithContentDescription("Changer le cadre de droite")
        left.assertDoesNotExist()
        right.assertDoesNotExist()
        ui.runOnIdle{owner=true}
        left.performClick()
        ui.runOnIdle{assertEquals(0,side)}
        right.performClick()
        ui.runOnIdle{assertEquals(1,side)}
        capture("narrow-tabs")
        click("Profil")
        ui.runOnIdle{assertEquals("Profil",tab)}
    }
    @Test fun tvAndNarrow(){
        val info=buildJsonObject{put("tag","NABCDEFGYREU");put("me","Camille")}
        var area by mutableStateOf("Confidentialité")
        ui.setContent {
            CompositionLocalProvider(LocalSmall provides true,LocalTv provides true){
                Column(Modifier.width(620.dp).height(530.dp).background(Color(0xFF0D0D11)),verticalArrangement=Arrangement.spacedBy(12.dp)){
                    SettingsPane(info,area,{area=it},true,{},"",{},{_,_->})
                }
            }
        }
        capture("small")
        click("Confidentialité")
        ui.onNodeWithText("Afficher ma présence").assertIsDisplayed()
        capture("small-privacy")
    }
    @Test fun addressesAndArtwork(){
        assertTrue(isFriendAddress(cleanAddress(" Éva Lee # 0001 ")))
        assertTrue(isFriendAddress(cleanAddress("A#0055")))
        assertTrue(isFriendAddress(cleanAddress("fabc-defg-hjk2")))
        assertTrue(!isFriendAddress(cleanAddress("Alex#456")))
        assertTrue(!isFriendAddress(cleanAddress("Alex#11111")))
        assertTrue(!isFriendAddress(cleanAddress("Alex#abcd")))
        assertEquals(74,hdArt.size)
        assertTrue(searchLocal("chihiro",emptyMap()).any{it.id=="tt0245429"})
        assertTrue(searchLocal("Arcane",emptyMap()).any{it.kind=="series" && it.category=="cartoon"})
        assertEquals("cartoon",searchLocal("Coco",emptyMap()).first().category)
        featuredTitles.forEach{item->
            assertTrue(FriendClient::class.java.getResource("/friend/hd/"+item.id+".jpg")!=null)
        }
    }
    @Test fun catalogSearch(){
        remote()
        val prime=runBlocking{searchOnline("Prime")}
        assertTrue(prime.size>5 && prime.any{it.title.contains("Prime",true)})
        val remote=runBlocking{searchOnline("dark")}
        assertTrue(remote.any{it.title=="Dark" && it.kind=="series"})
        assertTrue(remote.any{it.kind=="movie"})
    }
    @Test fun saveFindAndReload(){
        remote()
        val key=deviceKey()
        val a=client(key)
        val b=client(deviceKey())
        val access=FriendAccess(key,false,false).encode()
        try{
            val owner=runBlocking{a.call("f-create"){put("name","Mira")}}
            val address=owner.str("handle")
            assertTrue(isHandle(address))
            runBlocking{
                b.call("f-create"){put("name","Isaac")}
                val edge=b.call("f-request"){put("code",address)}.rows("contacts").single().str("id")
                a.call("f-accept"){put("id",edge)}
            }
            ui.setContent {FriendPage(repo,{"friend-test|4"},{access},{_,_->},{},{})}
            waitFor("Profil")
            click("Profil")
            scrollClick("Bannière")
            ui.onNodeWithContentDescription("Dragons").performScrollTo().performClick()
            ui.onNodeWithContentDescription("Ajouter le titre 1").performScrollTo().performClick()
            ui.onNodeWithContentDescription("Film ou série 1").performScrollTo().performTextInput("Interst")
            waitFor("Interstellar")
            Thread.sleep(720)
            capture("suggest")
            scrollClick("Interstellar")
            ui.onNodeWithContentDescription("Ajouter le titre 2").performScrollTo().performClick()
            ui.onNodeWithContentDescription("Film ou série 2").performScrollTo().performTextInput("Dar")
            waitFor("Dark")
            scrollClick("Dark")
            ui.onNodeWithContentDescription("Ajouter le titre 3").performScrollTo().performClick()
            ui.onNodeWithContentDescription("Film ou série 3").performScrollTo().performTextInput("Arca")
            waitFor("Arcane")
            scrollClick("Arcane")
            scrollClick("Enregistrer")
            waitFor("Profil mis à jour.")
            val seen=runBlocking{b.call("f-state")}.rows("contacts").single()
            assertEquals("hd-tt0892769",seen.str("banner"))
            assertEquals(listOf("tt0816692","tt5753856","tt11126994"),seen.picks().map{it.id})
            click("Amis")
            Thread.sleep(1100)
            capture("marked")
            click("Profil")
            ui.onNodeWithContentDescription("Modifier Interstellar").assertExists()
            Thread.sleep(900)
            capture("appearance")
            ui.onNodeWithContentDescription("Retirer Dark").performScrollTo().performClick()
            scrollClick("Enregistrer")
            ui.waitUntil(10000){ui.onAllNodesWithText("Enregistrer").fetchSemanticsNodes().isEmpty()}
            click("Profil")
            waitFor("Télécharger ma carte")
            ui.onNodeWithContentDescription("Modifier la photo de profil").performScrollTo().performClick()
            waitFor("Fermer les portraits")
            scrollClick("Fleabag")
            waitFor("Profil enregistré.")
            click("Profil")
            click("Modifier mon pseudo")
            ui.onNodeWithContentDescription("Ton pseudo").performTextReplacement("Camille")
            scrollClick("Enregistrer le pseudo")
            waitFor("Profil enregistré.")
            waitFor("Télécharger ma carte")
            click("Amis")
            click("Profil")
            waitFor("Télécharger ma carte")
            capture("profil343")
            val after=runBlocking{a.call("f-state")}
            assertEquals("fleabag16",after.str("portrait"))
            assertEquals("Camille",after.str("me"))
            assertEquals(listOf("tt0816692","tt11126994"),after.picks().map{it.id})
        }finally{
            runBlocking{
                runCatching{a.call("f-delete")}
                runCatching{b.call("f-delete")}
            }
        }
    }
    @Test fun preferencesInMainSettings(){
        remote()
        val account="friend-test|4"
        val first=deviceKey()
        val api=client(first)
        runBlocking{api.call("f-create"){put("name","Cleo")}}
        var saved=FriendAccess(first,true,true,true,true).encode()
        try{
            ui.setContent {Column(Modifier.verticalScroll(rememberScrollState())){
                SocialPreferences(account,{true},{if(it==friendStore(account))saved else ""},{k,v->if(k==friendStore(account))saved=v})
            }}
            waitFor("Historique et notes")
            capture("settings")
            click("Historique et notes")
            waitFor("Enregistrer mes films et épisodes")
            ui.onNodeWithText("Noter les films pendant le générique").assertIsOn()
            scrollClick("Enregistrer mes films et épisodes")
            ui.waitUntil(15000){FriendAccess.read(saved)?.recording==false}
            scrollClick("Enregistrer mes films et épisodes")
            ui.waitUntil(15000){FriendAccess.read(saved)?.recording==true}
        }finally{runBlocking{api.call("f-delete")}}
    }

    @Test fun interactiveGuideAndGallery(){
        var position by mutableStateOf(0)
        var picked=""
        val guests=listOf("Alex","Lou","Mila").map{alias->buildJsonObject{
            put("name",alias)
            put("id",alias)
            put("banner","blade-runner")
        }}
        ui.setContent{
            Column(Modifier.fillMaxWidth().background(night).padding(20.dp)){
                if(position>=0)Guide(position,{position=it},{position=-1})
                FriendGallery(guests){picked=it}
            }
        }
        repeat(4){click("Suivant")}
        click("Terminer")
        ui.onNodeWithText("Passer").assertDoesNotExist()
        val left=ui.onNodeWithText("Alex").fetchSemanticsNode().boundsInRoot
        val right=ui.onNodeWithText("Lou").fetchSemanticsNode().boundsInRoot
        assertTrue(left.right<right.left)
        click("Lou")
        ui.runOnIdle{assertEquals("Lou",picked)}
    }

    @Test fun groupDrawTypesAndFullSelection(){
        assertEquals("La série « Dark » a été choisie.",Pick("Dark","","series").drawMessage())
        assertEquals("Le dessin animé « Coco » a été choisi.",Pick("Coco","","cartoon").drawMessage())
        assertEquals("Le film « Dune » a été choisi.",Pick("Dune","","movie").drawMessage())
        assertEquals("Le titre « Essai » a été choisi.",Pick("Essai").drawMessage())
        val data=buildJsonObject{put("items",buildJsonArray{
            repeat(15){n->add(buildJsonObject{put("id","id"+n);put("title","Titre "+n);put("author","Camille")})}
        })}
        var picks=listOf<String>()
        ui.setContent{
            Column(Modifier.fillMaxWidth().background(night).verticalScroll(rememberScrollState())){
                GroupDraw(data,false,"",{},{}){picks=it}
            }
        }
        waitFor("15 titres en jeu")
        click("Tirer au sort")
        ui.runOnIdle{assertEquals(15,picks.distinct().size)}
    }

    @Test fun socialNavigation(){
        remote()
        val key=deviceKey()
        val second=client(key)
        val first=deviceKey()
        runBlocking{client(first).call("f-create"){put("name","Camille")}}
        var saved=FriendAccess(first,true,true,true,true).encode()
        try{
            ui.setContent {FriendPage(repo,{"friend-test|1"},{if(it.startsWith("intro_"))"1" else saved},{k,v->if(k.startsWith("amis_"))saved=v},{},{})}
            waitFor("Ajouter un ami")
            runBlocking{second.call("f-create"){put("name","Alex")}}
            val access=FriendAccess.read(saved)!!
            assertTrue(access.visible && access.sharing && access.recording && access.ask)
            val state=runBlocking{second.call("f-state")}
            assertTrue(state.flag("published") && state.flag("openScores") && !state.flag("allowJoin"))
            capture("empty")
            click("Groupes")
            waitFor("Ton premier groupe")
            capture("empty-groups")
            click("Soirée")
            waitFor("Choisis un jour pour organiser une séance.")
            ui.onNodeWithText("Programmer").assertDoesNotExist()
            ui.onNodeWithText("Vote rapide").assertDoesNotExist()
            capture("empty-evening")
            click("Activité")
            waitFor("Ton Rewind")
            waitFor("Le récap du dimanche")
            ui.onNodeWithText("Journal").assertDoesNotExist()
            ui.onNodeWithText("Top").assertDoesNotExist()
            capture("empty-rewind")
            click("Profil")
            scrollClick("Mon historique")
            waitFor("Retour au profil")
            click("Amis")
            click("Ajouter un ami")
            scrollClick("Invitation à usage unique")
            scrollClick("Créer un code ami")
            waitFor("Renouveler le code")
            val code=ui.onNode(hasText("  ",substring=true)).fetchSemanticsNode()
                .config[androidx.compose.ui.semantics.SemanticsProperties.Text].first().text.replace(" ","")
            runBlocking{second.call("f-request"){put("code",code)}}
            click("Amis")
            scrollClick("Actualiser")
            waitFor("Accepter")
            scrollClick("Accepter")
            waitFor("Aucune activité visible")
            val owner=client(saved.substringBefore('|'))
            val edge=runBlocking{second.call("f-state")}.rows("contacts").single()
            assertEquals(false,edge.flag("online"))
            runBlocking{
                owner.call("f-custom"){put("banner","blade-runner");put("favorites",JsonArray(listOf(JsonPrimitive("Premier contact"),JsonPrimitive("Interstellar"))))}
                second.call("f-profile"){put("name","Alex");put("avatar","s0-1")}
                second.call("f-availability"){put("active",true)}
                second.call("f-privacy"){put("visible",true);put("sharing",true)}
                second.call("f-pulse"){put("title","Dune")}
                second.call("f-note"){put("id",edge.str("id"));put("title","Dark")}
                second.call("f-open-scores"){put("enabled",false)}
                second.call("f-share-history"){put("enabled",true)}
                second.call("f-finish"){put("id",deviceKey().take(32));put("caption","Interstellar");put("stars",4)}
            }
            scrollClick("Actualiser")
            waitFor("Regarde Dune")
            waitFor("Conseils de tes amis")
            Thread.sleep(950)
            capture("home")
            ui.onAllNodesWithText("Alex").onLast().performScrollTo().performClick()
            waitFor("Conseiller un titre")
            scrollClick("Conseiller un titre")
            ui.onNodeWithContentDescription("Rechercher un film ou une série").performScrollTo().performTextInput("Fleab")
            waitFor("Fleabag")
            scrollClick("Fleabag")
            capture("conseil")
            scrollClick("Envoyer le conseil")
            waitFor("Recommandation envoyée.")
            val note=runBlocking{second.call("f-state")}.rows("contacts").single()
            assertEquals("tt5687612",note.str("suggestedArt"))
            click("Amis")
            waitFor("Note surprise")
            capture("journal")
            click("Activité")
            waitFor("Le récap du dimanche")
            capture("sunday")
            click("Amis")
            ui.onAllNodesWithText("Alex").onLast().performScrollTo().performClick()
            waitFor("Historique partagé")
            ui.onNodeWithContentDescription("Options de l’amitié").performScrollTo().performClick()
            scrollClick("Retirer cet ami")
            scrollClick("Confirmer le retrait")
            waitFor("Invite ton premier ami")
        }finally{
            runBlocking{
                if(saved.contains('|'))runCatching{client(saved.substringBefore('|')).call("f-delete")}
                runCatching{second.call("f-delete")}
            }
        }
    }

    @Test fun completionAndSurprise(){
        remote()
        val key=deviceKey()
        val a=client(key)
        val b=client(deviceKey())
        val finished=mutableStateOf(false)
        val visible=mutableStateOf(false)
        val stored=FriendAccess(key,false,false,true,true).encode()
        try{
            runBlocking{
                a.call("f-create"){put("name","Camille")}
                a.call("f-record"){put("enabled",true)}
                b.call("f-create"){put("name","Alex")}
                val code=a.call("f-code").str("code")
                val rel=b.call("f-request"){put("code",code)}.rows("contacts").first().str("id")
                a.call("f-accept"){put("id",rel)}
                b.call("f-share-history"){put("enabled",true)}
                b.call("f-finish"){put("id",deviceKey().take(32));put("caption","Premier contact");put("stars",5)}
            }
            ui.setContent {
                HistoryHost(repo,{"test|1"},{stored})
                if(visible.value) TrackViewing("Premier contact",null,null,if(finished.value)109000L else 50000L,120000L,true,false,true,true,true,credits=finished.value)
            }
            ui.runOnIdle{visible.value=true}
            ui.waitForIdle()
            ui.runOnIdle{finished.value=true}
            ui.waitUntil(10000){LoungeRating.state.value?.phase=="ready"}
            val token=LoungeRating.state.value!!.token
            ui.runOnIdle{
                LoungeRating.answer?.invoke("stale",1)
                LoungeRating.answer?.invoke(token,4)
                LoungeRating.answer?.invoke(token,1)
            }
            ui.waitUntil(12000){LoungeRating.state.value?.phase=="sent"}
            ui.runOnIdle{visible.value=false}
            ui.waitForIdle()
            assertEquals(null,LoungeRating.state.value)
            val comparison=runBlocking{a.call("f-compare"){put("caption","Premier contact")}}
            assertEquals("4",comparison.rows("entries").single().str("mine"))
            val rows=runBlocking{a.call("f-history")}.rows("entries")
            assertEquals(1,rows.size)
            assertEquals("4",rows.first().str("stars"))
        }finally{
            runBlocking {
                runCatching{a.call("f-delete")}
                runCatching{b.call("f-delete")}
            }
        }
    }
    @Test fun exportBurstAndInvalidPath(){
        val temp=kotlin.io.path.createTempDirectory("nawflix-export").toFile()
        val data=PrintCard("Un film","Dimanche","Séance de test","1 place","tt0816692","ABCD1234")
        try{
            runBlocking{
                val files=List(12){exportCard(data,"Billet-ABCD1234",temp)}
                assertEquals(12,files.distinct().size)
                files.forEach{file->
                    val png=javax.imageio.ImageIO.read(file)
                    assertEquals(1650,png.width);assertEquals(660,png.height);png.flush()
                }
                val rejected=runCatching{exportCard(data,"Billet-ABCD1234",files.first())}
                assertTrue(rejected.isFailure)
                assertTrue(runCatching{exportCard(data,"../refus",temp)}.isFailure)
            }
        }finally{
            temp.listFiles()?.filter{it.isFile && it.name.startsWith("Lounge-Billet-")}?.forEach{it.delete()}
            temp.delete()
        }
    }
    @Test fun diagnosticsHaveNoMessages(){
        val record=com.nuvio.app.core.diagnostics.LocalCrashReport.describe(
            IllegalStateException("CONFIDENTIEL",IllegalArgumentException("CONFIDENTIEL")))
        assertTrue("CONFIDENTIEL" !in record && "IllegalStateException" in record && "IllegalArgumentException" in record)
        assertEquals("Horaire indisponible",eventTime(buildJsonObject{}))
    }
    @Test fun creditMarkers(){
        assertTrue(ratingWindow(true,50000L,100000L))
        assertTrue(!ratingWindow(false,99000L,100000L))
        assertTrue(!ratingWindow(null,100L,0L))
        assertTrue(!ratingWindow(null,100000L,100000L))
        assertTrue(ratingWindow(null,99000L,100000L))
        assertTrue(!ratingWindow(null,7000000L,7200000L))
    }
    @Test fun loungeContactsAndRequests(){
        remote()
        val a=client(deviceKey())
        val b=client(deviceKey())
        runBlocking{
            try{
                val handle=a.call("f-create"){put("name","Zoé")}.str("handle")
                b.call("f-create"){put("name","Alex")}
                val edge=b.call("f-request"){put("code",handle)}.rows("contacts").single().str("id")
                a.call("f-accept"){put("id",edge)}
                a.call("f-privacy"){put("visible",true);put("sharing",false)}
                a.call("f-permit"){put("enabled",true)}
                b.call("f-knock"){put("id",edge)}
                assertEquals("request",a.call("f-state").loungeContacts().single().status)
                a.call("f-door"){put("id",edge);put("room","ABCDEF")}
                val invitation=b.call("f-state").loungeContacts().single()
                assertEquals("invited",invitation.status)
                assertEquals("ABCDEF",invitation.invitation)
                assertTrue(!Json.encodeToString(com.nuvio.app.features.player.LoungeContact.serializer(),invitation).contains("ABCDEF"))
                b.call("f-door"){put("id",edge)}
                a.call("f-offer"){put("id",edge);put("room","ABCDEF")}
                assertEquals("sent",a.call("f-state").loungeContacts().single().status)
            }finally{
                runCatching{a.call("f-delete")};runCatching{b.call("f-delete")}
            }
        }
    }
    @Test fun localPortraits(){
        ui.setContent{
            Column(Modifier.fillMaxSize().background(Color.Black)){
                Row{loungePortraits.forEach{Face(it.key,it.label,106)}}
                Scene("hd-tt0066207",210){Short("Peau d’Âne",26)}
                Scene("hd-tt36598036",210){Short("Le Studio photo de Nankin",26)}
            }
        }
        Thread.sleep(950)
        capture("portraits")
    }
    @Test fun elapsedAndPeriod(){
        val clock=PlayClock()
        clock.sample(0,0,true)
        clock.sample(500,0,true)
        clock.sample(1000,1000,true)
        clock.sample(2000,7200000,true)
        clock.sample(3000,7201000,false)
        clock.sample(42000,7201000,true)
        clock.sample(43000,7202000,true)
        assertEquals(3000L,clock.elapsedMs)
        val c=java.util.Calendar.getInstance().apply{set(2024,2,20)}
        val feb=rewindPeriod(false,-1,c)
        assertEquals("2024-02-01",localDate(feb.start,"yyyy-MM-dd"))
        assertEquals("2024-03-01",localDate(feb.end,"yyyy-MM-dd"))
        assertEquals("2023",rewindPeriod(true,-1,c).label)
        assertEquals(null,posterUrl("https://example.test/x"))
    }

    @Test fun groupTicketAndRewind(){
        remote()
        val key=deviceKey()
        val a=client(key)
        val b=client(deviceKey())
        val access=FriendAccess(key,false,false,true,true).encode()
        var saved=access
        try{
            runBlocking{
                a.call("f-create"){put("name","Camille")}
                b.call("f-create"){put("name","Alex")}
                val code=a.call("f-code").str("code")
                val edge=b.call("f-request"){put("code",code)}.rows("contacts").single().str("id")
                a.call("f-accept"){put("id",edge)}
                a.call("f-record"){put("enabled",true)}
                a.call("f-finish"){
                    put("id",deviceKey().take(32));put("caption","Interstellar")
                    put("seconds",9370);put("stars",5);put("genre","Science-fiction");put("director","Christopher Nolan")
                }
                val club=a.call("f-new-group"){
                    put("name","Le cinéma du vendredi")
                    put("banner","arrakis");put("ids",JsonArray(listOf(JsonPrimitive(edge))))
                }.str("id")
                b.call("f-join-group"){put("club",club)}
                b.call("f-profile"){put("name","Alex");put("avatar","soleil70")}
                b.call("f-privacy"){put("visible",true);put("sharing",true)}
                b.call("f-pulse"){put("title","Interstellar")}
                b.call("f-pick"){put("club",club);put("title","Interstellar");put("imdb","tt0816692")}
                a.call("f-ticket-mode"){put("club",club);put("on",true)}
                val year=java.time.Year.now(java.time.ZoneOffset.UTC).value
                a.call("f-awards-open"){put("club",club);put("year",year)}
                for(person in listOf(a,b))person.call("f-ballot"){
                    put("club",club);put("year",year);put("category","film");put("nominee","Interstellar")
                }
                a.call("f-reveal"){put("club",club);put("year",year)}
                val event=a.call("f-schedule"){
                    put("club",club);put("film","Interstellar");put("imdb","tt0816692")
                    put("starts",System.currentTimeMillis()+1800000L)
                }.str("id")
                b.call("f-answer"){put("event",event);put("answer","yes")}
            }
            val dir=System.getenv("NAWFLIX_DUO_SCREENSHOTS")?.let{java.io.File(it)} ?: kotlin.io.path.createTempDirectory("friend-").toFile()
            val writer:CardWriter={card,name->
                val file=exportCard(card,name,dir)
                assertEquals(1650,javax.imageio.ImageIO.read(file).width)
                file.copyTo(java.io.File(dir,if(name.startsWith("Billet"))"invite.png" else "carte.png"),overwrite=true)
                "Export vérifié"
            }
            ui.setContent {CompositionLocalProvider(LocalCardWriter provides writer){FriendPage(repo,{"friend-test|3"},{if(it.startsWith("intro_"))"1" else saved},{k,v->if(k.startsWith("amis_"))saved=v},{},{})}}
            waitFor("Groupes")
            click("Groupes")
            waitFor("Ouvrir")
            capture("groups")
            scrollClick("Ouvrir")
            waitFor("Départager")
            ui.onNodeWithContentDescription("Changer le cadre de gauche").assertDoesNotExist()
            ui.onNodeWithContentDescription("Changer le cadre de droite").performScrollTo().performClick()
            waitFor("Cadre de droite")
            capture("cadres")
            ui.onNodeWithContentDescription("Choisir Dune").performScrollTo().performClick()
            scrollClick("Accrocher l’affiche")
            ui.waitUntil(15000){ui.onAllNodesWithText("Cadre de droite").fetchSemanticsNodes().isEmpty()}
            val clubId=runBlocking{b.call("f-groups")}.rows("groups").single().str("id")
            val room=runBlocking{b.call("f-group"){put("club",clubId)}}
            assertEquals("tt1160419",room.str("rightArt"))
            ui.onNodeWithContentDescription("Voter pour Interstellar").assertDoesNotExist()
            ui.onNodeWithText("Voter").assertDoesNotExist()
            Thread.sleep(800)
            capture("groupe")
            ui.onNodeWithContentDescription("Rechercher un film ou une série").performScrollTo().performTextInput("Dune")
            ui.onNodeWithContentDescription("Rechercher un film ou une série").performTextReplacement("Dun")
            waitFor("Dune")
            scrollClick("Dune")
            scrollClick("Proposer")
            ui.waitUntil(15000){ui.onAllNodesWithText("Dune").fetchSemanticsNodes().isNotEmpty()}
            scrollClick("Départager")
            waitFor("Tirer au sort")
            capture("urne")
            scrollClick("Tirer au sort")
            waitFor("Programmer une séance")
            capture("departage")
            val result=runBlocking{b.call("f-group"){put("club",clubId)}}
            assertTrue(result["draw"] is JsonObject)
            click("Membres")
            capture("membres")
            click("Awards")
            waitFor("Ouvrir l’enveloppe suivante")
            capture("awards")
            click("Membres")
            ui.onNodeWithText("Supprimer le groupe").assertDoesNotExist()
            ui.onNodeWithContentDescription("Options du groupe").performClick()
            waitFor("Supprimer le groupe")
            click("Supprimer le groupe")
            waitFor("Confirmer la suppression")
            click("Annuler")
            click("Séances")
            capture("seances")
            waitFor("Mon billet")
            scrollClick("Mon billet")
            waitFor("Enregistrer le billet")
            waitFor("Déchirer")
            Thread.sleep(1600)
            capture("billet")
            scrollClick("Enregistrer le billet")
            waitFor("Export vérifié")
            assertTrue(java.io.File(dir,"invite.png").length()>10000)
            scrollClick("Inscrire les pseudos des présents sur le billet")
            ui.waitUntil(7500){ui.onAllNodesWithText("Alex, Camille",substring=true).fetchSemanticsNodes().isNotEmpty()}
            scrollClick("Déchirer")
            waitFor("Souche conservée dans ton profil")
            click("Activité")
            waitFor("2 h 36")
            Thread.sleep(600)
            capture("rewind")
            scrollClick("Enregistrer la carte")
            waitFor("Export vérifié")
            assertTrue(java.io.File(dir,"carte.png").length()>10000)
            scrollClick("Carte suivante")
            waitFor("Interstellar")
            scrollClick("Carte suivante")
            waitFor("Science-fiction")
            click("Année")
            waitFor("2 h 36")
            click("Soirée")
            waitFor("Mon billet")
            capture("calendar")
            val targetDay=java.time.LocalDate.now().plusDays(3)
            if(targetDay.month!=java.time.LocalDate.now().month)ui.onNodeWithContentDescription("Mois suivant").performClick()
            ui.onNodeWithContentDescription(targetDay.format(java.time.format.DateTimeFormatter.ofPattern("EEEE d MMMM yyyy",java.util.Locale.FRENCH))).performScrollTo().performClick()
            waitFor("Nouvelle séance")
            waitFor("Mes amis")
            scrollClick("Le cinéma du vendredi")
            waitFor("Les membres qui ont rejoint ce groupe recevront l’invitation.")
            scrollClick("Mes amis")
            ui.onAllNodes(hasSetTextAction())[0].performTextInput("Dune")
            scrollClick("Alex")
            capture("date")
            scrollClick("Programmer la séance")
            waitFor("Séance de Camille")
            val event=runBlocking{b.call("f-calendar")}.rows("events").first{it.str("film")=="Dune"}
            assertEquals("pending",event.str("answer"))
            scrollClick("Annuler la séance")
            scrollClick("Confirmer l’annulation")
            waitFor("Mon billet")
        }finally{
            runBlocking{
                runCatching{a.call("f-delete")}
                runCatching{b.call("f-delete")}
            }
        }
    }


    @Test fun loungeCardAndQuickCalendar(){
        val me=buildJsonObject{
            put("me","Camille"); put("name","Camille"); put("banner","blade-runner")
            put("history",true);put("ornament","gold")
        }
        val stats=buildJsonObject{
            put("films",10);put("pilots",2)
            put("unlocked",buildJsonArray{add("bronze");add("ticket");add("neighbors")})
        }
        val now=java.util.Calendar.getInstance()
        val tomorrow=(now.clone() as java.util.Calendar).apply{add(java.util.Calendar.DATE,1)}
        assertEquals(1,daysBetween(now,tomorrow))
        val data=buildJsonObject{
            put("name","La salle du dimanche")
            put("banner","interstellar")
            put("items",buildJsonArray{
                add(buildJsonObject{put("id","a");put("title","Dune");put("imdb","tt1160419")})
                add(buildJsonObject{put("id","b");put("title","Interstellar");put("imdb","tt0816692")})
            })
            put("members",buildJsonArray{listOf("Camille","Alex","Lou").forEachIndexed{i,name->
                add(buildJsonObject{put("name",name);put("accepted",true);put("online",i!=1);put("portrait","s0-"+i)})
            }})
        }
        val screening=buildJsonObject{put("starts",tomorrow.timeInMillis);put("film","Dune");put("mine",true);put("team","La salle du dimanche")}
        var view by mutableStateOf(0)
        var frame by mutableStateOf("")
        var chosen by mutableStateOf<Int?>(null)
        ui.setContent{
            Column(Modifier.fillMaxSize().background(Color(0xFF0D0D11)).verticalScroll(rememberScrollState()).padding(26.dp),verticalArrangement=Arrangement.spacedBy(14.dp)){
                when(view){
                    0->{
                        GroupRoom(data,linkedMapOf("films" to "Films à voir","top" to "Classement","members" to "Membres","calendar" to "Séances"),"calendar"){}
                        WeekStrip(now,chosen,listOf(screening)){chosen=it}
                        SessionRow(screening){}
                    }
                    1->{
                        var panel by remember{mutableStateOf("")}
                        ProfileCover(me,"Camille","","En ligne")
                        FriendTools(me,panel,{panel=it},{}){Label("Séances partagées")}
                    }
                    2->{
                        ProfileCover(JsonObject(me+("ornament" to JsonPrimitive(frame))),"Camille","","En ligne")
                        OrnamentShelf(stats,frame,""){frame=it}
                    }
                    3->DateChoice(tomorrow.timeInMillis,{},true,"Programmer la séance")
                }
            }
        }
        capture("salon341")
        ui.onNodeWithContentDescription("Semaine suivante").performClick()
        ui.runOnIdle{assertEquals(7,chosen);view=1}
        ui.onNodeWithText("Séances partagées").assertDoesNotExist()
        click("Historique partagé")
        ui.onNodeWithText("Séances partagées").assertExists()
        click("Conseiller un titre")
        ui.onNodeWithText("Séances partagées").assertDoesNotExist()
        ui.onNodeWithContentDescription("Rechercher un film ou une série").assertExists()
        ui.runOnIdle{view=2}
        click("Ornements")
        click("Bronze")
        ui.runOnIdle{assertEquals("bronze",frame)}
        capture("ornements341")
        ui.runOnIdle{view=3}
        click("Demain 20:30")
        ui.onNodeWithText("Programmer la séance").assertExists()
        capture("creneaux341")
    }

    @Test fun discordLocalHandshake(){
        // Only exercise the local Discord connection when explicitly requested.
        // Do not publish a test activity or change the user's presence preference.
        assumeTrue(System.getenv("LOUNGE_TEST_DISCORD_IPC")=="1")
        val client=DiscordIpcClient(DiscordConfig.CLIENT_ID)
        runBlocking {
            try { assertTrue(client.connect(), "Discord did not return READY") }
            finally { client.disconnect() }
        }
    }

    @Test fun discordUsesLoungeOnEveryScreen(){
        val movie=PresenceSnapshot.Player("Arrival",null,null,true,10000,15000)
        val paused=movie.copy(episodeLabel="S1E2",isPlaying=false)
        val activities=listOf(IdleActivity,PresenceSnapshot.Details("Arrival").toDiscordActivity(),
            movie.toDiscordActivity(),paused.toDiscordActivity())+AppScreenTab.entries.map{PresenceSnapshot.Tab(it).toDiscordActivity()}
        activities.forEach{
            val payload=Json.encodeToJsonElement(DiscordActivity.serializer(),it).jsonObject
            assertEquals("Lounge",payload.str("name"))
            assertEquals("3",payload.str("type"))
            val assets=payload.getValue("assets").jsonObject
            assertEquals("moka",assets.str("large_image"))
            assertEquals("Moka · Lounge",assets.str("large_text"))
        }
        assertEquals("Lounge",PresenceSnapshot.Tab(AppScreenTab.Friend).toDiscordActivity().details)
        assertEquals("Arrival",movie.toDiscordActivity().details)
        assertTrue(paused.toDiscordActivity().state.orEmpty().contains("En pause"))
        assertEquals(null,paused.toDiscordActivity().timestamps)
    }
}
