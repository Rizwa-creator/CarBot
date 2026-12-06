package com.carbot.app.vehicle;

/** One row of the Pakistan vehicle list (assets/vehicles.csv). Immutable. */
public final class VehicleSpec {
    public final VehicleKind kind;
    public final String brand;
    public final String model;
    public final int engineCc;        // 0 = unknown / electric
    public final String fuel;
    public final int powerHp;         // 0 = unknown
    public final int clearanceMm;     // 0 = unknown
    public final String body;
    public final int payloadKg;       // 0 = unknown
    public final String origin;
    public final String confidence;

    public VehicleSpec(VehicleKind kind, String brand, String model, int engineCc, String fuel, int powerHp,
                       int clearanceMm, String body, int payloadKg, String origin, String confidence) {
        this.kind = kind;
        this.brand = brand;
        this.model = model;
        this.engineCc = engineCc;
        this.fuel = fuel;
        this.powerHp = powerHp;
        this.clearanceMm = clearanceMm;
        this.body = body;
        this.payloadKg = payloadKg;
        this.origin = origin;
        this.confidence = confidence;
    }

    public String displayName() {
        return brand + " " + model;
    }

    /** Short second line for search suggestions, e.g. "1329 cc \u00b7 petrol \u00b7 sedan". */
    public String summary() {
        StringBuilder sb = new StringBuilder();
        if (engineCc > 0) sb.append(engineCc).append(" cc");
        append(sb, fuel);
        append(sb, body);
        return sb.toString();
    }

    private static void append(StringBuilder sb, String s) {
        if (s == null || s.isEmpty()) return;
        if (sb.length() > 0) sb.append(" \u00b7 ");
        sb.append(s);
    }

    public boolean isLocallyAssembled() {
        return "Local assembled".equalsIgnoreCase(origin);
    }
}
