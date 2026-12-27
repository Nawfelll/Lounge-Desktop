package com.nawflix.friend

import com.nuvio.app.core.storage.DesktopStorage
import com.nuvio.app.features.profiles.*
import com.nuvio.app.features.party.PartyRepository
import com.nuvio.app.core.auth.*
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*
import java.io.ByteArrayOutputStream
import java.util.Base64
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

private const val maxRaw=48*1024*1024
private const val partSize=196608
private val digestPattern=Regex("[0-9a-f]{64}")
private val globals=mapOf(
    "nawflix" to setOf("night_mode","old_interface","trailers_before_film","volume_equal"),
    "nawflix_audio" to setOf("ui_sounds"),
    "nuvio_theme_settings" to setOf("selected_app_language"),
    "nuvio_discord_rich_presence" to setOf("enabled"),
    "nuvio_player_runtime" to setOf("volume_level")
)
// Do not collect cookies, provider authentication, server credentials, device IDs,
// local media, downloaded executables, PINs or another household member’s settings.
private val scoped=setOf(
    "nuvio_library","nuvio_watched","nuvio_watch_progress","nuvio_addons","episode_shuffle",
    "nuvio_theme_settings","nuvio_player_settings","nuvio_player_track_preferences","nuvio_poster_card_style",
    "nuvio_card_depth_style","nuvio_home_catalog_settings","nuvio_library_display_settings","nuvio_collections",
    "nuvio_collection_mobile_settings","nuvio_meta_screen_settings","nuvio_search_history","nuvio_discover_selection",
    "nuvio_continue_watching_preferences","nuvio_episode_release_notifications","nuvio_stream_badge_settings",
    "nuvio_season_view_mode","torrent_settings","nuvio_tmdb_settings","nuvio_debrid_settings","nuvio_plugins",
    "nuvio_trakt_settings","nawflix"
)
private val stores=(globals.keys+scoped).sorted()
private val privateKeys=Regex("api_key|password|credential|token|secret|authorization|^pending_|client_id|^scraper_code",RegexOption.IGNORE_CASE)
private fun allowed(store:String,key:String,slot:Int):Boolean {
    if(key in globals[store].orEmpty())return true
    if(store !in scoped || !key.endsWith("_"+slot) || privateKeys.containsMatchIn(key.substringBefore('|')))return false
    val name=key.dropLast(2)
    return when(store){
        "nawflix"->name in setOf("order","playlists","watched","theme_picked","extras_refused")
        "nuvio_addons"->name=="installed_addon_urls" || name=="addon_enabled_states"
        "nuvio_plugins"->name=="plugins_state"
        else->true
    }
}
@Serializable
internal data class PlaybackArchive(
    val schema:Int,
    val profile:ProfilePushPayload,
    val rememberProfile:Boolean,
    val data:Map<String,Map<String,String>>
){
    val slot get()=profile.profileIndex
    fun validate(){
        require(schema==1 && slot in 1..6 && profile.name.isNotBlank())
        require(!profile.usesPrimaryAddons && !profile.usesPrimaryPlugins)
        require(data.keys.all{it in stores})
        data.forEach{(store,entries)->require(entries.keys.all{allowed(store,it,slot)})}
        for((store,name) in listOf("nuvio_library" to "library","nuvio_watched" to "watched",
            "nuvio_watch_progress" to "watch_progress","nuvio_addons" to "installed_addon_urls",
            "nuvio_addons" to "addon_enabled_states","nawflix" to "playlists","nawflix" to "order")){
            data[store]?.get(name+"_"+slot)?.takeIf{it.isNotBlank()}?.let{
                val parsed=Json.parseToJsonElement(it)
                require(parsed is JsonArray || parsed is JsonObject)
            }
        }
    }
    fun pack():List<String>{
        validate()
        val raw=Json.encodeToString(serializer(),this).toByteArray()
        require(raw.size<=maxRaw)
        val out=ByteArrayOutputStream()
        GZIPOutputStream(out).use{it.write(raw)}
        val encoded=Base64.getEncoder().encodeToString(out.toByteArray())
        require(encoded.length<=partSize*64)
        return encoded.chunked(partSize)
    }
    fun install(store:(String)->DesktopStorage.Store=DesktopStorage::store){
        validate()
        val old=stores.associateWith{name->store(name).snapshot().filterKeys{allowed(name,it,slot)}}
        try{
            for(name in stores)store(name).replaceSlice({allowed(name,it,slot)},data[name].orEmpty())
        }catch(e:Exception){
            old.forEach{(name,values)->runCatching{store(name).replaceSlice({allowed(name,it,slot)},values)}}
            throw e
        }
    }
    companion object{
        fun capture(p:NuvioProfile,remember:Boolean,store:(String)->DesktopStorage.Store=DesktopStorage::store):PlaybackArchive {
            val payload=ProfilePushPayload(p.profileIndex,p.name,p.avatarColorHex,avatarId=p.avatarId,
                avatarUrl=p.avatarUrl,profileBackgroundId=p.profileBackgroundId,profileBackgroundUrl=p.profileBackgroundUrl)
            val items=stores.associateWith{name->
                store(name).snapshot().filterKeys{allowed(name,it,p.profileIndex)}.toSortedMap()
            }.filterValues{it.isNotEmpty()}
            return PlaybackArchive(1,payload,remember,items)
        }
        fun unpack(parts:List<String>):PlaybackArchive{
            require(parts.size in 1..64 && parts.all{it.length in 1..partSize})
            val bytes=Base64.getDecoder().decode(parts.joinToString(""))
            val raw=GZIPInputStream(bytes.inputStream()).use{it.readNBytes(maxRaw+1)}
            require(raw.size<=maxRaw)
            return Json.decodeFromString(serializer(),raw.decodeToString(throwOnInvalidSequence=true)).also{it.validate()}
        }
    }
}

internal data class VaultHead(val owner:String,val slot:Int,val version:String,val stamp:String,val parts:Int)
internal suspend fun FriendClient.vaultInfo():VaultHead{
    val info=call("f-vault-info")
    val head=info["head"] as? JsonObject
    val owner=info.str("owner")
    val slot=info.str("slot").toIntOrNull()?:0
    check(owner.matches(digestPattern) && slot in 0..6)
    if(head==null)return VaultHead(owner,slot,"","",0)
    return VaultHead(owner,slot,head.str("version"),head.str("stamp"),head.str("parts").toInt()).also{
        check(it.parts in 1..64 && it.version.matches(digestPattern) && it.stamp.matches(digestPattern))
    }
}
private fun List<String>.checksum()=fingerprint(joinToString(""){fingerprint(it)})
internal suspend fun FriendClient.fetchProfile(head:VaultHead):PlaybackArchive{
    val parts=mutableListOf<String>()
    repeat(head.parts){index->
        val r=call("f-vault-read"){put("part",index);put("version",head.version)}
        val part=r.str("payload")
        check(part.length<=partSize && fingerprint(part)==r.str("stamp"))
        parts+=part
    }
    check(parts.checksum()==head.stamp)
    return withContext(Dispatchers.Default){PlaybackArchive.unpack(parts)}
}
internal suspend fun FriendClient.publishProfile(head:VaultHead,parts:List<String>,verify:Boolean):VaultHead{
    val version=deviceKey()
    val stamp=parts.checksum()
    if(head.stamp==stamp)return head
    fun JsonObjectBuilder.envelope(){put("base",head.version);put("version",version)}
    call("f-vault-begin"){envelope()}
    for((index,part) in parts.withIndex()){
        val ack=call("f-vault-write"){envelope();put("part",index);put("payload",part)}
        check(ack.str("stamp")==fingerprint(part))
    }
    val ack=call("f-vault-commit"){envelope();put("parts",parts.size);put("stamp",stamp)}
    check(ack.str("version")==version && ack.str("stamp")==stamp)
    val result=head.copy(version=version,stamp=stamp,parts=parts.size)
    if(verify)check(fetchProfile(result)==PlaybackArchive.unpack(parts))
    return result
}

private val folder get()=DesktopStorage.store("nawflix-duo")
private fun marker(account:String)="playback_"+fingerprint(account)
internal fun linkedOwner(account:String)=folder.getString(marker(account))?.substringBefore('|')
internal fun bindPlayback(account:String,head:VaultHead){
    folder.putString(marker(account),head.owner+"|"+head.version+"|"+head.stamp)
}
internal val syncLock=Mutex()
private fun playbackAccount(active:NuvioProfile):String?{
    val auth=AuthRepository.state.value as? AuthState.Authenticated ?:return null
    if(auth.userId!=active.userId)return null
    return if(auth.isAnonymous)"local|"+active.profileIndex+"|"+active.userId else active.userId+"|"+active.profileIndex
}
internal fun currentPlayback()=ProfileRepository.state.value.activeProfile?.let(::playbackAccount)

internal suspend fun savePlayback(account:String,first:VaultHead?=null,force:Boolean=false)=syncLock.withLock{
    val stored=folder.getString(marker(account))?.split('|')
    if(first==null && stored==null)return@withLock
    val access=FriendAccess.read(folder.getString(friendStore(account)))?:throw FriendError("Rouvre Lounge avec le même compte Google pour sauvegarder.",401)
    fun valid()=currentPlayback()==account && FriendAccess.read(folder.getString(friendStore(account)))?.token==access.token
    val state=ProfileRepository.state.value
    val profile=checkNotNull(state.activeProfile)
    check(valid())
    val client=FriendClient(friendDomain,access.token,::valid,PartyRepository)
    check(withTimeoutOrNull(7000){
        while(com.nuvio.app.features.watchprogress.WatchProgressRepository.writingPlayback(profile.profileIndex))delay(60)
        true
    }==true)
    val local=withContext(Dispatchers.IO){PlaybackArchive.capture(profile,state.rememberLastProfileEnabled)}
    val localParts=withContext(Dispatchers.Default){local.pack()}
    check(valid())
    if(!force && first==null && stored?.getOrNull(2)==localParts.checksum())return@withLock
    val head=client.vaultInfo()
    check(head.slot==profile.profileIndex)
    val expectedOwner=first?.owner?:stored?.first()
    val expectedVersion=first?.version?:stored?.getOrNull(1)
    check(head.owner==expectedOwner)
    // When importing into an existing Google library, keep the remote-only items
    // through subsequent saves on this legacy PC. Switch to native saves after Google login.
    val merging=!account.startsWith("local|") && head.version.isNotEmpty() &&
        (first!=null || folder.getString("merge_"+marker(account))==head.owner)
    val parts=if(merging){
        val remote=client.fetchProfile(head)
        withContext(Dispatchers.Default){local.mergePrevious(remote).pack()}
    }else localParts
    if(head.version!=expectedVersion && head.stamp!=parts.checksum())
        throw FriendError("Une autre sauvegarde existe sur Lounge. Ta copie locale est conservée.",409)
    val confirmed=client.publishProfile(head,parts,first!=null || force)
    if((force || first!=null) && head.stamp==parts.checksum()){
        check(client.fetchProfile(head)==PlaybackArchive.unpack(parts))
    }
    check(valid())
    if(merging)folder.putString("merge_"+marker(account),head.owner)
    bindPlayback(account,confirmed.copy(stamp=localParts.checksum()))
}

internal suspend fun restorePlayback(client:FriendClient,key:String) {
    // All network and archive validation precede opening the local playback session.
    val state=client.call("f-state")
    val head=client.vaultInfo()
    val archive=if(head.version.isEmpty())null else client.fetchProfile(head)
    val slot=archive?.slot?:head.slot.takeIf{it>0}?:1
    check(head.slot==0 || head.slot==slot)
    val user=java.util.UUID.randomUUID().toString()
    val account="local|"+slot+"|"+user
    val links=mutableMapOf<String,String>()
    fun offline()=AuthRepository.state.value is AuthState.Unauthenticated
    check(offline())
    openPersonal(client,key,account,::offline,{links[it]},{k,v->links[k]=v})
    val verified=client.vaultInfo()
    check(head.owner==verified.owner && head.version==verified.version && verified.slot==slot && offline())
    val payload=archive?.profile?:ProfilePushPayload(slot,if(state.needsAlias())"Mon profil" else state.str("me"),"#F8CFDF")
    val data=archive?:PlaybackArchive(1,payload,false,emptyMap())
    com.nuvio.app.features.addons.AddonRepository.clearLocalState()
    com.nuvio.app.features.library.LibraryRepository.clearLocalState()
    com.nuvio.app.features.watched.WatchedRepository.clearLocalState()
    com.nuvio.app.features.watchprogress.WatchProgressRepository.clearLocalState()
    withContext(Dispatchers.IO){
        data.install()
        val local=DesktopStorage.store("nawflix")
        local.putString("playlist_mirror_$slot",restoredMarker(local.getString("playlists_$slot")?:"[]"))
    }
    check(offline())
    links.forEach{(k,v)->folder.putString(k,v)}
    bindPlayback(account,verified)
    com.nuvio.app.nawflix.PlaylistRepository.invalidateProfile()
    AuthRepository.signInAnonymously(user)
    ProfileRepository.ensureLoaded(user)
    ProfileRepository.pushProfiles(listOf(payload))
    ProfileRepository.setRememberLastProfileEnabled(data.rememberProfile)
    ProfileRepository.switchToProfile(slot)
    com.nuvio.app.nawflix.Glass.old=data.data["nawflix"]?.get("old_interface")=="1"
    com.nuvio.app.nawflix.PlaylistRepository.ensureLoaded()
}

internal fun PlaybackArchive.mergePrevious(older:PlaybackArchive):PlaybackArchive {
    require(slot==older.slot)
    val output=older.data.mapValues{it.value.toMutableMap()}.toMutableMap()
    fun combine(key:String,local:String,previous:String):String{
        if(local.isBlank())return previous
        if(previous.isBlank() || previous==local)return local
        val base=key.removeSuffix("_"+slot)
        if(base !in setOf("library","watched","watch_progress","playlists","order","collections",
                "installed_addon_urls","addon_enabled_states","extras_refused","search_history"))return local
        val l=Json.parseToJsonElement(local)
        val r=Json.parseToJsonElement(previous)
        if(l is JsonArray && r is JsonArray){
            val unique=(l+r).distinctBy{(it as? JsonObject)?.get("id")?:it}
            return JsonArray(unique).toString()
        }
        if(l !is JsonObject || r !is JsonObject)return local
        val map=(r+l).toMutableMap()
        for(field in listOf("items","entries","fullyWatchedSeriesKeys","expandedSiblingKeys")){
            val source=l[field] as? JsonArray?:continue
            val target=r[field] as? JsonArray?:continue
            val joined=(source+target).sortedByDescending{
                val row=it as? JsonObject
                (row?.get("lastUpdatedEpochMs")?:row?.get("markedAtEpochMs")?:row?.get("savedAtEpochMs"))?.jsonPrimitive?.longOrNull?:0L
            }
            map[field]=JsonArray(joined.distinctBy{item->
                if(item !is JsonObject)item else when(base){
                    "library"->listOf(item["type"],item["id"])
                    "watched"->listOf(item["type"],item["id"],item["season"],item["episode"])
                    "watch_progress"->listOf(item["parentMetaType"],item["parentMetaId"],item["videoId"],item["seasonNumber"],item["episodeNumber"])
                    else->item
                }
            })
        }
        return JsonObject(map).toString()
    }
    data.forEach{(store,entries)->
        val dest=output.getOrPut(store){mutableMapOf()}
        entries.forEach{(k,v)->dest[k]=dest[k]?.let{combine(k,v,it)}?:v}
    }
    return copy(data=output.mapValues{it.value.toSortedMap()}.toSortedMap())
}
