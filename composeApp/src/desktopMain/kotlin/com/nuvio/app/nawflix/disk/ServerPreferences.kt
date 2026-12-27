package com.nuvio.app.nawflix.disk

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nuvio.app.core.storage.DesktopStorage
import com.nuvio.app.features.profiles.ProfileRepository
import com.nuvio.app.nawflix.MokaProjector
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
                selected.value = emptySet()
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

@Composable
internal fun ServerPreferences() {
    val host by Sharing.live.collectAsState()
    val busy by Sharing.busy.collectAsState()
    val disks by Disks.state.collectAsState()
    val enabled by Sharing.selected.collectAsState()
    val warning by Sharing.notice.collectAsState()
    val addresses by Sharing.addresses.collectAsState()
    val accent = MaterialTheme.colorScheme.primary
    val dim = LocalContentColor.current.copy(alpha = .73f)
    LaunchedEffect(Unit) { Disks.start() }
    Column(Modifier.fillMaxWidth().padding(24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Lounge Server", fontSize = 26.sp, fontWeight = FontWeight.Bold)
                Text("Regarde les films de ce PC sur Android TV. Laisse Lounge ouvert et le PC éveillé sur le même réseau privé.", color = dim)
                NawflixButton(if (busy) "Un instant…" else if (host == null) "Démarrer le serveur" else "Arrêter le serveur",
                    Sharing::toggle, primary = host == null, enabled = !busy)
            }
            MokaProjector(Modifier.width(156.dp).height(84.dp))
        }
        if (warning.isNotBlank()) Text(warning, color = MaterialTheme.colorScheme.error)
        val server = host ?: return@Column
        val snapshot by server.cinema.collectAsState()
        val playing by server.streams.collectAsState()
        Text(if (addresses.isEmpty()) "En attente du réseau local…" else "$addresses   ·   ${snapshot.count} vidéos   ·   $playing flux", color = accent)
        HorizontalDivider()
        Text("Dossiers partagés", fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
        Text("Lecture seule. Coche les dossiers à partager pour cette session. Les autres fichiers restent sur le PC.", color = dim)
        disks.disks.filter { it.connection.remoteServerId.startsWith("dossier-") }.forEach { disk ->
            val id = disk.connection.remoteServerId
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(id in enabled, { yes ->
                    if (!yes) server.cinema.value = SharedCinema.empty
                    Sharing.selected.update { if (yes) it + id else it - id }
                }, enabled = disk.plugged && disk.connection.enabled || id in enabled)
                Column(Modifier.weight(1f)) {
                    Text(disk.connection.name, fontWeight = FontWeight.Medium)
                    Text(when {
                        !disk.plugged -> "Déconnecté"
                        !disk.connection.enabled -> "Désactivé"
                        disk.reading != null -> "Identification en cours…"
                        else -> "${disk.index.files.size} vidéos"
                    }, color = dim)
                }
                NawflixButton("Actualiser", { Disks.readAgain(id) }, enabled = disk.plugged && disk.reading == null)
            }
        }
        NawflixButton("Ajouter un dossier", { chooseFolder {
            if (it.parentFile == null) Sharing.notice.value = "Choisis un dossier de vidéos à l’intérieur du disque."
            else { Sharing.notice.value = ""; Disks.addFolder(it) }
        } })
        HorizontalDivider()
        Text("Écrans autorisés", fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
        val known by server.known.collectAsState()
        val pending by server.request.collectAsState()
        val until by server.expires.collectAsState()
        var now by remember { mutableStateOf(System.currentTimeMillis()) }
        LaunchedEffect(until) {
            now = System.currentTimeMillis()
            while (now < until) { delay(1000); now = System.currentTimeMillis() }
        }
        known.forEach { screen ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(screen.name, Modifier.weight(1f))
                NawflixButton("Retirer l’accès", { Sharing.action { server.revoke(screen) } })
            }
        }
        val ask = pending
        if (now >= until) {
            NawflixButton("Associer une télé", { server.pairing(true) }, primary = true)
        } else {
            Text("Sur ta télé, ouvre Paramètres → Lounge Server et choisis le PC ${server.publicId}.   ${(until-now)/1000} s", color = dim)
            if (ask != null) {
                Text("${ask.key.name}    ${ask.code.chunked(3).joinToString(" ")}", fontSize = 25.sp, fontWeight = FontWeight.Bold)
                Text("Autorise uniquement si les deux écrans affichent le même code et le même identifiant de PC.", color = dim)
                NawflixButton("Autoriser cet écran", { Sharing.action { server.approve(ask) } }, primary = true)
            }
            NawflixButton(if (ask == null) "Annuler" else "Refuser", { server.pairing(false) })
        }
    }
}
