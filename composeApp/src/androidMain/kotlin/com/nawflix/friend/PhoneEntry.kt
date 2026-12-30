package com.nawflix.friend

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.nuvio.app.features.party.PartyRepository
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.put

internal fun homeMarker(account:String)="google_home_v2_"+fingerprint(account.substringAfterLast('|'))
internal fun profileSlot(account:String)=account.substringAfter('|').substringBefore('|').toInt().also{require(it in 1..6)}
internal fun roleKey(account:String)="role_"+friendStore(account)

/** Opens the Lounge space with the session of the welcome. A profile without Google has none. */
@Composable
internal fun LoungeEntry(repo:PartyRepository,account:String,profileName:String,valid:()->Boolean,
    load:(String)->String?,save:(String,String)->Unit,home:()->Unit,enter:()->Unit){
    val slot=friendStore(account)
    val owner=remember{linkedOwner(account)}
    var key by remember{mutableStateOf(FriendAccess.read(load(slot))?.token.orEmpty())}
    var step by remember{mutableStateOf(if(key.isNotBlank())"check" else if(owner==null)"local" else "intro")}
    var issue by remember{mutableStateOf("")}
    fun session()=FriendClient(friendDomain,key,valid,repo)
    fun forget(){save(slot,"");storePortrait(account,"",save);key=""}
    LaunchedEffect(step){
        if(step!="check" || !valid())return@LaunchedEffect
        try{
            val client=session()
            if(owner!=null && client.call("f-vault-info").str("owner")!=owner)throw FriendError("Ce profil utilise déjà un autre Google.",409)
            val marker=homeMarker(account)
            val known=load(marker).orEmpty()
            val membership=client.call("f-home-open"){put("slot",profileSlot(account));put("home",known)}
            val household=membership.str("home")
            if(household.isNotBlank()){
                check(household.matches(Regex("[a-f0-9]{64}")) && (known.isEmpty() || household==known))
                save(marker,household)
            }
            check(client.call("f-enter").flag("ready"))
            val info=client.call("f-state")
            check(valid() && info.str("me").isNotBlank())
            save(roleKey(account),if(membership.flag("host"))"host" else "member")
            save(slot,FriendAccess(key,info.flag("visible"),info.flag("sharing"),info.flag("recording"),FriendAccess.read(load(slot))?.ask?:true).encode())
            storePortrait(account,info.str("portrait"),save)
            enter()
        }catch(e:CancellationException){throw e}
        catch(e:Exception){
            if(!valid())return@LaunchedEffect
            when((e as? FriendError)?.status){
                401->{forget();step="intro"}
                409,410->{
                    // A session stored at sign-in stays: only a wrong new account is refused.
                    if(load(slot).isNullOrBlank())runCatching{session().call("f-logout")}
                    if(!valid())return@LaunchedEffect
                    key=FriendAccess.read(load(slot))?.token.orEmpty()
                    issue="Ce compte Google n’est pas celui de ce profil. Reprends le même compte que sur ton PC."
                    step="error"
                }
                else->{issue="La connexion au serveur a été interrompue. Ton profil est conservé.";step="error"}
            }
        }
    }
    CompositionLocalProvider(LocalSmall provides true){
        Box(Modifier.fillMaxSize().background(Color(0xFF0D0D11)).padding(horizontal=20.dp),contentAlignment=Alignment.Center){
            Column(Modifier.widthIn(max=520.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(vertical=16.dp),
                verticalArrangement=Arrangement.spacedBy(14.dp)){
                com.nuvio.app.nawflix.LoungeWordmark(pink,Modifier.width(128.dp))
                when(step){
                    "local"->{
                        VerificationHeader("intro","L’espace Lounge","Les amis, les groupes et les soirées demandent un compte Google. Dans les réglages, déconnecte ce profil local, puis choisis « Continuer avec Google ».",true)
                        Label("Ce qui est seulement sur ce téléphone sera effacé à la déconnexion.",14,pink)
                        Button("Retour à l’accueil",Modifier.fillMaxWidth(),click=home)
                    }
                    "intro"->{
                        VerificationHeader("intro","Reconnecte ton Lounge","Reprends le même compte Google que sur ton PC.",true)
                        Button("Continuer avec Google",Modifier.fillMaxWidth(),accent=true){key=deviceKey();step="google"}
                        Button("Plus tard",Modifier.fillMaxWidth(),click=home)
                    }
                    "google"->GoogleLogin(remember(key){session()},{step="check"},{key="";step="intro"})
                    "error"->{
                        VerificationHeader("error","Connexion interrompue",issue)
                        Button("Réessayer",Modifier.fillMaxWidth(),accent=true){step=if(key.isEmpty())"intro" else "check"}
                        Button("Retour à l’accueil",Modifier.fillMaxWidth(),click=home)
                    }
                    else->VerificationHeader("load","Ouverture de ton Lounge…")
                }
            }
        }
    }
}
