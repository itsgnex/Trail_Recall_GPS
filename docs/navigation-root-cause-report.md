# Navigation root-cause report

1. Simulation was configured with only the outbound polyline. The first arrival paused it, so no authoritative transition created the return leg.
2. The alternate card used the early 90 m warning threshold and did not require return mode. It could therefore appear early and during outbound travel.
3. Return state was represented by a boolean while route direction, arrival text, and simulation playback were separately derived. This allowed contradictory UI and arrival states.
4. Cached decision points needed route-progress transformation for the reversed route. The simulation did not consistently retain separate outbound and return pass data.
5. Alternate evaluation accepted arbitrary nearest endpoint graph nodes and did not retain the evaluated graph path for playback. This made disconnected or badly snapped data look like `DOES_NOT_CONNECT` and prevented simulation from following a selected alternate.
6. Custom speech could wait up to ten seconds to connect and thirty seconds to read before its Android-TTS fallback. Calls using the non-latest API also had no stale-request cancellation.
