package io.github.rzezimioszek.powerradio.core.model

import kotlinx.serialization.Serializable

/** Okładka płyty z granym utworem. */
@Serializable
data class Cover(
    val imageUrl: String,
    /** Strona utworu w katalogu, z którego pochodzi okładka. */
    val link: String? = null,
)
