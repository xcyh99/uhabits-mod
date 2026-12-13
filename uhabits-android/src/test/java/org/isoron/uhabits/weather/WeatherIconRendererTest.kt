package org.isoron.uhabits.weather

import org.junit.Assert.assertEquals
import org.junit.Test

class WeatherIconRendererTest {
    @Test fun originalIconsKeepSnowSeverityMapping() {
        assertEquals("400", WeatherIconRenderer.qweatherFile(71))
        assertEquals("401", WeatherIconRenderer.qweatherFile(73))
        assertEquals("402", WeatherIconRenderer.qweatherFile(75))
        assertEquals("403", WeatherIconRenderer.qweatherFile(86))
    }

    @Test fun openMeteoIconsMapEachWmoCodeAndDayNight() {
        assertEquals("61d.png", WeatherIconRenderer.openMeteoFile(61, false))
        assertEquals("61n.png", WeatherIconRenderer.openMeteoFile(61, true))
        assertEquals("75d.png", WeatherIconRenderer.openMeteoFile(75, false))
        assertEquals("99n.png", WeatherIconRenderer.openMeteoFile(99, true))
        assertEquals("3d.png", WeatherIconRenderer.openMeteoFile(999, false))
    }

    @Test fun materialIconsGroupWmoCodesAsDefinedByThePack() {
        assertEquals("clear_day", WeatherIconRenderer.materialWeatherFile(0, false))
        assertEquals("partly_cloudy_night", WeatherIconRenderer.materialWeatherFile(2, true))
        assertEquals("drizzle_day_night", WeatherIconRenderer.materialWeatherFile(53, false))
        assertEquals("snow_day_night", WeatherIconRenderer.materialWeatherFile(75, true))
        assertEquals("hail_day_night", WeatherIconRenderer.materialWeatherFile(99, false))
    }
}
