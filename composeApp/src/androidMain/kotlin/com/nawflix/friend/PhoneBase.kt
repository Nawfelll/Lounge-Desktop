package com.nawflix.friend

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

/** The Google page opens in the phone's browser: same page as the one the TV shows as a QR code. */
@Composable
internal fun GoogleAccessLink(url:String) {
    val context=LocalContext.current
    var failed by remember(url){mutableStateOf(false)}
    Label("Choisis ton compte Google, retiens les six chiffres, puis reviens dans Lounge.",16,pale)
    Button("Ouvrir la page Google",Modifier.fillMaxWidth(),accent=true){
        failed=runCatching{context.startActivity(Intent(Intent.ACTION_VIEW,Uri.parse(url)))}.isFailure
    }
    if(failed){
        Label("Aucun navigateur trouvé. Copie cette adresse et garde-la pour toi.",14,pink)
        SelectionContainer{Label(url,14)}
    }
}

// What the shared files ask from the PC vault. The phone only reads that vault: its owner is the one it was opened with.
internal fun linkedOwner(account:String):String? = PhoneStore.readMarker(account)?.owner
internal fun currentPlayback():String? = phoneAccount()

internal fun friendPagePadding(tv:Boolean)=androidx.compose.foundation.layout.PaddingValues(start=16.dp,end=16.dp,top=12.dp,bottom=8.dp)
