package com.nawflix.friend

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nuvio.app.core.build.AppVersionConfig
import java.awt.EventQueue
import java.awt.KeyboardFocusManager
import java.awt.event.WindowEvent
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import kotlinx.coroutines.*

internal object LoungeInstallation {
    private val version = AppVersionConfig.DESKTOP_VERSION_NAME

    internal fun component(local: Path, launcher: Path, release: String): Path? {
        if (!release.matches(Regex("""[0-9]+\.[0-9]+\.[0-9]+"""))) return null
        val test = release=="3.0.4" && launcher.parent?.fileName?.toString()=="$release - Test synchro"
        val root = local.resolve("Programs").resolve("Lounge Desktop").resolve(if(test)"$release - Test synchro" else release)
        if (!root.isAbsolute || launcher != root.resolve("Lounge.exe")) return null
        val tool = root.resolve("app").resolve("Lounge.Maintenance.exe")
        val marker = root.resolve(".lounge-install")
        if (listOf(tool, launcher, marker).any { !Files.isRegularFile(it, NOFOLLOW_LINKS) ||
                it.toRealPath() != it.toAbsolutePath().normalize() }) return null
        if (Files.size(marker) > 160) return null
        val identity=Files.readString(marker)
        if (!identity.startsWith("Lounge Desktop $release / ") ||
            test!=identity.startsWith("Lounge Desktop $release / sync-test / ")) return null
        return tool
    }

    fun installed(): Path? = runCatching {
        if (!System.getProperty("os.name").startsWith("Windows")) return null
        val exe = System.getProperty("jpackage.app-path") ?: ProcessHandle.current().info().command().orElse(null) ?: return null
        component(Path.of(System.getenv("LOCALAPPDATA") ?: return null), Path.of(exe), version)
    }.getOrNull()

    // Keep the installed files unlocked when Windows removes the application.
    // The component has a compiled-in target and asks for confirmation every time.
    private fun start(settings: Boolean): Process {
        val source = checkNotNull(installed())
        val scratch = Files.createTempDirectory("Lounge-maintenance-")
        val file = scratch.resolve("Lounge.Maintenance.exe")
        try {
            Files.copy(source, file)
            val args = mutableListOf(file.toString())
            if (settings) args.add(ProcessHandle.current().pid().toString())
            val child = ProcessBuilder(args).directory(scratch.toFile()).start()
            child.onExit().thenRun {
                runCatching { Files.deleteIfExists(file); Files.deleteIfExists(scratch) }
            }
            return child
        } catch (e: Exception) {
            Files.deleteIfExists(file)
            Files.deleteIfExists(scratch)
            throw e
        }
    }

    fun openFromWindows() {
        runCatching { start(false) }.onFailure {
            javax.swing.JOptionPane.showMessageDialog(null,
                "Impossible de vérifier cette installation. Aucun fichier retiré.", "Lounge", javax.swing.JOptionPane.WARNING_MESSAGE)
        }
    }

    suspend fun fromSettings(close: () -> Unit) = withContext(Dispatchers.IO) {
        val process = start(true)
        val message = process.inputStream.bufferedReader(Charsets.US_ASCII).use { it.readLine() }
        if (message == "CLOSE_LOUNGE") EventQueue.invokeLater { close() }
        else check(process.waitFor() == 0)
    }
}

@Composable
internal fun UninstallSetting() {
    if (remember { LoungeInstallation.installed() } == null) return
    var pending by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Label("Sur ce PC", 16, bold = true)
        Label("Tes films, ton compte et tes réglages seront conservés.", 14)
        if (pending) Label("Confirme dans la fenêtre Lounge ou annule pour revenir ici.", 14, pink)
        else QuietAction("Désinstaller Lounge", Icons.Outlined.DeleteOutline) {
            if (pending) return@QuietAction
            val window = KeyboardFocusManager.getCurrentKeyboardFocusManager().activeWindow
            if (window == null) { failed = true; return@QuietAction }
            pending = true
            failed = false
            scope.launch {
                try {
                    LoungeInstallation.fromSettings {
                        window.dispatchEvent(WindowEvent(window, WindowEvent.WINDOW_CLOSING))
                    }
                } catch (cancel: CancellationException) { throw cancel }
                catch (_: Exception) { failed = true }
                finally { pending = false }
            }
        }
        if (failed) Label("Impossible d’ouvrir la désinstallation. Vérifie les fichiers de Lounge.", 14, pink)
    }
}
