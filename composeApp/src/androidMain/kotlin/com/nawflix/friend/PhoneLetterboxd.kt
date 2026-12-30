package com.nawflix.friend

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import com.nuvio.app.nawflix.lbSection
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.util.zip.ZipFile

private const val maxText=16*1024*1024
private const val maxExport=64*1024*1024

/** At most [limit] bytes: a longer stream is refused, never cut. */
private fun InputStream.bounded(limit:Int,write:(ByteArray,Int)->Unit):Int{
    val buffer=ByteArray(16384)
    var total=0
    while(true){
        val count=read(buffer)
        if(count<0)return total
        total+=count
        require(total<=limit)
        write(buffer,count)
    }
}

private fun InputStream.text(limit:Int):ByteArray=ByteArrayOutputStream().also{out->bounded(limit){bytes,count->out.write(bytes,0,count)}}.toByteArray()

/** Same reading and limits as the PC. Android renames a second download « watched (1).csv ». */
internal fun readLetterboxd(name:String,file:File):Map<String,String>{
    val zipped=file.inputStream().use{it.read()=='P'.code && it.read()=='K'.code}
    if(!zipped)return mapOf(name.replace(Regex(" ?\\(\\d+\\)(?=\\.csv$)",RegexOption.IGNORE_CASE),"") to file.inputStream().use{it.text(maxText)}.toString(Charsets.UTF_8))
    return ZipFile(file).use{zip->
        var remaining=maxText
        val files=linkedMapOf<String,String>()
        require(zip.size()<=10000)
        for(entry in zip.entries().asSequence()){
            if(lbSection(entry.name)==null)continue
            require(files.size<500 && entry.name !in files)
            val raw=zip.getInputStream(entry).use{it.text(remaining)}
            remaining-=raw.size
            files[entry.name]=raw.toString(Charsets.UTF_8)
        }
        files
    }
}

internal object PhoneLetterboxd {
    private var open:(()->Unit)?=null
    private var answer:CompletableDeferred<Uri?>?=null

    @Composable
    fun Host(){
        val launcher=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){uri->answer?.complete(uri)}
        DisposableEffect(launcher){
            val mine={launcher.launch(arrayOf("*/*"))}
            open=mine
            onDispose{if(open===mine)open=null}
        }
    }

    suspend fun pick(context:Context):Map<String,String>{
        val uri=withContext(Dispatchers.Main.immediate){
            val waiting=CompletableDeferred<Uri?>()
            answer?.complete(null)
            answer=waiting
            val launch=open?:return@withContext null
            launch()
            waiting.await()
        }?:return emptyMap()
        return withContext(Dispatchers.IO){
            val resolver=context.contentResolver
            val name=resolver.query(uri,arrayOf(OpenableColumns.DISPLAY_NAME),null,null,null)?.use{if(it.moveToFirst())it.getString(0) else null}.orEmpty()
            val copy=File.createTempFile("letterboxd",null,context.cacheDir)
            try{
                requireNotNull(resolver.openInputStream(uri)).use{input->copy.outputStream().use{out->input.bounded(maxExport){bytes,count->out.write(bytes,0,count)}}}
                readLetterboxd(name,copy)
            }finally{copy.delete()}
        }
    }
}
