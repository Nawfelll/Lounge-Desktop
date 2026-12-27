package com.nuvio.app.nawflix

import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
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
        if(com.nawflix.friend.linkedOwner(account)!=null)com.nawflix.friend.savePlayback(account,force=true)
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

    @Composable
    internal fun FriendsActivity() {
        com.nawflix.friend.HistoryHost(com.nuvio.app.features.party.PartyRepository,::duoProfile) { duo.getString(it) }
        androidx.compose.runtime.LaunchedEffect(Unit){
            while(true){
                kotlinx.coroutines.delay(90000L)
                val account=duoProfile()?:continue
                if(com.nawflix.friend.linkedOwner(account)==null)continue
                try { com.nawflix.friend.savePlayback(account) }
                catch(e:kotlinx.coroutines.CancellationException){throw e}
                catch(_:Exception){ /* Retry later. Logout always requires a verified save. */ }
            }
        }
        androidx.compose.runtime.LaunchedEffect(Unit){
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO){
                fun token(a:String)=com.nawflix.friend.FriendAccess.read(duo.getString(com.nawflix.friend.friendStore(a)))?.token
                fun snapshot(slot:Int)=com.nawflix.friend.ListCopy(
                    store.getString("playlists_$slot")?:"[]",store.getString("playlist_mirror_$slot"))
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

    override fun load(key: String): String? = store.getString(key)
    override fun save(key: String, value: String) = store.putString(key, value)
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

    override suspend fun pickLetterboxdExport(): String? {
        var chosen: java.io.File? = null
        javax.swing.SwingUtilities.invokeAndWait {
            val dialog = java.awt.FileDialog(null as java.awt.Frame?, "Export Letterboxd", java.awt.FileDialog.LOAD)
            dialog.isVisible = true
            chosen = dialog.file?.let { java.io.File(dialog.directory, it) }
        }
        val file = chosen ?: return null
        if (!file.name.endsWith(".zip", ignoreCase = true)) return file.readText()
        return java.util.zip.ZipFile(file).use { zip ->
            zip.getEntry("watched.csv")?.let { entry -> zip.getInputStream(entry).bufferedReader().readText() }.orEmpty()
        }
    }
}
