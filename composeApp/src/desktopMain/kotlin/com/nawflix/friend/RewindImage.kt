package com.nawflix.friend

import java.awt.*
import java.awt.image.BufferedImage
import kotlin.math.*

internal fun rewindImage(card:PrintCard):BufferedImage{
    val screen=BufferedImage(1650,660,BufferedImage.TYPE_INT_RGB)
    val g=screen.createGraphics()
    try {
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON)
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BICUBIC)
        val ink=Color(0x100e16)
        val rose=Color(0xf8cfdf)
        val ivory=Color(0xfffafc)
        g.paint=GradientPaint(0f,0f,ink,1630f,610f,Color(0x54304a))
        g.fillRect(0,0,1650,660)
        val photo=if(posterUrl(card.art)==null)null else runCatching{background("hd-"+card.art)}.getOrNull()
            ?:posterUrl(card.art)?.let{runCatching{remoteArt(it)}.getOrNull()}
        if(photo!=null){
            try {
                val k=max(1100.0/photo.width,660.0/photo.height)
                val width=ceil(photo.width*k).toInt()
                val height=ceil(photo.height*k).toInt()
                g.drawImage(photo,1100-width/2,((660-height)*.34).roundToInt(),width,height,null)
            }finally{photo.flush()}
        }else{
            g.stroke=BasicStroke(6f,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND)
            for(i in 0..15){
                g.color=Color(255,209,228,45+i*6)
                g.drawArc(845+i*24,-124+i*10,940-i*24,939-i*23,80,209)
            }
        }
        g.paint=LinearGradientPaint(0f,0f,1650f,0f,floatArrayOf(0f,.34f,.65f,1f),
            arrayOf(ink,Color(16,14,22,251),Color(16,14,22,65),Color(16,14,22,0)))
        g.fillRect(0,0,1650,660)
        g.paint=GradientPaint(0f,393f,Color(8,7,10,0),0f,664f,Color(8,7,10,223))
        g.fillRect(0,390,1650,270)
        fun text(input:String,x:Int,y:Int,max:Int,size:Int,color:Color,bold:Boolean=true,right:Boolean=false){
            var n=size
            val style=if(bold)Font.BOLD else Font.PLAIN
            g.font=Font("Segoe UI",style,n)
            while(n>29 && g.fontMetrics.stringWidth(input)>max){n--;g.font=g.font.deriveFont(n.toFloat())}
            var raw=input
            while(raw.length>1 && g.fontMetrics.stringWidth(raw)>max)raw=raw.dropLast(2).dropLastWhile{it.isHighSurrogate()}+"…"
            g.color=color
            g.drawString(raw,if(right)x-g.fontMetrics.stringWidth(raw) else x,y)
        }
        g.color=rose
        for(x in listOf(68,93))g.fillPolygon(intArrayOf(x+22,x,x+22),intArrayOf(70,87,104),3)
        text("Rewind",136,103,206,43,rose)
        text(card.note,363,102,575,35,ivory,false)
        text(card.sub,68,263,830,43,ivory)
        text(card.title,62,414,924,134,rose)
        text(card.line,69,579,965,36,ivory,false)
        if(photo!=null)text(card.film,1580,579,476,34,ivory,true,true)
    }finally{g.dispose()}
    return screen
}
