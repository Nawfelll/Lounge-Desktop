package com.nuvio.app.nawflix

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/** Opens the extensions from any screen that cannot go further without one. "Back" returns to that screen. */
internal object ExtensionsPage {
    /** Titles, posters and summaries. It plays nothing: same starting catalogue as Lounge on Android TV. */
    const val CATALOGUE = "https://v3-cinemeta.strem.io/manifest.json"

    private val _requests = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val requests = _requests.asSharedFlow()

    fun open() {
        _requests.tryEmit(Unit)
    }
}
