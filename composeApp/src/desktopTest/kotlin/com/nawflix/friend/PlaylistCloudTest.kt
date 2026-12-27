package com.nawflix.friend

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import org.junit.Test
import org.junit.Assert.*
import org.junit.Assume.assumeTrue

class PlaylistCloudTest {
    private fun list(name:String,vararg entries:String)=buildJsonArray{
        add(buildJsonObject{
            put("id","one");put("name",name);put("discovery",false)
            put("items",buildJsonArray{
                for(id in entries)add(buildJsonObject{put("id",id);put("name",id);put("type","series")})
            })
        })
    }
    @Test fun offlineEditKeepsTheOtherScreensChanges(){
        val base=list("Soirée","Dark","Sherlock")
        val merged=mergeLists(base,list("Weekend","Dark"),list("Soirée","Dark","Sherlock","Lost"))
        assertEquals(list("Weekend","Dark","Lost"),merged)
        assertEquals(JsonArray(emptyList()),mergeLists(base,JsonArray(emptyList()),base))
    }
    @Test fun authenticatedRoundTrip(){
        assumeTrue(System.getenv("FIXTURE_PORT")!=null)
        val client=FriendClient(friendDomain,"b".repeat(64),{true},com.nuvio.app.features.party.PartyRepository)
        runBlocking{
            suspend fun exchange(copy:ListCopy)=mirrorLists(copy){action,body->client.call(action,body)}
            val archive=list("Soirée","Dark").toString()
            val pc=exchange(ListCopy(archive,restoredMarker(archive)))
            assertTrue(pc.raw.contains("Dark"))
            val tv=exchange(ListCopy("[]",null))
            assertEquals(pc.marker,tv.marker)
            val laptop=exchange(pc.copy(raw=list("Weekend","Dark","Lost").toString()))
            val television=exchange(tv.copy(raw=list("Soirée","Sherlock","Dark").toString()))
            val result=exchange(laptop)
            assertEquals("Weekend",Json.parseToJsonElement(result.raw).jsonArray.first().jsonObject.str("name"))
            assertTrue(result.raw.contains("Sherlock")&&result.raw.contains("Lost"))
            val empty=exchange(television.copy(raw="[]"))
            assertEquals("[]",exchange(result).raw)
            assertEquals("[]",exchange(ListCopy(pc.raw,restoredMarker(pc.raw))).raw)
            assertEquals(empty,exchange(empty))
        }
    }
}
