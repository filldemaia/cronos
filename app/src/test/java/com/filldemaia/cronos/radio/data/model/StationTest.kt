package com.filldemaia.cronos.radio.data.model

import kotlinx.serialization.json.Json
import kotlinx.serialization.decodeFromString
import org.junit.Assert.*
import org.junit.Test

class StationTest {
    @Test fun existingCustomStationWithoutLogoRemainsReadable() {
        val station = Json.decodeFromString<Station>("""{"id":"custom-legacy","name":"Prova","urls":["https://example.test/live"],"isCustom":true}""")
        assertNull(station.logoFile)
        assertNull(station.artworkFile)
        assertTrue(station.isCustom)
        assertEquals("https://example.test/live", station.primaryUrl())
    }

    @Test fun privateLogoFilenameRoundTripsWithoutUri() {
        val station = Station(id = "custom-123", name = "Prova", urls = listOf("https://example.test"), isCustom = true, logoFile = "custom-123.png", artworkFile = "custom-123-cover-456.png")
        assertEquals(station, Json.decodeFromString<Station>(Json.encodeToString(Station.serializer(), station)))
    }
}
