package com.nawflix.friend

import com.nuvio.app.features.party.PartyRepository
import com.nuvio.app.features.player.LoungeContact
import com.nuvio.app.features.player.LoungePlayer
import kotlinx.serialization.json.*

internal fun JsonObject.loungeContacts()=rows("contacts").filter{it.str("kind")=="friend"}.map{p->
    val status=when{
        p.str("room").isNotBlank()->"invited"
        p.flag("offered")->"sent"
        p.flag("waiting")->if(p.flag("asked"))"asked" else "request"
        p.flag("allowJoin") && p.flag("online")->"open"
        else->"idle"
    }
    LoungeContact(p.str("id"),p.str("name"),p.flag("online"),status,p.str("title"),p.str("room"))
}.sortedBy{when(it.status){"invited","request"->0;else->if(it.online)1 else 2}}

internal fun attachLounge(identity:()->String?,load:(String)->String?){
    LoungePlayer.exchange=call@{action,edge,code->
        val owner=identity() ?: return@call null
        val slot=friendStore(owner)
        val token=FriendAccess.read(load(slot))?.token ?: return@call null
        val client=FriendClient(friendDomain,token,{identity()==owner && FriendAccess.read(load(slot))?.token==token},PartyRepository)
        client.call("f-"+action){
            if(edge.isNotBlank())put("id",edge)
            if(code.isNotBlank())put("room",code)
        }.loungeContacts()
    }
}
