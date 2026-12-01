package dji.v5.ux.flight.intelligent

import dji.sdk.keyvalue.value.common.DoubleRect
import dji.sdk.keyvalue.value.common.LocationCoordinate3D
import dji.v5.manager.intelligent.AutoParsingMask
import dji.v5.manager.intelligent.AutoSensingInfo
import dji.v5.manager.intelligent.AutoSensingTarget
import dji.v5.manager.intelligent.IntelligentFlightInfo
import dji.v5.manager.intelligent.IntelligentModel
import dji.v5.manager.intelligent.flyto.FlyToInfo
import dji.v5.manager.intelligent.flyto.FlyToTarget
import dji.v5.manager.intelligent.poi.POICapability
import dji.v5.manager.intelligent.poi.POIInfo
import dji.v5.manager.intelligent.poi.POITarget
import dji.v5.manager.intelligent.smarttrack.SmartTrackInfo
import dji.v5.manager.intelligent.smarttrack.SmartTrackTarget
import dji.v5.manager.intelligent.spotlight.SpotLightInfo
import dji.v5.manager.intelligent.spotlight.SpotLightTarget

/** Copy at callback entry, before posting: SDK reuses mutable beans, lists and mask arrays. */
internal object IntelligentFlightSnapshots {
    fun rect(source: DoubleRect) = DoubleRect(source.x, source.y, source.width, source.height)

    fun location(source: LocationCoordinate3D) = LocationCoordinate3D(source.latitude, source.longitude, source.altitude)

    fun flight(source: IntelligentFlightInfo) = IntelligentFlightInfo().apply {
        supportedMissions = source.supportedMissions?.toList()
        runningMission = source.runningMission
        setAutoSensingEnabled(source.isAutoSensingEnabled)
    }

    fun autoSensing(source: AutoSensingInfo) = AutoSensingInfo().apply {
        setAutoSensingEnable(source.isAutoSensingEnable)
        targets = source.targets.orEmpty().map { autoTarget(it) }
        source.parsingMask?.let { mask ->
            parsingMask = AutoParsingMask().apply {
                maskID = mask.maskID.map { it.copyOf() }.toTypedArray()
                labelMap = mask.labelMap.toMap()
            }
        }
    }

    fun autoTarget(source: AutoSensingTarget) = AutoSensingTarget().apply {
        targetType = source.targetType
        targetIndex = source.targetIndex
        setRect(source.rect?.let { rect(it) })
        label = source.label
    }

    fun model(source: IntelligentModel) = IntelligentModel().apply {
        modelIndex = source.modelIndex
        modelUuid = source.modelUuid
        setExpired(source.isExpired)
        setValid(source.isValid)
        signedUtc = source.signedUtc
        expiredUtc = source.expiredUtc
        signedVersion = source.signedVersion
        signedName = source.signedName
    }

    fun poi(source: POIInfo) = POIInfo().apply {
        setRunning(source.isRunning)
        radius = source.radius
        curSpeed = source.curSpeed
        targetSpeed = source.targetSpeed
        maxSpeed = source.maxSpeed
        setRollStick(source.isRollStick)
        setGimbalPitchLocked(source.isGimbalPitchLocked)
        surroundState = source.surroundState
        exitStatus = source.exitStatus
    }

    fun poiTarget(source: POITarget) = POITarget().apply {
        index = source.index
        targetLocation = source.targetLocation?.let { location(it) }
    }

    fun poiCapability(source: POICapability) = POICapability().apply {
        supportedTargetTypes = source.supportedTargetTypes?.toList()
    }

    fun flyTo(source: FlyToInfo) = FlyToInfo().apply {
        exitReason = source.exitReason
        flyToMode = source.flyToMode
        flyToHeight = source.flyToHeight
        state = source.state
    }

    fun flyToTarget(source: FlyToTarget) = FlyToTarget().apply {
        targetLocation = source.targetLocation?.let { location(it) }
        setMaxSpeed(source.maxSpeed)
        setSecurityTakeoffHeight(source.securityTakeoffHeight)
    }

    fun spotlight(source: SpotLightInfo) = SpotLightInfo().apply {
        state = source.state
        mode = source.mode
        setHandlingCommand(source.isHandlingCommand)
        setControllingDrone(source.isControllingDrone)
        setControllingPayload0(source.isControllingPayload0)
        setControllingPayload1(source.isControllingPayload1)
        setControllingPayload2(source.isControllingPayload2)
        maxEquivalentFocalLength = source.maxEquivalentFocalLength
        minEquivalentFocalLength = source.minEquivalentFocalLength
        desiredCircleRadius = source.desiredCircleRadius
        maxCircleRadius = source.maxCircleRadius
        minCircleRadius = source.minCircleRadius
        desiredCircleVelocity = source.desiredCircleVelocity
        maxCircleVelocity = source.maxCircleVelocity
        stickCircleVelocity = source.stickCircleVelocity
        exitReason = source.exitReason
        surroundState = source.surroundState
        setRollStick(source.isRollStick)
        setGimbalPitchLocked(source.isGimbalPitchLocked)
    }

    fun spotlightTarget(source: SpotLightTarget) = SpotLightTarget().apply {
        targetType = source.targetType
        targetIndex = source.targetIndex
        targetLocation = source.targetLocation?.let { location(it) }
        targetRect = source.targetRect?.let { rect(it) }
    }

    fun smartTrack(source: SmartTrackInfo) = SmartTrackInfo().apply { setRunning(source.isRunning) }

    fun smartTrackTarget(source: SmartTrackTarget) = SmartTrackTarget().apply { index = source.index }
}
