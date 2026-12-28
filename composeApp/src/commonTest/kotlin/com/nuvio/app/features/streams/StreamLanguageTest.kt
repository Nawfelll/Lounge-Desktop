package com.nuvio.app.features.streams

import kotlin.test.Test
import kotlin.test.assertEquals

class StreamLanguageTest {
    private fun rank(label: String) = StreamLanguage.rank(label, listOf("fr"))

    @Test
    fun `french voices and several languages come first`() {
        listOf(
            "Dune.2021.MULTi.2160p.WEB.H265", "Dune 2021 VFF 1080p", "Dune.2021.TRUEFRENCH.1080p",
            "4K 🇬🇧 / 🇫🇷", "Dual Audio 1080p", "Film VFQ", "MULTI VOSTFR",
        ).forEach { assertEquals(0, rank(it), it) }
    }

    @Test
    fun `an unlabelled version stays ahead of a foreign one`() {
        assertEquals(1, rank("Dune.2021.2160p.WEB.H265"))
        listOf("Dune.2021.VOSTFR.1080p", "Dune ITA 1080p", "🇪🇸 1080p", "Dune.GERMAN.1080p", "Dune SUBFRENCH")
            .forEach { assertEquals(2, rank(it), it) }
    }

    @Test
    fun `the order of the extensions is kept inside a rank and without a language`() {
        fun item(name: String) = StreamItem(name = name, url = "https://example.com/$name", addonName = "A", addonId = "a")
        val list = listOf("4K ENGLISH", "4K", "4K MULTI", "1080p VFF", "720p MULTI").map(::item)
        assertEquals(listOf("4K MULTI", "1080p VFF", "720p MULTI", "4K", "4K ENGLISH"), StreamLanguage.sort(list, listOf("fr")).map { it.name })
        assertEquals(list, StreamLanguage.sort(list, emptyList()))
    }
}
