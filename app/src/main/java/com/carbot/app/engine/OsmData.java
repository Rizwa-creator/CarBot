package com.carbot.app.engine;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Raw OpenStreetMap nodes and ways (only the tags the engine needs). */
public final class OsmData {
    public static final class Way {
        public final long id;
        public final long[] nodes;
        public final Map<String, String> tags;

        public Way(long id, long[] nodes, Map<String, String> tags) {
            this.id = id;
            this.nodes = nodes;
            this.tags = tags;
        }
    }

    public final Map<Long, double[]> nodes = new HashMap<>();     // id -> {lat, lon}
    public final List<Way> ways = new ArrayList<>();
}
