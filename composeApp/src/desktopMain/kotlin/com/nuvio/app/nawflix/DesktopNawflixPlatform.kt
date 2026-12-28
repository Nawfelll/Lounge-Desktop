package com.nuvio.app.nawflix

import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.collect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import com.nuvio.app.features.home.MetaPreview
import com.nuvio.app.nawflix.disk.DiskCandidate
import com.nuvio.app.nawflix.disk.DiskCorrectionDialog
import com.nuvio.app.nawflix.disk.DiskNote
import com.nuvio.app.nawflix.disk.Disks
import com.nuvio.app.nawflix.disk.ShowFileDialog
import com.nuvio.app.nawflix.disk.correctionLabel
import com.nuvio.app.nawflix.disk.rememberDiskTreeContent
import com.nuvio.app.core.storage.DesktopStorage
import com.nuvio.app.nawflix.disk.DiskOfferDialog
import com.nuvio.app.nawflix.disk.DiskSettingsPage

internal object DesktopNawflixPlatform : NawflixPlatform {
    private val store = DesktopStorage.store("nawflix")
    private val duo = DesktopStorage.store("nawflix-duo")

    @Composable
    override fun Household(authPage:Boolean,guest:Boolean,entered:()->Unit):Boolean =
        com.nawflix.friend.PcHousehold(authPage,guest,entered)

    @Composable
    override fun LoungePortrait(profile:com.nuvio.app.features.profiles.NuvioProfile,size:Int):Boolean{
        val auth=com.nuvio.app.core.auth.AuthRepository.state.value as? com.nuvio.app.core.auth.AuthState.Authenticated ?:return false
        if(profile.userId.isBlank() || profile.userId!=auth.userId)return false
        val owner=if(auth.isAnonymous)"local|"+profile.profileIndex+"|"+profile.userId else auth.userId+"|"+profile.profileIndex
        return com.nawflix.friend.MenuPortrait(owner,profile.name,size){duo.getString(it)}
    }

    override fun playbackLinked():Boolean=duoProfile()?.let{com.nawflix.friend.linkedOwner(it)!=null}==true
    override suspend fun saveBeforeLogout(){
        val account=duoProfile()?:return
        if(com.nawflix.friend.linkedOwner(account)!=null){
            if(load(letterboxdKey()+"_pending")=="1"){
                fun token()=com.nawflix.friend.FriendAccess.read(duo.getString(com.nawflix.friend.friendStore(account)))?.token
                val key=token()
                if(key!=null){
                    fun valid()=duoProfile()==account&&token()==key
                    val client=com.nawflix.friend.FriendClient(com.nawflix.friend.friendDomain,key,::valid,com.nuvio.app.features.party.PartyRepository)
                    com.nawflix.friend.mirrorLetterboxd(account,client,::valid)
                }
            }
            com.nawflix.friend.savePlayback(account,force=true)
        }
    }

    private fun duoProfile(): String? {
        val auth = com.nuvio.app.core.auth.AuthRepository.state.value as? com.nuvio.app.core.auth.AuthState.Authenticated
        val profile = com.nuvio.app.features.profiles.ProfileRepository.state.value.activeProfile
        if (profile == null) return null
        if (auth == null) return null
        if (auth.isAnonymous) return "local|" + profile.profileIndex + "|" + profile.userId
        if (profile.userId.isNotBlank() && profile.userId != auth.userId) return null
        return "${auth.userId}|${profile.profileIndex}"
    }

    internal suspend fun saveLinkedProfile(){
        val account=duoProfile()?:return
        if(com.nawflix.friend.linkedOwner(account)==null)return
        try { com.nawflix.friend.savePlayback(account) }
        catch(e:kotlinx.coroutines.CancellationException){throw e}
        catch(_:Exception){ /* Retain the local snapshot; retry after changes or on the idle timer. */ }
    }

    @Composable
    internal fun FriendsActivity() {
        com.nawflix.friend.HistoryHost(com.nuvio.app.features.party.PartyRepository,::duoProfile) { duo.getString(it) }
        androidx.compose.runtime.LaunchedEffect(Unit){
            com.nuvio.app.features.updater.UpdateGate.beforeRestart={saveLinkedProfile()}
            com.nuvio.app.nawflix.disk.resumeSharing()
        }
        androidx.compose.runtime.LaunchedEffect(Unit){
            // Conflate rapid player ticks without cancelling a vault commit halfway.
            // Also back up infrequent changes (settings, add-ons) while idle.
            launch {
                while(true){
                    kotlinx.coroutines.delay(90000L)
                    saveLinkedProfile()
                }
            }
            combine(
                com.nuvio.app.features.watchprogress.WatchProgressRepository.uiState,
                com.nuvio.app.features.library.LibraryRepository.uiState,
                com.nuvio.app.features.watched.WatchedRepository.uiState,
                com.nawflix.friend.FriendPresence.foreground,
            ){_,_,_,foreground->foreground}.conflate().collect{foreground->
                kotlinx.coroutines.delay(if(foreground)1100L else 300L)
                saveLinkedProfile()
                kotlinx.coroutines.delay(5600L)
            }
        }
        androidx.compose.runtime.LaunchedEffect(Unit){
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO){
                fun token(a:String)=com.nawflix.friend.FriendAccess.read(duo.getString(com.nawflix.friend.friendStore(a)))?.token
                launch {
                    var nextLetterboxd=0L
                    while(true){
                        var more=false
                        try{
                            val account=duoProfile()
                            val key=account?.let(::token)
                            if(account!=null && key!=null && com.nawflix.friend.FriendPresence.foreground.value){
                                fun valid()=duoProfile()==account && token(account)==key
                                val client=com.nawflix.friend.FriendClient(com.nawflix.friend.friendDomain,key,::valid,com.nuvio.app.features.party.PartyRepository)
                                more=com.nawflix.friend.pullWebPlayback(account,client,::valid)
                                if(!more && (System.currentTimeMillis()>=nextLetterboxd || load(letterboxdKey()+"_pending")=="1")){
                                    nextLetterboxd=System.currentTimeMillis()+25000L
                                    com.nawflix.friend.mirrorLetterboxd(account,client,::valid)
                                }
                            }
                        }catch(e:kotlinx.coroutines.CancellationException){
                            if(e !is kotlinx.coroutines.TimeoutCancellationException)throw e
                        }catch(_:Exception){ /* Keep local library and resume with the same cursor. */ }
                        kotlinx.coroutines.delay(if(more)800L else 7000L)
                    }
                }
                fun snapshot(slot:Int)=com.nawflix.friend.ListCopy(
                    store.getString("playlists_$slot")?:"[]",store.getString("playlist_mirror_$slot"))
                launch {
                    val profiles=com.nuvio.app.features.profiles.ProfileRepository
                    val repo=com.nuvio.app.features.addons.AddonRepository
                    val ui=kotlinx.coroutines.Dispatchers.Main.immediate
                    fun marker(slot:Int)="lounge_extension_revision_"+slot
                    fun copy(): com.nawflix.friend.ExtensionCopy? {
                        val slot=profiles.activeProfileId
                        val urls=repo.cloudSnapshot(slot) ?: return null
                        return com.nawflix.friend.ExtensionCopy(urls,store.getString(marker(slot)))
                    }
                    com.nawflix.friend.syncExtensions(::duoProfile,::token,
                        {key,valid->com.nawflix.friend.FriendClient(com.nawflix.friend.friendDomain,key,valid,com.nuvio.app.features.party.PartyRepository)},
                        {valid->kotlinx.coroutines.withContext(ui){if(valid())copy() else null}},
                        {before,after,valid->kotlinx.coroutines.withContext(ui){
                            val slot=profiles.activeProfileId
                            if(!valid() || copy()!=before || !repo.applyCloud(slot,before.urls,after.urls))false else{
                                store.putString(marker(slot),after.marker)
                                true
                            }
                        }})
                }
                com.nawflix.friend.syncPlaylists(::duoProfile,::token,
                    {key,valid->com.nawflix.friend.FriendClient(com.nawflix.friend.friendDomain,key,valid,com.nuvio.app.features.party.PartyRepository)},
                    {_,valid->
                        check(valid())
                        snapshot(com.nuvio.app.features.profiles.ProfileRepository.activeProfileId).also{check(valid())}
                    },
                    {_,previous,next,valid->kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main.immediate){
                        val slot=com.nuvio.app.features.profiles.ProfileRepository.activeProfileId
                        if(!valid() || snapshot(slot)!=previous)false else{
                            if(previous.raw!=next.raw)PlaylistRepository.applyMirror(slot,next.raw)
                            store.putString("playlist_mirror_$slot",next.marker)
                            true
                        }
                    }}
                )
            }
        }
        val presence = com.nawflix.friend.FriendPresence
        androidx.compose.runtime.DisposableEffect(Unit) {
            com.nawflix.friend.attachLounge(::duoProfile){duo.getString(it)}
            presence.start(com.nuvio.app.features.party.PartyRepository,::duoProfile) { duo.getString(it) }
            onDispose { presence.stop(); com.nuvio.app.features.player.LoungePlayer.exchange=null }
        }
        androidx.compose.runtime.LaunchedEffect(Unit) {
            com.nuvio.app.core.ui.AppPresenceState.current.collect {
                val player = it as? com.nuvio.app.core.ui.PresenceSnapshot.Player
                presence.playing.value = player?.takeIf { p -> p.isPlaying }?.title.orEmpty()
            }
        }
        androidx.compose.runtime.LaunchedEffect(Unit) {
            com.nuvio.app.core.sync.AppForegroundMonitor.events().collect { state ->
                presence.foreground.value = state == com.nuvio.app.core.sync.AppVisibility.Foreground
            }
        }
    }


    @Composable
    override fun ServerPreferences() = com.nuvio.app.nawflix.disk.ServerPreferences()

    @Composable
    override fun SocialPreferences() {
        val account = duoProfile()
        androidx.compose.foundation.layout.Column {
            if (account != null) ProfilePreferences(account)
            com.nawflix.friend.UninstallSetting()
        }
    }

    @Composable
    private fun ProfilePreferences(account: String) {
        androidx.compose.runtime.key(account){
            com.nawflix.friend.SocialPreferences(account,{duoProfile()==account},{duo.getString(it)},{k,v->duo.putString(k,v)})
        }
    }

    @Composable
    override fun FriendPage(watch:(String)->Unit,settings:()->Unit,home:()->Unit) {
        val library by com.nuvio.app.features.library.LibraryRepository.uiState.collectAsState()
        val homeUi by com.nuvio.app.features.home.HomeRepository.uiState.collectAsState()
        val art = remember(library.items,homeUi.sections) {
            com.nawflix.friend.libraryArt(
                library.items.asSequence().map { it.name to (it.imdbId ?: it.id) } +
                homeUi.sections.asSequence().flatMap { it.items.asSequence() }.map { it.name to it.id }
            )
        }
        androidx.compose.runtime.CompositionLocalProvider(com.nawflix.friend.LocalArtIds provides art) {
            com.nawflix.friend.FriendPage(com.nuvio.app.features.party.PartyRepository,::duoProfile,
                { duo.getString(it) },{ k,v -> duo.putString(k,v) },watch,settings,home=home,
                profileName={ com.nuvio.app.features.profiles.ProfileRepository.state.value.activeProfile?.name.orEmpty() })
        }
    }

    @Composable
    override fun FriendReminder() { com.nawflix.friend.FriendReminder() }

    @Composable
    override fun TrackFriend(title:String,season:Int?,episode:Int?,position:Long,duration:Long,playing:Boolean,
        ended:Boolean,enabled:Boolean,movie:Boolean,promptAllowed:Boolean,genre:String?,director:String?,credits:Boolean?,mediaId:String) {
        com.nawflix.friend.TrackViewing(title,season,episode,position,duration,playing,ended,enabled,movie,promptAllowed,genre,director,credits,mediaId)
    }

    private fun storeFor(key:String)=if(key.startsWith("cinema_letterboxd_")) DesktopStorage.store("lounge_letterboxd") else store
    override fun load(key: String): String? = storeFor(key).getString(key)
    override fun save(key: String, value: String) = storeFor(key).putString(key, value)
    override fun play(cue: NawflixCue) = UiSounds.play(cue)
    override fun glassEffect(spec: GlassSpec) = liquidGlassEffect(spec)
    override var soundsEnabled by UiSounds::enabled
    override suspend fun sendPlaylists(json: String, onStep: (ProjectorStep) -> Unit) = ProjectorSender.send(json, onStep)

    override val hasDisks = true

    @Composable
    override fun DiskPrompt() = DiskOfferDialog()

    @Composable
    override fun diskCorrectionLabel(type: String, id: String): String? {
        val state by Disks.state.collectAsState()
        return remember(state, type, id) { Disks.filesBehind(state, type, id).firstOrNull()?.let { correctionLabel(it.group) } }
    }

    @Composable
    override fun DiskCorrection(type: String, id: String, onDismiss: () -> Unit) {
        // Kept as it was when opened: the title changes as soon as it is corrected.
        val matches = remember(type, id) { Disks.filesBehind(Disks.state.value, type, id) }
        if (matches.isNotEmpty()) DiskCorrectionDialog(matches, onDismiss) { onDismiss() }
    }

    @Composable
    override fun DiskFile(type: String, id: String, onDismiss: () -> Unit) =
        ShowFileDialog(remember(type, id) { Disks.filesBehind(Disks.state.value, type, id) }, onDismiss)

    @Composable
    override fun rememberDiskTree(onOpen: (MetaPreview) -> Unit): (LazyListScope.() -> Unit)? {
        val state by Disks.state.collectAsState()
        return rememberDiskTreeContent(state, onOpen)
    }

    @Composable
    override fun DiskNote(type: String, id: String, imdb: String?, onCorrected: (MetaPreview) -> Unit) =
        DiskNote(type, id, imdb) { choice: DiskCandidate -> onCorrected(MetaPreview(choice.imdb, type, choice.name, choice.poster)) }

    @Composable
    override fun DiskSettings(isTablet: Boolean) = DiskSettingsPage(isTablet)

    override fun chooseDownloadFile(suggestedName: String, fallback: String): String? {
        val dialog = java.awt.FileDialog(null as java.awt.Frame?, "Enregistrer sous", java.awt.FileDialog.SAVE)
        downloadFolder()?.let { dialog.directory = it }
        dialog.file = suggestedName
        dialog.isVisible = true
        val name = dialog.file ?: return null
        val folder = dialog.directory ?: return null
        save("download_folder", folder)
        // A name typed without its extension still has to open in a player.
        val extension = "." + suggestedName.substringAfterLast('.')
        val complete = if (name.contains('.')) name else name + extension
        return java.io.File(folder, complete).absolutePath
    }

    override fun chooseFolder(): String? {
        val chooser = javax.swing.JFileChooser(downloadFolder()).apply {
            dialogTitle = "Choisir le dossier"
            fileSelectionMode = javax.swing.JFileChooser.DIRECTORIES_ONLY
        }
        if (chooser.showSaveDialog(null) != javax.swing.JFileChooser.APPROVE_OPTION) return null
        return chooser.selectedFile.absolutePath.also { save("download_folder", it) }
    }

    private var trayIcon: java.awt.TrayIcon? = null
    private var notifiedFolder: String? = null

    override fun notify(title: String, message: String, folder: String?) {
        if (!java.awt.SystemTray.isSupported()) return
        runCatching {
            val icon = trayIcon ?: java.awt.TrayIcon(trayImage(), "Lounge").also { created ->
                created.isImageAutoSize = true
                created.addActionListener {
                    notifiedFolder?.let { runCatching { java.awt.Desktop.getDesktop().open(java.io.File(it)) } }
                }
                java.awt.SystemTray.getSystemTray().add(created)
                trayIcon = created
            }
            notifiedFolder = folder
            icon.displayMessage(title, message, java.awt.TrayIcon.MessageType.INFO)
        }
    }

    /** A pink dot, so that the notification is recognised. */
    private fun trayImage(): java.awt.Image {
        javaClass.getResource("/icons/nawflix-app-icon.png")?.let{url->
            runCatching { javax.imageio.ImageIO.read(url) }.getOrNull()?.let { return it }
        }
        val image = java.awt.image.BufferedImage(32, 32, java.awt.image.BufferedImage.TYPE_INT_ARGB)
        val graphics = image.createGraphics()
        graphics.color = java.awt.Color(0xF4A6C6)
        graphics.fillOval(2, 2, 28, 28)
        graphics.dispose()
        return image
    }

    override fun letterboxdKey():String {
        val account=com.nawflix.friend.currentPlayback() ?:return super.letterboxdKey()
        return "cinema_letterboxd_"+com.nawflix.friend.fingerprint(account)
    }
    override suspend fun pickLetterboxdFiles(): Map<String,String> {
        var chosen: java.io.File? = null
        javax.swing.SwingUtilities.invokeAndWait {
            val dialog = java.awt.FileDialog(null as java.awt.Frame?, "Export Letterboxd", java.awt.FileDialog.LOAD)
            dialog.isVisible = true
            chosen = dialog.file?.let { java.io.File(dialog.directory, it) }
        }
        val file=chosen?:return emptyMap()
        val limit=16*1024*1024
        require(file.length()<=64*1024*1024)
        if(!file.name.endsWith(".zip",true)){
            require(file.length()<=limit)
            return mapOf(file.name to file.readText())
        }
        return java.util.zip.ZipFile(file).use{zip->
            var remaining=limit
            val files=linkedMapOf<String,String>()
            require(zip.size()<=10000)
            for(entry in zip.entries().asSequence()){
                if(lbSection(entry.name)==null)continue
                require(files.size<500 && entry.size in 0..remaining.toLong() && entry.name !in files)
                val raw=zip.getInputStream(entry).use{it.readNBytes(remaining+1)}
                require(raw.size<=remaining)
                remaining-=raw.size
                files[entry.name]=raw.toString(Charsets.UTF_8)
            }
            files
        }
    }
}
