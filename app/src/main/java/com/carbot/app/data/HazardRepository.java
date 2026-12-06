package com.carbot.app.data;

import java.util.List;

/** Source of known hazards. Implementations must validate everything they return. */
public interface HazardRepository {
    /** True when there is no hazard data at all. */
    boolean isEmpty();

    List<Hazard> forArea(double minLat, double minLon, double maxLat, double maxLon);
}
