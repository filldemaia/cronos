package com.filldemaia.cronos.radio.data.repository

import android.content.Context
import android.net.Uri
import androidx.datastore.preferences.core.edit
import com.filldemaia.cronos.isSelectableStation
import com.filldemaia.cronos.radio.data.local.AppJson
import com.filldemaia.cronos.radio.data.local.DeviceProtectedStore
import com.filldemaia.cronos.radio.data.local.PreferenceKeys
import com.filldemaia.cronos.radio.data.local.radioDataStore
import com.filldemaia.cronos.radio.data.local.StationLogoStore
import com.filldemaia.cronos.radio.data.model.Station
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

class StationRepository(
    private val context: Context,
    private val deviceProtectedStore: DeviceProtectedStore
) {

    private val builtIn: List<Station> by lazy {
        runCatching {
            context.assets.open("stations.json").bufferedReader().use { it.readText() }
                .let { AppJson.decodeFromString(ListSerializer(Station.serializer()), it) }
        }.getOrElse { emptyList() }
    }

    /** Emissores del catàleg inclòs a l'APK. No depenen de DataStore ni del desbloqueig. */
    fun builtInStations(): List<Station> = builtIn

    private val customStationsFlow: Flow<List<Station>> = context.radioDataStore.data.map { prefs ->
        decodeCustom(prefs[PreferenceKeys.CUSTOM_STATIONS])
    }

    val stations: Flow<List<Station>> = customStationsFlow.map { custom ->
        (builtIn + custom).distinctBy { it.id }
    }

    /** The legacy channel remains resolvable for stored alarms, including direct boot. */
    suspend fun current(includeRetired: Boolean = false): List<Station> = (builtIn + decodeCustom(
        context.radioDataStore.data.first()[PreferenceKeys.CUSTOM_STATIONS]
    )).distinctBy { it.id }.filter { includeRetired || isSelectableStation(it.id) }

    suspend fun find(id: String): Station? = current(includeRetired = true).firstOrNull { it.id == id }

    suspend fun addCustom(name: String, url: String, logoUri: Uri? = null, artworkUri: Uri? = null): Station {
        val cleanUrl = url.trim()
        val parsed = cleanUrl.toHttpUrlOrNull()
        require(parsed != null && parsed.username.isEmpty() && parsed.password.isEmpty()) {
            "Cal una adreça directa http:// o https:// vàlida, sense credencials"
        }
        val id = "custom-${UUID.randomUUID()}"
        var logoFile: String? = null
        var artworkFile: String? = null
        var committed = false
        try {
            logoFile = logoUri?.let { StationLogoStore.importLogo(context, id, it) }
            artworkFile = artworkUri?.let { StationLogoStore.importArtwork(context, id, it) }
            val station = Station(
                id = id,
                name = name.trim().ifBlank { "Emissora personalitzada" },
                tagline = "Emissora personalitzada",
                urls = listOf(cleanUrl),
                logoText = name.trim().take(2).uppercase().ifBlank { "R" },
                logoColor = CUSTOM_COLORS.random(),
                isCustom = true,
                logoFile = logoFile,
                artworkFile = artworkFile
            )
            withContext(NonCancellable) {
                context.radioDataStore.edit { prefs ->
                    val all = decodeCustom(prefs[PreferenceKeys.CUSTOM_STATIONS]) + station
                    prefs[PreferenceKeys.CUSTOM_STATIONS] =
                        AppJson.encodeToString(ListSerializer(Station.serializer()), all)
                }
                committed = true
                mirrorStations()
            }
            return station
        } finally {
            if (!committed) withContext(NonCancellable) {
                StationLogoStore.remove(context, logoFile)
                StationLogoStore.removeArtwork(context, artworkFile)
            }
        }
    }

    /** Replace or remove only the cover, without changing station or playback identity. */
    suspend fun setCustomArtwork(id: String, artworkUri: Uri?) {
        val replacement = artworkUri?.let { StationLogoStore.importArtwork(context, id, it) }
        var previousFile: String? = null
        var committed = false
        try {
            withContext(NonCancellable) {
                context.radioDataStore.edit { prefs ->
                    val all = decodeCustom(prefs[PreferenceKeys.CUSTOM_STATIONS])
                    require(all.any { it.id == id && it.isCustom }) { "No s'ha trobat l'emissora" }
                    val updated = all.map { station ->
                        if (station.id == id && station.isCustom) {
                            previousFile = station.artworkFile
                            station.copy(artworkFile = replacement)
                        } else station
                    }
                    prefs[PreferenceKeys.CUSTOM_STATIONS] =
                        AppJson.encodeToString(ListSerializer(Station.serializer()), updated)
                }
                committed = true
                StationLogoStore.removeArtwork(context, previousFile)
                mirrorStations()
            }
        } finally {
            if (!committed) withContext(NonCancellable) {
                StationLogoStore.removeArtwork(context, replacement)
            }
        }
    }

    suspend fun removeCustom(id: String) {
        var removed: Station? = null
        context.radioDataStore.edit { prefs ->
            val previous = decodeCustom(prefs[PreferenceKeys.CUSTOM_STATIONS])
            removed = previous.firstOrNull { it.id == id }
            val all = previous.filterNot { it.id == id }
            prefs[PreferenceKeys.CUSTOM_STATIONS] =
                AppJson.encodeToString(ListSerializer(Station.serializer()), all)
        }
        withContext(NonCancellable) {
            StationLogoStore.remove(context, removed?.logoFile)
            StationLogoStore.removeArtwork(context, removed?.artworkFile)
            mirrorStations()
        }
    }

    /**
     * Còpia de totes les emissores (incloses les personalitzades) a
     * l'emmagatzematge protegida pel dispositiu, perquè una alarma pugui
     * arrencar abans del desbloqueig.
     */
    suspend fun mirrorStations() {
        val all = runCatching { current(includeRetired = true) }.getOrNull() ?: return
        withContext(Dispatchers.IO) {
            runCatching { deviceProtectedStore.saveStations(all.map { it.copy(logoFile = null, artworkFile = null) }) }
        }
    }

    private fun decodeCustom(raw: String?): List<Station> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            AppJson.decodeFromString(ListSerializer(Station.serializer()), raw)
        }.getOrElse { emptyList() }
    }

    private companion object {
        val CUSTOM_COLORS = listOf("#FF7A1A", "#31A36C", "#7A5AF8", "#E34D59", "#1D9BF0")
    }
}
