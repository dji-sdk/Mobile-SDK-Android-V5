package dji.sampleV5.aircraft.pages

import dji.sdk.keyvalue.value.common.LocationCoordinate2D
import dji.v5.manager.intelligent.IntelligentFlightInfo
import dji.v5.manager.intelligent.IntelligentModel
import dji.v5.manager.intelligent.flyto.FlyToInfo
import dji.v5.manager.intelligent.poi.POIInfo
import dji.v5.manager.intelligent.smarttrack.SmartTrackInfo
import dji.v5.manager.intelligent.smarttrack.SmartTrackTarget
import dji.v5.manager.intelligent.spotlight.SpotLightInfo
import dji.v5.manager.intelligent.spotlight.SpotLightTarget
import dji.v5.utils.common.JsonUtil

internal data class IntelligentFlightTelemetry(
    val aircraftLocation: LocationCoordinate2D,
    val aircraftHeight: Double,
    val flightInfo: IntelligentFlightInfo,
    val modelIndex: Int,
    val models: List<IntelligentModel>
)

internal data class IntelligentMissionStatus(
    val poiInfo: POIInfo,
    val flyToInfo: FlyToInfo,
    val spotlightInfo: SpotLightInfo,
    val smartTrackInfo: SmartTrackInfo
)

internal data class IntelligentTargetStatus(
    val spotlightTarget: SpotLightTarget?,
    val spotlightTargetCount: Int,
    val smartTrackTarget: SmartTrackTarget?,
    val smartTrackTargetCount: Int
)

internal data class IntelligentFlightStatus(
    val telemetry: IntelligentFlightTelemetry,
    val missions: IntelligentMissionStatus,
    val targets: IntelligentTargetStatus
)

/** Keeps the Sample's existing diagnostic presentation separate from flight business state. */
internal object IntelligentFlightStatusFormatter {
    fun format(status: IntelligentFlightStatus): String = with(status.telemetry) {
        buildString {
            append("lat:${String.format("%.3f", aircraftLocation.latitude)},lng:${String.format("%.3f", aircraftLocation.longitude)},")
            append("height:${String.format("%.2f", aircraftHeight)}\n")
            append("${JsonUtil.toJson(flightInfo)}\n")
            append("runningModelIndex:$modelIndex\n")
            append("intelligentModels:${JsonUtil.toJson(models)}\n\n")
            append("-- Intelligent Flight End --\n\n")
            with(status.missions) {
                append("-- POI Info --\n$poiInfo\n-- POI End --\n\n")
                append("-- Fly To Info Information --\n$flyToInfo\n-- Fly To Info End --\n\n")
                append("-- Spot Light Info --\n$spotlightInfo\n-- Spot Light Info End --\n\n")
                append("-- Smart Track Info --\n$smartTrackInfo\n-- Smart Track Info End --\n\n")
            }
            with(status.targets) {
                append("-- Spot Light Target (count=$spotlightTargetCount) --\n")
                append("type=${spotlightTarget?.targetType}, index=${spotlightTarget?.targetIndex}, rect=${spotlightTarget?.targetRect}\n")
                append("-- Spot Light Target End --\n\n")
                append("-- Smart Track Target (count=$smartTrackTargetCount) --\n")
                append("index=${smartTrackTarget?.index}\n")
                append("-- Smart Track Target End --\n\n")
            }
        }
    }
}
