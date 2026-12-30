package com.nawflix.friend

import android.util.Base64
import com.google.gson.stream.JsonReader
import java.io.ByteArrayInputStream
import java.util.zip.GZIPInputStream
import kotlinx.coroutines.*
import kotlinx.serialization.json.*

/** What the phone reads from the PC archive: raw rows, in the PC's own format. */
internal class PcShelf(val savedRows:List<JsonObject>,val positionRows:List<JsonObject>,val seenRows:List<JsonObject>,val addons:List<String> = emptyList())

// Decode the desktop snapshot one store at a time. Never install a Windows preferences file on a phone.
internal fun decodeShelf(bytes:ByteArray,slot:Int):PcShelf{
    require(slot in 1..6)
    val fields=mapOf("nuvio_library" to "library","nuvio_watched" to "watched",
        "nuvio_watch_progress" to "watch_progress","nuvio_addons" to "installed_addon_urls")
    val kept=mutableMapOf<String,String>()
    var profile=0
    var schema=0
    val limited=object:java.io.FilterInputStream(GZIPInputStream(ByteArrayInputStream(bytes))){
        var left=48*1024*1024
        override fun read():Int=super.read().also{if(it>=0)check(--left>=0)}
        override fun read(b:ByteArray,off:Int,len:Int):Int=super.read(b,off,len).also{if(it>0){left-=it;check(left>=0)}}
    }
    JsonReader(limited.reader(Charsets.UTF_8)).use{r->
        r.beginObject()
        while(r.hasNext())when(r.nextName()){
            "schema"->schema=r.nextInt()
            "profile"->{
                r.beginObject()
                while(r.hasNext())if(r.nextName()=="profile_index")profile=r.nextInt() else r.skipValue()
                r.endObject()
            }
            "data"->{
                r.beginObject()
                while(r.hasNext()){
                    val field=fields[r.nextName()]
                    if(field==null){r.skipValue();continue}
                    r.beginObject()
                    while(r.hasNext()) {
                        val key=r.nextName()
                        when {
                            key==field+"_"+slot -> kept[field]=r.nextString()
                            else -> r.skipValue()
                        }
                    }
                    r.endObject()
                }
                r.endObject()
            }
            else->r.skipValue()
        }
        r.endObject()
        check(r.peek()==com.google.gson.stream.JsonToken.END_DOCUMENT)
    }
    check(schema==1 && profile==slot)
    fun rows(key:String,field:String="items"):JsonArray{
        val value=kept.remove(key)?.takeIf{it.isNotBlank()}?:return JsonArray(emptyList())
        val parsed=Json.parseToJsonElement(value)
        return (parsed as? JsonArray)?:((parsed as? JsonObject)?.get(field) as? JsonArray)?:JsonArray(emptyList())
    }
    fun objects(key:String,field:String="items")=rows(key,field).mapNotNull{it as? JsonObject}
    val savedRows=objects("library")
    val seenRows=objects("watched")
    val positionRows=objects("watch_progress","entries")
    val addons=rows("installed_addon_urls").mapNotNull{(it as? JsonPrimitive)?.contentOrNull}.distinct().filter{
        runCatching{val uri=java.net.URI(it);uri.scheme=="https" && !uri.host.isNullOrBlank() && uri.userInfo==null && uri.fragment==null}.getOrDefault(false)
    }
    return PcShelf(savedRows,positionRows,seenRows,addons)
}

internal suspend fun FriendClient.readShelf(known:JsonObject?=null):PcShelf?=withContext(Dispatchers.IO){
    val info=known ?: call("f-vault-info")
    val head=info["head"] as? JsonObject?:return@withContext null
    val slot=info.str("slot").toInt()
    val version=head.str("version")
    val parts=head.str("parts").toInt()
    check(parts in 1..64 && slot in 1..6)
    val encoded=StringBuilder()
    val hashes=StringBuilder()
    repeat(parts){index->
        val r=call("f-vault-read"){put("part",index);put("version",version)}
        val part=r.str("payload")
        check(part.length in 1..196608 && fingerprint(part)==r.str("stamp"))
        hashes.append(r.str("stamp"))
        encoded.append(part)
    }
    check(fingerprint(hashes.toString())==head.str("stamp"))
    val shelf=decodeShelf(Base64.decode(encoded.toString(),Base64.DEFAULT),slot)
    val current=call("f-vault-info")
    check(current.str("owner")==info.str("owner") && current.str("slot")==slot.toString() &&
        (current["head"] as? JsonObject)?.str("version")==version)
    shelf
}
