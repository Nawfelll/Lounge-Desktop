package com.nawflix.friend

import com.nuvio.app.nawflix.parseFilms
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class PhoneLetterboxdTest {
    private val watched="Date,Name,Year,Letterboxd URI\n2024-01-02,\"Film, un\",1999,https://example.test/a\n"

    private fun file(write:(File)->Unit)=File.createTempFile("letterboxd",null).apply{deleteOnExit();write(this)}
    private fun zip(entries:List<Pair<String,ByteArray>>)=file{target->ZipOutputStream(target.outputStream()).use{out->
        entries.forEach{(name,bytes)->out.putNextEntry(ZipEntry(name));out.write(bytes);out.closeEntry()}
    }}

    @Test
    fun aZipKeepsOnlyTheKnownFiles(){
        val export=zip(listOf("watched.csv" to watched.toByteArray(),"profile.csv" to "Email\nprivé\n".toByteArray(),"likes/films.csv" to watched.toByteArray()))
        val files=readLetterboxd("export",export)
        assertEquals(setOf("watched.csv","likes/films.csv"),files.keys)
        assertEquals(1,parseFilms(files)["watched"]?.size)
    }

    @Test
    fun aRenamedDownloadIsStillRecognised(){
        val files=readLetterboxd("watched (1).csv",file{it.writeText(watched)})
        assertEquals(setOf("watched.csv"),files.keys)
        assertEquals(1,parseFilms(files)["watched"]?.size)
    }

    @Test
    fun anOversizedEntryIsRefused(){
        val export=zip(listOf("watched.csv" to ByteArray(16*1024*1024+1)))
        assertFailsWith<IllegalArgumentException>{readLetterboxd("export.zip",export)}
    }
}
