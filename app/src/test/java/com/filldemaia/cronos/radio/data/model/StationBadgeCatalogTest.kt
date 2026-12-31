package com.filldemaia.cronos.radio.data.model

import java.io.File
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class StationBadgeCatalogTest {
    @Test fun allBuiltInStationsUseTextBadgesWithoutChangingTheirIdentity() {
        val file = listOf(File("src/main/assets/stations.json"), File("app/src/main/assets/stations.json")).first { it.isFile }
        val catalog = Json.decodeFromString(ListSerializer(Station.serializer()), file.readText())
        assertEquals(16, catalog.size)
        assertEquals(16, catalog.map { it.id }.toSet().size)
        assertTrue(catalog.all { it.logoRes.isEmpty() && it.displayLogo().isNotBlank() && it.urls.isNotEmpty() })
        assertEquals("CatR\u00e0dio", catalog.first { it.id == "catalunya-radio" }.displayLogo())
    }
    @Test fun legacyAndCustomDataContinueToDecode() {
        val legacy = Json.decodeFromString(Station.serializer(), """{"id":"legacy","name":"Legacy Station","urls":["https://example.invalid"],"logoRes":"logo_old"}""")
        assertEquals("LE", legacy.displayLogo())
        assertEquals("logo_old", legacy.logoRes)
        val custom = Station("custom", "Custom", urls=listOf("https://example.invalid"), isCustom=true)
        assertEquals("CU", custom.displayLogo())
    }
}
