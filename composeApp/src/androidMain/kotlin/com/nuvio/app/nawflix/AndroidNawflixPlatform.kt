package com.nuvio.app.nawflix

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.nawflix.friend.*
import com.nuvio.app.core.auth.AuthRepository
import com.nuvio.app.core.auth.AuthState
import com.nuvio.app.core.ui.AppPresenceState
import com.nuvio.app.core.ui.LocalNuvioBottomNavigationOverlayPadding
import com.nuvio.app.core.ui.PresenceSnapshot
import com.nuvio.app.features.home.HomeRepository
import com.nuvio.app.features.library.LibraryRepository
import com.nuvio.app.features.party.PartyRepository
import com.nuvio.app.features.player.LoungePlayer
import com.nuvio.app.features.profiles.NuvioProfile
import com.nuvio.app.features.profiles.ProfileRepository

/** Lounge on the phone: the Google welcome, the shared library, the Lounge space and the local Lounge data. */
internal object AndroidNawflixPlatform : NawflixPlatform {
    private var preferences: SharedPreferences? = null

    fun initialize(context: Context) {
        preferences = context.getSharedPreferences("lounge", Context.MODE_PRIVATE)
        PhoneStore.initialize(context)
        Nawflix.platform = this
    }

    @Composable
    override fun Household(authPage: Boolean, guest: Boolean, entered: () -> Unit): Boolean {
        LaunchedEffect(Unit) { PhoneSync.run() }
        PhoneLetterboxd.Host()
        HistoryHost(PartyRepository, ::phoneAccount, PhoneStore::get)
        DisposableEffect(Unit) {
            attachLounge(::phoneAccount, PhoneStore::get)
            FriendPresence.start(PartyRepository, ::phoneAccount, PhoneStore::get)
            onDispose { FriendPresence.stop(); LoungePlayer.exchange = null }
        }
        LaunchedEffect(Unit) {
            AppPresenceState.current.collect {
                FriendPresence.playing.value = (it as? PresenceSnapshot.Player)?.takeIf { player -> player.isPlaying }?.title.orEmpty()
            }
        }
        return PhoneHousehold(authPage, entered)
    }

    /** True once the PC archive was read: without it, this phone holds the only copy. */
    override fun playbackLinked(): Boolean = phoneAccount()?.let { PhoneStore.token(it) != null && PhoneStore.marker(it).isFile } == true

    override suspend fun saveBeforeLogout() {
        val account = phoneAccount() ?: return
        if (playbackLinked()) check(PhoneSync.round(account, 15000L))
    }

    @Composable
    override fun LoungePortrait(profile: NuvioProfile, size: Int): Boolean {
        val auth = AuthRepository.state.value as? AuthState.Authenticated ?: return false
        if (!auth.isAnonymous || profile.userId.isBlank() || profile.userId != auth.userId) return false
        return MenuPortrait("local|" + profile.profileIndex + "|" + profile.userId, profile.name, size, PhoneStore::get)
    }

    @Composable
    override fun SocialPreferences() {
        val account = phoneAccount() ?: return
        key(account) { SocialPreferences(account, { phoneAccount() == account }, PhoneStore::get, PhoneStore::put) }
    }

    @Composable
    override fun FriendPage(watch: (String) -> Unit, settings: () -> Unit, home: () -> Unit) {
        val library by LibraryRepository.uiState.collectAsState()
        val homeUi by HomeRepository.uiState.collectAsState()
        val art = remember(library.items, homeUi.sections) {
            libraryArt(library.items.asSequence().map { it.name to (it.imdbId ?: it.id) } +
                homeUi.sections.asSequence().flatMap { it.items.asSequence() }.map { it.name to it.id })
        }
        Box(Modifier.fillMaxSize().background(Color(0xFF0D0D11)).statusBarsPadding().imePadding()
            .padding(bottom = LocalNuvioBottomNavigationOverlayPadding.current + 8.dp)) {
            CompositionLocalProvider(LocalArtIds provides art) {
                com.nawflix.friend.FriendPage(PartyRepository, ::phoneAccount, PhoneStore::get, PhoneStore::put, watch, settings, home = home,
                    profileName = { ProfileRepository.state.value.activeProfile?.name.orEmpty() })
            }
        }
    }

    @Composable
    override fun FriendReminder() = com.nawflix.friend.FriendReminder()

    @Composable
    override fun TrackFriend(
        title: String, season: Int?, episode: Int?, position: Long, duration: Long, playing: Boolean, ended: Boolean, enabled: Boolean,
        movie: Boolean, promptAllowed: Boolean, genre: String?, director: String?, credits: Boolean?, mediaId: String,
    ) = TrackViewing(title, season, episode, position, duration, playing, ended, enabled, movie, promptAllowed, genre, director, credits, mediaId)

    override fun letterboxdKey(): String = phoneAccount()?.let { "cinema_letterboxd_" + fingerprint(it) } ?: super.letterboxdKey()

    override suspend fun pickLetterboxdFiles(): Map<String, String> = PhoneLetterboxd.pick(PhoneStore.context)

    override fun load(key: String): String? = preferences?.getString(key, null)

    override fun save(key: String, value: String) {
        preferences?.edit()?.putString(key, value)?.apply()
    }
}
