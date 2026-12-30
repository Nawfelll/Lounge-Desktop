package com.nawflix.friend

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.nuvio.app.core.auth.AuthRepository
import com.nuvio.app.features.party.PartyRepository
import com.nuvio.app.nawflix.*
import kotlinx.coroutines.CancellationException

@Composable
private fun PhoneWelcome(skip:()->Unit,enter:()->Unit) {
    var key by remember{mutableStateOf("")}
    var page by remember{mutableStateOf("intro")}
    var issue by remember{mutableStateOf("")}
    val session=remember(key){FriendClient(friendDomain,key,{true},PartyRepository)}
    BackHandler(page=="google" || page=="error"){page="intro"}
    LaunchedEffect(page){
        if(page!="load")return@LaunchedEffect
        try{
            openPhoneProfile(session,key)
            enter()
        }catch(e:CancellationException){throw e}
        catch(e:Exception){
            android.util.Log.w("Lounge","profile restore failed: ${e.javaClass.simpleName} ${(e as? FriendError)?.status?:""}")
            issue=if((e as? FriendError)?.status==409)"Ce compte Google est déjà associé autrement. Vérifie que c’est le même que sur ton PC."
                else "Vérifie ta connexion et réessaie avec le même compte Google que sur ton PC."
            page="error"
        }
    }
    CompositionLocalProvider(LocalSmall provides true){
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF211920),Color(0xFF09090D))))
            .windowInsetsPadding(WindowInsets.safeDrawing),contentAlignment=Alignment.Center){
            Column(Modifier.widthIn(max=460.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal=24.dp,vertical=20.dp),
                verticalArrangement=Arrangement.spacedBy(14.dp)){
                LoungeWordmark(pink,Modifier.width(128.dp))
                when(page){
                    "intro"->{
                        val wave by mokaClock(1500)
                        MokaFigure(wave,MokaPose.WELCOME,Modifier.align(Alignment.CenterHorizontally).size(210.dp))
                        Label("Ton cinéma dans ta poche.",30,Color.White,true)
                        Label("Retrouve tes films, tes reprises et tes extensions avec le même compte Google que sur ton PC.",16,pale)
                        Spacer(Modifier.height(4.dp))
                        Button("Continuer avec Google",Modifier.fillMaxWidth(),accent=true){key=deviceKey();page="google"}
                        Button("Continuer sans compte",Modifier.fillMaxWidth(),click=skip)
                        Label("Sans compte, tout reste sur ce téléphone.",14,pale)
                        Label("Tu viens de Nuvio ? Transfère d’abord ton profil depuis Lounge sur PC.",14)
                    }
                    "google"->GoogleLogin(session,{page="load"},{page="intro"})
                    "error"->{
                        VerificationHeader("error","Ce profil n’a pas pu être ouvert.",issue)
                        Button("Réessayer",Modifier.fillMaxWidth(),accent=true){page="load"}
                        Button("Retour",Modifier.fillMaxWidth()){page="intro"}
                    }
                    else->VerificationHeader("load","Restauration de ton profil…","Moka retrouve tes films et tes reprises.")
                }
            }
        }
    }
}

@Composable
internal fun PhoneHousehold(authPage:Boolean,entered:()->Unit):Boolean {
    var handled by remember{mutableStateOf(false)}
    var showing by remember{mutableStateOf(false)}
    if(!authPage && !showing){handled=false;return false}
    if(handled)return false
    LaunchedEffect(Unit){showing=true}
    fun finish(){handled=true;showing=false}
    PhoneWelcome(skip={finish();AuthRepository.signInAnonymously()},enter={finish();entered()})
    return true
}
