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

    @Test fun chinaIconsMapWmoCodesToChinaWeatherCategories() {
        assertEquals("00", WeatherIconRenderer.chinaWeatherFile(0))
        assertEquals("01", WeatherIconRenderer.chinaWeatherFile(2))
        assertEquals("02", WeatherIconRenderer.chinaWeatherFile(3))
        assertEquals("07", WeatherIconRenderer.chinaWeatherFile(61))
        assertEquals("08", WeatherIconRenderer.chinaWeatherFile(63))
        assertEquals("09", WeatherIconRenderer.chinaWeatherFile(65))
        assertEquals("14", WeatherIconRenderer.chinaWeatherFile(71))
        assertEquals("15", WeatherIconRenderer.chinaWeatherFile(73))
        assertEquals("16", WeatherIconRenderer.chinaWeatherFile(75))
        assertEquals("17", WeatherIconRenderer.chinaWeatherFile(86))
    }
}
