package com.nuvio.app.nawflix

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nuvio.app.features.home.MetaPreview
import com.nuvio.app.features.search.SearchRepository
import com.nuvio.app.features.watched.WatchedItem
import com.nuvio.app.features.watched.WatchedRepository
import com.nuvio.app.features.watchprogress.WatchProgressClock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.encodeToString
import com.nuvio.app.features.profiles.ProfileRepository
import kotlinx.coroutines.flow.update

data class LetterboxdFilm(val name: String, val year: String)

/** Reads the watched.csv of a Letterboxd export. No network, so it can be tested. */
object LetterboxdExport {
    fun films(csv: String): List<LetterboxdFilm> {
        val rows = rows(csv.removePrefix("\uFEFF"))
        val header = rows.firstOrNull() ?: return emptyList()
        val name = header.indexOf("Name")
        val year = header.indexOf("Year")
        if (name < 0 || year < 0) return emptyList()
        return rows.drop(1).mapNotNull { row ->
            val title = row.getOrNull(name)?.trim().orEmpty()
            if (title.isEmpty()) null else LetterboxdFilm(title, row.getOrNull(year)?.trim().orEmpty())
        }.distinct()
    }

    internal fun rows(csv: String): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        val cell = StringBuilder()
        var quoted = false
        var index = 0
        while (index < csv.length) {
            val char = csv[index]
            when {
                quoted && char == '"' && csv.getOrNull(index + 1) == '"' -> { cell.append('"'); index++ }
                char == '"' -> quoted = !quoted
                !quoted && char == ',' -> { row.add(cell.toString()); cell.clear() }
                !quoted && char == '\n' -> {
                    row.add(cell.toString().removeSuffix("\r"))
                    cell.clear()
                    rows.add(row)
                    row = mutableListOf()
                }
                else -> cell.append(char)
            }
            index++
        }
        if (cell.isNotEmpty() || row.isNotEmpty()) {
            row.add(cell.toString().removeSuffix("\r"))
            rows.add(row)
        }
        require(!quoted)
        return rows
    }

    private fun plain(title: String) = title.lowercase().filter { it.isLetterOrDigit() }

    /** The film of the catalogs that is this one: same title and same year, never a guess. */
    fun match(film: LetterboxdFilm, found: List<MetaPreview>): MetaPreview? = found.firstOrNull {
        it.type.equals("movie", ignoreCase = true) && plain(it.name) == plain(film.name) &&
            (film.year.isEmpty() || it.releaseInfo?.startsWith(film.year) == true)
    }
}

// Portable, profile-scoped representation. One row per diary entry, even
// when a movie has been watched twice. A watchlist is never viewing evidence.
internal typealias FilmRows = Map<String,List<List<String>>>
internal fun lbSection(path:String):String? {
    val lower=path.lowercase()
    return when {
        lower in listOf("watched.csv","watchlist.csv","diary.csv","ratings.csv","reviews.csv") -> lower.removeSuffix(".csv")
        lower=="likes/films.csv" -> "likes"
        lower.matches(Regex("lists/[^/]+\\.csv")) -> "list:"+path.substringAfter('/').dropLast(4).take(160)
        else -> null
    }
}
internal fun parseFilms(files:Map<String,String>):FilmRows {
    val data=linkedMapOf<String,List<List<String>>>()
    for((path,csv) in files) {
        var section=lbSection(path)?:continue
        val rows=LetterboxdExport.rows(csv.removePrefix("\uFEFF"))
        val h=rows.indexOfFirst{"Name" in it && "Year" in it}
        if(h<0)continue
        if(section.startsWith("list:")){
            val name=rows.take(h).firstOrNull{it.size>=2 && it[0].matches(Regex("\\d{4}-\\d\\d-\\d\\d"))}?.getOrNull(1)?.trim()
            if(!name.isNullOrEmpty())section="list:"+name.take(160)
            val original=section
            var i=2
            while(section in data)section=original.take(156)+" ("+(i++)+")"
        }
        val header=rows[h]
        val parsed=rows.drop(h+1).mapNotNull{row->
            fun field(key:String)=row.getOrNull(header.indexOf(key))?.trim().orEmpty()
            val title=field("Name").take(280)
            if(title.isEmpty())return@mapNotNull null
            val date=field("Watched Date").ifBlank {field("Date")}
            val rating=field("Rating").takeIf{it.toDoubleOrNull()?.let{v->v in 0.5..5.0 && v*2%1==0.0}==true}.orEmpty()
            val note=when{
                section=="reviews" ->field("Review")
                section.startsWith("list:")->field("Notes")
                else->""
            }
            val values=listOf(title,field("Year").takeIf{it.matches(Regex("[0-9]{4}"))}.orEmpty(),
                date.takeIf{it.matches(Regex("[0-9]{4}-[0-9]{2}-[0-9]{2}"))}.orEmpty(),rating,
                if(field("Rewatch").equals("yes",true))"Yes" else "",field("Tags").take(350),note.take(12000))
            values.take(maxOf(2,1+values.indexOfLast{it.isNotEmpty()}))
        }
        data[section]=if(section=="watched"||section=="watchlist")parsed.distinctBy{it.film()} else parsed
    }
    return data
}
internal fun List<String>.film()=LetterboxdFilm(this[0],this[1])
// Titles picked by hand: name, year, id, type, title, release, poster.
internal fun FilmRows.fiches()=get("fiches").orEmpty().filter{it.size>=7}.associateBy{it.film()}
internal fun FilmRows.withFiche(film:LetterboxdFilm,item:MetaPreview?):FilmRows{
    val rows=get("fiches").orEmpty().filterNot{it.size<7||it.film()==film}+listOfNotNull(item?.let{
        listOf(film.name,film.year,it.id.take(200),if(it.type.equals("series",true))"series" else "movie",
            it.name.take(280),it.releaseInfo.orEmpty().take(50),it.poster?.takeIf{url->url.startsWith("https://")&&url.length<=2000}.orEmpty())
    })
    return if(rows.isEmpty())this-"fiches" else this+("fiches" to rows)
}
internal fun FilmRows.seen()=(get("watched").orEmpty()+get("diary").orEmpty()).map{it.film()}.distinct()

object LetterboxdImport {
    private val scope=CoroutineScope(SupervisorJob()+Dispatchers.Default)
    private val _status=MutableStateFlow<String?>(null)
    val status=_status.asStateFlow()
    internal val version=MutableStateFlow(0)
    internal fun read(key:String):FilmRows {
        return runCatching { Json.decodeFromString<FilmRows>(Nawflix.platform.load(key)?:"{}") }.getOrDefault(emptyMap())
    }
    internal val lock=kotlinx.coroutines.sync.Mutex()
    internal fun replace(key:String,data:FilmRows,dirty:Boolean){
        val serialized=Json.encodeToString(data)
        Nawflix.platform.save(key,serialized)
        Nawflix.platform.save(key+"_pending",if(dirty)"1" else "")
        version.update{it+1}
    }
    internal fun message(msg:String){_status.value=msg}
    fun setFiche(film:LetterboxdFilm,item:MetaPreview?,previous:MetaPreview?){
        val key=Nawflix.platform.letterboxdKey()
        val slot=ProfileRepository.activeProfileId
        scope.launch{
            lock.lock()
            try{
                if(slot!=ProfileRepository.activeProfileId||Nawflix.platform.letterboxdKey()!=key)return@launch
                val data=read(key)
                replace(key,data.withFiche(film,item),true)
                // A wrong automatic match may have been marked as watched: move the mark.
                if(film !in data.seen())return@launch
                WatchedRepository.ensureLoaded()
                if(previous!=null&&previous.id!=item?.id)
                    WatchedRepository.unmarkWatchedLocally(WatchedRepository.uiState.value.items.filter{it.id==previous.id&&it.type==previous.type})
                if(item!=null&&item.type.equals("movie",true))WatchedRepository.markWatchedLocally(listOf(
                    WatchedItem(item.id,item.type,item.name,poster=item.poster,releaseInfo=item.releaseInfo,markedAtEpochMs=WatchProgressClock.nowEpochMs())
                ))
            }finally{lock.unlock()}
        }
    }
    @kotlin.concurrent.Volatile private var running=false
    fun start() {
        if(running)return
        val key=Nawflix.platform.letterboxdKey()
        val slot=ProfileRepository.activeProfileId
        fun current()=slot==ProfileRepository.activeProfileId&&Nawflix.platform.letterboxdKey()==key
        running=true
        scope.launch{
            try{
                val files=Nawflix.platform.pickLetterboxdFiles()
                if(files.isEmpty()||!current())return@launch
                val imported=parseFilms(files)
                if(imported.values.all{it.isEmpty()}){
                    message("Choisis le ZIP Letterboxd ou un CSV portant son nom d’origine.")
                    return@launch
                }
                val previous=read(key)
                val data=(if(files.size>1&&"watched" in imported)previous.filterKeys{!it.startsWith("list:")} else previous)+imported
                if(!current())return@launch
                lock.lock()
                try{
                    if(!current())return@launch
                    replace(key,data,true)
                }finally{lock.unlock()}
                val movies=data.seen()
                val count=data["watchlist"].orEmpty().size
                val summary="${movies.size} films vus · $count à voir"
                message(summary)
                WatchedRepository.ensureLoaded()
                val existing=WatchedRepository.uiState.value.items.filter{it.type=="movie"}.map{LetterboxdFilm(it.name,it.releaseInfo.orEmpty().take(4))}.toSet()
                for(group in movies.filterNot{it in existing||it in data.fiches()}.chunked(3)){
                    if(!current())break
                    val found=coroutineScope{group.map{film->async{
                        try{LetterboxdExport.match(film,SearchRepository.searchTitles(film.name))}
                        catch(e:CancellationException){throw e}
                        catch(_:Exception){null}
                    }}.awaitAll().filterNotNull()}
                    if(!current())break
                    if(found.isNotEmpty()){
                        val now=WatchProgressClock.nowEpochMs()
                        WatchedRepository.markWatchedLocally(found.map{
                            WatchedItem(it.id,it.type,it.name,poster=it.poster,releaseInfo=it.releaseInfo,markedAtEpochMs=now)
                        })
                    }
                }
            }catch(e:CancellationException){throw e}
            catch(_:Exception){message("Impossible de lire cet export Letterboxd. Vérifie le ZIP ou le CSV.")}
            finally{running=false}
        }
    }
}

@Composable
fun LetterboxdSettings() {
    val status by LetterboxdImport.status.collectAsState()
    Column(Modifier.fillMaxWidth().padding(vertical=12.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
        Text("Letterboxd",color=Color.White,style=MaterialTheme.typography.titleMedium)
        Text("Choisis le ZIP exporté depuis Letterboxd ou un CSV. Les films vus, la watchlist, les notes, le journal, les critiques, les films aimés et les listes seront enregistrés sur ton profil et synchronisés si ton compte est lié.",color=Muted,fontSize=13.sp)
        NawflixButton("Importer Letterboxd",{LetterboxdImport.start()})
        status?.let{Text(it,color=Muted,fontSize=13.sp)}
    }
}
