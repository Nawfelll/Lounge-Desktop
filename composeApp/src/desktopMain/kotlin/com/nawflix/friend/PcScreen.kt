package com.nawflix.friend

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.unit.dp
import java.awt.image.BufferedImage
import kotlin.math.max
import kotlin.math.min

// What the shared Lounge screens ask from the PC. The phone has its own version in PhoneBase.kt and PhoneImages.kt.
internal fun friendPagePadding(tv:Boolean)=PaddingValues(start=if(tv)80.dp else 26.dp,end=if(tv)32.dp else 38.dp,top=if(tv)14.dp else 23.dp,bottom=8.dp)

/** The mark of a film without its transparent margins. */
internal fun logoBitmap(image:BufferedImage):ImageBitmap? {
    var l=image.width;var top=image.height;var r=0;var bottom=0
    for(y in 0 until image.height)for(x in 0 until image.width){
        if((image.getRGB(x,y) ushr 24)>55){
            l=min(l,x);r=max(r,x);top=min(top,y);bottom=max(bottom,y)
        }
    }
    return if(r<=l || bottom<=top)null else image.getSubimage(l,top,r-l+1,bottom-top+1).toComposeImageBitmap()
}
