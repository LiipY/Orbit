package com.example.companion2

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WeatherTest {
    @Test
    fun normalizesNaturalDayPhrases() {
        assertEquals("now", Weather.normalizeWanted(""))
        assertEquals("now", Weather.normalizeWanted("today"))
        assertEquals("now", Weather.normalizeWanted("tonight"))
        assertEquals("week", Weather.normalizeWanted("this week"))
        assertEquals("week", Weather.normalizeWanted("forecast"))
        assertEquals("saturday", Weather.normalizeWanted("on Saturday"))
        assertEquals("friday", Weather.normalizeWanted("this Friday"))
    }

    @Test
    fun matchesStateAndCountryAbbreviations() {
        val results = JSONArray()
            .put(
                JSONObject()
                    .put("name", "Austin")
                    .put("admin1", "Minnesota")
                    .put("country", "United States")
                    .put("country_code", "US")
                    .put("latitude", 43.66)
                    .put("longitude", -92.97)
            )
            .put(
                JSONObject()
                    .put("name", "Austin")
                    .put("admin1", "Texas")
                    .put("country", "United States")
                    .put("country_code", "US")
                    .put("latitude", 30.26)
                    .put("longitude", -97.74)
            )

        val tx = Weather.parsePlaceMatch(results, "tx")
        assertEquals("Austin, Texas, United States", tx?.first)
        assertEquals("30.26", tx?.second)

        val txUsa = Weather.parsePlaceMatch(results, "tx, usa")
        assertEquals("Austin, Texas, United States", txUsa?.first)

        assertNull(Weather.parsePlaceMatch(JSONArray(), "tx"))
    }
}
