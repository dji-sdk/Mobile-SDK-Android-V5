# Shared waypoint business API

Package: `dji.v5.ux.flight.waypoint`. No Sample UI or Sample model dependency.

## Entry point

Create one `WaypointMissionModel` per consumer. It exposes `gateway`, `files`,
`telemetry`, `missionUploadState` and `flightControlState`.
`pushKMZFileToAircraft(path)` updates upload LiveData. `cleanup()` releases its
listeners and telemetry without stopping the mission. Upload callbacks are
generation-checked: a new upload or cleanup invalidates older upload updates.

## Mission gateway

`WaypointMissionGateway` uses the unified `WaypointMissionManager`:

- `pushKMZFileToAircraft(path, progressCallback)` uploads to the aircraft.
- `pushKMZFileToRemote(path, progressCallback)` imports into Pilot's library.
- `missionId(path)` uses the same `FileUtils.getFileName(path, ".kmz")` rule as
  SDK aircraft V3 upload. Suffix matching is case-sensitive: `route.kmz` maps
  to `route`, while `route.KMZ` remains `route.KMZ`. The file must exist;
  otherwise this API throws `IllegalArgumentException`. No file is renamed.
- `getAvailableWaylineIDs(path)` returns SDK wayline IDs.
- `startMission(id, callback)`, `startMission(id, ids, callback)`,
  `startMission(id, BreakPointInfo, callback)` preserve SDK overload semantics.
- `pauseMission(callback)`, `resumeMission(callback)`,
  `resumeMission(BreakPointInfo, callback)`, `stopMission(id, callback)`.
- `queryBreakPointInfoFromAircraft(id, callback)`.
- `addMissionStateListener` / `removeMissionStateListener`.
- `addWaylineExecutingInfoListener` / `removeWaylineExecutingInfoListener`.
- `addWaypointActionListener` / `removeWaypointActionListener`.
- Legacy bulk-removal methods remove only listeners owned by this instance.
  `cleanup()` performs those removals. Retain original listener objects for
  individual removal. Queued events from a removed registration are discarded.
  Cleanup also advances a session generation, discarding stale completion,
  progress and breakpoint-query callbacks, including callbacks already queued
  for main-thread delivery. Operations started after cleanup use the new
  generation, so the same gateway is reusable. SDK operations are not cancelled.

All asynchronous callbacks/listener delivery is on the Android main thread.
Listeners are always queued and registration is checked under the gateway lock;
consumer callbacks run outside that lock. An already executing callback is not
interrupted by cleanup. Sample breakpoint restart uses the mission ID captured
for its query, even if another file is selected before the query completes.
SDK callback, listener, error and breakpoint types are exposed directly.

## Drafts and forms

`WaypointDraft` contains `waylineWaypoint` and ordered `actionInfos`.
`WaypointMissionSettings` contains global speed (5), finish action (GO_HOME),
and RC-lost action (GO_BACK).

`WaypointFormInput` groups `WaypointPositionInput`, `WaypointHeadingInput`,
`WaypointGimbalInput`, `WaypointSettingsInput`, and `List<WaypointActionInput>`.
Position speed is already resolved by the UI's use-global-speed checkbox.
`WaypointInputMapper.map(input)` returns a draft;
`mapSettings(input.settings)` returns settings; `number(text, field)` validates
finite numbers; `breakPoint(index, progress, recoverAction)` validates a
nonnegative index and progress in [0, 1]. Invalid input throws
`IllegalArgumentException`; the caller renders the message.

`WaypointTemplateBuilder` provides Java static `createWaylineMission`,
`createMissionConfig`, `createTemplate`, `transCoordinateParamFrom`,
`createTemplateWaypointInfo`, `transformActionsFrom`, `createActionInfo`, and
`transTakePhoto`, plus the original `DEF_*` defaults.

Supported actions: photo, start/stop record, gimbal pitch, stay, camera zoom.
Gimbal action pitch remains -30 degrees, camera payload index 0, photo/record
suffix `djitest`, zoom uses focal factor, and actions execute sequentially on
reach point. ROTATE_AIRCRAFT explicitly throws; no null action is produced.
Template defaults remain safe approach, takeoff 20m, transition speed 10m/s,
auto speed 5m/s, global height 100m, WGS84/GPS/relative-to-start, and point pitch.
The original settings global speed is applied to point speed by form collection;
it does not change the template's fixed auto-flight-speed default.

## Files

Call `files.initialize(context)` before WPMZ operations. Blocking APIs should
run on an IO worker:

- `parseWaylines(path): List<Wayline>`.
- `containsSpecialActions(wayline)` detects megaphone/searchlight actions.
- `convertKML(path, outputPath, heightMode): Boolean` retains WPMZ conversion
  semantics (including its default directory when outputPath is empty).
- `generate(path, settings, drafts)` writes a temporary KMZ, verifies the
  waylines entry, then atomically renames it over the destination.
- `readWPML(path): String` reads UTF-8 `wpmz/waylines.wpml`.
- `writeWPML(path, content)` replaces just that entry, preserving the names
  and contents of all other archive entries, using same-directory temporary
  output and atomic replacement. A failure before replacement leaves the
  source file intact. Compression bytes are not preserved verbatim.

The destination parent directory must exist. File errors propagate to callers.
Generation and WPML replacement transactions share one process-wide lock across
all file-service instances, covering the entire read/write/validate/replace operation.
Sample-generated missions use a separate `session-<UUID>` working directory per
Fragment instance while retaining the `generate_test.kmz` basename. Sample WPML
confirmation holds the same page busy state as generation/upload until IO finishes.

## Telemetry

`WaypointTelemetry.listenFlightControlState(): Disposable` is idempotent while
subscribed. `cancelListenFlightControlState()` disposes its Rx subscription and
cancels only this telemetry owner's keys. Also exposes `getFlightMode`,
`isLocationValid`, `calculateDistance`, and the legacy configurable key fields.

`WaypointFlightState` exposes longitude, latitude, head, height, distance,
horizontal speed and homeLocation; metrics are grouped in `WaypointFlightMetrics`
and directly readable via state getters. `longtitude` is a read-only legacy alias.
`WaypointUploadState` exposes tips, updateProgress and nullable SDK error.

## Consumer example

```kotlin
val model = WaypointMissionModel()
model.files.initialize(context)
val draft = WaypointInputMapper.map(
    WaypointFormInput(WaypointPositionInput(0, latitude, longitude))
)
// On an IO worker:
model.files.generate(path, WaypointMissionSettings(), listOf(draft))
// Upload/import with SDK callbacks, then start with returned wayline IDs.
model.gateway.pushKMZFileToRemote(path, importCallback)
model.gateway.startMission(model.gateway.missionId(path), startCallback)
// When the consumer is released:
model.cleanup()
```
