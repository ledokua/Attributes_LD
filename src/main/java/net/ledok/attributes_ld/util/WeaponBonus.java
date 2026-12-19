package net.ledok.attributes_ld.util;

/**
 * The weapon formula for one hand: {@code (damage * (1 + Σb) + Σa) * Π(1 + t)}.
 *
 * <p>Every weapon attribute whose tag the held item is in adds its modifiers here (b: ADD_MULTIPLIED_BASE and the
 * "_percent" twin / 100, a: ADD_VALUE as flat damage, t: ADD_MULTIPLIED_TOTAL), and the formula then runs once. So a
 * claymore in {@code claymore}, {@code paladin_weapon} and {@code warrior_weapon} gets +10% from each of three nodes as
 * +30%, not 1.1³ = +33.1%, a flat bonus isn't multiplied by the other tags' percentages, and the tag order doesn't
 * matter (audit M3, 1.2.2; before, the whole formula ran once per tag). ADD_MULTIPLIED_TOTAL stays a product, as in
 * vanilla. No Minecraft types, so it can be unit-tested.
 */
public final class WeaponBonus {
    private double flat;
    private double base;
    private double total = 1.0;
    private boolean any;

    /** ADD_VALUE: flat damage (origin powers, e.g. +2 or -4). */
    public WeaponBonus addFlat(double amount) {
        flat += amount;
        any = true;
        return this;
    }

    /** ADD_MULTIPLIED_BASE: +5% = 0.05 (skill nodes). */
    public WeaponBonus addBase(double amount) {
        base += amount;
        any = true;
        return this;
    }

    /** Percent points of a "_percent" twin: 232 = +232%. */
    public WeaponBonus addPercentPoints(double points) {
        return addBase(points / 100.0);
    }

    /** ADD_MULTIPLIED_TOTAL: multiplies by (1 + amount). */
    public WeaponBonus addTotal(double amount) {
        total *= 1.0 + amount;
        any = true;
        return this;
    }

    /** Whether any modifier was added. */
    public boolean isEmpty() {
        return !any;
    }

    public double apply(double damage) {
        return (damage * (1.0 + base) + flat) * total;
    }
}
