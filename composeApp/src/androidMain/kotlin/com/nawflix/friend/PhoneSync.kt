package com.nawflix.friend

import android.content.Context
import android.content.SharedPreferences
import com.nuvio.app.core.auth.AuthRepository
import com.nuvio.app.core.auth.AuthState
import com.nuvio.app.core.sync.AppForegroundMonitor
import com.nuvio.app.core.sync.AppVisibility
import com.nuvio.app.features.addons.AddonRepository
import com.nuvio.app.features.addons.AddonStorage
import com.nuvio.app.features.library.LibraryRepository
import com.nuvio.app.features.party.PartyRepository
import com.nuvio.app.features.profiles.ProfilePushPayload
import com.nuvio.app.features.profiles.ProfileRepository
import com.nuvio.app.features.watched.WatchedRepository
import com.nuvio.app.features.watchprogress.WatchProgressRepository
import com.nuvio.app.nawflix.Nawflix
import com.nuvio.app.nawflix.PlaylistRepository
import java.io.File
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.*

/** The Google session and sync marks of this phone. Erased with the account. */
internal object PhoneStore {
    const val name="lounge_account"
    private lateinit var prefs:SharedPreferences
    lateinit var folder:File
        private set
    lateinit var context:Context
        private set
    fun initialize(context:Context){
        this.context=context.applicationContext
        prefs=context.getSharedPreferences(name,Context.MODE_PRIVATE)
        folder=File(context.noBackupFilesDir,"lounge")
    }
    fun get(key:String):String?=prefs.getString(key,null)
    /** Written at once: a sign-in must survive the app being closed right after. */
    fun put(key:String,value:String){check(prefs.edit().putString(key,value).commit())}
    fun token(account:String)=FriendAccess.read(get(friendStore(account)))?.token
    fun marker(account:String)=File(folder,"shelf-"+friendStore(account))
    fun readMarker(account:String)=ShelfMarker.read(marker(account).takeIf{it.isFile}?.readText())
    fun writeMarker(account:String,marker:ShelfMarker){
        folder.mkdirs()
        val target=marker(account);val draft=File(folder,target.name+".new")
        draft.writeText(marker.text())
        check(draft.renameTo(target))
    }
}

internal fun phoneAccount():String?{
    val auth=AuthRepository.state.value as? AuthState.Authenticated?:return null
    if(!auth.isAnonymous)return null
    val profile=ProfileRepository.state.value.activeProfile?:return null
    if(profile.userId!=auth.userId)return null
    return "local|"+profile.profileIndex+"|"+auth.userId
}
private fun client(token:String,valid:()->Boolean)=FriendClient(friendDomain,token,valid,PartyRepository)
private fun addonMark(slot:Int)="extensions_"+slot

/** Everything that can fail on the network comes first: the local profile only opens once the account is ready. */
internal suspend fun openPhoneProfile(client:FriendClient,key:String){
    fun offline()=AuthRepository.state.value is AuthState.Unauthenticated
    check(offline())
    val state=client.call("f-state")
    val info=client.call("f-vault-info")
    val slot=info.str("slot").toIntOrNull()?.takeIf{it in 1..6}?:1
    client.call("f-home-open"){put("slot",slot);put("home","")}
    check(client.call("f-enter").flag("ready"))
    val profile=client.call("f-state")
    // Without a revision yet, nothing of this phone is offered to the account.
    val cloud=mirrorExtensions(ExtensionCopy(emptyMap(),null)){action,body->client.call(action,body)}
    val archived=if(cloud.urls.isEmpty())client.readShelf(info)?.addons.orEmpty() else emptyList()
    check(offline())
    val user=java.util.UUID.randomUUID().toString()
    val account="local|$slot|$user"
    val urls=cloud.urls.ifEmpty{archived.associateWith{true}}
    AddonRepository.clearLocalState()
    LibraryRepository.clearLocalState()
    WatchedRepository.clearLocalState()
    WatchProgressRepository.clearLocalState()
    withContext(Dispatchers.IO){
        AddonStorage.saveInstalledAddonUrls(slot,urls.keys.toList())
        AddonStorage.saveAddonEnabledStates(slot,urls)
        PhoneStore.put(addonMark(slot),if(cloud.urls.isEmpty())"" else cloud.marker.orEmpty())
        PhoneStore.put(friendStore(account),FriendAccess(key,profile.flag("visible"),profile.flag("sharing"),profile.flag("recording")).encode())
    }
    AuthRepository.signInAnonymously(user)
    ProfileRepository.ensureLoaded(user)
    val me=profile.str("me").ifBlank{state.str("me")}
    ProfileRepository.pushProfiles(listOf(ProfilePushPayload(slot,me.ifBlank{"Mon profil"},"#F8CFDF")))
    ProfileRepository.setRememberLastProfileEnabled(true)
    ProfileRepository.switchToProfile(slot)
    // The library fills in now when it can, otherwise a few seconds after opening.
    try{withTimeoutOrNull(25000){PhoneSync.round(account,0L)}}
    catch(e:CancellationException){throw e}
    catch(e:Exception){android.util.Log.w("Lounge","first library sync: ${e.javaClass.simpleName}")}
}

private object PhoneShelf:ShelfStore {
    override suspend fun read(profile:Int):ShelfCopy=withContext(Dispatchers.Main.immediate){
        ShelfCopy(LibraryRepository.cinemaEntries(profile).associateBy{shelfKey(it.type,it.id)},
            WatchProgressRepository.cinemaEntries(profile).sortedBy{it.lastUpdatedEpochMs}.associateBy{it.shelfKey()},
            WatchedRepository.cinemaEntries(profile).associateBy{positionKey(it.id,it.season,it.episode)})
    }
    override suspend fun apply(profile:Int,change:ShelfChange)=withContext(Dispatchers.Main.immediate){
        check(ProfileRepository.activeProfileId==profile)
        val now=System.currentTimeMillis()
        LibraryRepository.applyLoungeEdits(profile,change.add.saved.values.map{it to false}+
            change.drop.saved.values.map{it.copy(savedAtEpochMs=maxOf(now,it.savedAtEpochMs)) to true})
        if(change.add.positions.isNotEmpty())WatchProgressRepository.applyExternalProgress(change.add.positions.values.toList())
        change.drop.positions.values.forEach{WatchProgressRepository.removeProgress(it.parentMetaId,it.seasonNumber,it.episodeNumber)}
        if(change.add.seen.isNotEmpty())WatchedRepository.markWatchedLocally(change.add.seen.values.toList())
        if(change.drop.seen.isNotEmpty())WatchedRepository.unmarkWatchedLocally(change.drop.seen.values.toList())
    }
}

internal object PhoneSync {
    private val lock=Mutex()
    private val wake=Channel<Unit>(Channel.CONFLATED)

    /** Reads the PC archive and sends what changed here. [ahead] sends the current position without waiting for a pause. */
    suspend fun round(account:String,ahead:Long)=lock.withLock{
        val token=PhoneStore.token(account)?:return@withLock false
        fun valid()=phoneAccount()==account && PhoneStore.token(account)==token
        val api=client(token,::valid)
        val slot=ProfileRepository.activeProfileId
        val info=api.call("f-vault-info")
        mirrorShelf(slot,PhoneStore.readMarker(account),PhoneShelf,System.currentTimeMillis()+ahead,::valid,info,{api.readShelf(it)},
            {edits->api.call("f-library-save"){
                put("owner",info.str("owner"));put("slot",info.str("slot").toInt());put("edits",JsonArray(edits))
            }},{PhoneStore.writeMarker(account,it)})
        info["head"] is JsonObject
    }

    suspend fun run()=coroutineScope{
        launch{
            var opened=false
            AppForegroundMonitor.events().collect{state->
                FriendPresence.foreground.value=state==AppVisibility.Foreground
                if(opened || state==AppVisibility.Foreground)wake.trySend(Unit)
                opened=true
            }
        }
        launch(Dispatchers.IO){library()}
        launch(Dispatchers.IO){playlists()}
        launch(Dispatchers.IO){letterboxd()}
        launch(Dispatchers.IO){
            syncExtensions(::phoneAccount,PhoneStore::token,::client,
                {valid->withContext(Dispatchers.Main.immediate){if(valid())extensions() else null}},
                {before,after,valid->withContext(Dispatchers.Main.immediate){
                    val slot=ProfileRepository.activeProfileId
                    if(!valid() || extensions()!=before || !AddonRepository.applyCloud(slot,before.urls,after.urls))false
                    else{PhoneStore.put(addonMark(slot),after.marker.orEmpty());true}
                }})
        }
    }
    private fun extensions():ExtensionCopy?{
        val slot=ProfileRepository.activeProfileId
        return ExtensionCopy(AddonRepository.cloudSnapshot(slot)?:return null,PhoneStore.get(addonMark(slot))?.ifBlank{null})
    }

    private fun lists(slot:Int)=Nawflix.platform.run{ListCopy(load("playlists_$slot")?:"[]",load("playlist_mirror_$slot"))}
    private suspend fun playlists()=syncPlaylists(::phoneAccount,PhoneStore::token,::client,
        {_,valid->check(valid());lists(ProfileRepository.activeProfileId).also{check(valid())}},
        {_,previous,next,valid->withContext(Dispatchers.Main.immediate){
            val slot=ProfileRepository.activeProfileId
            if(!valid() || lists(slot)!=previous)false else{
                if(previous.raw!=next.raw)PlaylistRepository.applyMirror(slot,next.raw)
                Nawflix.platform.save("playlist_mirror_$slot",next.marker.orEmpty())
                true
            }
        }})

    private suspend fun letterboxd(){
        while(currentCoroutineContext().isActive){
            delay(25000L)
            if(!FriendPresence.foreground.value)continue
            val account=phoneAccount()?:continue
            val token=PhoneStore.token(account)?:continue
            fun valid()=phoneAccount()==account && PhoneStore.token(account)==token
            try{mirrorLetterboxd(account,client(token,::valid),::valid)}
            catch(e:CancellationException){if(e !is TimeoutCancellationException)throw e}
            catch(e:Exception){android.util.Log.w("Lounge","letterboxd sync: ${e.javaClass.simpleName} ${(e as? FriendError)?.status?:""}")}
        }
    }

    private suspend fun library(){
        var retry=0L
        while(currentCoroutineContext().isActive){
            val woken=withTimeoutOrNull(if(retry>0)retry else 15000L){wake.receive()}!=null
            val front=FriendPresence.foreground.value
            // Leaving the app gets one last round, so the PC knows where the film stopped.
            if(!front && !woken)continue
            val account=phoneAccount()?:continue
            if(PhoneStore.token(account)==null)continue
            try{
                if(!front)delay(700)
                withTimeout(60000){round(account,if(front)0L else 15000L)}
                retry=0L
            }catch(e:TimeoutCancellationException){retry=15000L}
            catch(e:CancellationException){throw e}
            catch(e:Exception){
                retry=when((e as? FriendError)?.status){409->3000L;429->60000L;401,403,404,410->300000L;else->(retry*2).coerceIn(5000L,120000L)}
                android.util.Log.w("Lounge","library sync: ${e.javaClass.simpleName} ${(e as? FriendError)?.status?:""}")
            }
        }
    }
}
