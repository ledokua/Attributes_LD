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

    // Audit L1 (1.2.4): the shown value. Damage still comes from apply(), unchanged since 1.2.3.

    @Test
    void shownValueOfAPercentNodeIsThatPercent() {
        assertEquals(0.05, new WeaponBonus().addBase(0.05).percentPart(), EPS); // panel: 5%
    }

    @Test
    void shownValueOfANegativeBonusIsNegative() {
        assertEquals(-0.30, new WeaponBonus().addBase(-0.30).percentPart(), EPS); // panel: -30%
    }

    @Test
    void shownValueOfAFlatOnlyBonusIsZeroPercent() {
        WeaponBonus bonus = new WeaponBonus().addFlat(2.0);
        assertEquals(0.0, bonus.percentPart(), EPS);
        assertEquals(2.0, bonus.flat(), EPS);
    }

    @Test
    void shownValueOfMixedPercentsCombinesThem() {
        // +10% and -4% base, x1.15 total, +2 flat: (1 + 0.06) * 1.15 - 1
        assertEquals(1.06 * 1.15 - 1.0, new WeaponBonus().addBase(0.10).addBase(-0.04).addTotal(0.15).addFlat(2).percentPart(), EPS);
    }

    @Test
    void shownPercentAndFlatGiveTheSameDamageAsTheFormula() {
        double[][] cases = {{0.05, 0, 0}, {-0.3, 0, 0}, {0, 2, 0}, {0, -4, 0}, {0.1, 2, 0.15}, {-0.25, -1.5, -0.1}, {2.32, 3, 0.5}};
        for (double[] c : cases) {
            for (double damage : new double[] {1.0, 6.0, 12.5}) {
                WeaponBonus bonus = new WeaponBonus().addBase(c[0]).addFlat(c[1]).addTotal(c[2]);
                double fromShown = damage * (1.0 + bonus.percentPart()) + bonus.flat() * (1.0 + c[2]);
                assertEquals(bonus.apply(damage), fromShown, EPS);
                // and apply() is still the 1.2.3 formula
                assertEquals((damage * (1.0 + c[0]) + c[1]) * (1.0 + c[2]), bonus.apply(damage), EPS);
            }
        }
    }
}
