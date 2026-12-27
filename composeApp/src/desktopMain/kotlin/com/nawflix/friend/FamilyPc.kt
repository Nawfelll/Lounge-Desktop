package com.nawflix.friend

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

import androidx.compose.ui.unit.dp
import androidx.compose.ui.focus.*
import com.nuvio.app.features.party.PartyRepository
import kotlinx.coroutines.*


@Composable
internal fun LoungeWelcome(repo:PartyRepository,skip:()->Unit,legacy:()->Unit,enter:()->Unit){
    var key by remember { mutableStateOf("") }
    var page by remember { mutableStateOf("intro") }
    val session=remember(key){FriendClient(friendDomain,key,{true},repo)}
    LaunchedEffect(page){
        if(page!="load")return@LaunchedEffect
        try{
            restorePlayback(session,key)
            enter()
        }catch(e:CancellationException){throw e}
        catch(e:Exception){page="error"}
    }
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF211920),Color(0xFF09090D)))).padding(32.dp),contentAlignment=Alignment.Center){
        Column(Modifier.widthIn(max=820.dp).fillMaxWidth().verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(14.dp)){
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                Box(Modifier.weight(1f)){com.nuvio.app.nawflix.LoungeWordmark(pink,Modifier.width(138.dp))}
                if(page=="intro")QuietAction("Migrer de Nuvio vers Lounge",Icons.Outlined.ArrowForward,action=legacy)
            }
            when(page){
                "intro"->{
                    VerificationHeader("intro","Ton cinéma chez toi.","Retrouve ta bibliothèque, tes lectures et tes réglages avec le compte Google de ton profil.",true)
                    Label("Ouvre « Migrer de Nuvio vers Lounge », connecte-toi puis va dans Lounge pour transférer ton profil.",15,pale)
                    SharingNotice()
                    Button("Continuer avec Google",accent=true){key=deviceKey();page="google"}
                }
                "google"->GoogleLogin(session,{page="load"},{page="intro"})
                "error"->{
                    VerificationHeader("error","Ce profil n’a pas pu être ouvert.","Impossible de vérifier la sauvegarde. Réessaie avec le même compte Google.")
                    Button("Retour"){page="intro"}
                }
                else->VerificationHeader("load","Restauration de ton profil…","Moka vérifie tes données avant de les ouvrir.")
            }
        }
    }
}

@Composable
internal fun PcHousehold(authPage:Boolean,guest:Boolean,entered:()->Unit):Boolean{
    var handled by remember { mutableStateOf(false) }
    var showing by remember { mutableStateOf(false) }
    if(!authPage && !showing){handled=false;return false}
    if(handled)return false
    LaunchedEffect(Unit){showing=true}
    fun finish(){handled=true;showing=false}
    LoungeWelcome(PartyRepository,skip={},legacy=::finish,enter={finish();entered()})
    return true
}
