package com.nuvio.app.features.player

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.serialization.Serializable

internal val ratingCreditTypes=setOf("movie-credits","end-credits","credits","outro","ed","mixed-ed")

@Serializable
data class LoungeRatingUi(val token:String,val title:String,val phase:String="ready",val stars:Int=0)

internal object LoungeRating {
    val state=MutableStateFlow<LoungeRatingUi?>(null)
    var answer: ((String,Int)->Unit)?=null
}
