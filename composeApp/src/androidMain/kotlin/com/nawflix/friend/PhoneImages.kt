package com.nawflix.friend

import android.content.ContentValues
import android.content.Context
import android.graphics.*
import android.os.Build
import android.provider.MediaStore
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.*
import kotlinx.coroutines.*

// The shareable cards of the PC (FriendWriter, ProfileImage, RewindImage), drawn with Android's canvas.
internal data class PrintCard(val title:String,val sub:String,val line:String,val note:String,val art:String,val code:String,val film:String="",val rendered:ByteArray?=null)
internal typealias CardWriter=suspend (PrintCard,String)->String

// Only these public fields make it onto a shareable card.
internal data class ProfileArt(
    val name:String,val address:String,val avatar:String,val url:String?,
    val banner:String,val ornament:String,val films:List<String>,val ids:List<String> = emptyList()
)

private fun rgb(value:Int)=value or (0xFF shl 24)
private fun fill(color:Int)=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply{this.color=color}
private fun stroke(color:Int,width:Float)=fill(color).apply{style=Paint.Style.STROKE;strokeWidth=width}
private fun fade(x0:Float,y0:Float,from:Int,x1:Float,y1:Float,to:Int)=
    fill(Color.BLACK).apply{shader=LinearGradient(x0,y0,x1,y1,from,to,Shader.TileMode.CLAMP)}
private val picture=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
private fun Canvas.image(image:Bitmap,x:Float,y:Float,w:Float,h:Float)=drawBitmap(image,null,RectF(x,y,x+w,y+h),picture)

private fun Canvas.write(raw:String,x:Float,y:Float,max:Float,size:Int,color:Int,bold:Boolean=true,least:Int=28,align:Paint.Align=Paint.Align.LEFT){
    val pen=fill(color).apply{typeface=Typeface.create("sans-serif",if(bold)Typeface.BOLD else Typeface.NORMAL);textAlign=align;textSize=size.toFloat()}
    while(pen.textSize>least && pen.measureText(raw)>max)pen.textSize-=2f
    var text=raw
    if(pen.measureText(text)>max){
        while(text.isNotEmpty() && pen.measureText("$text…")>max)text=text.dropLast(1)
        text=text.dropLastWhile{it.isHighSurrogate()}+"…"
    }
    drawText(text,x,y,pen)
}
private fun Canvas.cover(img:Bitmap,x:Float,y:Float,w:Float,h:Float,anchor:Float){
    val ratio=max(w/img.width,h/img.height)
    val width=img.width*ratio
    val height=img.height*ratio
    image(img,x+(w-width)/2,y+(h-height)*anchor,width,height)
}

/** Decodes no more pixels than a card can show. */
private fun decode(data:ByteArray):Bitmap? {
    val size=BitmapFactory.Options().apply{inJustDecodeBounds=true}
    BitmapFactory.decodeByteArray(data,0,data.size,size)
    if(size.outWidth<=0 || size.outHeight<=0)return null
    var sample=1
    while(size.outWidth/(sample*2)>=1600)sample*=2
    return BitmapFactory.decodeByteArray(data,0,data.size,BitmapFactory.Options().apply{inSampleSize=sample})
}
private fun resource(path:String)=FriendClient::class.java.getResourceAsStream("/friend/"+path)?.use{decode(it.readBytes())}

internal fun remoteArt(value:String):Bitmap? {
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
        val out=ByteArrayOutputStream()
        conn.inputStream.use{input->
            val part=ByteArray(32768)
            while(true){
                val n=input.read(part)
                if(n<0)break
                if(out.size()+n>limit)return null
                out.write(part,0,n)
            }
        }
        return decode(out.toByteArray())
    }finally{conn.disconnect()}
}

internal fun background(id:String):Bitmap? {
    if(id.isEmpty())return null
    if(id=="ane")return resource("ane.jpg")
    if(id in banners)return resource("$id.webp")
    hdArt[id]?.let{return resource("hd/"+it.id+".jpg")}
    val imdb=id.removePrefix("hd-")
    return if(posterUrl(imdb)!=null)remoteArt("https://images.metahub.space/background/large/$imdb/img") else null
}

private val logoCache=object:LinkedHashMap<String,Bitmap>(16,.75f,true){
    override fun removeEldestEntry(eldest:MutableMap.MutableEntry<String,Bitmap>?)=size>18
}
internal fun filmLogo(id:String):Bitmap? {
    if(posterUrl(id)==null)return null
    synchronized(logoCache){logoCache[id]?.let{return it}}
    val image=runCatching{remoteArt("https://images.metahub.space/logo/medium/$id/img")}.getOrNull()?:return null
    if(image.width<8 || image.height<8)return null
    synchronized(logoCache){logoCache[id]=image}
    return image
}
/** The mark of a film without its transparent margins. */
internal fun trimmedLogo(image:Bitmap):Bitmap? {
    val pixels=IntArray(image.width*image.height)
    image.getPixels(pixels,0,image.width,0,0,image.width,image.height)
    var l=image.width;var top=image.height;var r=0;var bottom=0
    for(y in 0 until image.height)for(x in 0 until image.width)if((pixels[y*image.width+x] ushr 24)>55){
        l=min(l,x);r=max(r,x);top=min(top,y);bottom=max(bottom,y)
    }
    return if(r<=l || bottom<=top)null else Bitmap.createBitmap(image,l,top,r-l+1,bottom-top+1)
}

private fun Bitmap.png():ByteArray=try{
    ByteArrayOutputStream().also{check(compress(Bitmap.CompressFormat.PNG,100,it))}.toByteArray()
}finally{recycle()}

internal fun profileImage(key:ProfileArt,logos:Map<String,Bitmap?> = emptyMap()):ByteArray {
    val canvas=Bitmap.createBitmap(1600,800,Bitmap.Config.ARGB_8888)
    val g=Canvas(canvas)
    val pink=rgb(0xF9CCDE)
    val frame=frameTint(key.ornament)?.toArgb()
    g.clipPath(Path().apply{addRoundRect(RectF(0f,0f,1600f,800f),46f,46f,Path.Direction.CW)})
    g.drawPaint(fade(190f,490f,rgb(0x16131F),1460f,0f,rgb(0x75445B)))
    val backdrop=runCatching{background(key.banner)}.getOrNull()
    backdrop?.let{g.cover(it,0f,0f,1600f,800f,when(key.banner){"hd-tt5687612"->.08f;"hd-tt0066207"->.215f;else->.36f})}
    g.drawPaint(fade(0f,0f,Color.argb(222,9,8,15),1510f,0f,Color.argb(20,9,8,15)))
    g.drawPaint(fade(0f,110f,Color.argb(0,5,4,8),0f,800f,Color.argb(244,5,4,8)))
    resource("lounge-wordmark.png")?.let{g.image(it,97f,651f,256f,70f)}
    val crop=loungePortraits.find{it.key==key.avatar}
    val face=runCatching{
        when{
            crop!=null->if(crop.film==key.banner)backdrop else background(crop.film)
            key.url!=null->remoteArt(key.url)
            else->null
        }
    }.getOrNull()
    g.save()
    g.clipPath(Path().apply{addCircle(232f,400f,124f,Path.Direction.CW)})
    g.drawRect(108f,276f,356f,524f,fill(rgb(0x40303F)))
    if(face!=null && crop!=null){
        val w=248*crop.width
        val h=w*9f/16f
        g.image(face,232-crop.x*w,400-crop.y*h,w,h)
    }else if(face!=null)g.cover(face,108f,276f,248f,248f,.25f)
    else g.write(key.name.take(1).dropLastWhile{it.isHighSurrogate()}.uppercase(),232f,439f,240f,116,pink,align=Paint.Align.CENTER)
    g.restore()
    g.drawCircle(232f,400f,124f,stroke(frame?:pink,6f))
    g.write(key.name,408f,405f,1080f,99,Color.WHITE)
    g.write(key.address,412f,474f,1080f,46,pink,false)
    val choices=key.films.take(3)
    if(choices.isNotEmpty()){
        val line=stroke(Color.argb(72,255,255,255),2f)
        g.drawLine(104f,586f,1496f,586f,line)
        g.drawLine(414f,643f,414f,729f,line)
        val width=1060f/choices.size
        for((index,title) in choices.withIndex()){
            val logo=key.ids.getOrNull(index)?.let{logos[it]}
            val mid=456+index*width+width/2
            if(logo!=null){
                val k=minOf((width-46f)/logo.width,128f/logo.height,454f/logo.width)
                g.image(logo,mid-logo.width*k/2,686-logo.height*k/2,logo.width*k,logo.height*k)
            }else g.write(title,mid,699f,width-42,42,Color.WHITE,align=Paint.Align.CENTER)
        }
    }
    if(frame!=null){
        g.drawRoundRect(RectF(4f,4f,1596f,796f),43f,43f,stroke(frame,6f).apply{
            shader=LinearGradient(0f,40f,500f,760f,frame,Color.WHITE,Shader.TileMode.MIRROR)
        })
        for(i in 0..2){
            val x=1350f+64*i
            val r=if(i==1)31f else 15f
            g.drawPath(Path().apply{moveTo(x-r,108f);lineTo(x,108-r);lineTo(x+r,108f);lineTo(x,108+r);close()},fill(frame))
        }
    }
    return canvas.png()
}

private fun rewindImage(card:PrintCard):Bitmap {
    val screen=Bitmap.createBitmap(1650,660,Bitmap.Config.ARGB_8888)
    val g=Canvas(screen)
    val ink=rgb(0x100e16)
    val rose=rgb(0xf8cfdf)
    val ivory=rgb(0xfffafc)
    g.drawPaint(fade(0f,0f,ink,1630f,610f,rgb(0x54304a)))
    val photo=if(posterUrl(card.art)==null)null else runCatching{background("hd-"+card.art)}.getOrNull()
        ?:posterUrl(card.art)?.let{runCatching{remoteArt(it)}.getOrNull()}
    if(photo!=null){
        val k=max(1100f/photo.width,660f/photo.height)
        g.image(photo,1100-photo.width*k/2,(660-photo.height*k)*.34f,photo.width*k,photo.height*k)
    }else for(i in 0..15){
        // Java measures arcs counter-clockwise, Android clockwise.
        g.drawArc(RectF(845f+i*24,-124f+i*10,1785f,815f-i*13),-289f,209f,false,
            stroke(Color.argb(45+i*6,255,209,228),6f).apply{strokeCap=Paint.Cap.ROUND})
    }
    g.drawPaint(fill(Color.BLACK).apply{shader=LinearGradient(0f,0f,1650f,0f,
        intArrayOf(ink,Color.argb(251,16,14,22),Color.argb(65,16,14,22),Color.argb(0,16,14,22)),floatArrayOf(0f,.34f,.65f,1f),Shader.TileMode.CLAMP)})
    g.drawRect(0f,390f,1650f,660f,fade(0f,393f,Color.argb(0,8,7,10),0f,664f,Color.argb(223,8,7,10)))
    for(x in listOf(68f,93f))g.drawPath(Path().apply{moveTo(x+22,70f);lineTo(x,87f);lineTo(x+22,104f);close()},fill(rose))
    g.write("Rewind",136f,103f,206f,43,rose)
    g.write(card.note,363f,102f,575f,35,ivory,false)
    g.write(card.sub,68f,263f,830f,43,ivory)
    g.write(card.title,62f,414f,924f,134,rose)
    g.write(card.line,69f,579f,965f,36,ivory,false)
    if(photo!=null)g.write(card.film,1580f,579f,476f,34,ivory,align=Paint.Align.RIGHT)
    return screen
}

private fun ticketImage(card:PrintCard):Bitmap {
    val canvas=Bitmap.createBitmap(1650,660,Bitmap.Config.ARGB_8888)
    val g=Canvas(canvas)
    val ink=rgb(0x17121c)
    val blush=rgb(0xffdae5)
    g.drawColor(ink)
    val still=card.art.takeIf{"hd-"+it in hdArt}.orEmpty()
    val poster=posterUrl(card.art)?.let{runCatching{remoteArt(it)}.getOrNull()}
    val image=poster?:resource("hd/$still.jpg")
    val sheet=RectF(26f,26f,1624f,634f)
    if(image!=null){
        g.save()
        g.clipPath(Path().apply{addRoundRect(sheet,20f,20f,Path.Direction.CW)})
        if(poster!=null){
            // Fit the whole poster including the small type at the top and bottom.
            g.drawRect(26f,26f,561f,634f,fade(26f,26f,rgb(0x392937),540f,650f,ink))
            val scale=min(493f/poster.width,608f/poster.height)
            g.image(poster,280-poster.width*scale/2,330-poster.height*scale/2,poster.width*scale,poster.height*scale)
        }else{
            val height=1081f*image.height/image.width
            g.image(image,if(still=="tt0816692")26f else -248f,330-height/2,1081f,height)
        }
        g.restore()
    }else{
        g.drawRoundRect(sheet,20f,20f,fade(26f,26f,rgb(0x563551),525f,660f,rgb(0x141425)))
        g.write("Lounge",141f,350f,380f,69,blush)
    }
    g.drawRoundRect(RectF(535f,26f,1624f,634f),20f,20f,fill(blush))
    g.drawLine(607f,423f,1552f,423f,stroke(rgb(0x9a7784),2f).apply{pathEffect=DashPathEffect(floatArrayOf(10f,9f),0f)})
    for(x in listOf(535f,1624f))g.drawCircle(x,423f,25f,fill(ink))
    val text=rgb(0x614250)
    g.write("Lounge     /     Billet",607f,120f,700f,39,ink)
    g.write("N° "+card.code,1552f,119f,230f,29,ink,align=Paint.Align.RIGHT)
    g.write(card.title,607f,260f,938f,76,ink)
    g.write(card.sub,607f,348f,938f,42,text)
    g.write(card.line,607f,509f,938f,34,ink)
    g.write(card.note,607f,565f,938f,29,text,false,23)
    return canvas
}

internal fun renderBytes(card:PrintCard):ByteArray=(if(card.code.isBlank())rewindImage(card) else ticketImage(card)).png()

/** Writes a PNG in Downloads/Lounge. Android gives another name when one is taken. */
internal fun saveCardBytes(context:Context,bytes:ByteArray,name:String):File {
    require(name.matches(Regex("[A-Za-z0-9-]{1,80}")))
    val title="Lounge-$name.png"
    if(Build.VERSION.SDK_INT<29){
        val folder=checkNotNull(context.getExternalFilesDir("Lounge"))
        return File(folder,title).apply{writeBytes(bytes)}
    }
    val resolver=context.contentResolver
    val target=checkNotNull(resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI,ContentValues().apply{
        put(MediaStore.MediaColumns.DISPLAY_NAME,title)
        put(MediaStore.MediaColumns.MIME_TYPE,"image/png")
        put(MediaStore.MediaColumns.RELATIVE_PATH,"Download/Lounge")
        put(MediaStore.MediaColumns.IS_PENDING,1)
    }))
    try{
        checkNotNull(resolver.openOutputStream(target)).use{it.write(bytes)}
        resolver.update(target,ContentValues().apply{put(MediaStore.MediaColumns.IS_PENDING,0)},null,null)
    }catch(e:Exception){resolver.delete(target,null,null);throw e}
    val shown=runCatching{resolver.query(target,arrayOf(MediaStore.MediaColumns.DISPLAY_NAME),null,null,null)?.use{
        if(it.moveToFirst())it.getString(0) else null
    }}.getOrNull()
    return File(shown?:title)
}
internal val defaultCardWriter:CardWriter={card,name->
    val file=withContext(Dispatchers.IO){saveCardBytes(PhoneStore.context,card.rendered?:renderBytes(card),name)}
    "Image enregistrée dans Téléchargements / Lounge · "+file.name
}
internal suspend fun saveProfileImage(image:ByteArray)=withContext(Dispatchers.IO){saveCardBytes(PhoneStore.context,image,"Profil")}

internal fun logoBitmap(image:Bitmap)=trimmedLogo(image)?.asImageBitmap()
