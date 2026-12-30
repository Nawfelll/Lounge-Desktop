package com.nawflix.friend

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import kotlinx.coroutines.*
import kotlinx.serialization.json.*

@Composable
internal fun SharingNotice(){
    Label("Sur les nouveaux profils, tes amis voient ta présence, le titre en cours, ton historique et tes notes. Tu peux modifier le partage dans Confidentialité.",14,pale)
}

private val sections=listOf("Amis","Groupes","Soirée","Activité","Profil")

@Composable
internal fun LoungeTabs(current:String,info:JsonObject,open:(String)->Unit){
    BoxWithConstraints(Modifier.fillMaxWidth()){
        val compact=maxWidth<870.dp
        val wrapped=maxWidth<560.dp
        val textSize=if(compact)16 else 19
        val tabs:@Composable RowScope.(List<String>)->Unit={titles->
            titles.forEach{title->
                if(title=="Profil" && !wrapped)Spacer(Modifier.weight(1f))
                val chosen=title==current
                val source=remember{MutableInteractionSource()}
                val hover by source.collectIsHoveredAsState()
                val focus by source.collectIsFocusedAsState()
                val tint by animateColorAsState(when{chosen->pink;hover||focus->Color.White;else->Color(0xFFBFBDC6)},tween(140))
                val width by animateFloatAsState(if(chosen).72f else if(hover).3f else 0f,tween(190))
                Column(Modifier.width(IntrinsicSize.Max).clip(RoundedCornerShape(9.dp))
                    .border(1.dp,if(focus)pink else Color.Transparent,RoundedCornerShape(9.dp))
                    .semantics{selected=chosen}.clickable(interactionSource=source,indication=null,role=Role.Tab){open(title)},
                    horizontalAlignment=Alignment.CenterHorizontally){
                    Row(Modifier.height(if(compact)44.dp else 50.dp).padding(horizontal=if(compact)3.dp else 6.dp),
                        verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
                        if(title=="Profil"){
                            Box(Modifier.border(1.5.dp,if(chosen)pink else Color.Transparent,CircleShape).padding(3.dp)){
                                Face(info.str("portrait"),info.str("me"),if(compact)23 else 28)
                            }
                        }
                        BasicText(title,maxLines=1,softWrap=false,style=TextStyle(
                            fontFamily=MaterialTheme.typography.titleLarge.fontFamily,fontSize=textSize.sp,
                            fontWeight=if(chosen)FontWeight.Bold else FontWeight.Medium,letterSpacing=(-.3).sp,color=tint))
                        val asks=info.str("groupAsks").toIntOrNull()?:0
                        if(title=="Groupes" && asks>0)Box(Modifier.semantics(mergeDescendants=true){contentDescription="$asks demandes à traiter"}
                            .background(pink,CircleShape).padding(horizontal=7.dp,vertical=1.dp)){Short(asks.toString(),12,night)}
                    }
                    Spacer(Modifier.fillMaxWidth(width).height(3.dp).background(if(chosen)pink else muted,CircleShape))
                }
            }
        }
        Column(Modifier.fillMaxWidth().selectableGroup()){
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,
                horizontalArrangement=Arrangement.spacedBy(if(compact)8.dp else 20.dp)){
                tabs(if(wrapped)sections.take(3) else sections)
            }
            if(wrapped)Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(14.dp)){tabs(sections.takeLast(2))}
            Rule()
        }
    }
}

@Composable
internal fun LoungeProfile(info:JsonObject,profileName:String,run:FriendAction,history:()->Unit={},portrait:()->Unit){
    val name=info.str("me")
    val avatar=info.str("portrait")
    val url=LocalPortraits.current.urls[avatar]
    val address=info.address()
    val local=LocalArtIds.current
    val ids=info.picks().take(3).map{film->
        film.id.ifBlank{local[filmKey(film.title)]?:featuredTitles.firstOrNull{it.title.equals(film.title,true)}?.id.orEmpty()}
    }
    val key=ProfileArt(name,address,avatar,url,info.str("banner"),info.str("ornament"),info.films().take(3),ids)
    var previous by remember{mutableStateOf<ByteArray?>(null)}
    var bytes by remember(key){mutableStateOf<ByteArray?>(null)}
    var error by remember(key){mutableStateOf(false)}
    var retry by remember{mutableStateOf(0)}
    var saving by remember{mutableStateOf(false)}
    var status by remember(key){mutableStateOf("")}
    var draft by remember(name){mutableStateOf(name)}
    val scope=rememberCoroutineScope()
    LaunchedEffect(key,retry){
        error=false
        try{
            if(previous!=null)delay(180)
            val logos=key.ids.distinct().filter{posterUrl(it)!=null}.map{id->async(Dispatchers.IO){id to filmLogo(id)}}.awaitAll().toMap()
            bytes=withContext(Dispatchers.IO){profileImage(key,logos)}
            previous=bytes
        }
        catch(e:CancellationException){throw e}
        catch(_:Exception){error=true}
    }
    val card:@Composable ()->Unit={
        val source=remember{MutableInteractionSource()}
        val hover by source.collectIsHoveredAsState()
        val focus by source.collectIsFocusedAsState()
        BoxWithConstraints(Modifier.fillMaxWidth().aspectRatio(2f).clip(RoundedCornerShape(21.dp)).background(surface)){
            val photo=if(error)null else bytes?:previous
            if(photo!=null)AsyncImage(model=photo,contentDescription="Carte Lounge de $name",modifier=Modifier.matchParentSize(),contentScale=ContentScale.FillBounds,filterQuality=FilterQuality.Medium)
            else Box(Modifier.align(Alignment.Center)){if(error)QuietAction("Recharger la carte",Icons.Outlined.Refresh){retry++}else Short("Création de la carte…",15,muted)}
            if(address.isNotEmpty()){
                val clipboard=androidx.compose.ui.platform.LocalClipboardManager.current
                var copied by remember(address){mutableStateOf(false)}
                LaunchedEffect(copied){if(copied){delay(1800);copied=false}}
                Box(Modifier.align(Alignment.TopEnd).padding(10.dp).clip(CircleShape)
                    .background(Color.Black.copy(.58f)).semantics{contentDescription=if(copied)"Identifiant copié" else "Copier mon identifiant"}
                    .clickable(role=Role.Button){copied=runCatching{clipboard.setText(androidx.compose.ui.text.AnnotatedString(address))}.isSuccess}
                    .padding(10.dp)){
                    Glyph(if(copied)Icons.Outlined.Check else Icons.Outlined.ContentCopy,18,if(copied)pink else Color.White)
                }
                Box(Modifier.offset(maxWidth*.235f,maxHeight*.49f).width(maxWidth*.45f).height(maxHeight*.12f)
                    .clickable(onClickLabel="Copier "+address){copied=runCatching{clipboard.setText(androidx.compose.ui.text.AnnotatedString(address))}.isSuccess})
            }
            Box(Modifier.offset(maxWidth*.0675f,maxHeight*.345f).size(maxWidth*.155f).clip(CircleShape)
                .border(2.dp,if(focus||hover)pink else Color.Transparent,CircleShape)
                .semantics{contentDescription="Modifier la photo de profil"}
                .clickable(interactionSource=source,indication=null,role=Role.Button,onClick=portrait),
                contentAlignment=Alignment.Center){
                if(hover||focus){
                    Box(Modifier.matchParentSize().background(Color.Black.copy(.5f)))
                    Glyph(Icons.Outlined.PhotoCamera,24,Color.White)
                }
            }
        }
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
            val image=bytes
            if(image!=null)ShyMoka { Button(if(saving)"Enregistrement…" else "Télécharger ma carte",accent=true,icon=Icons.Outlined.FileDownload){
                if(!saving){
                    saving=true
                    scope.launch{
                        try{
                            val file=saveProfileImage(image)
                            status="Enregistrée dans Téléchargements / Lounge sous "+file.name
                        }catch(e:CancellationException){throw e}
                        catch(_:Exception){status="Impossible d’enregistrer la carte. Vérifie le dossier Téléchargements."}
                        finally{saving=false}
                    }
                }
            } }
            if(image==null && previous!=null && !error)Short("Mise à jour de la carte…",14,muted,false)
        }
        if(status.isNotEmpty())Label(status,14,pale)
    }
    val suffix=info.address().substringAfterLast('#',"")
    var digits by remember(suffix){mutableStateOf(suffix)}
    var editing by remember(name,suffix){mutableStateOf(false)}
    val editor:@Composable ()->Unit={
        Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(14.dp)){
            Box(Modifier.clip(CircleShape).clickable(onClickLabel="Changer de portrait",onClick=portrait)){
                Face(avatar,name,58)
            }
            Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(3.dp)){
                Short(name,24,Color.White)
                Short("Profil Lounge",14,muted,false)
            }
        }
        if(editing){
            AliasEditor(draft,profileName){draft=it}
            HashtagField(digits){digits=it}
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),verticalAlignment=Alignment.CenterVertically){
                if((cleanAlias(draft)!=name || digits!=suffix) && usableAlias(draft) && digits.length==4){
                    Button("Enregistrer le pseudo",accent=true,icon=Icons.Outlined.Check){run("profile"){put("avatar",avatar);put("name",cleanAlias(draft));put("digits",digits)}}
                }
                QuietAction("Annuler",Icons.Outlined.Undo){draft=name;digits=suffix;editing=false}
            }
        }else{
            QuietAction("Modifier mon pseudo",Icons.Outlined.Edit){editing=true}
        }
        Rule()
        QuietAction("Mon historique",Icons.Outlined.History,action=history)
    }
    if(LocalSmall.current){
        card()
        editor()
    }else{
        Row(Modifier.fillMaxWidth().padding(top=10.dp),horizontalArrangement=Arrangement.spacedBy(34.dp)){
            Column(Modifier.weight(1.8f),verticalArrangement=Arrangement.spacedBy(16.dp)){card()}
            Column(Modifier.weight(1f).padding(top=10.dp),verticalArrangement=Arrangement.spacedBy(18.dp)){editor()}
        }
    }
}

