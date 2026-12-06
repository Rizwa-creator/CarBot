# CarBot route engine (Lahore first)

## Pipeline (one search)
1. Vehicle: the user picks a type (bike, car, ...) and searches a brand/model in `assets/vehicles.csv`
   (1,200+ Pakistan vehicles). `VehicleRules` turns the chosen row into routing rules
   (road access, speed cap, pothole sensitivity, small-road and congestion behaviour).
2. Map data: `OverpassQuery` asks OpenStreetMap (Overpass) for main roads over the trip box and all streets
   around the start and destination; `OverpassSource` caches the answer on disk for 14 days;
   `OsmGraphBuilder` turns it into a `RoadGraph` (junction nodes, shaped edges, access flags from OSM tags).
3. Costs (`CostModel`): distance, and traffic-aware time = length / (speed cap x congestion ratio of the hour)
   + junction delay. `TrafficModel` reads `assets/traffic_model.json` (built from the Lahore dataset).
   Edges the vehicle may not use are excluded.
4. `RouteEngine`: snap start/destination -> reverse **Dijkstra** from the destination (exact remaining cost of
   every node) -> **Yen's** K shortest loop-free paths, each spur path found with **A\*** (heuristic =
   max(exact Dijkstra table, straight-line)). Run once for distance and once for time.
5. `Alternatives`: keep a few genuinely different routes (overlap <= 80%): shortest, fastest, balanced;
   **penalty method** fills in if there are too few.
6. `RoutePlanner`: counts potholes / cameras / danger zones along each route (`RouteAnalyzer`) and
   `RouteRanker` recommends one from the user's preferences, scaled by the vehicle's pothole factor.
7. If the engine cannot work (no map download, server down, trip > 40 km) `FallbackProvider` uses the public
   OSRM service. "No route for this vehicle" is final and never falls back.

## Assumptions to review (marked in code)
- two- and three-wheelers may not use motorways (`EngineConfig.motorwayBansSlowVehicles`)
- vehicle speed caps and small-road multipliers (`VehicleRules`)
- junction delay 3 s, connector speed 20 km/h, K = 8, overlap 80%, detour limit 60% (`EngineConfig`)
- pothole / danger penalties (`RouteRanker`)
- weather is assumed clear (no weather source)

## Data notes
- `tools/build_assets.py` rebuilds both assets from the raw CSV files.
- In the traffic dataset only `congestion_value` shows a daily pattern (rush hours 7-9 and 16-18);
  average speed and travel_time_index are flat by hour and segment ids are not tied to roads, so the model is a
  city-wide typical-day profile, not per-road traffic.
- Hazard data (`assets/hazards.json`) is empty by default; `AppConfig.USE_SAMPLE_REPORTS` shows labelled samples.

## Tests
`tests/TestEngine.java` (146 checks): A*/Dijkstra/reverse-Dijkstra agreement, Yen vs brute force, vehicle access,
OSM parsing, end-to-end routing, traffic model, vehicle search, JSON validation, providers.
`tests/Bench.java`: 48,000-junction graph builds in ~0.3 s; 3 routes in 1-2.5 s on a desktop.
