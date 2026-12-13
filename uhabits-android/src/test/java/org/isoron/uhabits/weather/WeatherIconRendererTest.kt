package org.isoron.uhabits.weather

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class WeatherIconRendererTest {
    @Test
    fun qweatherKeepsSnowSeverityAndBlizzardDistinct() {
        assertEquals("400", WeatherIconRenderer.qweatherFile(71))
        assertEquals("401", WeatherIconRenderer.qweatherFile(73))
        assertEquals("402", WeatherIconRenderer.qweatherFile(75))
        assertEquals("403", WeatherIconRenderer.qweatherFile(86))
        assertNotEquals(WeatherIconRenderer.qweatherFile(75), WeatherIconRenderer.qweatherFile(86))
    }

    @Test
    fun meteoconsKeepsSnowSeverityAndBlizzardDistinct() {
        assertEquals("partly-cloudy-day-snow", WeatherIconRenderer.meteoconsFile(71))
        assertEquals("snow", WeatherIconRenderer.meteoconsFlatFile(73))
        assertEquals("sun-cloud-lightning", WeatherIconRenderer.weatherIconicFile(95))
        assertEquals("snow", WeatherIconRenderer.meteoconsFile(73))
        assertEquals("extreme-snow", WeatherIconRenderer.meteoconsFile(75))
        assertEquals("overcast-snow", WeatherIconRenderer.meteoconsFile(86))
    }

    @Test
    fun bothLibrariesMapThunderstormAndFog() {
        assertEquals("302", WeatherIconRenderer.qweatherFile(95))
        assertEquals("500", WeatherIconRenderer.qweatherFile(45))
        assertEquals("thunderstorms-day", WeatherIconRenderer.meteoconsFile(95))
        assertEquals("fog", WeatherIconRenderer.meteoconsFile(45))
    }
}
