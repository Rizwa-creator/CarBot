package com.carbot.app.routing;

public final class RouteException extends Exception {
    /** UNSUPPORTED = this trip cannot be handled by the engine (too long, outside the map data): try a fallback. */
    public enum Kind { NETWORK, NO_ROUTE, SERVER, BAD_DATA, UNSUPPORTED }

    public final Kind kind;

    public RouteException(Kind kind) {
        super(kind.name());           // never put coordinates or URLs in messages
        this.kind = kind;
    }

    public RouteException(Kind kind, Throwable cause) {
        super(kind.name(), cause);
        this.kind = kind;
    }
}
