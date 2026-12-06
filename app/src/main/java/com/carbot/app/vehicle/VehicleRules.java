package com.carbot.app.vehicle;

import java.util.Locale;

/**
 * How a vehicle changes the route search. Derived from the vehicle kind and, when the user picked one,
 * the dataset row (engine size, power, ground clearance, payload, body type).
 *
 * Numbers marked "assumption" are engineering defaults, not legal limits: review them for your city.
 */
public final class VehicleRules {
    public final VehicleKind kind;
    public final int accessBit;               // which road-access flag this vehicle needs (see Access)
    public final double speedCapKmh;          // assumption: what the vehicle can sustain in the city
    public final double potholeFactor;        // 1.0 = average; higher = potholes hurt more
    public final double smallRoadMultiplier;  // time multiplier on residential / living streets
    public final double congestionExponent;   // <1: slips through traffic (bikes); >1: stuck in it (heavy)

    private VehicleRules(VehicleKind kind, int accessBit, double speedCapKmh, double potholeFactor,
                         double smallRoadMultiplier, double congestionExponent) {
        this.kind = kind;
        this.accessBit = accessBit;
        this.speedCapKmh = speedCapKmh;
        this.potholeFactor = potholeFactor;
        this.smallRoadMultiplier = smallRoadMultiplier;
        this.congestionExponent = congestionExponent;
    }

    /** {@code spec} may be null (the user did not pick a model): kind defaults are used. */
    public static VehicleRules from(VehicleKind kind, VehicleSpec spec) {
        int cc = spec == null ? 0 : spec.engineCc;
        int hp = spec == null ? 0 : spec.powerHp;
        int payload = spec == null ? 0 : spec.payloadKg;
        switch (kind) {
            case BIKE: {
                double cap = cc == 0 ? 80 : cc <= 110 ? 60 : cc <= 160 ? 80 : cc <= 400 ? 100 : 110;
                return new VehicleRules(kind, Access.TWO_WHEELER, cap, 2.0, 1.0, 0.6);
            }
            case SPORTS_BIKE:
                return new VehicleRules(kind, Access.TWO_WHEELER, 110, 2.2, 1.0, 0.6);
            case RICKSHAW:
                return new VehicleRules(kind, Access.THREE_WHEELER, payload > 0 ? 40 : 45, 1.8, 1.0, 0.8);
            case SPORTS_CAR:
                return new VehicleRules(kind, Access.CAR, 120, carPothole(spec, 1.6), 1.2, 1.0);
            case VAN:
                return new VehicleRules(kind, Access.CAR, 90, 0.9, 1.2, 1.0);
            case TRUCK: {
                boolean light = payload > 0 ? payload <= 1500 : cc < 2000;
                return new VehicleRules(kind, Access.HGV, light ? 80 : 65, 0.7, light ? 1.3 : 1.6, 1.1);
            }
            case BUS:
                return new VehicleRules(kind, Access.BUS, 80, 0.8, 1.8, 1.1);
            default:
                return new VehicleRules(kind, Access.CAR, hp > 0 && hp <= 45 ? 80 : 110,
                        carPothole(spec, 1.0), 1.1, 1.0);
        }
    }

    /** Low ground clearance suffers more on bad roads; SUVs and pickups less. */
    private static double carPothole(VehicleSpec spec, double fallback) {
        if (spec == null) return fallback;
        if (spec.clearanceMm > 0) {
            return spec.clearanceMm < 140 ? 1.4 : spec.clearanceMm <= 180 ? 1.0 : 0.8;
        }
        String body = spec.body == null ? "" : spec.body.toLowerCase(Locale.ROOT);
        if (body.contains("suv") || body.equals("crossover") || body.equals("pickup")) return 0.8;
        if (body.equals("kei car") || body.equals("mini ev")) return 1.1;
        return fallback;
    }
}
