package com.carbot.app.engine;

/** Why the on-device route engine could not produce routes. */
public final class EngineException extends Exception {
    public enum Kind { NETWORK, SERVER, BAD_DATA, TOO_LONG, OUTSIDE_COVERAGE, NO_ROUTE }

    public final Kind kind;

    public EngineException(Kind kind) {
        super(kind.name());               // never put coordinates or URLs in messages
        this.kind = kind;
    }

    public EngineException(Kind kind, Throwable cause) {
        super(kind.name(), cause);
        this.kind = kind;
    }
}
