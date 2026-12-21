package io.github.rzezimioszek.powerradio.core.data

import io.github.rzezimioszek.powerradio.core.model.Station
import kotlinx.coroutines.flow.Flow

/**
 * Wszystkie stacje aplikacji: lista kuratorowana, katalog Radio Browser, ulubione i ostatnio słuchane.
 * Dane żyją w lokalnej bazie (działa offline); [refresh] dociąga nowości z sieci.
 */
interface StationRepository {
    /** Lista kuratorowana w kolejności z `stations.json`. */
    val curated: Flow<List<Station>>

    /** Polskie stacje z Radio Browser (bez duplikatów listy kuratorowanej), wg popularności. */
    val discover: Flow<List<Station>>

    /** Ulubione w kolejności dodania. */
    val favorites: Flow<List<Station>>

    /** Ostatnio słuchane, najnowsze pierwsze. */
    val recents: Flow<List<Station>>

    val favoriteIds: Flow<Set<String>>

    /** Wyszukiwanie po nazwie, mieście i gatunku (bez względu na wielkość liter i polskie znaki). */
    fun search(query: String): Flow<List<Station>>

    suspend fun station(id: String): Station?

    suspend fun toggleFavorite(id: String)

    /** Zapisuje odsłuch: historia, ostatnia stacja (wznawianie), licznik kliknięć Radio Browser. */
    suspend fun onPlayed(id: String)

    /** Ostatnio grana stacja — do wznawiania odtwarzania z systemu (Bluetooth, karta multimediów). */
    suspend fun lastPlayed(): Station?

    /** Odświeża listę kuratorowaną i katalog Radio Browser, jeśli są nieaktualne (lub zawsze przy [force]). */
    suspend fun refresh(force: Boolean = false): RefreshResult
}

data class RefreshResult(
    val curatedUpdated: Boolean = false,
    val discoverCount: Int? = null,
    val errors: List<String> = emptyList(),
)
