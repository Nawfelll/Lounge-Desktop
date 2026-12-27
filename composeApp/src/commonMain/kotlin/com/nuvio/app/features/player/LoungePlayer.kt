package com.nuvio.app.features.player

import androidx.compose.runtime.*
import com.nuvio.app.features.party.PartyRepository
import com.nuvio.app.features.party.messageRes
import kotlinx.coroutines.*
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import org.jetbrains.compose.resources.getString

@Serializable
data class LoungeContact(
    val id:String, val name:String, val online:Boolean, val status:String,
    val title:String, @Transient val invitation:String=""
)

internal object LoungePlayer {
    // The desktop adapter resolves credentials from the active profile on every request.
    var exchange: (suspend (String,String,String) -> List<LoungeContact>?)? = null
}

@Composable
internal fun PlayerScreenRuntime.rememberLounge():List<LoungeContact> {
    var people by remember(this){ mutableStateOf(emptyList<LoungeContact>()) }
    var busy by remember(this){ mutableStateOf(false) }
    var revision by remember(this){ mutableStateOf(0) }
    val work = rememberCoroutineScope()
    LaunchedEffect(this,revision){
        while(isActive){
            if(!busy) {
                val stamp=revision
                try {
                    val result=LoungePlayer.exchange?.invoke("state","","")
                    if(stamp==revision && !busy)people=result.orEmpty()
                } catch(e:CancellationException){ throw e }
                catch(_:Exception){ if(stamp==revision && !busy)people=emptyList() }
            }
            delay(10000L)
        }
    }
    DisposableEffect(this) {
        loungeAction=handler@{ command ->
            val api=LoungePlayer.exchange ?: return@handler
            if(busy || PartyRepository.state.value.busy)return@handler
            val verb=command.substringBefore(':')
            val id=command.substringAfter(':',"")
            val contact=people.singleOrNull{it.id==id} ?: return@handler
            if(verb !in setOf("invite","accept","decline","join","knock"))return@handler
            busy=true
            work.launch {
                try{
                    val latest=api("state","","").orEmpty()
                    people=latest
                    if(latest.none{it.id==id && it.status==contact.status && it.invitation==contact.invitation}){
                        showPartyMessage("Cette invitation a changé.");return@launch
                    }
                    val current=PartyRepository.state.value.party
                    suspend fun send(action:String,code:String=""){
                        people=api(action,id,code) ?: error("Profil indisponible")
                    }
                    when(verb){
                        "knock" -> if(contact.status=="open"){
                            send("knock")
                            showPartyMessage("Demande envoyée à "+contact.name)
                        }
                        "decline" -> if(contact.status in listOf("request","invited","sent","asked"))send("door")
                        "join" -> if(contact.status=="invited" && current==null && contact.invitation.isNotBlank()){
                            val failure=PartyRepository.join(contact.invitation)
                            if(failure!=null){showPartyMessage(getString(failure.messageRes));return@launch}
                            people=people.filterNot{it.id==id}
                            try {send("door")}catch(e:CancellationException){throw e}catch(_:Exception){}
                            watchWithParty()
                        }
                        "invite","accept" -> {
                            if(verb=="accept" && contact.status!="request" ||
                                verb=="invite" && contact.status !in listOf("idle","open"))return@launch
                            val media=currentPartyMedia()
                            if(current!=null && (!current.isHost || current.media.key!=media.key)){
                                showPartyMessage("Reviens au titre de ta séance pour inviter un ami.");return@launch
                            }
                            if(current==null){
                                val failure=PartyRepository.create(media)
                                if(failure!=null){showPartyMessage(getString(failure.messageRes));return@launch}
                            }
                            val party=PartyRepository.state.value.party
                            if(party==null || !party.isHost || party.media.key!=media.key || party.code.isBlank()){
                                showPartyMessage("La séance est indisponible.");return@launch
                            }
                            send(if(verb=="accept")"door" else "offer",party.code)
                            showPartyMessage("Invitation envoyée à "+contact.name)
                        }
                    }
                }catch(e:CancellationException){throw e}
                catch(_:Exception){showPartyMessage("Action impossible. Vérifie ta connexion et réessaie.")}
                finally{ busy=false;revision++ }
            }
        }
        onDispose{loungeAction=null}
    }
    return people
}
