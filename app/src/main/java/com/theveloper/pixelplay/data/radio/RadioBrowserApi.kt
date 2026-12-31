package com.theveloper.pixelplay.data.radio

/** Compatibility fallbacks for the existing radio screen while the backend lives in RadioRepository. */
object RadioBrowserApi {
    val FALLBACK_COUNTRIES: List<RadioCountry> = listOf(
        RadioCountry("CN", "China"),
        RadioCountry("US", "United States"),
        RadioCountry("GB", "United Kingdom"),
        RadioCountry("JP", "Japan"),
        RadioCountry("DE", "Germany"),
        RadioCountry("FR", "France"),
        RadioCountry("AU", "Australia"),
        RadioCountry("CA", "Canada"),
        RadioCountry("RU", "Russia"),
        RadioCountry("KR", "South Korea"),
        RadioCountry("IN", "India"),
        RadioCountry("IT", "Italy"),
        RadioCountry("ES", "Spain"),
        RadioCountry("BR", "Brazil")
    )
}
