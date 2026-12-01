package dji.v5.ux.training.simulatorcontrol.model

data class SimulatorInput(
    val latitude: Double,
    val longitude: Double,
    val satelliteCount: Int
) {
    init {
        require(latitude.isFinite() && latitude in MIN_LATITUDE..MAX_LATITUDE) {
            "Latitude must be finite and within [-90, 90]"
        }
        require(longitude.isFinite() && longitude in MIN_LONGITUDE..MAX_LONGITUDE) {
            "Longitude must be finite and within [-180, 180]"
        }
        require(satelliteCount in MIN_SATELLITE_COUNT..MAX_SATELLITE_COUNT) {
            "Satellite count must be within [0, 20]"
        }
    }

    companion object {
        private const val MIN_LATITUDE = -90.0
        private const val MAX_LATITUDE = 90.0
        private const val MIN_LONGITUDE = -180.0
        private const val MAX_LONGITUDE = 180.0
        private const val MIN_SATELLITE_COUNT = 0
        private const val MAX_SATELLITE_COUNT = 20
    }
}
