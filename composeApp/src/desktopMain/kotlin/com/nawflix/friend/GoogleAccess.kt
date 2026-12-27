package com.nawflix.friend

import androidx.compose.runtime.*
import java.awt.Desktop
import java.net.URI
import androidx.compose.foundation.text.selection.SelectionContainer

@Composable
internal fun GoogleAccessLink(url:String) {
    var failed by remember(url){mutableStateOf(false)}
    Label("Choisis ton compte Google dans ton navigateur puis reviens ici pour vérifier le code.",16,pale)
    Button("Ouvrir mon navigateur",accent=true){
        failed=runCatching{Desktop.getDesktop().browse(URI(url))}.isFailure
    }
    if(failed){
        Label("Copie cette adresse dans ton navigateur. Garde-la pour toi.",14,pink)
        SelectionContainer { Label(url,14) }
    }
}
