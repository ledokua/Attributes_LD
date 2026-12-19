package net.ledok.attributes_ld.util;

/** Dev test switches (never set in production). */
public final class DevFlags {
    /** {@code -Dattributes_ld.skipTest=true} (gradle runServer -PskipTest): the dev self-test runs. */
    public static final boolean ENABLED = Boolean.getBoolean("attributes_ld.skipTest");

    /** Recompute the attack damage modifiers every tick, as before 1.2.1 (benchmark baseline). Only read when ENABLED. */
    public static boolean noSkip;

    private DevFlags() {
    }
}
