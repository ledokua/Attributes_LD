package net.ledok.attributes_ld.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WeaponBonusTest {
    private static final double EPS = 1e-9;

    @Test
    void threeTagsWithTenPercentEachGiveThirtyPercent() {
        // claymore in claymore + paladin_weapon + warrior_weapon, +10% node in each (audit M3)
        double damage = new WeaponBonus().addBase(0.10).addBase(0.10).addBase(0.10).apply(10.0);
        assertEquals(13.0, damage, EPS); // 1.2.1 gave 10 * 1.1^3 = 13.31
    }

    @Test
    void flatBonusIsNotMultipliedByOtherTagsPercent() {
        // origin +2 claymore damage, +50% warrior node: (10 * 1.5) + 2, not (10 + 2) * 1.5
        double damage = new WeaponBonus().addFlat(2).addBase(0.5).apply(10.0);
        assertEquals(17.0, damage, EPS);
    }

    @Test
    void orderDoesNotMatter() {
        double a = new WeaponBonus().addFlat(-4).addBase(0.2).addTotal(0.1).addPercentPoints(50).apply(12.0);
        double b = new WeaponBonus().addPercentPoints(50).addTotal(0.1).addBase(0.2).addFlat(-4).apply(12.0);
        assertEquals(a, b, EPS);
        assertEquals((12.0 * 1.7 - 4) * 1.1, a, EPS);
    }

    @Test
    void totalMultipliersStayAProduct() {
        assertEquals(10.0 * 1.2 * 1.5, new WeaponBonus().addTotal(0.2).addTotal(0.5).apply(10.0), EPS);
    }

    @Test
    void percentPointsArePercent() {
        assertEquals(10.0 * 3.32, new WeaponBonus().addPercentPoints(232).apply(10.0), EPS);
    }

    @Test
    void emptyIsIdentity() {
        WeaponBonus bonus = new WeaponBonus();
        assertTrue(bonus.isEmpty());
        assertEquals(7.5, bonus.apply(7.5), EPS);
    }
}
