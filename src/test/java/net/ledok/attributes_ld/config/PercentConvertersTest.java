package net.ledok.attributes_ld.config;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PercentConvertersTest {

    @Test
    void namesAndOrderMatchThe121Registry() {
        // 1.2.1 registered the default config keys in this order; clients on 1.2.0/1.2.1 must keep matching.
        List<String> expected = List.of("ranged_damage_percent", "arcane_power_percent", "fire_power_percent",
                "frost_power_percent", "healing_power_percent", "air_power_percent", "earth_power_percent",
                "water_power_percent", "lightning_power_percent", "nature_power_percent", "soul_power_percent");
        assertEquals(expected, new ArrayList<>(PercentConverters.DEFAULT_TARGETS.keySet()));
        assertEquals("ranged_weapon:damage", PercentConverters.DEFAULT_TARGETS.get("ranged_damage_percent"));
        assertEquals("spell_power:soul", PercentConverters.DEFAULT_TARGETS.get("soul_power_percent"));
    }

    @Test
    void unknownKeysAreIgnoredWithAWarning() {
        Map<String, String> config = new LinkedHashMap<>(PercentConverters.DEFAULT_TARGETS);
        config.put("blood_power_percent", "spell_power:blood");
        config.put("Fire Power", "spell_power:fire");
        List<String> warnings = new ArrayList<>();
        Map<String, String> targets = PercentConverters.resolveTargets(config, warnings::add);
        assertEquals(PercentConverters.DEFAULT_TARGETS.keySet(), targets.keySet());
        assertEquals(2, warnings.size());
        assertTrue(warnings.get(0).contains("blood_power_percent"));
    }

    @Test
    void targetsAreConfigurableAndMissingOnesDefault() {
        Map<String, String> config = new LinkedHashMap<>();
        config.put("fire_power_percent", "  ");
        config.put("frost_power_percent", " other:frost ");
        config.put("arcane_power_percent", null);
        List<String> warnings = new ArrayList<>();
        Map<String, String> targets = PercentConverters.resolveTargets(config, warnings::add);
        assertEquals("", targets.get("fire_power_percent"));
        assertEquals("other:frost", targets.get("frost_power_percent"));
        assertEquals("spell_power:arcane", targets.get("arcane_power_percent"));
        assertEquals("ranged_weapon:damage", targets.get("ranged_damage_percent"));
        assertTrue(warnings.isEmpty());
        assertEquals(11, PercentConverters.resolveTargets(null, warnings::add).size());
    }
}
