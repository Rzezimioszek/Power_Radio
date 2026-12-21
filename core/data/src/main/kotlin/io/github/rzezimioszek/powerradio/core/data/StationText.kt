package io.github.rzezimioszek.powerradio.core.data

import java.text.Normalizer

internal object StationText {
    private val diacritics = Regex("\\p{Mn}+")
    private val nonAlnum = Regex("[^a-z0-9]+")

    /** „Polskie Radio Trójka” → „polskie radio trojka” (do wyszukiwania). */
    fun searchKey(vararg parts: String?): String =
        parts.filterNotNull().joinToString(" ") { fold(it) }.replace(nonAlnum, " ").trim()

    /**
     * Klucz do wykrywania duplikatów: bez „radio” (także w środku: „Antyradio” = „Anty Radio”),
     * spacji i znaków specjalnych. „Radio RMF FM” → „rmffm”.
     */
    fun identityKey(name: String): String {
        val compact = fold(name).replace(nonAlnum, "")
        return compact.replace("radio", "").ifEmpty { compact }
    }

    /** Adres bez protokołu, zapytania i końcowego „/” — ten sam strumień po http i https to duplikat. */
    fun streamKey(url: String): String =
        url.lowercase().substringAfter("://").substringBefore('?').trimEnd('/')

    private fun fold(text: String): String =
        Normalizer.normalize(text.lowercase().replace('ł', 'l'), Normalizer.Form.NFD).replace(diacritics, "")
}
