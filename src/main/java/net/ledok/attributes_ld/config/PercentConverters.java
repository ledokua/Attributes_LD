package net.ledok.attributes_ld.config;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * The fixed set of percent-point converters (audit M1, 1.2.2).
 *
 * <p>Each converter is a registry entry {@code attributes_ld:<name>}. Registries must be identical on client and server
 * (Fabric registry sync disconnects the player otherwise), and clients don't get the server's config, so the names are
 * code, not config: the config only picks each converter's target attribute (or "" to turn it off). Unknown keys in the
 * config are ignored with a warning. No Minecraft types, so it can be unit-tested.
 */
public final class PercentConverters {
    public static final String RANGED = "ranged_damage_percent";
    public static final List<String> SCHOOLS = List.of("arcane", "fire", "frost", "healing", "air", "earth", "water",
            "lightning", "nature", "soul");
    /** Registration order = the order of 1.2.0/1.2.1's default config, so the registry is unchanged. */
    public static final Map<String, String> DEFAULT_TARGETS;

    static {
        Map<String, String> map = new LinkedHashMap<>();
        map.put(RANGED, "ranged_weapon:damage");
        for (String school : SCHOOLS) {
            map.put(school + "_power_percent", "spell_power:" + school);
        }
        DEFAULT_TARGETS = Collections.unmodifiableMap(map);
    }

    private PercentConverters() {
    }

    /**
     * Converter name -> target id string ("" = off) for every fixed converter, in registration order. A converter
     * missing from the config (or null) keeps its default target; config keys that are not fixed converters are
     * reported to {@code warn} and ignored.
     */
    public static Map<String, String> resolveTargets(Map<String, String> configured, Consumer<String> warn) {
        Map<String, String> result = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : DEFAULT_TARGETS.entrySet()) {
            String value = configured == null ? null : configured.get(entry.getKey());
            result.put(entry.getKey(), value == null ? entry.getValue() : value.trim());
        }
        if (configured != null) {
            for (String key : configured.keySet()) {
                if (!DEFAULT_TARGETS.containsKey(key)) {
                    warn.accept("attributes_ld.json: percentConverters key '" + key + "' is not a known converter "
                            + "and is ignored (converter names are fixed: " + DEFAULT_TARGETS.keySet()
                            + "; only their targets can be changed)");
                }
            }
        }
        return result;
    }
}
