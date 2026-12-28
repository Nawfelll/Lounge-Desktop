package com.nawflix.friend

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.nuvio.app.features.party.PartyRepository
import kotlinx.coroutines.*
import kotlinx.serialization.json.*

internal fun sourceKey(account:String)=fingerprint("nawflix:account:v1:"+account.substringBefore('|').lowercase())+":"+account.substringAfter('|')

// A playback profile selects a slot. Only the server-issued household key can add a member.
internal fun homeMarker(account:String)="google_home_v2_"+fingerprint(
    if(account.startsWith("local|"))account.substringAfterLast('|') else account.substringBefore('|'))
internal fun profileSlot(account:String)=account.substringAfter('|').substringBefore('|').toInt().also{require(it in 1..6)}
internal fun roleKey(account:String)="role_"+friendStore(account)

internal suspend fun openPersonal(client:FriendClient,key:String,account:String,valid:()->Boolean,
    load:(String)->String?,save:(String,String)->Unit){
    val marker=homeMarker(account)
    val household=load(marker).orEmpty()
    val membership=client.call("f-home-open"){
        put("slot",profileSlot(account))
        put("home",household)
    }
    check(valid())
    val home=membership.str("home")
    if(home.isNotBlank()){
        check(home.matches(Regex("[a-f0-9]{64}")) && (household.isEmpty() || home==household))
        save(marker,home)
    }
    check(client.call("f-enter").flag("ready"))
    val info=client.call("f-state")
    check(valid() && info.str("me").isNotBlank())
    val storage=friendStore(account)
    val ask=FriendAccess.read(load(storage))?.ask?:true
    save(roleKey(account),if(membership.flag("host"))"host" else "member")
    save(storage,FriendAccess(key,info.flag("visible"),info.flag("sharing"),info.flag("recording"),ask).encode())
    storePortrait(account,info.str("portrait"),save)
}

@Composable
internal fun ProfileAccess(name:String,first:Boolean,begin:()->Unit,later:()->Unit,local:Boolean=false){
    VerificationHeader("intro",if(name.isBlank())"Ton Lounge" else "Le Lounge de "+name,
        if(local)"Les amis, les groupes et les soirées demandent un compte Google. Ce que tu as déjà sur ce PC reste en place, et tu pourras le sauvegarder juste après."
        else if(first)"Le premier compte Google gère le foyer Lounge et possède son propre Lounge. Connecte d’abord la personne qui gère la maison."
        else "Utilise ton propre compte Google pour retrouver tes amis, tes notes et ta photo.",true)
    SharingNotice()
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(14.dp)){
        Button("Continuer avec Google",accent=true,click=begin)
        QuietAction("Plus tard",action=later)
    }
}

@Composable
internal fun LoungeEntry(repo:PartyRepository,account:String,profileName:String,valid:()->Boolean,
    load:(String)->String?,save:(String,String)->Unit,home:()->Unit,enter:()->Unit){
    val slot=friendStore(account)
    var key by remember{mutableStateOf(FriendAccess.read(load(slot))?.token.orEmpty())}
    var step by remember{mutableStateOf(if(key.isBlank())"intro" else "check")}
    var offer by remember{mutableStateOf<VaultHead?>(null)}
    var target by remember{mutableStateOf("")}
    var issue by remember{mutableStateOf("")}
    fun session()=FriendClient(friendDomain,key,valid,repo)
    fun forget(){
        save(slot,"")
        storePortrait(account,"",save)
        key=""
    }
    LaunchedEffect(step){
        if(step=="refresh" && valid()){
            val ready=try {
                withTimeoutOrNull(45000){
                    com.nuvio.app.core.sync.SyncManager.readyForTransfer(profileSlot(account))
                }==true
            }catch(e:CancellationException){throw e}
            catch(_:Exception){false}
            if(valid())step=if(ready)"migrate" else "incomplete"
            return@LaunchedEffect
        }
        if(step=="migrate" && valid()){
            try{
                savePlayback(account,checkNotNull(offer),true)
                if(valid())step="copied"
            }catch(e:CancellationException){throw e}
            catch(e:Exception){
                issue="La copie n’a pas pu être vérifiée. Reste connecté et réessaie. Tes données d’origine restent accessibles."
                step="error"
            }
            return@LaunchedEffect
        }
        if(step!="check" || !valid())return@LaunchedEffect
        try{
            val client=session()
            val linked=linkedOwner(account)
            val snapshot=client.vaultInfo()
            if(linked!=null && linked!=snapshot.owner)throw FriendError("Ce profil utilise déjà un autre Google.",409)
            openPersonal(client,key,account,valid,load,save)
            if(!valid())return@LaunchedEffect
            if(linked==null){
                val head=client.vaultInfo()
                if(head.version.isEmpty() || !account.startsWith("local|")){
                    offer=head
                    target=client.call("f-state").str("handle")
                    step="offer"
                }else step="existing"
            }else enter()
        }catch(e:CancellationException){throw e}
        catch(e:Exception){
            if(!valid())return@LaunchedEffect
            when((e as? FriendError)?.status){
                401->{forget();step="intro"}
                409,410->{
                    runCatching { session().call("f-logout") }
                    if(!valid())return@LaunchedEffect
                    if(e.status==410)save(homeMarker(account),"")
                    forget()
                    issue=if(e.status==410)"Ce foyer n’existe plus. Reconnecte le compte principal." else
                        "Ce compte Google ou ce profil est déjà associé. Choisis le bon profil de lecture et son propre Google."
                    step="error"
                }
                else->{
                    issue="La connexion au serveur a été interrompue. Ton profil est conservé."
                    step="error"
                }
            }
        }
    }
    Box(Modifier.fillMaxSize().background(Color(0xFF0D0D11)).padding(32.dp),contentAlignment=Alignment.Center){
        Column(Modifier.widthIn(max=832.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(vertical=16.dp),
            verticalArrangement=Arrangement.spacedBy(14.dp)){
            com.nuvio.app.nawflix.LoungeWordmark(pink,Modifier.width(162.dp))
            when(step){
                "intro"->ProfileAccess(profileName,load(homeMarker(account)).isNullOrBlank(),
                    {key=deviceKey();step="google"},home,
                    account.startsWith("local|") && linkedOwner(account)==null)
                "google"->GoogleLogin(remember(key){session()},{step="check"},{key="";step="intro"})
                "offer"->{
                    val p=com.nuvio.app.features.profiles.ProfileRepository.state.value.activeProfile
                    VerificationHeader("intro","Transférer "+profileName+" vers Lounge ?",
                        "Ton compte Google"+target.takeIf{it.isNotBlank()}?.let{" • "+it}.orEmpty()+" retrouvera la copie de ce profil sur tes PC.")
                    Label("Bibliothèque, historique, reprises, playlists, extensions et réglages présents sur ce PC. Les adresses des extensions peuvent contenir des identifiants privés. La sauvegarde est chiffrée sur le serveur.",15,pale)
                    if(p?.usesPrimaryAddons==true || p?.usesPrimaryPlugins==true)
                        Label("Les extensions partagées du profil principal restent à leur propriétaire. Tu pourras réinstaller celles qui t’appartiennent.",15,pink)
                    Label("Les fichiers vidéo, les codes PIN et les connexions aux services tiers restent séparés. Tes autres profils ne changent pas.",14,muted)
                    if(offer?.version?.isNotEmpty()==true)
                        Label("Une sauvegarde existe déjà. Tes titres seront réunis, la reprise la plus récente sera conservée et les réglages de ce PC seront prioritaires.",15,pink)
                    Button("Transférer mon profil",accent=true){step="refresh"}
                    QuietAction("Plus tard",action=enter)
                }
                "refresh"->VerificationHeader("load","Vérification des dernières lectures…","Lounge attend que Nuvio termine la synchronisation de ce profil.")
                "incomplete"->{
                    VerificationHeader("error","Synchronisation Nuvio incomplète","Réessaie pour récupérer les dernières données. Si tu continues maintenant, seuls les éléments déjà présents sur ce PC seront transférés.")
                    Button("Réessayer",accent=true){step="refresh"}
                    QuietAction("Transférer la copie locale"){step="migrate"}
                    QuietAction("Retour à l’accueil",action=home)
                }
                "migrate"->VerificationHeader("load","Transfert en cours…","Moka vérifie la copie. Garde Lounge ouvert.")
                "copied"->{
                    VerificationHeader("done","Ta sauvegarde est vérifiée.","Après la déconnexion complète, choisis « Continuer avec Google » et le même compte pour retrouver ce profil.")
                    Label("Reconnecte-toi avec Google pour utiliser les données transférées. Les autres profils se transfèrent séparément depuis Lounge.",15,pale)
                    Button("Ouvrir Lounge",accent=true,click=enter)
                }
                "existing"->{
                    VerificationHeader("done","Ta sauvegarde existe déjà.","Pour la retrouver, déconnecte-toi de Lounge puis choisis « Continuer avec Google ». Les deux bibliothèques restent séparées.")
                    Button("Ouvrir Lounge",accent=true,click=enter)
                }
                "error"->{
                    VerificationHeader(step,"Connexion interrompue",issue)
                    Button("Réessayer"){step=if(key.isEmpty())"intro" else "check"}
                    QuietAction("Retour à l’accueil",action=home)
                }
                else->VerificationHeader(step,"Vérification du profil…")
            }
        }
    }
}
