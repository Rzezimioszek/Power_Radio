package io.github.rzezimioszek.powerradio.core.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import io.github.rzezimioszek.powerradio.core.data.StationCatalogParser
import io.github.rzezimioszek.powerradio.core.data.StationText
import io.github.rzezimioszek.powerradio.core.model.Countries
import io.github.rzezimioszek.powerradio.core.model.Station
import io.github.rzezimioszek.powerradio.core.model.StationSource
import io.github.rzezimioszek.powerradio.core.model.Stream
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer

/** Katalog (wymienialny przy odświeżaniu). Ulubione i historia są w osobnych tabelach, więc przetrwają. */
@Entity(tableName = "stations", indices = [Index("source", "position")])
data class StationEntity(
    @PrimaryKey val id: String,
    val name: String,
    val source: StationSource,
    /** Kolejność w obrębie źródła: pozycja w stations.json albo ranking popularności Radio Browser. */
    val position: Int,
    val groupName: String?,
    val genres: String, // JSON
    val city: String?,
    val homepage: String?,
    val logo: String?,
    val streams: String, // JSON
    val searchKey: String,
    /** Kod kraju stacji zagranicznej; null = Polska. */
    val country: String? = null,
)

@Entity(tableName = "favorites")
data class FavoriteEntity(
    @PrimaryKey val stationId: String,
    /** Klucz sortowania: czas dodania, a po ręcznym ułożeniu numer pozycji (1, 2…) — nowe trafiają więc na koniec. */
    val addedAt: Long,
)

@Entity(tableName = "recents", indices = [Index("playedAt")])
data class RecentEntity(
    @PrimaryKey val stationId: String,
    val playedAt: Long,
)

private val json get() = StationCatalogParser.json
private val stringList = ListSerializer(String.serializer())
private val streamList = ListSerializer(Stream.serializer())

internal fun Station.toEntity(position: Int) = StationEntity(
    id = id,
    name = name,
    source = source,
    position = position,
    groupName = group,
    genres = json.encodeToString(stringList, genres),
    city = city,
    homepage = homepage,
    logo = logo,
    streams = json.encodeToString(streamList, streams),
    searchKey = StationText.searchKey(name, city, group, genres.joinToString(" "), country?.let(Countries::name)),
    country = country,
)

internal fun StationEntity.toStation() = Station(
    id = id,
    name = name,
    group = groupName,
    genres = json.decodeFromString(stringList, genres),
    city = city,
    homepage = homepage,
    logo = logo,
    streams = json.decodeFromString(streamList, streams),
    source = source,
    country = country,
)
