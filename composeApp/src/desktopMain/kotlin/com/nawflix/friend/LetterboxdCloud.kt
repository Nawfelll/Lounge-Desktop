package com.nawflix.friend

import com.nuvio.app.features.profiles.ProfileRepository
import com.nuvio.app.nawflix.*
import kotlinx.serialization.json.*
import kotlinx.coroutines.sync.withLock

// Use only a personal, already bound PC profile. Web imports do not modify
// native tracker history or upload reviews to social features.
internal suspend fun mirrorLetterboxd(account:String,client:FriendClient,valid:()->Boolean) {
    LetterboxdImport.lock.withLock{syncImport(account,client,valid)}
}
private suspend fun syncImport(account:String,client:FriendClient,valid:()->Boolean){
    val owner=linkedOwner(account)?:return
    val slot=ProfileRepository.activeProfileId
    val platform=Nawflix.platform
    val key="cinema_letterboxd_"+fingerprint(account)
    fun current()=valid() && currentPlayback()==account && linkedOwner(account)==owner &&
        slot==ProfileRepository.activeProfileId && key==platform.letterboxdKey()
    if(!current())return
    val base=platform.load(key+"_revision")?.toLongOrNull()?:0L
    val write=platform.load(key+"_pending")=="1"
    val raw=if(write)platform.load(key)?:return else null
    if(raw!=null&&(raw.toByteArray().size>=949950||LetterboxdImport.read(key).values.sumOf{it.size}>30000)){
        LetterboxdImport.message("Import conservé sur cet appareil. Trop de données pour la synchronisation.")
        return
    }
    val result=client.call("f-letterboxd"){
        put("owner",owner);put("slot",slot);put("base",base)
    }
    if(!current())return
    val remote=result.str("revision").toLong()
    if(write){
        if(base!=remote){
            // Preserve both copies until the user repeats their import.
            platform.save(key+"_revision",remote.toString())
            platform.save(key+"_pending","conflict")
            LetterboxdImport.message("Un autre import existe sur le Web. Réimporte le fichier pour le remplacer.")
            return
        }
        val saved=client.call("f-letterboxd-save"){
            put("owner",owner);put("slot",slot);put("base",base)
            put("data",Json.parseToJsonElement(checkNotNull(raw)))
        }
        if(!current())return
        platform.save(key+"_revision",saved.str("revision").toLong().toString())
        if(raw==platform.load(key))platform.save(key+"_pending","")
    }else if(remote!=base&&remote>0&&platform.load(key+"_pending").isNullOrEmpty()){
        val data=Json.decodeFromJsonElement<FilmRows>(result.getValue("data"))
        if(!current()||!platform.load(key+"_pending").isNullOrEmpty())return
        LetterboxdImport.replace(key,data,false)
        platform.save(key+"_revision",remote.toString())
    }
}
