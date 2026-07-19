# TrailRecall Working Context

## Current architecture
- Android Java app with `MainNavigationActivity` owning GPS updates, return navigation, and route rendering.
- Trips are stored through `TripStorage` and serialized via Gson.
- Shared geometry helpers live in `GeoPathUtils`.
- Graphify fallback: `graphify-out/graph.json` is not present; current audit is using focused repository inspection plus this context file.

## Relevant files
- `app/src/main/java/nisargpatel/deadreckoning/activity/MainNavigationActivity.java`
- `app/src/main/java/nisargpatel/deadreckoning/model/Trip.java`
- `app/src/main/java/nisargpatel/deadreckoning/util/GeoPathUtils.java`
- `app/src/main/java/nisargpatel/deadreckoning/storage/TripStorage.java`
- `app/src/main/java/nisargpatel/deadreckoning/trail/TrailSpeakBus.java`
- `app/src/main/java/nisargpatel/deadreckoning/navigation/*`
- `app/src/main/java/nisargpatel/deadreckoning/storage/OsmCacheManager.java`
- `app/src/main/java/nisargpatel/deadreckoning/storage/OsmJunctionDetector.java`

## Decisions made
- Reuse one pure `NavigationEngine` for both real GPS and simulation.
- Use a `LocationProvider` interface with real GPS and simulation implementations.
- Keep OSM raw JSON and parsed decision points on `Trip` for real routes.
- Store developer simulation routes in `app/src/main/assets/simulation_routes/`.
- Keep the existing return-navigation UI and repurpose controls in simulation mode instead of creating a new screen.

## Files changed
- `GeoPathUtils.java`
- `Trip.java`
- Added navigation model, engine, provider, and OSM cache classes.
- `MainNavigationActivity.java`
- `DebugToolsActivity.java`
- `NavigationEngineTest.java`
- `app/src/main/assets/simulation_routes/*.json`

## Remaining tasks
- Optional polish: add explicit string resources for the new simulation labels if localization matters.
- Optional polish: simplify or restyle the junction overlays if they feel too busy.

## Test results
- `./gradlew testDebugUnitTest` passed.

## Audit 2026-07-18

### Verified bugs
- Baseline `./gradlew clean` initially failed because `app/build/.DS_Store` appeared during deletion.
- `./gradlew lintDebug` failed: `CAMERA` permission implied required camera hardware because no `<uses-feature android.hardware.camera required="false">` was declared.
- OSM branch dedupe missed bearings split across 0/360 degrees, so 359° and 1° branches counted as separate branches.
- OSM graph parsing accepted cached/imported `area=yes` pedestrian ways and `foot=private` ways even though the Overpass query/UI intent is walkable path guidance.
- Corrupt Overpass JSON could throw from `parseGraph` when called directly through junction detection/rebuild paths.
- Developer route writes overwrote the main JSON file directly and swallowed failures, creating a partial-write/data-loss risk.
- Background OSM callbacks in the route builder/library could save a stale in-memory route after it had been deleted, resurrecting deleted routes.

### Suspected bugs
- Pending audit.

### Fixes made
- Removed generated build artifact `app/build/.DS_Store` to allow baseline checks to proceed.
- Added optional camera feature declaration in `AndroidManifest.xml`.
- Added corrupt JSON guard, `area=yes`/`foot=private` filtering, and circular north-wrap branch dedupe in `OsmJunctionDetector`.
- Added `foot!=private` to the Overpass query in `OsmCacheManager`.
- Added focused `OsmJunctionDetectorTest` coverage.
- Made developer route storage synchronized and temp-file based with atomic move fallback.
- Added async callback existence checks before saving OSM results for developer routes.
- Added focused `DeveloperRouteStorageTest` coverage.
- Added explicit `DeveloperRoute.startPoint` and `destinationPoint` with fallback derivation from original points.
- Added visible START/DESTINATION text markers to Route Builder and Main Navigation maps.
- Added route direction/status panel text for outbound, simulation, and return.
- Split junction speech into warning and direction phases with route-progress passed protection.
- Added latest-only navigation TTS so stale background audio fetches are dropped before playback.
- Fixed early arrival on long final route segments by using remaining route distance.

### Tests run
- `./gradlew clean` failed initially: unable to delete `app/build/.DS_Store`.
- `./gradlew clean` passed after removing generated `.DS_Store`.
- `./gradlew testDebugUnitTest` passed before edits; warnings: manifest `tools:replace` icon warning and one deprecated-item annotation warning in `MentraLiveActivity`.
- `./gradlew assembleDebug` passed before edits; warning: `liblc3.so` could not be stripped and was packaged as-is.
- `./gradlew lintDebug` failed before edits: 1 error, 397 warnings.
- Targeted `OsmJunctionDetectorTest` passed after OSM fixes.
- Targeted `OsmJunctionDetectorTest` and `DeveloperRouteStorageTest` passed together.
- Full `./gradlew testDebugUnitTest` passed after edits.
- Final `./gradlew clean` failed once more on generated `app/build/.DS_Store`, then passed after deleting that generated file.
- Final `./gradlew testDebugUnitTest` passed.
- Final `./gradlew assembleDebug` passed; warning: `liblc3.so` could not be stripped.
- Final `./gradlew lintDebug` passed with 0 errors and 398 warnings.
- `adb devices` showed no connected devices; install/launch was not tested.
- 2026-07-18 follow-up: targeted navigation/storage tests passed after start/destination and voice timing changes.
- 2026-07-18 follow-up final: `./gradlew clean` hit generated `.DS_Store` once, passed after deleting it.
- 2026-07-18 follow-up final: `./gradlew testDebugUnitTest`, `./gradlew assembleDebug`, and `./gradlew lintDebug` passed.
- 2026-07-18 follow-up final: `adb install -r app/build/outputs/apk/debug/app-debug.apk` succeeded; launcher started with `monkey`; process was running and logcat had no recent fatal exception for the package.

### Remaining risks
- Graphify query unavailable because no `graphify-out/graph.json` exists.
- No connected phone test was possible.
- Simulation timing/lifecycle, GPX file picker behavior, UI fit/accessibility, route-builder rotation, and real GPS behavior remain manually unverified.
- `OsmCacheManager` executors are not shut down explicitly and OSM callbacks still rely on activity-level cancellation discipline.
- Cleartext traffic remains globally enabled for local/Mentra/tile flows and should be tightened before release if those flows do not require it.
