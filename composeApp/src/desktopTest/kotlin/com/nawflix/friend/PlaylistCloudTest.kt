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
    @Test fun theNewOrderOfOneScreenReachesTheOthers(){
        val base=list("Soirée","A","B","C")
        val moved=list("Soirée","C","A","B")
        assertEquals(moved,mergeLists(base,base,moved))
        assertEquals(moved,mergeLists(base,moved,base))
        // Added at the top here, or there.
        assertEquals(list("Soirée","N","A","B","C"),mergeLists(base,list("Soirée","N","A","B","C"),base))
        assertEquals(list("Soirée","N","A","B","C"),mergeLists(base,base,list("Soirée","N","A","B","C")))
        // Moved here while another screen adds and removes.
        assertEquals(list("Soirée","C","A","N"),mergeLists(base,moved,list("Soirée","A","C","N")))
        // Added here while another screen moves.
        assertEquals(list("Soirée","C","A","B","N"),mergeLists(base,list("Soirée","A","B","C","N"),moved))
    }
    /** The server, with nothing but its last copy. */
    private class Cloud{
        var lists=JsonArray(emptyList())
        var revision=0L
        val owner="a".repeat(64)
        fun answer(action:String,body:JsonObject):JsonObject=buildJsonObject{
            put("owner",owner)
            if(action=="f-lists-save"){
                assertEquals(revision,body.getValue("base").jsonPrimitive.long)
                lists=body.getValue("lists").jsonArray
                revision++
            }else if(body.str("owner")!=owner || body.getValue("base").jsonPrimitive.long!=revision)put("lists",lists)
            put("revision",revision)
        }
    }
    @Test fun aSagaStaysASagaEvenBesideAnOlderVersion(){
        val cloud=Cloud()
        suspend fun exchange(copy:ListCopy)=mirrorLists(copy){action,body->cloud.answer(action,buildJsonObject(body))}
        fun saga(raw:String)=Json.parseToJsonElement(raw).jsonArray.single().jsonObject["ordered"]
        val raw=JsonArray(list("Saga","IV","V").map{JsonObject(it.jsonObject+("ordered" to JsonPrimitive(true)))}).toString()
        runBlocking{
            val pc=exchange(ListCopy(raw,null))
            val tv=exchange(ListCopy("[]",null))
            assertEquals(JsonPrimitive(true),saga(tv.raw))
            // What the published versions write back.
            cloud.lists=JsonArray(cloud.lists.map{JsonObject(it.jsonObject+("ordered" to JsonNull))})
            cloud.revision++
            val after=exchange(pc)
            assertEquals(JsonPrimitive(true),saga(after.raw))
            assertEquals(JsonPrimitive(true),saga(exchange(tv).raw))
            // No endless exchange with it.
            assertEquals(2L,cloud.revision)
            assertEquals(after,exchange(after))
        }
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
