package com.nawflix.friend
import kotlin.test.*
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*

class ExtensionMirrorTest {
    @Test fun shareAndRemove() = runBlocking {
        val a="https://EXAMPLE.org/Case?mode=1"
        val b="https://demo.example/manifest.json"
        val m="https://example.org/Case/manifest.json?mode=1"
        assertEquals(m,manifestAddress(a))
        val owner="a".repeat(64)
        var rev=1
        val rows=linkedMapOf(b to buildJsonObject{put("url",b);put("enabled",false)})
        suspend fun run(c:ExtensionCopy)=mirrorExtensions(c){action,block->
            val body=buildJsonObject(block)
            if(action=="f-addons-save"){
                assertEquals(rev.toString(),body.str("base"))
                body.rows("changes").forEach{ rows[it.str("url")]=it };rev++
            }
            buildJsonObject{put("owner",owner);put("revision",rev);put("addons",JsonArray(rows.values.toList()))}
        }
        val pc=run(ExtensionCopy(mapOf(a to true),null))
        assertEquals(false,pc.urls[b])
        assertTrue(m in rows)
        val tv=run(ExtensionCopy(emptyMap(),null))
        assertEquals(true,tv.urls[m])
        run(tv.copy(urls=tv.urls-b))
        assertFalse(b in run(pc).urls)
        assertFalse(b in run(ExtensionCopy(mapOf(b to true),null)).urls)
        rows.clear();rev++
        val changed=run(pc.copy(marker=pc.marker!!.replace(owner,"b".repeat(64))))
        assertTrue(changed.urls.isEmpty())
        assertTrue(rows.isEmpty())
    }
}
