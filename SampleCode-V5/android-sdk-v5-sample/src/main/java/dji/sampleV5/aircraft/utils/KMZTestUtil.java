package dji.sampleV5.aircraft.utils;

import dji.v5.ux.flight.waypoint.WaypointTemplateBuilder;
import dji.sampleV5.aircraft.models.MissionGlobalModel;
import dji.sdk.wpmz.value.mission.WaylineMissionConfig;

/** Compatibility facade; template and action construction live in UXSDK. */
public final class KMZTestUtil extends WaypointTemplateBuilder {
    private KMZTestUtil() {}

    public static WaylineMissionConfig createMissionConfig(MissionGlobalModel missionGlobalModel) {
        return WaypointTemplateBuilder.createMissionConfig(missionGlobalModel.toSharedSettings());
    }
}
