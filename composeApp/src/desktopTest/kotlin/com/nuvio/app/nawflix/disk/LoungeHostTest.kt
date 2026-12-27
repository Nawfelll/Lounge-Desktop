package com.nuvio.app.nawflix.disk

import com.nuvio.app.features.servers.ServerMediaKind
import java.net.*
import java.nio.file.Files
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.util.Base64
import kotlin.test.*
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.tls.HandshakeCertificates

class LoungeHostTest {
    @Test fun slices() {
        assertEquals(20L..99L,byteSlice("bytes=20-",100))
        assertEquals(98L..99L,byteSlice("bytes=-2",100))
        assertEquals(0L..99L,byteSlice("bytes=0-1024",100))
        listOf("bytes=9-3","bytes=-0","bytes=-","bytes=100-","bytes=4-9,11-12","bytes=9223372036854775808-").forEach {
            assertNull(byteSlice(it,100))
        }
    }

    @Test fun pairedPlaybackAndRevocation() {
        val root = Files.createTempDirectory("lounge-test").toRealPath()
        val media = Files.createDirectory(root.resolve("films"))
        val movie = Files.writeString(media.resolve("Moka.mp4"),"0123456789")
        Files.writeString(media.resolve("Moka.fr.srt"),"test")
        Files.writeString(root.resolve("private.mp4"),"private")
        Files.writeString(media.resolve("Other.txt"),"unrelated")
        val item = DiskFile("Moka.mp4",10,0,ServerMediaKind.MOVIE,"Moka")
        val library = DiskIndex(files=listOf(item,item.copy(path="../private.mp4"),item.copy(path="Other.txt")))
        val cinema = SharedCinema.build(listOf(SharedRoot("shared",media.toFile(),library)))
        val index = Json.decodeFromString<CinemaIndex>(cinema.bytes.decodeToString())
        assertEquals(1,index.library.files.size)
        assertFalse(cinema.bytes.decodeToString().contains(root.fileName.toString()))
        assertEquals(2,cinema.assets.size)
        val video = "media/" + index.library.files.single().path.substringBefore('/')
        val sub = "media/" + index.captions.values.single().single().substringBefore('/')
        val ip = InetAddress.getByName("127.0.0.1")
        val port = ServerSocket(0,1,ip).use { it.localPort }
        val host = LoungeHost(root,port,ip)
        host.start()
        val cert = DatagramSocket().use {
            it.soTimeout = 4000
            val q = "LOUNGE/1 DISCOVER".toByteArray()
            it.send(DatagramPacket(q,q.size,ip,port))
            val p = DatagramPacket(ByteArray(1600),1600)
            it.receive(p)
            val der = Base64.getDecoder().decode(String(p.data,0,p.length).removePrefix("LOUNGE/1 "))
            CertificateFactory.getInstance("X.509").generateCertificate(der.inputStream()) as X509Certificate
        }
        val trust = HandshakeCertificates.Builder().addTrustedCertificate(cert).build()
        val client = OkHttpClient.Builder().proxy(Proxy.NO_PROXY).sslSocketFactory(trust.sslSocketFactory(),trust.trustManager)
            .hostnameVerifier { _, session -> session.peerCertificates.first() == cert }.build()
        fun get(path: String, code: Int, range: String? = null, head: Boolean = false, token: String = "a".repeat(64)): String {
            val b = Request.Builder().url("https://127.0.0.1:$port/$path").header("Authorization","Bearer $token")
            if (range!=null) b.header("Range",range)
            if (head) b.head()
            return client.newCall(b.build()).execute().use {
                assertEquals(code,it.code)
                if (head) assertEquals("10",it.header("Content-Length"))
                it.body!!.string()
            }
        }
        host.use {
            host.cinema.value = cinema
            get("index",401)
            get("pair",403)
            host.pairing(true)
            assertEquals(6,get("pair",202).length)
            get("pair",403,token="b".repeat(64))
            get(video,401)
            host.approve(host.request.value!!)
            get("pair",204)
            assertEquals(cinema.bytes.decodeToString(),get("index",200))
            get(video,200,head=true)
            assertEquals("0123456789",get(video,200))
            assertEquals("345",get(video,206,"bytes=3-5"))
            assertEquals("89",get(video,206,"bytes=-2"))
            get(video,416,"bytes=10-")
            assertEquals("test",get(sub,200))
            get("media/private.mp4",404)
            get("index",401,token="b".repeat(64))
            host.cinema.value = SharedCinema.empty
            get(video,404)
        }
        LoungeHost(root,port,ip).use {
            it.start()
            get("index",200)
            it.revoke(it.known.value.single())
            get("index",401)
        }
        assertEquals("0123456789",Files.readString(movie))
        assertEquals("unrelated",Files.readString(media.resolve("Other.txt")))
    }
}
