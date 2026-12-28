package com.nuvio.app.features.streams

import com.nuvio.app.features.player.AudioLanguageOption
import com.nuvio.app.features.player.DeviceLanguagePreferences
import com.nuvio.app.features.player.PlayerSettingsUiState
import com.nuvio.app.features.player.normalizeLanguageCode
import com.nuvio.app.features.player.resolvePreferredAudioLanguageTargets

/**
 * What the name of a version says about its spoken languages. Extensions have no field for it:
 * release names ("MULTI", "VFF", "TRUEFRENCH") and flags are all there is.
 */
internal object StreamLanguage {
    private val several = Regex("""(?<![a-z])(multi|multi[ ._-]?audio|dual[ ._-]?audio)(?![a-z])""", RegexOption.IGNORE_CASE)

    // Subtitles only: the voice stays the original one.
    private val subtitled = Regex("""(?<![a-z])(vostfr|vost|subfrench|sub[ ._-]?fr|legendado)(?![a-z])""", RegexOption.IGNORE_CASE)

    private val spoken: Map<String, Pair<Regex, List<String>>> = mapOf(
        "fr" to (words("vf", "vff", "vfq", "vfi", "vf2", "vof", "truefrench", "french", "français", "francais") to listOf("🇫🇷")),
        "en" to (words("english", "eng") to listOf("🇬🇧", "🇺🇸")),
        "es" to (words("spanish", "castellano", "latino", "español") to listOf("🇪🇸", "🇲🇽")),
        "de" to (words("german", "deutsch") to listOf("🇩🇪")),
        "it" to (words("italian", "ita", "italiano") to listOf("🇮🇹")),
        "pt" to (words("portuguese", "dublado", "português") to listOf("🇵🇹", "🇧🇷")),
        "ja" to (words("japanese") to listOf("🇯🇵")),
        "ko" to (words("korean") to listOf("🇰🇷")),
        "ru" to (words("russian") to listOf("🇷🇺")),
        "hi" to (words("hindi") to listOf("🇮🇳")),
        "pl" to (words("polish", "lektor") to listOf("🇵🇱")),
        "tr" to (words("turkish") to listOf("🇹🇷")),
        "nl" to (words("dutch") to listOf("🇳🇱")),
    )

    private fun words(vararg names: String) =
        Regex("(?<![\\p{L}])(" + names.joinToString("|") + ")(?![\\p{L}])", RegexOption.IGNORE_CASE)

    /** 0: speaks one of [targets], or several languages. 1: does not say. 2: only announces something else. */
    fun rank(label: String, targets: List<String>): Int {
        val text = subtitled.replace(label, " ")
        if (several.containsMatchIn(text)) return 0
        val found = spoken.filterValues { (words, flags) -> words.containsMatchIn(text) || flags.any(text::contains) }.keys
        val wanted = targets.map { it.substringBefore('-').lowercase() }
        return when {
            found.any { it in wanted } -> 0
            found.isEmpty() && text == label -> 1
            else -> 2
        }
    }

    /** Keeps the order of the extensions, usually by quality, inside each rank. */
    fun sort(streams: List<StreamItem>, targets: List<String>): List<StreamItem> =
        if (targets.isEmpty()) streams else streams.sortedBy { rank(it.languageLabel(), targets) }

    private fun StreamItem.languageLabel(): String =
        listOfNotNull(name, title, description, behaviorHints.filename).joinToString(" ")
}

/** Empty when the viewer wants the original version or the default track: the order of the extensions is then kept. */
internal fun PlayerSettingsUiState.versionLanguages(): List<String> =
    when (normalizeLanguageCode(preferredAudioLanguage)) {
        AudioLanguageOption.ORIGINAL, AudioLanguageOption.DEFAULT -> emptyList()
        // The first language only: a second one must not weigh as much as the one asked for.
        else -> resolvePreferredAudioLanguageTargets(
            preferredAudioLanguage = preferredAudioLanguage,
            secondaryPreferredAudioLanguage = null,
            deviceLanguages = DeviceLanguagePreferences.preferredLanguageCodes(),
        ).take(1)
    }
