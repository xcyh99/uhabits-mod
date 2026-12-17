package org.isoron.uhabits.weather

import org.junit.Assert.assertEquals
import org.junit.Test

class WeatherIconRendererTest {
    @Test fun originalEmojiIsTheDefaultLibrary() {
        assertEquals("emoji", WeatherIconRenderer.LIB_EMOJI)
    }

    @Test fun hillAndGlenMapsWmoCodesToDayAndNightArtwork() {
        assertEquals("day_clear", WeatherIconRenderer.hillAndGlenFile(0, false))
        assertEquals("night_half_moon_clear", WeatherIconRenderer.hillAndGlenFile(0, true))
        assertEquals("rain_light", WeatherIconRenderer.hillAndGlenFile(61, false))
        assertEquals("rain", WeatherIconRenderer.hillAndGlenFile(63, false))
        assertEquals("rain_heavy", WeatherIconRenderer.hillAndGlenFile(65, false))
        assertEquals("snow_light", WeatherIconRenderer.hillAndGlenFile(71, false))
        assertEquals("snow", WeatherIconRenderer.hillAndGlenFile(73, false))
        assertEquals("snow_heavy", WeatherIconRenderer.hillAndGlenFile(75, false))
        assertEquals("night_half_moon_snow", WeatherIconRenderer.hillAndGlenFile(75, true))
    }

}
