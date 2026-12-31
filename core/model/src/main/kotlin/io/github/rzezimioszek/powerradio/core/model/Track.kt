package io.github.rzezimioszek.powerradio.core.model

import kotlinx.serialization.Serializable

/** Aktualnie grany utwór lub audycja, odczytany z metadanych strumienia. */
@Serializable
data class Track(
    val title: String,
    val artist: String? = null,
) {
    companion object {
        private val separators = listOf(" - ", " – ", " — ")

        /**
         * Rozbija typowy tytuł ICY (`StreamTitle`) w formacie „Wykonawca - Tytuł”.
         * Zwraca null dla pustych lub bezwartościowych wpisów (np. sama nazwa stacji).
         */
        fun fromStreamTitle(raw: String?, stationName: String? = null): Track? {
            val text = raw?.trim()?.trim('-', '–', '—', ' ')?.takeIf { it.isNotEmpty() } ?: return null
            if (stationName != null && text.equals(stationName.trim(), ignoreCase = true)) return null

            // Dzielimy na pierwszym (najwcześniejszym) separatorze, bo tytuły same bywają z myślnikami.
            val (index, separator) = separators
                .map { text.indexOf(it) to it }
                .filter { it.first > 0 }
                .minByOrNull { it.first }
                ?: return Track(title = text)
            val artist = text.substring(0, index).trim()
            val title = text.substring(index + separator.length).trim()
            return if (title.isEmpty()) Track(title = text) else Track(title = title, artist = artist)
        }
    }
}
