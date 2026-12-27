package com.nawflix.friend

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*
import kotlinx.serialization.json.*

@Composable
internal fun Evenings(info:JsonObject,client:FriendClient,room:String,watch:OpenParty,revision:Long,plan:(Pick)->Unit,availability:()->Unit){
    val friends=info.rows("contacts").filter{it.str("kind")=="friend"}.sortedByDescending{it.flag("available")}
    var selected by remember{mutableStateOf(setOf<String>())}
    var circles by remember{mutableStateOf<List<JsonObject>>(emptyList())}
    var loaded by remember{mutableStateOf(false)}
    var error by remember{mutableStateOf("")}
    var busy by remember{mutableStateOf(false)}
    var refresh by remember{mutableStateOf(0)}
    val scope=rememberCoroutineScope()
    LaunchedEffect(revision,refresh){
        try {
            circles=client.call("f-clubs").rows("groups")
            loaded=true
            if(error.startsWith("Impossible d’actualiser"))error=""
            selected=selected.intersect(friends.map{it.str("id")}.toSet())
        } catch(e:CancellationException){throw e}
        catch(_:Exception){error="Impossible d’actualiser les soirées."}
    }
    fun act(action:String,party:String="",body:JsonObjectBuilder.()->Unit={}){
        if(busy)return
        busy=true;error=""
        scope.launch{
            try{
                client.call("f-$action"){put("party",party);body()}
                if(action=="start")selected=emptySet()
            }catch(e:CancellationException){throw e}
            catch(e:Exception){error=(e as? FriendError)?.reason?:"Soirée indisponible."}
            finally{busy=false;refresh++}
        }
    }
    if(error!=""){
        Label(error,14,pink)
        if(!loaded){QuietAction("Réessayer",Icons.Outlined.Refresh){refresh++};return}
    }
    if(!loaded){PendingScene();return}
    if(circles.isEmpty() && friends.isEmpty() && !info.flag("available")){
        Feature("stars1","Un film à choisir ensemble","À deux, tirez un film au sort. À partir de trois, votez pour la proposition d’un ami."){OpenInvite()}
        return
    }
    if(circles.isEmpty()){
        Feature("vote","Choisir un film","À deux, tirez un film au sort. À partir de trois, votez pour la proposition d’un ami.",height=198)
    }else Section("Soirées en cours"){QuietAction("Actualiser",Icons.Outlined.Refresh){refresh++}}
    circles.forEach{group->
        val pid=group.str("id")
        key(pid){
            var proposal by remember{mutableStateOf(Pick(""))}
            var editing by remember{mutableStateOf(false)}
            var confirm by remember{mutableStateOf(false)}
            var animate by remember{mutableStateOf(false)}
            val mine=group.flag("mine")
            val members=group.rows("members")
            val winner=group.str("winner")
            Column(Modifier.fillMaxWidth().background(surface,field).padding(21.dp),verticalArrangement=Arrangement.spacedBy(15.dp)){
                Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)){
                    Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(3.dp)){
                        Label(if(mine)"Ta soirée" else "Soirée de "+group.str("host"),22,Color.White,true)
                        if(members.isNotEmpty())Label(members.joinToString(", "){it.str("name")},14)
                    }
                    members.take(5).forEach{m->Face(m.str("portrait"),m.str("name"),32)}
                }
                if(!group.flag("accepted")){
                    Label("En acceptant, tu partages ton pseudo, ton portrait et ta proposition avec les participants. Les votes sont comptés sans afficher les choix individuels.",14)
                    if(winner.isBlank())Button("Participer",accent=true){act("rsvp",pid)}
                    TextAction("Décliner"){act("leave",pid)}
                }else{
                    if(winner.isNotBlank() && animate){
                        MokaDraw(members.map{Pick(it.str("title"),it.str("imdb"))},Pick(winner,group.str("winnerArt"))){animate=false}
                    }else if(winner.isNotBlank()){
                        Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(16.dp)){
                            TitleArt(winner,group.str("winnerArt"),68)
                            Column(Modifier.weight(1f)){Label("Film retenu",14,pink);Label(winner,24,Color.White,true)}
                        }
                        if(mine)QuietAction("Programmer ce film",Icons.Outlined.CalendarToday){plan(Pick(winner,group.str("winnerArt")))}
                        when{
                            !mine && group.str("room").isNotBlank()->Button("Ouvrir la séance Together",accent=true){watch(group.str("room"))}
                            mine && room.isNotBlank()->Button("Inviter le groupe dans ma séance Together",accent=true){act("invite-group",pid){put("room",room)}}
                            mine->Label("Lance le titre et crée une séance Together dans le lecteur. Reviens dans Lounge pour envoyer l’invitation au groupe.",14)
                            else->Label("Le vote est terminé. L’hôte peut partager une séance Together ici.",14)
                        }
                    }else{
                        if(members.none{it.flag("self") && it.str("title").isNotBlank()}){
                            FavoriteEntry(-1,proposal,editing,{proposal=Pick(it);editing=true},{proposal=it;editing=false},"",{})
                            if(proposal.title.isNotBlank())Button("Proposer",accent=true){
                                val chosen=proposal
                                act("propose",pid){put("title",chosen.title.trim());put("imdb",chosen.id)}
                            }
                        }
                        val choices=members.filter{it.str("title").isNotEmpty()}
                        if(members.size<3){
                            Label(if(members.size==1)"En attente de tes invités. Le vote commence à trois."
                                  else if(choices.size<2)"À deux, chacun propose un titre pour le tirage."
                                  else if(!mine)"L’hôte peut maintenant lancer le tirage."
                                  else "Le même film sera retenu pour vous deux.",14,pale)
                            choices.forEach{option->
                                Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(14.dp)){
                                    TitleArt(option.str("title"),option.str("imdb"),45)
                                    Column{Short(option.str("title"),17);Short(option.str("name"),14,muted,false)}
                                }
                            }
                            if(mine && members.size==2 && choices.size==2)
                                Button("Tirer au sort",accent=true,icon=Icons.Outlined.Shuffle){animate=true;act("toss",pid)}
                        }else if(choices.isNotEmpty()){
                            Label("Vote pour la proposition d’un ami. Tu peux changer d’avis jusqu’à la clôture.",14)
                            val total=choices.sumOf{it.str("votes").toIntOrNull()?:0}
                            choices.forEach{m->
                                val option=m.str("id")
                                val picked=!m.flag("self") && option==group.str("choice")
                                val count=m.str("votes").toIntOrNull()?:0
                                val fraction by androidx.compose.animation.core.animateFloatAsState(count.toFloat()/total.coerceAtLeast(1),
                                    androidx.compose.animation.core.tween(240))
                                val filmRow:@Composable RowScope.()->Unit={
                                    TitleArt(m.str("title"),m.str("imdb"),58)
                                    Column(Modifier.weight(1f).padding(horizontal=6.dp),verticalArrangement=Arrangement.spacedBy(7.dp)){
                                        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
                                            Box(Modifier.weight(1f)){Label(m.str("title"),18,Color.White,true)}
                                            if(picked){Glyph(Icons.Outlined.CheckCircle,18,pink);Short("Ton vote",14,pink)}
                                        }
                                        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                                            Box(Modifier.weight(1f)){Short("Proposé par "+m.str("name"),14,muted,false)}
                                            Short(if(count==1)"1 vote" else "$count votes",14,pale)
                                        }
                                        Box(Modifier.fillMaxWidth().height(4.dp).background(Color.White.copy(.1f),field)){
                                            Spacer(Modifier.fillMaxHeight().fillMaxWidth(fraction).background(if(picked)pink else muted,field))
                                        }
                                    }
                                }
                                if(m.flag("self"))Row(Modifier.fillMaxWidth().padding(13.dp),verticalAlignment=Alignment.CenterVertically,
                                    horizontalArrangement=Arrangement.spacedBy(10.dp),content=filmRow)
                                else Tile(Modifier.fillMaxWidth(),picked,{act("vote",pid){put("option",option)}},filmRow)
                            }
                        }
                        if(members.size>=3 && mine && choices.any{it.str("votes")!="0"}){
                            Label("En cas d’égalité, le film sera tiré au sort.",13)
                            Button("Clore le vote",accent=true){act("decide",pid)}
                        }
                    }
                    if(confirm){
                        Row(horizontalArrangement=Arrangement.spacedBy(12.dp)){
                            Button("Annuler"){confirm=false}
                            Button(if(mine)"Terminer pour tous" else "Confirmer le départ"){act("leave",pid)}
                        }
                    }else TextAction(if(mine)"Terminer la soirée" else "Quitter la soirée"){confirm=true}
                }
            }
        }
    }
    if(circles.none{it.flag("mine")}){
        Section("Qui veux-tu inviter ?")
        ContactSelector(friends,selected){selected=it}
        if(selected.isNotEmpty())Button(if(selected.size==1)"Envoyer l’invitation" else "Envoyer les invitations",accent=true,icon=Icons.Outlined.Send){
            act("start"){put("ids",JsonArray(selected.map{JsonPrimitive(it)}))}
        }
    }
    if(friends.isNotEmpty()||info.flag("available")){
        Rule()
        Choice("Libre pour une séance",info.flag("available"),
            if(info.flag("available"))"Tes amis voient ta disponibilité. Tu peux la retirer à tout moment."
            else "Signale à tes amis que tu es libre pendant quatre heures.",availability)
    }
}
