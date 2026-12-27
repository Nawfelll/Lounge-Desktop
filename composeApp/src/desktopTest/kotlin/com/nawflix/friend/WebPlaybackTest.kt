package com.nawflix.friend
import kotlin.test.*
import kotlinx.serialization.json.*
class WebPlaybackTest {
    @Test fun archiveUsesTheSerializedKotlinFieldNames(){
        val profile=com.nuvio.app.features.profiles.ProfilePushPayload(1,"Test","#123456")
        val item=buildJsonObject{put("id","tt1234567");put("type","movie");put("name","Test")}
        val library=buildJsonObject{put("items",buildJsonArray{add(item)})}
        val snapshot=PlaybackArchive(1,profile,true,mapOf("nuvio_library" to mapOf("library_1" to library.toString())))
        val roundtrip=PlaybackArchive.unpack(snapshot.pack())
        val wire=Json.encodeToJsonElement(PlaybackArchive.serializer(),roundtrip).jsonObject
        assertEquals(1,wire.getValue("profile").jsonObject.getValue("profile_index").jsonPrimitive.int)
        assertEquals(library.toString(),roundtrip.data.getValue("nuvio_library").getValue("library_1"))
    }

    @Test fun scopedChangesKeepEpisodeAndUseServerClock(){
        val response=Json.parseToJsonElement("""{"owner":"a","slot":2,"records":[
        {"sequence":11,"updated":999,"kind":"shelf","value":{"type":"movie","id":"tt1","name":"Film","removed":true}},
        {"sequence":12,"updated":1000,"kind":"progress","value":{"type":"series","id":"tt2","videoId":"tt2:1:4","seasonNumber":1,"episodeNumber":4,"lastPositionMs":3456,"durationMs":5678,"name":"Test","lastSourceUrl":"private"}},
        {"sequence":13,"updated":1001,"kind":"progress","value":{"type":"movie","id":"tt3","lastPositionMs":100,"durationMs":0,"name":"Invalid"}}
        ]}""").jsonObject
        val page=decodeBrowserEdits(response,"a",2,10)
        assertEquals(13L,page.cursor)
        assertTrue(page.shelf.single().second)
        assertEquals(999L,page.shelf.single().first.savedAtEpochMs)
        val p=page.progress.single()
        assertEquals("tt2:1:4",p.videoId)
        assertEquals(4,p.episodeNumber)
        assertEquals(1000L,p.lastUpdatedEpochMs)
        assertNull(p.lastSourceUrl)
        assertFails{decodeBrowserEdits(response,"b",2,10)}
        assertFails{decodeBrowserEdits(response,"a",1,10)}
        assertFails{decodeBrowserEdits(response,"a",2,12)}
    }
}
