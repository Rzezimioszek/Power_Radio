package io.github.rzezimioszek.powerradio.core.model

import java.text.Collator
import java.util.Locale

/** Kraje, z których można dodać stacje do „Odkrywaj” (kody ISO 3166-1 alfa-2, jak w Radio Browser). */
object Countries {
    const val POLAND = "PL"

    /** Kolejność na liście stacji: Polska, potem kraje w tej kolejności. Nowe dopisuj na końcu. */
    val all: List<String> = listOf(
        POLAND, "DE", "GB", "IE", "NL", "NO", "US", "FR", "IT", "ES",
        "CZ", "SK", "UA", "LT", "AT", "CH", "BE", "SE", "DK", "FI",
        "IS", "PT", "GR", "HU", "RO", "BG", "HR", "SI", "RS", "LV",
        "EE", "LU", "MT", "CY", "TR", "CA", "AU", "NZ", "BR", "AR",
        "MX", "JP", "KR", "IN", "IL", "ZA",
    )

    private val polish: Locale = Locale.forLanguageTag("pl")

    /** Polska nazwa kraju, np. „DE” → „Niemcy”. */
    fun name(code: String): String = Locale.Builder().setRegion(code).build().getDisplayCountry(polish)

    /** Porządkuje wybór: zawsze z Polską, bez nieznanych kodów, w kolejności [all]. */
    fun normalize(codes: Collection<String>): List<String> = all.filter { it == POLAND || it in codes }

    /** Zagraniczne kraje do wyboru, alfabetycznie po polsku. */
    fun foreignByName(): List<String> {
        val collator = Collator.getInstance(polish)
        return (all - POLAND).sortedWith { a, b -> collator.compare(name(a), name(b)) }
    }
}

/** Kraj, miasto i gatunki do podpisu pod nazwą, np. „Niemcy · Berlin · Pop”. Kraj tylko przy zagranicznych. */
fun Station.details(): String? = listOfNotNull(
    country?.let(Countries::name),
    city,
    Genres.labels(genres).joinToString(", ").ifEmpty { null },
).joinToString(" · ").ifEmpty { null }
