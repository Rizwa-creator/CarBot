package com.carbot.app.engine;

/** Where OpenStreetMap data comes from (online download with a disk cache in the app, fakes in tests). */
public interface OsmSource {
    OsmData load(OverpassQuery.Spec spec) throws EngineException;
}
