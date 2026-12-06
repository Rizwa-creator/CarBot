package com.carbot.app.routing;

/** How trustworthy the hazard numbers shown to the user are. */
public enum DataState {
    NONE,      // no hazard data at all: ranking is by distance only
    SAMPLE,    // clearly labelled demo data
    LOADED     // reports from the app's hazard file (may still be incomplete)
}
