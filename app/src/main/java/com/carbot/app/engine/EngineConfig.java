package com.carbot.app.engine;

/** Tunable numbers of the route engine. Treat as read-only once the engine is running. */
public final class EngineConfig {
    // --- cost model (assumptions, not measurements)
    public double junctionDelaySec = 3.0;        // average delay per intersection
    public double connectorKmh = 20.0;           // from the exact start/end point to the nearest road node
    public boolean motorwayBansSlowVehicles = true;   // two- and three-wheelers may not use motorways (verify with NHA)

    // --- search
    public double snapRadiusM = 800;
    public int snapCandidates = 5;
    public int kPerMode = 8;                     // Yen's K, run once for distance and once for time
    public int maxRoutes = 3;
    public double maxOverlap = 0.8;              // routes sharing more than 80% of their length count as the same route
    public double maxDetourRatio = 1.6;          // an alternative may be at most 60% longer / slower than the best
    public double penaltyFactor = 1.5;           // penalty method: cost multiplier on roads already used
    public int penaltyRounds = 4;
    public long deadlineMs = 6000;

    // --- map download
    public double localRadiusM = 1500;           // detailed streets around the start and the destination
    public double corridorMarginM = 2000;        // how far beyond the trip box main roads are loaded
    public double maxTripKm = 40;

    public static EngineConfig defaults() {
        return new EngineConfig();
    }
}
