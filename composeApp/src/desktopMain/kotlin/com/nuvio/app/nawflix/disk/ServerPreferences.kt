package com.nuvio.app.nawflix.disk

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nuvio.app.core.storage.DesktopStorage
import com.nuvio.app.features.profiles.ProfileRepository
import com.nuvio.app.features.updater.UpdateGate
import com.nuvio.app.nawflix.MokaPose
import com.nuvio.app.nawflix.NawflixButton
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

private object Sharing {
    val live = MutableStateFlow<LoungeHost?>(null)
    val busy = MutableStateFlow(false)
    val notice = MutableStateFlow("")
    val selected = MutableStateFlow<Set<String>>(emptySet())
    val addresses = MutableStateFlow("")
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private var publishing: Job? = null
    // Folders of this PC: kept here only, never in the settings that follow the account.
    private val memory = DesktopStorage.store("server-sharing")
    val autostart = MutableStateFlow(false)

    init {
        scope.launch {
            live.flatMapLatest { it?.streams ?: flowOf(0) }.collect { UpdateGate.sharing.value = it > 0 }
        }
    }

    private fun profile() = ProfileRepository.activeProfileId
    fun readAutostart() { autostart.value = memory.getBoolean("autostart_${profile()}") == true }
    fun setAutostart(on: Boolean) { memory.putBoolean("autostart_${profile()}", on); autostart.value = on }
    fun share(id: String, yes: Boolean) {
        selected.update { if (yes) it + id else it - id }
        memory.putStringSet("folders_${profile()}", selected.value)
    }
    fun action(block: () -> Unit) {
        scope.launch {
            runCatching { block() }.onFailure { notice.value = "Impossible d’enregistrer ce changement. Réessaie." }
        }
    }
    fun toggle() {
        if (!busy.compareAndSet(false,true)) return
        scope.launch {
            try {
                notice.value = ""
                val old = live.value
                if (old != null) {
                    live.value = null
                    publishing?.cancel()
                    old.close()
                    return@launch
                }
                val profile = ProfileRepository.activeProfileId
                val host = LoungeHost(DesktopStorage.rootDir.resolve("lounge-server").resolve(profile.toString()))
                host.start()
                selected.value = memory.getStringSet("folders_$profile").orEmpty()
                live.value = host
                publishing = launch publish@{
                    launch {
                        while (isActive) {
                            if (ProfileRepository.activeProfileId != profile) {
                                if (live.compareAndSet(host,null)) host.close()
                                this@publish.cancel()
                                break
                            }
                            addresses.value = runCatching { localAddresses().joinToString("   ·   ") { it.hostAddress } }.getOrDefault("")
                            delay(3000)
                        }
                    }
                    combine(Disks.state, selected) { state, enabled ->
                        state.disks.filter { it.plugged && it.connection.enabled && it.connection.remoteServerId in enabled }
                            .mapNotNull { disk ->
                                val id = disk.connection.remoteServerId
                                Disks.shareableRoot(id)?.let { SharedRoot(id, it, disk.index) }
                            }
                    }.distinctUntilChanged().collectLatest { roots ->
                        if (live.value !== host) return@collectLatest
                        if (host.cinema.value.assets.values.any { asset -> roots.none { it.id == asset.folder } })
                            host.cinema.value = SharedCinema.empty
                        delay(250)
                        val snapshot = runCatching { SharedCinema.build(roots) }.getOrElse {
                            notice.value = "Un dossier est inaccessible. Vérifie le disque."
                            SharedCinema.empty
                        }
                        ensureActive()
                        if (live.value === host && roots.all { it.id in selected.value }) host.cinema.value = snapshot
                    }
                }
            } catch (_: Exception) {
                notice.value = "Démarrage impossible. Vérifie qu’une autre instance de Lounge Server n’est pas déjà ouverte."
            } finally { busy.value = false }
        }
    }
}

/** Starts the server again with Lounge, for the profiles that asked for it. */
internal suspend fun resumeSharing() {
    ProfileRepository.state.map { it.activeProfile?.profileIndex }.distinctUntilChanged().collectLatest { profile ->
        if (profile == null) return@collectLatest
        Sharing.readAutostart()
        if (!Sharing.autostart.value) return@collectLatest
        Sharing.live.first { it == null }
        Disks.start()
        Sharing.toggle()
    }
}

private val PageText = Color(0xFFF5F7F8)
private val PageDim = Color(0xFFB8BEC5)
private val PageInk = Color(0xFF111216)

// The settings card is transparent with the glass look, so it gives no text colour: without this one the text is black.
@Composable
internal fun ServerPreferences() = CompositionLocalProvider(LocalContentColor provides PageText) {
    val host by Sharing.live.collectAsState()
    val busy by Sharing.busy.collectAsState()
    val enabled by Sharing.selected.collectAsState()
    val warning by Sharing.notice.collectAsState()
    val autostart by Sharing.autostart.collectAsState()
    LaunchedEffect(Unit) { Disks.start(); Sharing.readAutostart() }
    val server = host
    val playing = server?.streams?.collectAsState()?.value ?: 0
    val until = server?.expires?.collectAsState()?.value ?: 0L
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(until) {
        now = System.currentTimeMillis()
        while (now < until) { delay(1000); now = System.currentTimeMillis() }
    }
    val pose = when {
        warning.isNotBlank() -> MokaPose.OOPS
        busy -> MokaPose.BUSY
        server == null -> MokaPose.SLEEP
        now < until -> MokaPose.VERIFY
        playing > 0 -> MokaPose.PROJECTION
        else -> MokaPose.WELCOME
    }
    val accent = MaterialTheme.colorScheme.primary
    Column(Modifier.fillMaxWidth()) {
        BoxWithConstraints(
            Modifier.fillMaxWidth()
                .background(Brush.linearGradient(listOf(Color.Transparent, accent.copy(alpha = if (server == null) .06f else .2f))))
                .padding(24.dp)
        ) {
            val scene = if (maxWidth < 560.dp) 150.dp else 250.dp
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    ServerStatus(if (busy) "Un instant…" else if (server == null) "Éteint" else "En ligne", server != null && !busy)
                    Text("Lounge Server", fontSize = 30.sp, fontWeight = FontWeight.Bold)
                    Text(when {
                        server == null -> "Regarde les films de ce PC sur Android TV, sur le même réseau privé."
                        playing > 0 -> "Un écran regarde un film. Laisse Lounge ouvert et le PC éveillé."
                        enabled.isEmpty() -> "Moka est prêt. Coche un dossier à partager ci-dessous."
                        else -> "Tes films sont prêts. Laisse Lounge ouvert et le PC éveillé."
                    }, color = PageDim, fontSize = 15.sp, lineHeight = 21.sp)
                    if (warning.isNotBlank()) Text(warning, color = MaterialTheme.colorScheme.error, fontSize = 14.sp)
                    NawflixButton(if (busy) "Un instant…" else if (server == null) "Démarrer le serveur" else "Arrêter le serveur",
                        Sharing::toggle, primary = server == null, enabled = !busy)
                    Row(
                        Modifier.clip(RoundedCornerShape(12.dp)).toggleable(autostart, role = Role.Checkbox) { Sharing.setAutostart(it) }
                            .padding(end = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(autostart, null, Modifier.padding(12.dp),
                            colors = CheckboxDefaults.colors(checkedColor = accent, uncheckedColor = PageDim, checkmarkColor = PageInk))
                        Text("Démarrer le serveur avec Lounge", fontSize = 14.sp)
                    }
                }
                MokaServer(pose, server != null, enabled.size, Modifier.width(scene).height(scene * .8f))
            }
        }
        if (server != null) Column(
            Modifier.fillMaxWidth().padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            ServerNumbers(server, playing)
            SharedFolders(server, enabled)
            AllowedScreens(server, until, now)
        }
    }
}

@Composable
private fun ServerStatus(label: String, on: Boolean) {
    Row(
        Modifier.clip(CircleShape).background(Color.White.copy(alpha = .08f)).padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(Modifier.size(8.dp).background(if (on) ServerGreen else PageDim.copy(alpha = .6f), CircleShape))
        Text(label, fontSize = 13.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun ServerNumbers(server: LoungeHost, playing: Int) {
    val addresses by Sharing.addresses.collectAsState()
    val snapshot by server.cinema.collectAsState()
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        ServerNumber("Adresse du PC", addresses.ifEmpty { "Recherche…" }, Modifier.weight(1.6f))
        ServerNumber("Vidéos partagées", "${snapshot.count}", Modifier.weight(1f))
        ServerNumber("Lectures en cours", "$playing", Modifier.weight(1f))
    }
}

@Composable
private fun ServerNumber(label: String, value: String, modifier: Modifier) {
    Column(
        modifier.clip(RoundedCornerShape(16.dp)).background(Color.White.copy(alpha = .06f)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(label, color = PageDim, fontSize = 13.sp)
        Text(value, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun ServerPanel(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color.White.copy(alpha = .06f)).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(title, fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
        content()
    }
}

@Composable
private fun SharedFolders(server: LoungeHost, enabled: Set<String>) = ServerPanel("Dossiers partagés") {
    val disks by Disks.state.collectAsState()
    val accent = MaterialTheme.colorScheme.primary
    Text("Lecture seule. Coche les dossiers à partager : Lounge retient ton choix. Les autres fichiers restent sur le PC.",
        color = PageDim, fontSize = 14.sp)
    disks.disks.filter { it.connection.remoteServerId.startsWith("dossier-") }.forEach { disk ->
        val id = disk.connection.remoteServerId
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                .background(if (id in enabled) accent.copy(alpha = .16f) else Color.White.copy(alpha = .04f))
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(id in enabled, { yes ->
                if (!yes) server.cinema.value = SharedCinema.empty
                Sharing.share(id, yes)
            }, enabled = disk.plugged && disk.connection.enabled || id in enabled,
                colors = CheckboxDefaults.colors(checkedColor = accent, uncheckedColor = PageDim, checkmarkColor = PageInk))
            Column(Modifier.weight(1f)) {
                Text(disk.connection.name, fontWeight = FontWeight.Medium)
                Text(when {
                    !disk.plugged -> "Déconnecté"
                    !disk.connection.enabled -> "Désactivé"
                    disk.reading != null -> "Identification en cours…"
                    else -> "${disk.index.files.size} vidéos"
                }, color = PageDim, fontSize = 13.sp)
            }
            NawflixButton("Actualiser", { Disks.readAgain(id) }, enabled = disk.plugged && disk.reading == null)
        }
    }
    NawflixButton("Ajouter un dossier", { chooseFolder {
        if (it.parentFile == null) Sharing.notice.value = "Choisis un dossier de vidéos à l’intérieur du disque."
        else { Sharing.notice.value = ""; Disks.addFolder(it) }
    } })
}

@Composable
private fun AllowedScreens(server: LoungeHost, until: Long, now: Long) = ServerPanel("Écrans autorisés") {
    val known by server.known.collectAsState()
    val pending by server.request.collectAsState()
    if (known.isEmpty() && now >= until) Text("Aucune télé associée pour l’instant.", color = PageDim, fontSize = 14.sp)
    known.forEach { screen ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(screen.name, Modifier.weight(1f), fontWeight = FontWeight.Medium)
            NawflixButton("Retirer l’accès", { Sharing.action { server.revoke(screen) } })
        }
    }
    val ask = pending
    if (now >= until) {
        NawflixButton("Associer une télé", { server.pairing(true) }, primary = true)
    } else {
        Text("Sur ta télé, ouvre Paramètres → Lounge Server et choisis le PC ${server.publicId}.   ${(until - now) / 1000} s",
            color = PageDim, fontSize = 14.sp)
        if (ask != null) {
            Text(ask.key.name, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ask.code.forEachIndexed { index, digit ->
                    if (index == 3) Spacer(Modifier.width(6.dp))
                    Box(Modifier.size(44.dp, 54.dp).background(Color.White.copy(alpha = .1f), RoundedCornerShape(12.dp)),
                        contentAlignment = Alignment.Center) {
                        Text("$digit", fontSize = 26.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
            Text("Autorise uniquement si les deux écrans affichent le même code et le même identifiant de PC.",
                color = PageDim, fontSize = 14.sp)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (ask != null) NawflixButton("Autoriser cet écran", { Sharing.action { server.approve(ask) } }, primary = true)
            NawflixButton(if (ask == null) "Annuler" else "Refuser", { server.pairing(false) })
        }
    }
}
