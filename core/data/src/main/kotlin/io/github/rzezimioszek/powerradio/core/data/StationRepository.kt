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

    /**
     * Stacje z Radio Browser z wybranych krajów (bez duplikatów listy kuratorowanej): najpierw polskie,
     * potem kolejne kraje, w każdym wg popularności.
     */
    val discover: Flow<List<Station>>

    /** Kody krajów w [discover]; Polska jest zawsze i zawsze pierwsza. */
    val countries: Flow<List<String>>

    /** Zapisuje wybór krajów. Stacje dociąga (i usuwa zbędne) dopiero [refresh]. */
    suspend fun setCountries(codes: Collection<String>)

    /** Ulubione w kolejności ustawionej przez użytkownika ([reorderFavorites]), domyślnie w kolejności dodania. */
    val favorites: Flow<List<Station>>

    /** Ostatnio słuchane, najnowsze pierwsze. */
    val recents: Flow<List<Station>>

    val favoriteIds: Flow<Set<String>>

    /** Wyszukiwanie po nazwie, mieście i gatunku (bez względu na wielkość liter i polskie znaki). */
    fun search(query: String): Flow<List<Station>>

    suspend fun station(id: String): Station?

    /**
     * Zapamiętuje stacje przysłane z innego urządzenia, których tu brakuje. Nie trafiają na listy,
     * dopóki nie zostaną odsłuchane lub dodane do ulubionych.
     */
    suspend fun remember(stations: List<Station>)

    suspend fun toggleFavorite(id: String)

    /** Nowa kolejność ulubionych (telefon, TV i Android Auto). */
    suspend fun reorderFavorites(ids: List<String>)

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
