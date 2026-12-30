package io.github.rzezimioszek.powerradio.core.model

import java.util.Locale

/**
 * Polskie nazwy gatunków do wyświetlania. W danych zostają tagi z `stations.json` i Radio Browser
 * (małe litery, zwykle po angielsku), bo po nich działa filtrowanie i wyszukiwanie.
 */
object Genres {
    private val names = mapOf(
        "news" to "Informacje",
        "information" to "Informacje",
        "local news" to "Wiadomości lokalne",
        "news talk" to "Informacje i rozmowy",
        "talk radio" to "Rozmowy",
        "politics" to "Polityka",
        "public radio" to "Radio publiczne",
        "local radio" to "Radio lokalne",
        "entertainment" to "Rozrywka",
        "pop music" to "Pop",
        "rock music" to "Rock",
        "dance music" to "Dance",
        "talk" to "Rozmowy",
        "classical" to "Muzyka klasyczna",
        "classic" to "Klasyka",
        "oldies" to "Przeboje z lat dawnych",
        "hits" to "Przeboje",
        "top 40" to "Top 40",
        "alternative" to "Alternatywa",
        "electronic" to "Elektroniczna",
        "religious" to "Religijne",
        "christian" to "Chrześcijańskie",
        "catholic" to "Katolickie",
        "local" to "Lokalne",
        "regional" to "Regionalne",
        "kids" to "Dla dzieci",
        "children" to "Dla dzieci",
        "university" to "Akademickie",
        "college" to "Akademickie",
        "culture" to "Kultura",
        "sport" to "Sport",
        "sports" to "Sport",
        "polish music" to "Polska muzyka",
        "disco polo" to "Disco polo",
        "hip-hop" to "Hip-hop",
        "hiphop" to "Hip-hop",
        "rnb" to "R&B",
        "chillout" to "Chillout",
        "ballads" to "Ballady",
        "love songs" to "Ballady",
        "soundtrack" to "Muzyka filmowa",
        "film" to "Muzyka filmowa",
        "world music" to "Muzyka świata",
        "variety" to "Różne",
        "community" to "Społeczne",
        "student" to "Studenckie",
        "1960s" to "Lata 60.",
        "60s" to "Lata 60.",
        "1970s" to "Lata 70.",
        "70s" to "Lata 70.",
        "1980s" to "Lata 80.",
        "80s" to "Lata 80.",
        "1990s" to "Lata 90.",
        "90s" to "Lata 90.",
        "2000s" to "Lata 2000.",
        "2010s" to "Lata 2010.",
    )

    private val polish = Locale.forLanguageTag("pl")

    /** „news” → „Informacje”; nieznane tagi z wielkiej litery („rock” → „Rock”). */
    fun label(tag: String): String =
        names[tag.lowercase(polish)] ?: tag.replaceFirstChar { it.titlecase(polish) }

    /** Nazwy do wyświetlenia bez powtórzeń („pop”, „pop music” → „Pop”). */
    fun labels(tags: List<String>): List<String> = tags.map(::label).distinct()
}
