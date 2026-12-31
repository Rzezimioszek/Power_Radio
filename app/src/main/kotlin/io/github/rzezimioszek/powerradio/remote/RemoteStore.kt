package io.github.rzezimioszek.powerradio.remote

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.rzezimioszek.powerradio.remote.RemoteCrypto.decode
import io.github.rzezimioszek.powerradio.remote.RemoteCrypto.encode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import java.io.File
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/** Sparowane urządzenie: dla telewizora telefon, dla telefonu telewizor (z ostatnim adresem). */
@Serializable
data class PairedDevice(val id: String, val name: String, val key: String, val host: String? = null, val port: Int = 0) {
    override fun toString() = "PairedDevice($name)" // klucz nie może trafić do dziennika
}

/** Klucze parowania. Poza kopią zapasową: na innym urządzeniu byłyby bezużyteczne albo mylące. */
@Singleton
internal class RemoteStore @Inject constructor(@ApplicationContext context: Context) {

    private val store = PreferenceDataStoreFactory.create { File(context.noBackupFilesDir, "remote.preferences_pb") }

    /** Czy telewizor przyjmuje sterowanie z telefonu. */
    val enabled: Flow<Boolean> = store.data.map { it[ENABLED] ?: true }.distinctUntilChanged()

    suspend fun setEnabled(enabled: Boolean) {
        store.edit { it[ENABLED] = enabled }
    }

    val paired: Flow<List<PairedDevice>> = store.data.map { read(it[PAIRED]) }.distinctUntilChanged()

    suspend fun key(id: String): ByteArray? = paired.first().firstOrNull { it.id == id }?.key?.decode()

    suspend fun save(id: String, name: String, key: ByteArray) = change { list ->
        (list.filter { it.id != id } + PairedDevice(id, name, key.encode())).takeLast(MAX_PAIRED)
    }

    suspend fun setAddress(id: String, name: String, host: String, port: Int) = change { list ->
        list.map { if (it.id == id) it.copy(name = name, host = host, port = port) else it }
    }

    suspend fun forget(id: String) = change { list -> list.filter { it.id != id } }

    suspend fun forgetAll() = change { emptyList() }

    /** Losowy identyfikator tej instalacji. */
    suspend fun ownId(): String {
        store.data.first()[OWN_ID]?.let { return it }
        return store.edit { if (it[OWN_ID] == null) it[OWN_ID] = UUID.randomUUID().toString() }[OWN_ID]!!
    }

    private suspend fun change(block: (List<PairedDevice>) -> List<PairedDevice>) {
        store.edit { it[PAIRED] = RemoteLink.json.encodeToString(serializer, block(read(it[PAIRED]))) }
    }

    private fun read(text: String?): List<PairedDevice> =
        text?.let { runCatching { RemoteLink.json.decodeFromString(serializer, it) }.getOrNull() }.orEmpty()

    private companion object {
        val ENABLED = booleanPreferencesKey("enabled")
        val PAIRED = stringPreferencesKey("paired")
        val OWN_ID = stringPreferencesKey("own_id")
        val serializer = ListSerializer(PairedDevice.serializer())
        const val MAX_PAIRED = 20
    }
}
