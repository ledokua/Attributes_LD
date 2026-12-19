package net.ledok.attributes_ld.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

public final class AttributesLdConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path CONFIG_PATH = FabricLoader.getInstance().getConfigDir().resolve("attributes_ld.json");

    private AttributesLdConfig() {
    }

    public static ConfigData load() {
        ConfigData defaults = ConfigData.defaults();
        if (!Files.exists(CONFIG_PATH)) {
            save(defaults);
            return defaults;
        }

        try (Reader reader = Files.newBufferedReader(CONFIG_PATH)) {
            ConfigData loaded = GSON.fromJson(reader, ConfigData.class);
            if (loaded == null || loaded.enabledAttributes == null) {
                save(defaults);
                return defaults;
            }
            if (loaded.percentConverters == null) {
                loaded.percentConverters = new LinkedHashMap<>();
            }
            int before = loaded.enabledAttributes.size() + loaded.percentConverters.size();
            defaults.enabledAttributes.forEach(loaded.enabledAttributes::putIfAbsent);
            defaults.percentConverters.forEach(loaded.percentConverters::putIfAbsent);
            if (loaded.enabledAttributes.size() + loaded.percentConverters.size() != before) {
                save(loaded); // write new attributes (e.g. sword_damage) into the existing file
            }
            return loaded;
        } catch (IOException | JsonParseException e) {
            save(defaults);
            return defaults;
        }
    }

    public static void save(ConfigData data) {
        try {
            Files.createDirectories(CONFIG_PATH.getParent());
            try (Writer writer = Files.newBufferedWriter(CONFIG_PATH)) {
                GSON.toJson(data, writer);
            }
        } catch (IOException ignored) {
        }
    }

    public static final class ConfigData {
        public Map<String, Boolean> enabledAttributes = new LinkedHashMap<>();
        /**
         * Percent-point converters (registered as attributes_ld:<key>): the player's value v becomes an
         * ADD_MULTIPLIED_BASE modifier of v / 100 on the target attribute. Set a target to "" to turn one off
         * (the attribute stays registered for items that carry it). Needs a restart.
         */
        public Map<String, String> percentConverters = new LinkedHashMap<>();

        public boolean isEnabled(String attributeId) {
            return enabledAttributes.getOrDefault(attributeId, false);
        }

        public static ConfigData defaults() {
            ConfigData data = new ConfigData();
            data.enabledAttributes.put("dagger_damage", true);
            data.enabledAttributes.put("axe_damage", true);
            data.enabledAttributes.put("spear_damage", true);
            data.enabledAttributes.put("sickle_damage", true);
            data.enabledAttributes.put("mace_damage", true);
            data.enabledAttributes.put("claymore_damage", true);
            data.enabledAttributes.put("hammer_damage", true);
            data.enabledAttributes.put("stave_damage", true);
            data.enabledAttributes.put("wand_damage", true);
            data.enabledAttributes.put("glaive_damage", true);
            data.enabledAttributes.put("shield_bonus", true);
            data.enabledAttributes.put("knuckles_damage", true);
            data.enabledAttributes.put("warrior_weapon_damage", true);
            data.enabledAttributes.put("rogue_weapon_damage", true);
            data.enabledAttributes.put("paladin_weapon_damage", true);
            data.enabledAttributes.put("archer_melee_damage", true);
            data.enabledAttributes.put("sword_damage", true);
            data.enabledAttributes.put("berserker_weapon_damage", true);
            data.enabledAttributes.put("forcemaster_weapon_damage", true);
            data.enabledAttributes.put("bard_weapon_damage", true);
            data.enabledAttributes.put("deadeye_weapon_damage", true);
            data.enabledAttributes.put("war_archer_weapon_damage", true);
            data.enabledAttributes.put("tundra_hunter_weapon_damage", true);
            data.percentConverters.put("ranged_damage_percent", "ranged_weapon:damage");
            for (String school : new String[]{"arcane", "fire", "frost", "healing", "air", "earth", "water",
                    "lightning", "nature", "soul"}) {
                data.percentConverters.put(school + "_power_percent", "spell_power:" + school);
            }
            return data;
        }
    }
}
