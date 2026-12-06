package com.carbot.app.vehicle;

/** Bit flags: which vehicle classes may use a road edge. */
public final class Access {
    public static final int TWO_WHEELER = 1;
    public static final int THREE_WHEELER = 2;
    public static final int CAR = 4;
    public static final int HGV = 8;
    public static final int BUS = 16;
    public static final int ALL = 31;

    private Access() { }
}
