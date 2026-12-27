package com.nuvio.app.core.diagnostics

import java.io.File
import java.time.Instant

// No exception messages, user paths, titles, IDs, queries or request data.
internal object LocalCrashReport {
    internal fun describe(cause:Throwable):String=buildString{
        appendLine(Instant.now().toString())
        var error:Throwable?=cause
        repeat(5){
            val current=error ?: return@buildString
            appendLine(current.javaClass.name)
            current.stackTrace.take(32).forEach{ frame ->
                appendLine("  ${frame.className}.${frame.methodName}:${frame.lineNumber}")
            }
            error=current.cause
        }
    }

    @Synchronized private fun record(error:Throwable){
        val root=System.getenv("LOCALAPPDATA") ?: return
        val folder=File(root,"Nawflix/diagnostics")
        folder.mkdirs()
        val out=File(folder,"erreurs.log")
        if(out.length()>128*1024)out.writeText("")
        out.appendText(describe(error))
    }

    fun install(){
        val chain=Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread,error ->
            runCatching { record(error) }
            if(chain!=null)chain.uncaughtException(thread,error) else error.printStackTrace()
        }
    }
}
