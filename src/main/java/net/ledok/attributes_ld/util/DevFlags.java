package net.ledok.attributes_ld.util;

/** Dev test switches (never set in production). */
public final class DevFlags {
    /** Recompute the attack damage modifiers every tick, as before 1.2.1 (benchmark baseline). */
    public static boolean noSkip;

    private DevFlags() {
    }
}
