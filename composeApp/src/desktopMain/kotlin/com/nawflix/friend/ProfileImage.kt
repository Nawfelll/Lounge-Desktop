package com.nawflix.friend

import androidx.compose.ui.graphics.toArgb
import java.awt.*
import java.awt.geom.Ellipse2D
import java.awt.geom.RoundRectangle2D
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import javax.imageio.ImageIO
import kotlinx.coroutines.*
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import kotlin.math.roundToInt

// Only these public fields make it onto a shareable card.
internal data class ProfileArt(
    val name:String,val address:String,val avatar:String,val url:String?,
    val banner:String,val ornament:String,val films:List<String>,val ids:List<String> = emptyList()
)

private fun artwork(data:ByteArray):BufferedImage? {
    ImageIO.read(data.inputStream())?.let{return it}
    return Image.makeFromEncoded(data).use{source->
        source.encodeToData(EncodedImageFormat.PNG)?.use{ImageIO.read(it.bytes.inputStream())}
    }
}

private fun resource(path:String):BufferedImage? =
    FriendClient::class.java.getResourceAsStream("/friend/"+path)?.use{artwork(it.readBytes())}

internal fun remoteArt(value:String):BufferedImage? {
    val url=URL(value)
    require(url.protocol=="https" && url.port==-1 && url.userInfo==null &&
        (url.host in trustedHosts || url.host=="images.metahub.space"))
    val conn=url.openConnection() as HttpURLConnection
    try{
        conn.instanceFollowRedirects=false
        conn.connectTimeout=3200
        conn.readTimeout=4300
        if(conn.responseCode!=200)return null
        val limit=6*1024*1024
        val data=conn.inputStream.use{it.readNBytes(limit+1)}
        return if(data.size<=limit)artwork(data) else null
    }finally{conn.disconnect()}
}

internal fun background(id:String):BufferedImage? {
    if(id.isEmpty())return null
    if(id=="ane")return resource("ane.jpg")
    if(id in banners)return resource(id+".webp")
    hdArt[id]?.let{return resource("hd/"+it.id+".jpg")}
    val imdb=id.removePrefix("hd-")
    return if(posterUrl(imdb)!=null)remoteArt("https://images.metahub.space/background/large/$imdb/img") else null
}

private fun Graphics2D.cover(img:BufferedImage,x:Int,y:Int,w:Int,h:Int,anchor:Float){
    val ratio=maxOf(w.toFloat()/img.width,h.toFloat()/img.height)
    val width=(img.width*ratio).roundToInt()
    val height=(img.height*ratio).roundToInt()
    drawImage(img,x+(w-width)/2,y+((h-height)*anchor).roundToInt(),width,height,null)
}

private fun Graphics2D.fit(value:String,left:Int,baseline:Int,limit:Int,size:Int,bold:Boolean=true) {
    var pts=size
    var line=value
    do{
        font=Font("Segoe UI",if(bold)Font.BOLD else Font.PLAIN,pts)
        pts-=2
    }while(fontMetrics.stringWidth(line)>limit && pts>=30)
    if(fontMetrics.stringWidth(line)>limit){
        while(line.isNotEmpty() && fontMetrics.stringWidth(line+"…")>limit)line=line.dropLast(1)
        line=line.dropLastWhile{it.isHighSurrogate()}+"…"
    }
    drawString(line,left,baseline)
}

private val logoCache=object:LinkedHashMap<String,BufferedImage>(16,.75f,true){
    override fun removeEldestEntry(eldest:MutableMap.MutableEntry<String,BufferedImage>?)=size>18
}

// Match the film marks displayed in Lounge, without taking a screenshot of the GPU canvas.
internal fun filmLogo(id:String):BufferedImage? {
    if(posterUrl(id)==null)return null
    synchronized(logoCache){logoCache[id]?.let{return it}}
    val image=runCatching{remoteArt("https://images.metahub.space/logo/medium/$id/img")}.getOrNull()?:return null
    if(image.width<8 || image.height<8)return null
    synchronized(logoCache){logoCache[id]=image}
    return image
}

internal fun profileImage(key:ProfileArt,logos:Map<String,BufferedImage?> = emptyMap()):ByteArray {
    val canvas=BufferedImage(1600,800,BufferedImage.TYPE_INT_ARGB)
    val g=canvas.createGraphics()
    val pink=Color(0xF9CCDE)
    val frame=frameTint(key.ornament)?.let{Color(it.toArgb(),true)}
    try{
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON)
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BICUBIC)
        g.clip=RoundRectangle2D.Float(0f,0f,1600f,800f,92f,92f)
        g.paint=GradientPaint(190f,490f,Color(0x16131F),1460f,0f,Color(0x75445B))
        g.fillRect(0,0,1600,800)
        val backdrop=runCatching{background(key.banner)}.getOrNull()
        backdrop?.let{g.cover(it,0,0,1600,800,when(key.banner){"hd-tt5687612"->.08f;"hd-tt0066207"->.215f;else->.36f})}
        g.paint=GradientPaint(0f,0f,Color(9,8,15,222),1510f,0f,Color(9,8,15,20))
        g.fillRect(0,0,1600,800)
        g.paint=GradientPaint(0f,110f,Color(5,4,8,0),0f,800f,Color(5,4,8,244))
        g.fillRect(0,0,1600,800)
        resource("lounge-wordmark.png")?.let{g.drawImage(it,97,651,256,70,null)}
        val crop=loungePortraits.find{it.key==key.avatar}
        val face=runCatching{
            when{
                crop!=null->if(crop.film==key.banner)backdrop else background(crop.film)
                key.url!=null->remoteArt(key.url)
                else->null
            }
        }.getOrNull()
        val clip=g.clip
        g.clip=Ellipse2D.Float(108f,276f,248f,248f)
        g.color=Color(0x40303F)
        g.fillRect(108,276,248,248)
        if(face!=null && crop!=null){
            val w=248*crop.width
            val h=w*9f/16f
            g.drawImage(face,(232-crop.x*w).roundToInt(),(400-crop.y*h).roundToInt(),w.roundToInt(),h.roundToInt(),null)
        }else if(face!=null)g.cover(face,108,276,248,248,.25f)
        else{
            val initial=key.name.take(1).dropLastWhile{it.isHighSurrogate()}.uppercase()
            g.color=pink
            g.font=Font("Segoe UI",Font.BOLD,116)
            g.drawString(initial,232-g.fontMetrics.stringWidth(initial)/2,439)
        }
        g.clip=clip
        g.color=frame?:pink
        g.stroke=BasicStroke(6f)
        g.drawOval(108,276,248,248)
        g.color=Color.WHITE
        g.fit(key.name,408,405,1080,99)
        g.color=pink
        g.fit(key.address,412,474,1080,46,false)
        val choices=key.films.take(3)
        if(choices.isNotEmpty()){
            g.color=Color(255,255,255,72)
            g.stroke=BasicStroke(2f)
            g.drawLine(104,586,1496,586)
            g.drawLine(414,643,414,729)
            val width=1060/choices.size
            for((index,title) in choices.withIndex()){
                val logo=key.ids.getOrNull(index)?.let{logos[it]}
                val mid=456+index*width+width/2
                if(logo!=null){
                    val k=minOf((width-46f)/logo.width,128f/logo.height,454f/logo.width)
                    val w=(logo.width*k).roundToInt()
                    val h=(logo.height*k).roundToInt()
                    g.drawImage(logo,mid-w/2,686-h/2,w,h,null)
                }else{
                    g.color=Color.WHITE
                    g.font=Font("Segoe UI",Font.BOLD,42)
                    val margin=minOf(width-42,g.fontMetrics.stringWidth(title))/2
                    g.fit(title,mid-margin,699,width-42,42)
                }
            }
        }
        if(frame!=null){
            g.paint=GradientPaint(0f,40f,frame,500f,760f,Color.WHITE,true)
            g.stroke=BasicStroke(6f)
            g.drawRoundRect(4,4,1592,792,85,85)
            for(i in 0..2){
                val x=1350+64*i
                val r=if(i==1)31 else 15
                g.fillPolygon(intArrayOf(x-r,x,x+r,x),intArrayOf(108,108-r,108,108+r),4)
            }
        }
        val out=ByteArrayOutputStream()
        check(ImageIO.write(canvas,"png",out))
        return out.toByteArray()
    }finally{g.dispose();canvas.flush()}
}

internal suspend fun saveProfileImage(image:ByteArray,folder:File=File(System.getProperty("user.home"),"Downloads/Lounge")) =
    withContext(Dispatchers.IO){saveCardBytes(image,"Profil",folder)}

