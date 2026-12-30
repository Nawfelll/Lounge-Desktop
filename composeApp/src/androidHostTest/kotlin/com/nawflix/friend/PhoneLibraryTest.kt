package com.nawflix.friend

import com.nuvio.app.features.library.LibraryItem
import com.nuvio.app.features.watchprogress.WatchProgressEntry
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import kotlin.test.*

class PhoneLibraryTest {
    private class Memory(var copy:ShelfCopy=ShelfCopy()):ShelfStore {
        override suspend fun read(profile:Int)=copy
        override suspend fun apply(profile:Int,change:ShelfChange){
            copy=ShelfCopy(copy.saved-change.drop.saved.keys+change.add.saved,copy.positions-change.drop.positions.keys+change.add.positions,
                copy.seen-change.drop.seen.keys+change.add.seen)
        }
    }
    private fun info(version:String)=buildJsonObject{put("owner","o".repeat(64));put("slot",2);putJsonObject("head"){put("version",version)}}
    private fun episode(at:Long,date:Long)=WatchProgressEntry("series","tt5","series","tt5:1:2","Série",seasonNumber=1,episodeNumber=2,
        lastPositionMs=at,durationMs=1000000,lastUpdatedEpochMs=date,lastSourceUrl="https://private.example/token")
    private fun pc(vararg ids:String,position:WatchProgressEntry?=null)=PcShelf(
        ids.map{Json.encodeToJsonElement(LibraryItem(it,"movie","PC $it",savedAtEpochMs=10)).jsonObject},
        listOfNotNull(position?.let{Json.encodeToJsonElement(it).jsonObject}),emptyList())

    @Test fun aNewPhoneTakesThePcLibraryAndSendsNothing():Unit=runBlocking{
        val phone=Memory();var marker:ShelfMarker?=null;val sent=mutableListOf<JsonObject>()
        mirrorShelf(2,marker,phone,100000,{true},info("v1"),{pc("tt1","tt2","file:abc",position=episode(300000,500))},{sent+=it},{marker=it})
        assertEquals(setOf("movie/tt1","movie/tt2"),phone.copy.saved.keys)
        assertEquals(300000L,phone.copy.positions.getValue("tt5_s1e2").lastPositionMs)
        assertNull(phone.copy.positions.getValue("tt5_s1e2").lastSourceUrl)
        assertTrue(sent.isEmpty())
        assertNotNull(marker)
    }
    @Test fun aPositionOfThePhoneGoesToThePcWithoutItsAddress():Unit=runBlocking{
        val phone=Memory();var marker:ShelfMarker?=null;val sent=mutableListOf<JsonObject>()
        suspend fun round(version:String,now:Long,archive:PcShelf)=
            mirrorShelf(2,marker,phone,now,{true},info(version),{archive},{sent+=it},{marker=ShelfMarker.read(it.text())})
        round("v1",100000,pc(position=episode(300000,500)))
        phone.copy=ShelfCopy(positions=mapOf("tt5_s1e2" to episode(800000,200000)))
        round("v1",215000,pc())
        val value=sent.single().getValue("value").jsonObject
        assertEquals("800000",value.str("lastPositionMs"));assertEquals("tt5:1:2",value.str("videoId"))
        assertFalse(sent.toString().contains("private"))
        sent.clear();round("v1",400000,pc());assertTrue(sent.isEmpty())
        // The PC went further since: the phone follows.
        round("v2",500000,pc(position=episode(900000,450000)))
        assertEquals(900000L,phone.copy.positions.getValue("tt5_s1e2").lastPositionMs)
        assertTrue(sent.isEmpty())
    }
    @Test fun anEmptyArchiveNeverEmptiesThePhone():Unit=runBlocking{
        val phone=Memory();var marker:ShelfMarker?=null
        mirrorShelf(2,marker,phone,100000,{true},info("v1"),{pc("tt1")},{},{marker=it})
        mirrorShelf(2,marker,phone,200000,{true},info("v2"),{pc()},{},{marker=it})
        assertEquals(setOf("movie/tt1"),phone.copy.saved.keys)
    }
    @Test fun aRemovalOnThePhoneIsSentOnce():Unit=runBlocking{
        val phone=Memory();var marker:ShelfMarker?=null;val sent=mutableListOf<JsonObject>()
        mirrorShelf(2,marker,phone,100000,{true},info("v1"),{pc("tt1","tt2")},{sent+=it},{marker=it})
        phone.copy=ShelfCopy(phone.copy.saved-"movie/tt1")
        repeat(2){mirrorShelf(2,marker,phone,200000,{true},info("v1"),{pc("tt1","tt2")},{sent+=it},{marker=it})}
        val value=sent.single().getValue("value").jsonObject
        assertEquals("tt1",value.str("id"));assertTrue(value.flag("removed"))
        assertEquals(setOf("movie/tt2"),phone.copy.saved.keys)
    }
}
