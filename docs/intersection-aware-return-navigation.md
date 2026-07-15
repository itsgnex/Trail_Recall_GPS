# Intersection-Aware Return Navigation for Smart Glasses
### A concrete method built on Dead-Reckoning-Pro + Metra-Live
Date: 2026-07-12

---

## 0. What the code already gives you (verified, not assumed)

**Dead-Reckoning-Pro (phone):**
- `Trip` stores an ordered polyline (`pathPoints`), **per-point timestamps** (`pathTimestamps`), and a list of **`TurnEvent`s** — each with type (LEFT/RIGHT/SLIGHT/UTURN), heading change, step count, timestamp, and lat/lon. Turn events are emitted by `DeadReckoningEngine` when accumulated heading change crosses a threshold with a minimum step gap.
- Return mode (`MainNavigationActivity`): snaps the live GPS fix to the nearest route *segment* (`snapToRoute` + `projectPointToSegment`), keeps a **monotonic route index** (only moves toward the start, which protects loops), computes `turnDelta = bearing(position → next point) − DR heading`, classifies it via `ReturnGuidancePhrases.directionFor()` (straight <20°, turn-around ≥110°, else left/right), flags off-route at snap distance >20 m, and speaks through `TrailSpeakBus` → glasses.
- ETA today is hardcoded: `etaMinutes = remainingMeters / 80.0` (line 664).
- `TrailCommandServer` (:8766) already accepts `/trail/start`, `/trail/stop`, `/trail/navigate-back`, `/trail/status`, `/trail/speak` from the Mac.

**Metra-Live (Mac):**
- Wake-phrase listening, Whisper STT, intent classification (`src/intent.py` already has `START_TRAIL`, `STOP_TRAIL`, `NAVIGATE_BACK` and `is_trail_command()` routing), LLM answer phrasing (Gemma via Ollama / OpenRouter), and `speak()` that mirrors audio to the glasses via the phone.
- `src/trail_phone.py` does health-checked HTTP to the phone with retries and queuing.

So the missing research piece is exactly one layer: **a decision-point model over recorded routes, and a query interface for it.** Everything else (positioning, guidance loop, voice in/out, phone↔Mac bridge) exists.

---

## 1. Method: detecting intersections / decision points

Three candidate methods, ranked for this project:

### Rank 1 — Experience Graph from the user's own traces (RECOMMENDED, the publishable core)
Build a small graph of decision points from the trips the user has already recorded, with **no map infrastructure**. This works on unmapped trails, campuses, and GPS-degraded areas where OSM has nothing — that's the novelty claim: *infrastructure-free junction discovery from personal PDR/GPS traces on smart glasses*.

**Data needed** (all already recorded, or one field away):
- dense timestamped polylines per trip (`pathPoints` + `pathTimestamps`)
- turn events with location + heading change (`TurnEvent`)
- per-point source tag (`gps` vs `dead_reckoning`) — add this field; your `.hermes` plan (Task 2) already calls for it
- multiple traversals of the same area accumulate over time.

**Detection, three signals combined:**

1. **Turn anchors (within one trip).** Every `TurnEvent` is already a candidate: a place where the user meaningfully changed heading. A turn implies at least two ways to leave that spot (the way you came from + the way you turned into + usually the way you didn't take).
2. **Self-intersection (within one trip).** Slide over the polyline; if point *i* comes within radius *r* (≈8–10 m) of point *j* with |i−j| large (non-adjacent in sequence) — the route crosses or touches itself → node.
3. **Cross-trip divergence (the strongest signal).** Take all stored trips. Spatially cluster their points (grid hash at ~5 m, or DBSCAN). Where two trips share a corridor (their clusters overlap for a stretch) and then **diverge** — the last shared cluster is a junction node, and each departing trip defines one **branch edge**.

**Graph construction (runs on the phone at trip-save time, cheap):**
```
Node  = cluster where ≥2 distinct departure bearings exist
        (bearings binned at ~30°, matching TurnEvent.determineTurnType bins)
Edge  = the recorded polyline slice from node A to node B (or to a trip endpoint)
Edge attributes:
  - departure bearing at the node (absolute, degrees)
  - length along the recorded polyline (not straight-line)
  - historical traversal time(s)  ← from pathTimestamps, per traversal
  - source trip id(s) + times of day
  - outcome label: trip endpoint name, saved Marker (MarkerStorage!), or "rejoins route X"
```
Persist as one JSON next to trips (`DecisionGraphStorage`, same Gson pattern as `TripStorage`).

Existing user `Marker`s (emoji + label, already persisted by `MarkerStorage`) are free semantic outcome labels: "this branch leads to ☕ Cafe".

### Rank 2 — OSM map-matched junctions (optional enrichment)
Match the recorded route to OpenStreetMap ways (osmdroid is already the map layer; use a small offline Graphhopper/Overpass extract). Any matched node with degree ≥3 is an intersection, and you get geometry for branches the user has *never* walked. Weaknesses: useless off-network (trails, indoors), requires data downloads, and is not novel by itself. Use it to *augment* Rank 1 nodes with "unexplored branch exists here" when OSM coverage is good.

### Rank 3 — Vision fork detection from the glasses camera (confirmation signal only)
Metra-Live's CLIP/vision stack could classify "path splits ahead" from the glasses stream. Too noisy to be the detector, but valuable as a **trigger**: if the geometric graph says a node is 10 m ahead *and* vision sees a fork, confidence goes up and you can announce earlier. Keep it as an ablation in the paper, not the core.

**Recommendation: Rank 1 for branch *semantics* (where branches lead, how long they take) — but it cannot *discover* a junction the user never branched at. §1.5 fixes that.**

---

## 1.5 Anticipatory detection of unexplored junctions (perception layer)

**The gap:** the experience graph is *memory*. If the user walked through a Y-junction taking only ever the left arm — and never turned there — the graph contains a smooth polyline and no node. The system would walk the user into the Y with no warning, and "what happens if I take right?" would have no anchor. Requiring the user to explore every branch first is not acceptable.

**The fix: detect the fork visually, before entering it.** The glasses camera sees the Y 10–30 m ahead — that is the whole point of head-mounted sensing. So the architecture becomes two complementary layers:

| Layer | Detects | Source |
|---|---|---|
| **Perception** (new, Mac) | that a junction *exists* ahead + its rough geometry (left/right arms, distance band) | glasses camera frames |
| **Memory** (experience graph, phone) | what each branch *means*: destination, length, personal ETA | recorded trips |

Fused, they cover all cases: explored junction → existence + full semantics; unexplored junction → existence + honest "unknown branch" + breadcrumb offer.

### Perception pipeline (three tiers, all runnable in Metra-Live today)

Runs on the Mac in the existing frame loop (`main.py` already reads every frame; add a `fork_detector.update(frame)` call at ~1 Hz, active only while return mode is on — the Mac knows, it sent `navigate-back`).

**Tier 1 — walkable-surface segmentation + branch analysis (the core detector).**
1. Segment walkable ground (path/sidewalk/road/trail) with a lightweight semantic-segmentation model exported to ONNX — `onnxruntime` is already in the venv. Candidates: PP-LiteSeg, DDRNet-23-slim, or SegFormer-B0 trained on Cityscapes/Mapillary Vistas (walkable classes merged into one binary mask). ~20–50 ms per frame on an M-series Mac.
2. Analyze the mask bottom-up as a **width profile**: for each image row (near → far), count connected walkable spans. A single span that splits into **two persistent lobes** at some row = a fork. Equivalent formulation: morphological close → skeletonize (`cv2.ximgproc.thinning`) → any skeleton pixel with ≥3 neighbors above the near-field band = branch point.
3. **Distance band** from the split row via ground-plane projection (camera height ≈1.6 m + assumed pitch; a one-time calibration walk fixes the row→meters map). Coarse bands are enough: *near* <8 m, *approaching* 8–25 m.
4. **Temporal gating:** fork must persist ≥3 consecutive analyses (hysteresis) — kills flicker from shadows and passing objects. Same pattern as the existing `DwellTrigger`.

**Tier 2 — VLM confirmation (reuse existing plumbing).** When Tier 1 fires, send one frame to the vision LLM with a JSON prompt — exactly the `verify_same_sign()` pattern in `vision_llm.py`: `{"fork_ahead": bool, "arms": ["left","right"], "surface": "trail|paved", "confidence": 0..1}`. Local Gemma via Ollama or OpenRouter, one call per candidate (not per frame), so cost and latency stay negligible. Suppresses Tier 1 false positives (driveways, shadows, painted lines).

**Tier 3 — CLIP zero-shot (weakest, but a 10-line prototype + paper baseline).** Add prompt pairs to `clip_classifier.py`: "a footpath splitting into two directions" vs "a single straight path ahead". Coarse and geometry-blind, but it runs today and gives the ablation table a bottom row.

### A free prior you already record: TurnEvents as "possible junctions"
Every recorded `TurnEvent` marks a spot where turning was *possible* — so even a single outbound traversal seeds "possible-junction" priors wherever the user turned. This covers the case "user turned at the Y outbound" with zero vision. The only case needing vision is "user went through the junction without turning" — exactly what Tier 1 handles.

### Fusion and provisional nodes
When the Mac's detector fires it POSTs a hint to the phone (`:8766`, new endpoint):
```json
POST /trail/junction-hint
{ "arms": ["left", "right"], "distanceBand": "8-25m", "confidence": 0.83 }
```
The phone reconciles against the graph *along the return route* (window ≈25 m ahead of the snapped index):
- **Known node there** → normal §2 flow, full semantics: *"Junction ahead — your route keeps left. Right is the cafe path, about 6 minutes."*
- **No node** → create a **provisional node** at the projected position: existence known, on-route arm's bearing known from the route polyline itself, other arm labeled *unexplored*. Announcement: *"The path splits ahead — your route keeps left."* Query *"what if right?"* → *"I haven't been down the right side. If you take it I'll record it so we can navigate it later."*
- Provisional nodes **persist with confidence scores**; a later traversal of the unknown arm upgrades them to full graph nodes with real length/ETA. The graph grows from perception without exhaustive exploration — vision bootstraps node *existence*, traces add *semantics*.

**Honest limits (state them in the paper):** vision misses occluded/around-the-bend junctions, struggles at night and under heavy vegetation; OSM prior (Rank 2) covers mapped roads in those conditions; the TurnEvent prior covers previously-turned spots. The union of the three is the coverage claim; per-source detection distance and miss cases become an evaluation table.

**Revised recommendation:** Experience Graph (semantics) **+** Tier-1/2 anticipatory vision (existence before entry) **+** TurnEvent priors, with OSM as optional enrichment and Tier-3 CLIP as baseline. The paper's framing improves from "junction discovery from traces" to **"anticipatory junction awareness fusing remembered and perceived decision points on smart glasses."**

---

## 2. Using intersection detection during return navigation

Hook into the existing loop — `updateReturnGuidance()` already runs per GPS fix and knows the snapped route index.

**At return start** (`startReturnNavigationFromTrip`): intersect the active return route with the decision graph once. Result: an ordered list
```
DecisionPoint { routeIndex, nodeId, branches[] }   // sorted by routeIndex, descending toward start
```

**Per fix** (inside `updateReturnGuidance`):
1. Compute distance-along-route from the snapped index to the next `DecisionPoint` (reuse `remainingDistanceToStart`'s loop over segments — never straight-line).
2. **Approach zone (~25 m):** announce once: *"Junction ahead — your route goes left there."* (Direction from the return-route branch's bearing relative to current heading.)
3. **Decision zone (~8 m, or dwell — speed < 0.3 m/s for 2 s):** enter `AT_JUNCTION` state. Phone pushes a **JunctionContext** to the Mac (see §5) so Metra-Live can answer questions instantly. On-route branch stays highlighted in guidance.
4. **Departure:** whichever branch's bearing matches the user's heading once they move >10 m from the node determines the outcome (§3).

One state enum in `MainNavigationActivity` (or better, in the extracted guidance engine): `FOLLOWING → APPROACHING_JUNCTION → AT_JUNCTION → FOLLOWING | REROUTED | OFF_GRAPH`.

**Fix required first:** the current `snapToRoute` scans *all* segments globally — at a junction where the outbound route crosses itself, it can snap to the wrong pass. Window the search to segments within ±k indices of the last snapped index (your `.hermes` plan Task 5 already flags this: "select the nearest *future* segment, prefer segment order over geometric closeness").

---

## 3. Handling a left/right choice at the junction

**Mapping words to branches.** At an `AT_JUNCTION` node you have: current heading *h* (from `PreciseHeadingEstimator` via the DR engine — the same value `updateReturnGuidance` already uses) and each branch's absolute departure bearing *bᵢ*. Relative bearing `Δᵢ = normalizeBearingDelta(bᵢ − h)`, then bin exactly like the codebase already bins turns:
- |Δ| < 20° → "straight" (`ReturnGuidancePhrases.STRAIGHT_DEGREES`)
- Δ ∈ +45°…+135° → "right", −45°…−135° → "left"
- |Δ| > 150° → "back the way you came"

So *"what happens if I take right?"* resolves deterministically to one branch edge (or to "there is no right here" — an honest answer worth keeping).

**Three outcome cases:**

1. **Chosen branch == the return-route branch:** *"Right is your route — it leads back to your start, about 240 meters, roughly 3 minutes."* Guidance continues unchanged.
2. **Branch known from the graph (walked on some other trip):** answer from edge attributes: *"Right is the path you took Tuesday — it reaches the parking marker in about 6 minutes. It does not rejoin this route."* If the graph shows it *rejoins* the return route at a later node, offer a reroute: *"Right also gets you to the start — about 2 minutes longer. Want to take it?"* (Dijkstra over the experience graph with per-edge historical times.)
3. **Unknown branch:** *"I haven't been down that way. If you take it, I'll record it as a new trail so we can find our way back."* — and the phone starts a breadcrumb sub-recording (`TrailRecordingService.ACTION_START` already voice-triggerable). The detour gets merged into the graph afterward. This "safe exploration" behavior is a strong point for the paper: wrong turns become training data, not failures.

**Silent choices** (user turns without asking): detected because snap distance rises while heading matches a known branch bearing → same three cases, spoken proactively: *"You've left the return route — this way leads to the cafe. Say 'navigate back' to return."*

---

## 4. Time estimation for a branch

Replace the hardcoded `remainingMeters / 80.0` with a **personal speed model** — you have the data:

1. **Historical per-edge time (best):** `pathTimestamps` give the actual traversal time of every recorded edge. If the user walked that branch before, report measured time: *"about 7 minutes — that's what it took you last time."* Multiple traversals → median.
2. **Current-session speed:** speed over the last 2–3 minutes of the return leg (distance-along-route / time, from the same snap indices). Captures fatigue, terrain, and companions.
3. **Personal base rate:** median moving speed across all trips (fallback ≈ 1.2–1.3 m/s).

Blend: `ETA = edge_length / (0.6·current + 0.3·historical_edge_speed + 0.1·base)` — weights are a tunable in the paper's ablation. For multi-edge answers (branch → rejoins route → start), sum per-edge estimates over the graph path.

**Report uncertainty honestly** — this matters for a research claim: if an edge was traversed once, or was recorded mostly from `dead_reckoning` points (lower positional trust), widen the phrasing: *"roughly 5 to 8 minutes."* A simple rule: relative range = ±15% for ≥3 traversals, ±30% for 1 traversal, ±40% if majority-PDR.

---

## 5. How the two repos work together (end-to-end)

### Division of labor
| Layer | Repo | Existing pieces |
|---|---|---|
| Positioning, route memory, turn events | Dead-Reckoning-Pro | `DeadReckoningEngine`, `PreciseHeadingEstimator`, `Trip`, `TripStorage` |
| **NEW: decision graph + junction state** | Dead-Reckoning-Pro | new `graph/` package + hooks in guidance loop |
| Guidance execution + glasses TTS | Dead-Reckoning-Pro | `MainNavigationActivity`, `TrailSpeakBus` → `GlassesAudioPlayer` (Mentra SDK) |
| Phone⇄Mac control | both | `TrailCommandServer` :8766, `trail_phone.py`, `MacSpeechPoller` ⇄ :8765 |
| Wake word, STT, intent, dialogue | Metra-Live | `speech_in.py`, `intent.py`, `llm.py`, `speak()` |
| **NEW: branch-query intents + phrasing** | Metra-Live | extend `Intent` enum + one handler |

### New interface (2 additions to the existing protocol)
1. **Phone → Mac push** when entering a junction zone — POST to the Mac's existing `:8765` server:
```json
POST /junction-context
{ "nodeId": "n17", "state": "AT_JUNCTION",
  "onRouteBranch": "left",
  "branches": [
    {"rel": "left",  "onRoute": true,  "outcome": "route start", "lengthM": 240, "etaS": [160, 210], "traversals": 3},
    {"rel": "right", "onRoute": false, "outcome": "marker: ☕ Cafe", "lengthM": 410, "etaS": [300, 480], "traversals": 1, "rejoinsRoute": false},
    {"rel": "straight", "onRoute": false, "outcome": "unknown", "traversals": 0}
  ] }
```
2. **Mac → Phone pull** for on-demand queries — `GET /trail/context` on `:8766` returns the same JSON (works even if the push was missed).

### Metra-Live changes
- New intents: `BRANCH_QUERY_LEFT / RIGHT / STRAIGHT / BACK` (regex fallback: "what happens if / where does / what if I take/go …", plus the LLM intent path already in `classify_intent_with_source`).
- Handler: read cached junction context (or `GET /trail/context`) → fill a template — *"{rel} is {outcome}, about {eta}. {rejoin_hint}"* — optionally smoothed by Gemma 1b (it already does exactly this style of phrasing in `llm.py`) → `speak()` → plays on glasses.
- If no junction context and the user asks anyway: *"You're not at a junction — the next one is about 80 meters ahead."* (distance from context.)

### End-to-end flow
```
OUTBOUND
  glasses (camera+mic) ── RTMP/BLE ──► Mac Metra-Live (assistant loop)
  user: "hey trail, start recording" ─► Mac intent ─► POST :8766/trail/start
  phone TrailRecordingService: GPS+PDR polyline, timestamps, TurnEvents ─► TripStorage
  on save: DecisionGraphBuilder updates experience graph (nodes/edges/ETAs)

RETURN
  user: "navigate back" ─► Mac ─► :8766/trail/navigate-back ─► MainNavigationActivity (return mode)
  per GPS fix: windowed snap ─► monotonic index ─► turn phrase + personal ETA ─► TrailSpeakBus ─► glasses audio

AT A JUNCTION
  Mac fork detector (1 Hz, return mode only): segmentation ─► width-profile split
       ─► ≥3 consecutive hits ─► optional VLM confirm ─► POST :8766/trail/junction-hint
  phone merges hint with graph (window ±25 m along route):
       known node ─► full semantics · no node ─► provisional node (existence only)
  distance-to-next-DecisionPoint < 25 m ─► "Junction ahead — your route goes left"
  < 8 m or dwell ─► AT_JUNCTION ─► phone pushes JunctionContext ─► Mac caches it
  user: "what happens if I take right?" ─► Whisper ─► BRANCH_QUERY_RIGHT
       ─► context lookup ─► "Right is the cafe path — about 6 minutes; it doesn't
          come back to this route." ─► glasses audio
  user turns right anyway ─► heading matches branch bearing ─► reroute / breadcrumb / off-route
```

---

## 6. Engineering prerequisites (found during code review — these break the method if unfixed)
1. `TrailRecordingService` never registers the **gyroscope** yet feeds `headingEstimator.getGyroscope()` to the DR engine → heading quality in background recording is degraded. Register `TYPE_GYROSCOPE` like `MainNavigationActivity` does.
2. Background service records **only GPS points**; PDR output never reaches `pathPoints` → no trail in GPS-denied stretches, which is where this research matters most. Feed DR positions (tagged `source=dead_reckoning`) into the polyline.
3. Global `snapToRoute` → windowed snap (±k segments of last index) before junction logic goes in.
4. Replace the hardcoded 80 m/min ETA with §4's model (it also improves today's "~X min" line).
5. Add `source` + `heading` per point to `Trip` (Gson-compatible, plan Task 2).

## 7. Evaluation plan (for the paper)
- **Junction detection:** precision/recall of discovered nodes vs. ground-truth walks (design routes with T-, Y-, X-junctions and a loop); vary traversal count (1 vs 3 trips). Report per source — graph only / vision only / TurnEvent prior / fused — including junctions the user never branched at (the case only vision can catch).
- **Anticipation distance:** meters between fork announcement and the physical junction, per tier (segmentation vs VLM vs CLIP baseline); miss/false-positive cases at night, under vegetation, and at occluded corners.
- **Branch answering:** accuracy of left/right → correct edge under heading noise; test at ±15° heading error.
- **ETA:** absolute error of personal model vs. fixed 80 m/min baseline vs. OSRM walking profile.
- **User study:** think-aloud at junctions with the glasses; measure wrong-branch rate and time-to-decision with vs. without the "what if" capability. Older-adult timing parameters are already a stated design concern in Metra-Live's README — keep that framing.

## 8. Build order
1. Fix §6 items 1–3 (recording + snap correctness).
2. `RoutePoint` upgrade + `DecisionGraphBuilder` + storage (phone, offline, testable with exported GPX — unit tests on synthetic T/Y/loop paths).
3. Junction state machine in the guidance loop + approach/decision announcements.
4. `GET /trail/context` + push to Mac; `BRANCH_QUERY_*` intents + phrasing in Metra-Live.
5. Personal ETA model.
6. Fork detector in Metra-Live: Tier-3 CLIP prompt prototype first (a day), then Tier-1 ONNX segmentation + width-profile split, Tier-2 VLM confirm; `POST /trail/junction-hint` + provisional nodes on the phone.
7. Breadcrumb-on-unknown-branch; then optional OSM enrichment.
