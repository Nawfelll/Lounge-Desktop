package com.nawflix.friend

import com.nuvio.app.core.storage.DesktopStorage
import com.nuvio.app.features.library.LibraryItem
import com.nuvio.app.features.library.LibraryRepository
import com.nuvio.app.features.watchprogress.WatchProgressEntry
import com.nuvio.app.features.watchprogress.WatchProgressRepository
import com.nuvio.app.features.profiles.ProfileRepository
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.*

internal data class BrowserEdits(val cursor:Long,val shelf:List<Pair<LibraryItem,Boolean>>,val progress:List<WatchProgressEntry>,val removed:List<RemovedProgress> = emptyList())
internal data class RemovedProgress(val contentId:String,val videoId:String,val season:Int?,val episode:Int?,val updated:Long)

internal fun decodeBrowserEdits(result:JsonObject,owner:String,slot:Int,after:Long):BrowserEdits{
    require(result.str("owner")==owner && result.str("slot").toIntOrNull()==slot)
    val shelf=mutableListOf<Pair<LibraryItem,Boolean>>()
    val progress=mutableListOf<WatchProgressEntry>()
    val removed=mutableListOf<RemovedProgress>()
    var cursor=after
    for(row in result.rows("records")){
        val next=row.str("sequence").toLong()
        require(next>cursor)
        cursor=next
        val x=row.getValue("value").jsonObject
        val id=x.str("id")
        val type=x.str("type")
        val title=x.str("name")
        val updated=row.str("updated").toLong()
        if(type !in listOf("movie","series") || id.isBlank() || title.isBlank() || updated<=0)continue
        fun image(field:String)=x.str(field).takeIf{it.startsWith("https://")}
        fun text(field:String)=x.str(field).ifBlank{null}
        if(row.str("kind")=="shelf"){
            val item=LibraryItem(id=id,type=type,name=title,poster=image("poster"),logo=image("logo"),
                banner=image("background"),description=text("description"),releaseInfo=text("releaseInfo"),
                genres=(x["genres"] as? JsonArray).orEmpty().mapNotNull{(it as? JsonPrimitive)?.contentOrNull},
                imdbId=text("imdbId"),savedAtEpochMs=updated)
            shelf.add(item to x.flag("removed"))
        }else if(row.str("kind")=="progress" && x.flag("removed")){
            removed.add(RemovedProgress(id,text("videoId")?:id,
                if(type=="series")x.str("seasonNumber").toIntOrNull()?.takeIf{it>0} else null,
                if(type=="series")x.str("episodeNumber").toIntOrNull()?.takeIf{it>0} else null,updated))
        }else if(row.str("kind")=="progress"){
            val duration=x.str("durationMs").toLongOrNull()?:continue
            val position=x.str("lastPositionMs").toLongOrNull()?:continue
            val videoId=text("videoId")?:id
            if(duration<=0L || position !in 0..duration || type=="series" && videoId==id)continue
            progress.add(WatchProgressEntry(contentType=type,parentMetaType=type,parentMetaId=id,videoId=videoId,
                title=title,logo=image("logo"),poster=image("poster"),background=image("background"),
                seasonNumber=if(type=="series")x.str("seasonNumber").toIntOrNull() else null,
                episodeNumber=if(type=="series")x.str("episodeNumber").toIntOrNull() else null,
                episodeTitle=text("episodeTitle"),lastPositionMs=position,durationMs=duration,
                lastUpdatedEpochMs=updated,isCompleted=x.flag("isCompleted")))
        }
    }
    return BrowserEdits(cursor,shelf,progress,removed)
}

// Cursor travels with the encrypted PC profile. An interrupted page can be
// replayed safely: both stores reject older entries. Never read a family token.
internal suspend fun pullWebPlayback(account:String,client:FriendClient,valid:()->Boolean):Boolean {
    val owner=linkedOwner(account)?:return false
    val slot=ProfileRepository.activeProfileId
    val store=DesktopStorage.store("nuvio_library")
    val key="lounge_browser_cursor_"+slot
    fun current()=valid() && currentPlayback()==account && linkedOwner(account)==owner && ProfileRepository.activeProfileId==slot
    if(!current())return false
    val before=store.getString(key)
    val old=before?.let{runCatching{Json.parseToJsonElement(it).jsonObject}.getOrNull()}
    val cursor=if(old?.str("owner")==owner)old.str("cursor").toLongOrNull()?:0L else 0L
    val response=client.call("f-web-playback"){put("owner",owner);put("slot",slot);put("cursor",cursor)}
    val page=decodeBrowserEdits(response,owner,slot,cursor)
    if(page.cursor==cursor)return false
    syncLock.withLock{
        if(!current() || before!=store.getString(key))return false
        withContext(Dispatchers.Main.immediate){
            check(current())
            WatchProgressRepository.cinemaEntries(slot)
            LibraryRepository.applyLoungeEdits(slot,page.shelf)
            if(page.progress.isNotEmpty())WatchProgressRepository.applyExternalProgress(page.progress)
            for(gone in page.removed){
                // Watched again on this PC since the removal: keep the newer position.
                val local=WatchProgressRepository.progressForVideo(gone.videoId,gone.contentId,gone.season,gone.episode)
                if(local!=null && local.lastUpdatedEpochMs<=gone.updated)
                    WatchProgressRepository.removeProgress(gone.contentId,gone.season,gone.episode)
            }
        }
        withTimeout(7000L){while(WatchProgressRepository.writingPlayback(slot))delay(60)}
        if(!current())return false
        store.putString(key,buildJsonObject{
            put("owner",owner);put("cursor",page.cursor);put("native",account.startsWith("local|"))
        }.toString())
    }
    return response.flag("more")
}
