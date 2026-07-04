# Trail Return Lab (Dead Reckoning Pro)

*Record a walking trail outdoors, save it, view it on a map, and navigate back along the same path. Built with Android, OSMDroid, GPS, and pedestrian dead reckoning (PDR).*

*Created with AI assistance*

---

## 📷 Screenshots

<p align="center">
  <img src="https://github.com/user-attachments/assets/c7cc0cca-6442-4a0f-8756-489710d3d809" width="250" />
  <img src="https://github.com/user-attachments/assets/820db7ab-47c6-4e31-b60d-fb4459e32c40" width="250" />
  <img src="https://github.com/user-attachments/assets/4151b176-e890-4369-a4de-6925e7cf746d" width="250" />

</p>

## ✨ Highlights

### 🔙 Navigate Back (return mode)
- Record a route on the **Map** tab, then open **History** and tap **Navigate Back**
- The saved polyline is loaded and turn guidance helps you retrace the outbound path
- **View on Map** shows the full trip without starting return mode
- Return progress follows GPS position along the recorded route
- Press **Stop Return** or the system **Back** button to exit return mode cleanly

### 🗺️ Map & markers
- **GPS tracking** with OSMDroid (OpenStreetMap)
- **Dead reckoning / No GPS mode** when signal is weak
- **Custom markers** with emoji icons and labels (persistent)
- **360° map rotation** with two-finger gesture
- **Clear options**: tracks only, markers only, or everything

### 📊 Trip history & export
- Trips saved locally with path points, steps, distance, and turn events
- Export to **GPX** or **CSV** (custom folder or Downloads)

---

## App flow

```
SplashActivity
  └─ MainContainerActivity
       ├─ MapFragment        → record route, save trip
       ├─ StepsFragment      → step counter view
       └─ History (nav)      → HistoryActivity
            ├─ View on Map   → MainNavigationActivity (view only)
            └─ Navigate Back → MainNavigationActivity (return mode)
```

| Screen | Role |
|--------|------|
| `MapFragment` | Primary recording: Start/Stop saves a trip to local storage |
| `HistoryActivity` | List trips, export, delete, open map or return mode |
| `MainNavigationActivity` | View saved route on map; run **Navigate Back** guidance |

---

## Features

### Core navigation
- **GPS tracking** when accuracy is good
- **Dead reckoning** via steps + heading when GPS is unavailable
- **Step counting** from the accelerometer
- **Heading estimation** from gyroscope + magnetometer fusion
- **Manual mode** with turn left/right/U-turn and 360° dial
- **Return navigation** along a saved polyline with left/right/straight prompts

### Data management
- **Trip history** with stats (distance, duration, steps)
- **GPX / CSV export**
- **Route validation** — return mode requires at least two recorded path points

### Calibration
- GPS-based drift correction when signal is available
- Magnetometer and step-length calibration screens in the app menu

---

## How it works

### Recording a route

1. While tracking, GPS points (accuracy &lt; 15 m) are added to the trip polyline.
2. In **No GPS** mode, position is estimated from steps and heading.
3. On **Stop**, `MapFragment` merges path points and saves via `TripStorage`.

### Navigate Back

1. A saved trip’s path points are loaded from SharedPreferences (JSON via Gson).
2. Return mode starts at the **end** of the outbound route and targets the **start**.
3. Each GPS update snaps your position to the nearest route segment.
4. Turn guidance compares your heading to the bearing toward the next point toward the start.
5. Arrival is detected when you are within ~15 m of the route start.

### Dead reckoning (PDR)

```
x_new = x_old + step_length × sin(heading)
y_new = y_old + step_length × cos(heading)
```

GPS calibration applies scale and heading corrections when GPS is available.

---

## Installation

### Prerequisites
- Android Studio (Arctic Fox or later)
- Java JDK **17**
- Android SDK: min **22**, target **34**

### Build

```bash
git clone https://github.com/SaturnXIII/Dead-Reckoning-Pro
cd Dead-Reckoning-Pro
./gradlew assembleDebug
adb install app/build/outputs/apk/debug/app-debug.apk
```

Or open the project in Android Studio and run on a device.

### Run tests

```bash
./gradlew testDebugUnitTest
```

### Permissions

- `ACCESS_FINE_LOCATION` / `ACCESS_COARSE_LOCATION` — GPS and return navigation
- `ACCESS_BACKGROUND_LOCATION` — declared for future use
- `HIGH_SAMPLING_RATE_SENSORS` — sensor fusion
- `ACTIVITY_RECOGNITION` — step counting
- `POST_NOTIFICATIONS` — Android 13+
- `INTERNET` — map tiles

---

## Usage guide

### Record a trip

1. Open the app and grant location permissions.
2. On the **Map** tab, wait for **GPS: OK**.
3. Tap **Start**, walk your route (outdoors with good GPS works best).
4. Tap **Stop** — the trip is saved if at least two path points were recorded.

### View or retrace a trip

1. Open **History** from the bottom navigation.
2. Tap a trip for details, or use the trip row actions:
   - **View on Map** — shows the saved path (no live guidance)
   - **Navigate Back** — starts return mode with turn prompts
3. During return mode:
   - Follow the on-screen route guide and direction arrow
   - Tap **Stop Return** or press **Back** to exit return mode
4. Long-press a trip for export and delete options.

### Map markers

1. Tap the **+** FAB to enter marker mode.
2. Tap the map, pick an emoji and optional label, confirm.

### Manual / No GPS mode

1. Tap **Mode: Auto** to switch to Manual, or **No GPS** for dead reckoning only.
2. Use turn buttons or the 360° dial to set heading when GPS is off.

### Export data

From History (long-press a trip or use the export button):

- Export CSV / GPX to a chosen folder
- Export CSV / GPX to Downloads

---

## Project structure

```
app/src/main/java/nisargpatel/deadreckoning/
├── activity/
│   ├── MainContainerActivity.java   # Shell: Map + Steps tabs
│   ├── MapFragment.java             # Record routes, markers
│   ├── MainNavigationActivity.java  # View trip + Navigate Back
│   ├── HistoryActivity.java         # Trip list & export
│   └── ...
├── sensor/
│   ├── DeadReckoningEngine.java
│   ├── PreciseHeadingEstimator.java
│   └── GPSCalibrator.java
├── model/
│   ├── Trip.java                    # Route, metrics, GPX/CSV
│   ├── Marker.java
│   └── TurnEvent.java
├── storage/
│   ├── TripStorage.java             # SharedPreferences persistence
│   ├── TripJson.java                # Gson config
│   ├── GeoPointTypeAdapter.java     # Reliable lat/lon serialization
│   └── MarkerStorage.java
└── view/
    └── DegreeDialView.java
```

---

## Key classes

| Class | Description |
|-------|-------------|
| `MapFragment` | Main map UI; records and saves trips |
| `MainNavigationActivity` | Displays saved routes; runs return navigation |
| `HistoryActivity` | Trip list, View on Map, Navigate Back entry points |
| `Trip` | Trip model; `getRoutePoints()`, `hasNavigableRoute()` |
| `TripStorage` | Load/save trips as JSON |
| `DeadReckoningEngine` | PDR: steps + heading → position |
| `PreciseHeadingEstimator` | Gyro + magnetometer fusion |
| `GPSCalibrator` | GPS scale/heading correction |

---

## Sensors used

| Sensor | Purpose |
|--------|---------|
| `TYPE_GRAVITY` | Stable gravity vector |
| `TYPE_MAGNETIC_FIELD` | Compass heading |
| `TYPE_GYROSCOPE` | Short-term turn rate |
| `TYPE_LINEAR_ACCELERATION` | Step detection |
| Fused Location Provider | GPS for recording and return snap |

---

## Technical details

- **Maps**: OSMDroid (OpenStreetMap)
- **Location**: Google Play Services FusedLocationProvider
- **Serialization**: Gson with custom `GeoPoint` adapter
- **Min SDK**: 22 · **Target SDK**: 34 · **Java**: 17

---

## Troubleshooting

### Navigate Back says “no saved route”
- The trip needs **at least two GPS path points**. Walk 10–20 m with good GPS before stopping.
- Re-record the trip outdoors; weak GPS often saves incomplete paths.

### View on Map is blank or app closes
- Ensure location permission is granted for return mode.
- Delete corrupt trips with no path data and record again.

### Return arrow or guidance seems wrong
- Return mode uses **GPS snap** to the saved trail; stay near the recorded path.
- Indoors or poor GPS reduces accuracy.

### Steps not counted
- Grant activity recognition permission.
- Calibrate step length from the Calibration menu.

### Heading drifts
- Calibrate the magnetometer; avoid metal objects near the phone.

---

## Known limitations

- Recording and return use **separate screens** (Map tab vs History → map activity).
- **Loop and junction** paths may snap to the wrong branch when geometry overlaps.
- Very long routes are stored in SharedPreferences and may hit size limits.
- **No offline map** tile manager yet.

---

## Credits & license

**Original project**: [nisargnp/DeadReckoning](https://github.com/nisargnp/DeadReckoning)

**Fork**: [SaturnXIII/Dead-Reckoning-Pro](https://github.com/SaturnXIII/Dead-Reckoning-Pro)

**Libraries**: OSMDroid, Google Play Services Location, Material Components, Gson, EJML

**License**: Open source — contributions welcome.

---

**Note**: This app is for educational and research use. Prefer GPS when available; dead reckoning drifts without calibration. Always verify your route in real-world conditions before relying on return navigation.
