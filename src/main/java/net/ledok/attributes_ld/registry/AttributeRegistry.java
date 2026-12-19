package net.ledok.attributes_ld.registry;

import net.ledok.attributes_ld.attribute.*;
import net.ledok.attributes_ld.config.AttributesLdConfig;
import net.ledok.attributes_ld.config.PercentConverters;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.ai.attributes.Attribute;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

public class AttributeRegistry {
    private static final Logger LOGGER = LoggerFactory.getLogger("attributes_ld");
    private static final Map<String, Holder<Attribute>> ATTRIBUTES = new LinkedHashMap<>();
    /** weapon attribute name -> its "_percent" twin (percent points added to the formula's b). */
    private static final Map<String, Holder<Attribute>> PERCENT_TWINS = new LinkedHashMap<>();
    /** converter attribute name -> target attribute id (percent points -> ADD_MULTIPLIED_BASE on the target). */
    private static final Map<String, Holder<Attribute>> CONVERTERS = new LinkedHashMap<>();
    private static final Map<String, ResourceLocation> CONVERTER_TARGETS = new LinkedHashMap<>();
    /** Converter name -> its modifier id on the target (attributes_ld:<name>). */
    private static final Map<String, ResourceLocation> CONVERTER_MODIFIER_IDS = new LinkedHashMap<>();
    /** Converter name -> target holder, looked up once on first use (the target may be another mod's attribute). */
    private static final Map<String, Optional<Holder<Attribute>>> CONVERTER_TARGET_HOLDERS =
            new java.util.concurrent.ConcurrentHashMap<>();
    private static AttributesLdConfig.ConfigData config;

    private static Holder<Attribute> registerAttribute(String name, Attribute attribute) {
        Holder<Attribute> holder = Registry.registerForHolder(
                BuiltInRegistries.ATTRIBUTE,
                ResourceLocation.fromNamespaceAndPath("attributes_ld", name),
                attribute
        );
        ATTRIBUTES.put(name, holder);
        return holder;
    }

    private static void registerAll() {
        registerAttribute("dagger_damage", new WeaponDamageAttribute("dagger_damage"));
        registerAttribute("axe_damage", new WeaponDamageAttribute("axe_damage"));
        registerAttribute("spear_damage", new WeaponDamageAttribute("spear_damage"));
        registerAttribute("sickle_damage", new WeaponDamageAttribute("sickle_damage"));
        registerAttribute("mace_damage", new WeaponDamageAttribute("mace_damage"));
        registerAttribute("claymore_damage", new WeaponDamageAttribute("claymore_damage"));
        registerAttribute("hammer_damage", new WeaponDamageAttribute("hammer_damage"));
        registerAttribute("stave_damage", new WeaponDamageAttribute("stave_damage"));
        registerAttribute("wand_damage", new WeaponDamageAttribute("wand_damage"));
        registerAttribute("glaive_damage", new WeaponDamageAttribute("glaive_damage"));
        registerAttribute("shield_bonus", new WeaponDamageAttribute("shield_bonus"));
        registerAttribute("knuckles_damage", new WeaponDamageAttribute("knuckles_damage"));
        registerAttribute("warrior_weapon_damage", new WeaponDamageAttribute("warrior_weapon_damage"));
        registerAttribute("rogue_weapon_damage", new WeaponDamageAttribute("rogue_weapon_damage"));
        registerAttribute("paladin_weapon_damage", new WeaponDamageAttribute("paladin_weapon_damage"));
        registerAttribute("archer_melee_damage", new WeaponDamageAttribute("archer_melee_damage"));
        registerAttribute("sword_damage", new WeaponDamageAttribute("sword_damage"));
        registerAttribute("berserker_weapon_damage", new WeaponDamageAttribute("berserker_weapon_damage"));
        registerAttribute("forcemaster_weapon_damage", new WeaponDamageAttribute("forcemaster_weapon_damage"));
        registerAttribute("bard_weapon_damage", new WeaponDamageAttribute("bard_weapon_damage"));
        registerAttribute("deadeye_weapon_damage", new WeaponDamageAttribute("deadeye_weapon_damage"));
        registerAttribute("war_archer_weapon_damage", new WeaponDamageAttribute("war_archer_weapon_damage"));
        registerAttribute("tundra_hunter_weapon_damage", new WeaponDamageAttribute("tundra_hunter_weapon_damage"));
    }

    /**
     * Percent-point attributes (1.2.0): Dungeon Difficulty can only scale flat ADD_VALUE stats on items, so armor carries
     * a plain number (232 = +232%) that grows with the item level, and this mod turns the player's total into a %.
     * Every weapon attribute gets a twin "<name>_percent" (added to b in the weapon formula); the converters
     * ("ranged_damage_percent" -> ranged_weapon:damage, "<school>_power_percent" -> spell_power:<school>) become
     * one ADD_MULTIPLIED_BASE modifier on their target attribute. Converter names are fixed in code (1.2.2, audit M1:
     * they are registry entries and must match on client and server); the config only sets their targets.
     */
    private static void registerPercentAttributes() {
        for (String name : new java.util.ArrayList<>(ATTRIBUTES.keySet())) {
            String twin = name + "_percent";
            PERCENT_TWINS.put(name, Registry.registerForHolder(BuiltInRegistries.ATTRIBUTE,
                    ResourceLocation.fromNamespaceAndPath("attributes_ld", twin), new PercentAttribute(twin)));
        }
        Map<String, String> targets = PercentConverters.resolveTargets(config.percentConverters, LOGGER::warn);
        for (Map.Entry<String, String> entry : targets.entrySet()) {
            String targetId = entry.getValue();
            ResourceLocation target = targetId.isEmpty() ? null : ResourceLocation.tryParse(targetId);
            if (!targetId.isEmpty() && target == null) {
                LOGGER.warn("attributes_ld.json: percentConverters target '{}' of '{}' is not a valid id; converter off",
                        targetId, entry.getKey());
            }
            CONVERTERS.put(entry.getKey(), Registry.registerForHolder(BuiltInRegistries.ATTRIBUTE,
                    ResourceLocation.fromNamespaceAndPath("attributes_ld", entry.getKey()), new PercentAttribute(entry.getKey())));
            if (target != null) {
                CONVERTER_TARGETS.put(entry.getKey(), target);
            }
            CONVERTER_MODIFIER_IDS.put(entry.getKey(), ResourceLocation.fromNamespaceAndPath("attributes_ld", entry.getKey()));
        }
    }

    /** The "_percent" twin of an enabled weapon attribute. */
    public static Optional<Holder<Attribute>> percentTwin(String name) {
        return Optional.ofNullable(PERCENT_TWINS.get(name));
    }

    /** Twins of the enabled weapon attributes plus all converters: added to players. */
    public static java.util.List<Holder<Attribute>> getPlayerPercentAttributes() {
        java.util.List<Holder<Attribute>> list = new java.util.ArrayList<>();
        PERCENT_TWINS.forEach((name, holder) -> {
            if (isEnabled(name)) {
                list.add(holder);
            }
        });
        list.addAll(CONVERTERS.values());
        return list;
    }

    public static Map<String, Holder<Attribute>> getConverters() {
        return CONVERTERS;
    }

    public static ResourceLocation converterTarget(String name) {
        return CONVERTER_TARGETS.get(name);
    }

    /**
     * The converter's target attribute, or null when it has none or the target isn't registered (e.g. Spell Power not
     * installed). Cached: only called from player ticks, after all registries are frozen.
     */
    public static Holder<Attribute> converterTargetHolder(String name) {
        return CONVERTER_TARGET_HOLDERS.computeIfAbsent(name, n -> {
            ResourceLocation target = CONVERTER_TARGETS.get(n);
            return target == null ? Optional.empty()
                    : BuiltInRegistries.ATTRIBUTE.getHolder(target).map(holder -> (Holder<Attribute>) holder);
        }).orElse(null);
    }

    public static ResourceLocation converterModifierId(String name) {
        return CONVERTER_MODIFIER_IDS.get(name);
    }

    public static Optional<Holder<Attribute>> get(String name) {
        return Optional.ofNullable(ATTRIBUTES.get(name));
    }

    public static boolean isEnabled(String name) {
        return config != null && config.isEnabled(name);
    }

    public static Map<String, Holder<Attribute>> getEnabledAttributes() {
        Map<String, Holder<Attribute>> enabled = new LinkedHashMap<>();
        for (Map.Entry<String, Holder<Attribute>> entry : ATTRIBUTES.entrySet()) {
            if (isEnabled(entry.getKey())) {
                enabled.put(entry.getKey(), entry.getValue());
            }
        }
        return enabled;
    }

    /** Called from Attributes' static init (AttributesRegisterMixin) and again from the mod init; runs once. */
    public static synchronized void register() {
        if (config != null) {
            return;
        }
        config = AttributesLdConfig.load();
        registerAll();
        registerPercentAttributes();
    }
}
