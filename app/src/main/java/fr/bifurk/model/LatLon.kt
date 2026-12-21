package fr.bifurk.model

/** Position WGS 84 en degrés décimaux. */
data class LatLon(val lat: Double, val lon: Double) {
    init {
        require(lat in -90.0..90.0) { "latitude hors limites : $lat" }
        require(lon in -180.0..180.0) { "longitude hors limites : $lon" }
    }
}
