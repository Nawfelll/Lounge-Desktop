package com.nawflix.friend

import com.nuvio.app.features.library.*
import com.nuvio.app.features.watched.*
import com.nuvio.app.features.watchprogress.*
import com.nuvio.app.features.profiles.ProfileRepository
import kotlinx.coroutines.*
import kotlinx.serialization.json.*

// Only compact catalogue records. Never serialize the underlying playback objects into the upload.
internal data class CinemaCopy(val records:List<JsonArray>,val skipped:Int=0){
    val count get()=records.size
    fun count(kind:String)=records.count{it.first().jsonPrimitive.content==kind}
    fun pages():List<String>{
        val pages=mutableListOf<String>()
        val rows=mutableListOf<String>()
        var bytes=2
        for(item in records){
            val row=item.toString()
            val n=row.toByteArray().size+1
            require(n<=27000)
            if(bytes+n>28000 || rows.size>=250){
                pages+=rows.joinToString(",","[","]")
                bytes=2;rows.clear()
            }
            rows+=row;bytes+=n
        }
        pages+=rows.joinToString(",","[","]")
        require(pages.size<=128)
        return pages
    }
}
private val fields=setOf("id","type","name","releaseInfo","savedAtEpochMs","imdbId","season","episode","videoId","markedAtEpochMs",
    "contentType","parentMetaId","parentMetaType","title","seasonNumber","episodeNumber","episodeTitle","lastPositionMs","durationMs",
    "lastUpdatedEpochMs","isCompleted","progressPercent")
private val privatePath=Regex("""(?i)(://|\\|[a-z]:/|^/|^file:|^magnet:|[?&](key|token|password|auth)=)""")

internal fun cinemaCopy(library:List<LibraryItem>,watched:List<WatchedItem>,progress:List<WatchProgressEntry>):CinemaCopy {
    val result=mutableListOf<JsonArray>()
    var skipped=0
    fun add(kind:String,raw:JsonObject){
        val row=JsonObject(raw.filterKeys{it in fields}.filterValues{it !is JsonNull})
        val valuesOk=row.values.all{v->v is JsonPrimitive && (!v.isString || v.content.length<=512 && !privatePath.containsMatchIn(v.content))}
        val id=row[if(kind=="progress")"parentMetaId" else "id"]?.jsonPrimitive?.content
        val title=row[if(kind=="progress")"title" else "name"]?.jsonPrimitive?.content
        if(!valuesOk || id.isNullOrBlank() || title.isNullOrBlank()){
            skipped++
            return
        }
        result+=JsonArray(listOf(JsonPrimitive(kind),row))
    }
    for(item in library)add("library",Json.encodeToJsonElement(LibraryItem.serializer(),item).jsonObject)
    for(item in watched)add("watched",Json.encodeToJsonElement(WatchedItem.serializer(),item).jsonObject)
    for(item in progress)add("progress",Json.encodeToJsonElement(WatchProgressEntry.serializer(),item).jsonObject)
    return CinemaCopy(result,skipped)
}

internal fun snapshotFor(slot:Int):CinemaCopy {
    check(ProfileRepository.activeProfileId==slot)
    val library=LibraryRepository.cinemaEntries(slot)
    val watched=WatchedRepository.cinemaEntries(slot)
    val progress=WatchProgressRepository.cinemaEntries(slot)
    check(ProfileRepository.activeProfileId==slot)
    return cinemaCopy(library,watched,progress)
}

internal suspend fun uploadCinema(client:FriendClient,source:String,copy:CinemaCopy,show:(Int,Int)->Unit){
    val chunks=withContext(Dispatchers.Default){copy.pages()}
    val hashes=chunks.map(::fingerprint)
    for((i,part) in chunks.withIndex()){
        show(i,chunks.size)
        val ack=client.call("f-cinema-write"){
            put("source",source);put("part",i);put("pages",chunks.size);put("payload",part)
        }
        check(ack.str("stamp")==hashes[i])
    }
    val checkSum=fingerprint(hashes.joinToString(""))
    val result=client.call("f-cinema-commit"){
        put("source",source);put("pages",chunks.size);put("stamp",checkSum)
    }
    check(result.str("stamp")==checkSum)
    val verified=client.call("f-cinema-info")["archive"] as? JsonObject
    check(verified?.str("source")==source && verified.str("stamp")==checkSum)
    show(chunks.size,chunks.size)
}

internal suspend fun restoreCinema(client:FriendClient,slot:Int,valid:()->Boolean):Boolean{
    val archive=client.call("f-cinema-info")["archive"] as? JsonObject ?:return false
    val hashes=mutableListOf<String>()
    val library=mutableListOf<LibraryItem>()
    val watched=mutableListOf<WatchedItem>()
    val progress=mutableListOf<WatchProgressEntry>()
    val pages=archive.str("pages").toInt()
    require(pages in 1..128)
    repeat(pages){part->
        check(valid())
        val response=client.call("f-cinema-read"){put("part",part)}
        val raw=response.str("payload")
        val hash=fingerprint(raw)
        check(response.str("stamp")==hash)
        hashes+=hash
        for(row in Json.parseToJsonElement(raw).jsonArray){
            val kind=row.jsonArray[0].jsonPrimitive.content
            val obj=row.jsonArray[1].jsonObject
            require(obj.keys.all{it in fields})
            when(kind){
                "library"->library+=Json.decodeFromJsonElement(LibraryItem.serializer(),obj)
                "watched"->watched+=Json.decodeFromJsonElement(WatchedItem.serializer(),obj)
                "progress"->progress+=Json.decodeFromJsonElement(WatchProgressEntry.serializer(),obj)
                else->error("Version de copie non reconnue.")
            }
        }
    }
    check(archive.str("stamp")==fingerprint(hashes.joinToString("")))
    check(valid() && ProfileRepository.activeProfileId==slot)
    // The target is a separate local Google profile. Existing items and newer resumes win.
    LibraryRepository.addCinemaEntries(slot,library)
    val known=WatchedRepository.cinemaEntries(slot).map{listOf(it.id,it.type,it.season,it.episode)}.toSet()
    val missing=watched.filter{listOf(it.id,it.type,it.season,it.episode) !in known}
    if(missing.isNotEmpty())WatchedRepository.markWatchedLocally(missing)
    if(progress.isNotEmpty())WatchProgressRepository.applyExternalProgress(progress)
    return true
}

