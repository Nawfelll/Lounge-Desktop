package com.nawflix.friend

import java.awt.*
import java.awt.geom.RoundRectangle2D
import java.awt.image.BufferedImage
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardOpenOption
import javax.imageio.ImageIO
import kotlinx.coroutines.*

internal data class PrintCard(val title:String,val sub:String,val line:String,val note:String,val art:String,val code:String,val film:String="",val rendered:ByteArray?=null)
internal typealias CardWriter=suspend (PrintCard,String)->String

// A bounded software canvas. No GPU readback or native file dialog is needed.
private fun renderCard(card:PrintCard):BufferedImage{
    if(card.code.isBlank())return rewindImage(card)
    val canvas=BufferedImage(1650,660,BufferedImage.TYPE_INT_RGB)
    val g=canvas.createGraphics()
    try{
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON)
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BICUBIC)
        val ink=Color(0x17121c)
        val blush=Color(0xffdae5)
        val ticket=card.code.isNotBlank()
        g.color=ink;g.fillRect(0,0,1650,660)
        val still=card.art.takeIf{"hd-"+it in hdArt} ?: ""
        val poster=if(ticket)posterUrl(card.art)?.let{runCatching{remoteArt(it)}.getOrNull()} else null
        val image=poster?:FriendClient::class.java.getResourceAsStream("/friend/hd/"+still+".jpg")?.use{ImageIO.read(it)}
        if(image!=null){
            try{
                g.clip=RoundRectangle2D.Double(26.0,26.0,1598.0,608.0,40.0,40.0)
                if(poster!=null){
                    // Fit the whole poster including the small type at the top and bottom.
                    g.paint=GradientPaint(26f,26f,Color(0x392937),540f,650f,Color(0x17121c))
                    g.fillRect(26,26,535,608)
                    val scale=minOf(493.0/poster.width,608.0/poster.height)
                    val w=(poster.width*scale).toInt()
                    val h=(poster.height*scale).toInt()
                    g.drawImage(poster,280-w/2,330-h/2,w,h,null)
                }else{
                    val width=if(ticket)1081 else 1598
                    val height=width*image.height/image.width.coerceAtLeast(1)
                    g.drawImage(image,if(!ticket || still=="tt0816692")26 else -248,330-height/2,width,height,null)
                }
                g.clip=null
            }finally{image.flush()}
        }
        if(image==null){
            g.paint=GradientPaint(26f,26f,Color(0x563551),525f,660f,Color(0x141425))
            g.fillRoundRect(26,26,1598,608,40,40)
            g.color=blush;g.font=Font("Segoe UI",Font.BOLD,69);g.drawString("Lounge",141,350)
        }
        if(ticket){
            g.color=blush;g.fillRoundRect(535,26,1089,608,40,40)
            g.color=Color(0x9a7784);g.stroke=BasicStroke(2f,BasicStroke.CAP_BUTT,BasicStroke.JOIN_MITER,1f,floatArrayOf(10f,9f),0f)
            g.drawLine(607,423,1552,423)
            g.color=ink
            for(x in listOf(535,1624))g.fillOval(x-25,398,50,50)
        }else{
            g.paint=GradientPaint(26f,26f,Color(10,8,14,248),1624f,26f,Color(10,8,14,65))
            g.fillRoundRect(26,26,1598,608,40,40)
        }
        val left=if(ticket)607 else 100
        val width=1545-left
        val main=if(ticket)ink else blush
        val text=if(ticket)Color(0x614250) else Color.WHITE
        fun line(raw:String,y:Int,size:Int,color:Color,bold:Boolean=true){
            var n=size
            val style=if(bold)Font.BOLD else Font.PLAIN
            g.font=Font("Segoe UI",style,n)
            while(n>23 && g.fontMetrics.stringWidth(raw)>width){n-=2;g.font=g.font.deriveFont(n.toFloat())}
            var label=raw
            if(g.fontMetrics.stringWidth(label)>width){
                while(label.isNotEmpty() && g.fontMetrics.stringWidth(label+"…")>width)label=label.dropLast(1)
                label=label.dropLastWhile{it.isHighSurrogate()}+"…"
            }
            g.color=color;g.drawString(label,left,y)
        }
        line(if(ticket)"Lounge     /     Billet" else "Lounge     /     Rewind",120,39,main)
        if(ticket){g.font=Font("Consolas",Font.BOLD,29);g.drawString("N° "+card.code,1345,119)}
        line(card.title,260,76,main)
        line(card.sub,348,42,text)
        line(card.line,509,34,main)
        line(card.note,565,29,text,false)
    }finally{g.dispose()}
    return canvas
}

internal fun renderBytes(card:PrintCard):ByteArray{
    val bitmap=renderCard(card)
    try{
        val out=java.io.ByteArrayOutputStream()
        check(ImageIO.write(bitmap,"png",out))
        return out.toByteArray()
    }finally{bitmap.flush()}
}

internal suspend fun exportCard(card:PrintCard,name:String,folder:File):File=withContext(Dispatchers.IO){
    saveCardBytes(card.rendered?:renderBytes(card),name,folder)
}

internal fun saveCardBytes(bytes:ByteArray,name:String,folder:File):File{
    require(name.matches(Regex("[A-Za-z0-9-]{1,80}")))
    Files.createDirectories(folder.toPath())
    for(index in 0..999){
        val suffix=if(index==0)"" else " ($index)"
        val file=File(folder,"Lounge-$name$suffix.png")
        try{
            Files.newOutputStream(file.toPath(),StandardOpenOption.CREATE_NEW,StandardOpenOption.WRITE).use{it.write(bytes)}
            return file
        }catch(_:java.nio.file.FileAlreadyExistsException){continue}
    }
    error("Aucun nom disponible")
}

internal val defaultCardWriter:CardWriter={card,name->
    val file=exportCard(card,name,File(System.getProperty("user.home"),"Downloads/Lounge"))
    "Image enregistrée dans Téléchargements / Lounge · "+file.name
}
