package com.nuvio.app.features.settings

import com.nuvio.app.core.storage.DesktopStorage
import com.nuvio.app.features.player.desktop.DesktopHostOs
internal actual object AppIconPlatform {
    actual val isSupported: Boolean = DesktopHostOs.current != DesktopHostOs.WINDOWS
    actual val requiresCloseConfirmation: Boolean = DesktopHostOs.current == DesktopHostOs.MACOS

    private val store = DesktopStorage.store("nuvio_app_icon")
    private const val selectedIconKey = "selected_icon"
    private const val selectedIconKeyKey = "selected_icon_key"

    actual fun loadSelectedIconKey(): String? = store.getString(selectedIconKeyKey)

    actual fun saveSelectedIconKey(key: String) = store.putString(selectedIconKeyKey, key)

    actual fun currentIconName(): String? = store.getString(selectedIconKey)

    actual suspend fun activateIcon(name: String?): Boolean {
        // Windows shortcuts belong to the MSI. Never request elevation for cosmetic settings.
        if (DesktopHostOs.current == DesktopHostOs.WINDOWS) return false
        store.putString(selectedIconKey, name)
        if (DesktopHostOs.current == DesktopHostOs.MACOS) {
            MacAppIconUpdater.updateAsync(AppIconOption.fromPlatformName(name)) {
                MacAppIconUpdater.restartAsync()
            }
        }
        return true
    }
}
