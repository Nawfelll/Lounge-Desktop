package com.nawflix.friend

import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.*
import kotlinx.coroutines.*

internal data class IntroFrame(val seat:Path,val lettering:Path)
internal fun introTrack():List<IntroFrame> {
    fun path(data:String)=if(data.isBlank())Path() else PathParser().parsePathString(data).toPath()
    return checkNotNull(FriendClient::class.java.getResourceAsStream("/friend/lounge-intro.paths"))
        .bufferedReader().useLines{lines->lines.map{raw->
            IntroFrame(path(raw.substringBefore('|')).apply{fillType=PathFillType.EvenOdd},path(raw.substringAfter('|')))
        }.toList()}
}

@Composable
internal fun FirstLoungeVisit(modifier:Modifier,done:()->Unit){
    var track by remember{mutableStateOf(emptyList<IntroFrame>())}
    var index by remember{mutableIntStateOf(0)}
    val finish by rememberUpdatedState(done)
    LaunchedEffect(Unit){
        try{
            track=withContext(Dispatchers.Default){introTrack()}
            val start=withFrameNanos{it}
            while(index<track.size){
                index=withFrameNanos{((it-start)*60L/1000000000L).toInt()}
            }
        }catch(e:CancellationException){throw e}
        catch(_:Exception){/* Optional artwork must never block access. */}
        finish()
    }
    Canvas(modifier.background(Color(0xFF08090C))
        .semantics{contentDescription="Bienvenue dans Lounge"}
        .clickable(interactionSource=remember{MutableInteractionSource()},indication=null,
            role=Role.Button,onClickLabel="Passer l’animation",onClick=done)){
        val frame=track.getOrNull(index)?:return@Canvas
        val ratio=minOf(size.width/(if(size.width<900f)510f else 750f),size.height/320f)
        val ink=Color(0xFFF8CFDF)
        translate(center.x,center.y){scale(ratio,ratio,Offset.Zero){translate(-135f,-37f){
            drawPath(frame.seat,ink)
            drawPath(frame.lettering,ink,style=Stroke(9.6f,cap=StrokeCap.Round,join=StrokeJoin.Round))
        }}}
    }
}

