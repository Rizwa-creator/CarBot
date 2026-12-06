package com.carbot.app.data;

import com.carbot.app.vehicle.VehicleRules;
import com.carbot.app.vehicle.VehicleSpec;

/**
 * The user's vehicle: the type they picked (bike, car, ...) and, optionally, the exact brand/model
 * they chose from the Pakistan vehicle list. Nothing personal is stored (no name, no registration number).
 */
public final class VehicleProfile {
    public final VehicleType type;
    public final VehicleSpec spec;          // null = generic vehicle of that type
    public final boolean configured;

    public VehicleProfile(VehicleType type, VehicleSpec spec, boolean configured) {
        this.type = type == null ? VehicleType.CAR : type;
        // cross-check: a model of another vehicle kind is never kept
        this.spec = spec != null && spec.kind == this.type.kind ? spec : null;
        this.configured = configured;
    }

    public static VehicleProfile defaults() {
        return new VehicleProfile(VehicleType.CAR, null, false);
    }

    /** Changing the type drops a model that does not belong to the new type. */
    public VehicleProfile withType(VehicleType t) {
        return new VehicleProfile(t, spec, configured);
    }

    public VehicleRules rules() {
        return VehicleRules.from(type.kind, spec);
    }

    /** "Honda CD 70", or empty when no model was chosen. */
    public String modelName() {
        return spec == null ? "" : spec.displayName();
    }
}
